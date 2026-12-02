//! Browser binding with a platform passkey (WebAuthn, ES256): iPhone Safari and the web app.
//!
//! Registration yields the P-256 public key of a new credential; every later proof is an
//! assertion over a one-time server nonce. Apple passkeys carry no attestation ("none"), so the
//! key is trusted only after an administrator approves the enrollment, exactly like Android keys.
//! Checks: client data type, challenge, origin and no cross-origin; RP ID hash; user presence
//! and user verification (Face ID / Touch ID / passcode); ES256 key on P-256; signature.

use p256::ecdsa::{signature::Verifier, Signature, VerifyingKey};
use sha2::{Digest, Sha256};

#[derive(Debug, PartialEq, Eq)]
pub enum WebAuthnError {
    ClientData,
    Type,
    Challenge,
    Origin,
    Cbor,
    AuthData,
    RpId,
    UserPresence,
    UserVerification,
    Key,
    Signature,
}

/// What the gateway accepts: the relying party (site domain) and the exact page origins.
pub struct Relying<'a> {
    pub rp_id: &'a str,
    pub origins: &'a [String],
}

const UP: u8 = 0x01;
const UV: u8 = 0x04;
const AT: u8 = 0x40;

/// A verified new passkey: the id the browser asks for at sign-in and its P-256 key.
#[derive(Debug, PartialEq, Eq)]
pub struct Passkey {
    pub credential_id: Vec<u8>,
    /// SEC1 uncompressed, 65 bytes.
    pub public_key: Vec<u8>,
}

/// `navigator.credentials.create()` over this exact challenge.
pub fn registration(
    client_data_json: &[u8],
    attestation_object: &[u8],
    challenge: &[u8],
    relying: &Relying,
) -> Result<Passkey, WebAuthnError> {
    client_data(client_data_json, "webauthn.create", challenge, relying)?;
    let object = Cbor::parse(attestation_object)?;
    let auth_data = object
        .text_key("authData")
        .and_then(Cbor::bytes)
        .ok_or(WebAuthnError::Cbor)?;
    let flags = auth_flags(auth_data, relying)?;
    if flags & AT == 0 {
        return Err(WebAuthnError::AuthData);
    }
    // rpIdHash(32) flags(1) signCount(4) aaguid(16) credentialIdLength(2) credentialId COSE_Key
    let rest = auth_data.get(37 + 16..).ok_or(WebAuthnError::AuthData)?;
    let id_len = u16::from_be_bytes([
        *rest.first().ok_or(WebAuthnError::AuthData)?,
        *rest.get(1).ok_or(WebAuthnError::AuthData)?,
    ]) as usize;
    if id_len == 0 || id_len > 1023 {
        return Err(WebAuthnError::AuthData);
    }
    let credential_id = rest
        .get(2..2 + id_len)
        .ok_or(WebAuthnError::AuthData)?
        .to_vec();
    let cose = rest.get(2 + id_len..).ok_or(WebAuthnError::AuthData)?;
    let (key, _) = Cbor::parse_prefix(cose)?;
    Ok(Passkey {
        credential_id,
        public_key: cose_p256(&key)?,
    })
}

/// `navigator.credentials.get()` signed by the enrolled key over this exact challenge.
pub fn assertion(
    client_data_json: &[u8],
    authenticator_data: &[u8],
    signature_der: &[u8],
    challenge: &[u8],
    relying: &Relying,
    enrolled_public_key_sec1: &[u8],
) -> Result<(), WebAuthnError> {
    client_data(client_data_json, "webauthn.get", challenge, relying)?;
    auth_flags(authenticator_data, relying)?;
    let key =
        VerifyingKey::from_sec1_bytes(enrolled_public_key_sec1).map_err(|_| WebAuthnError::Key)?;
    let signature = Signature::from_der(signature_der).map_err(|_| WebAuthnError::Signature)?;
    // Authenticators may return high-S signatures; the one-time challenge already stops replays.
    let signature = signature.normalize_s().unwrap_or(signature);
    let mut signed = authenticator_data.to_vec();
    signed.extend_from_slice(&Sha256::digest(client_data_json));
    key.verify(&signed, &signature)
        .map_err(|_| WebAuthnError::Signature)
}

fn client_data(
    json: &[u8],
    kind: &str,
    challenge: &[u8],
    relying: &Relying,
) -> Result<(), WebAuthnError> {
    use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
    let data: serde_json::Value =
        serde_json::from_slice(json).map_err(|_| WebAuthnError::ClientData)?;
    if data.get("type").and_then(|v| v.as_str()) != Some(kind) {
        return Err(WebAuthnError::Type);
    }
    let sent = data
        .get("challenge")
        .and_then(|v| v.as_str())
        .and_then(|c| URL_SAFE_NO_PAD.decode(c.trim_end_matches('=')).ok())
        .ok_or(WebAuthnError::Challenge)?;
    if sent != challenge {
        return Err(WebAuthnError::Challenge);
    }
    let origin = data
        .get("origin")
        .and_then(|v| v.as_str())
        .ok_or(WebAuthnError::Origin)?;
    if !relying.origins.iter().any(|o| o == origin)
        || data.get("crossOrigin").and_then(|v| v.as_bool()) == Some(true)
    {
        return Err(WebAuthnError::Origin);
    }
    Ok(())
}

fn auth_flags(auth_data: &[u8], relying: &Relying) -> Result<u8, WebAuthnError> {
    if auth_data.len() < 37 {
        return Err(WebAuthnError::AuthData);
    }
    if auth_data[..32] != Sha256::digest(relying.rp_id.as_bytes())[..] {
        return Err(WebAuthnError::RpId);
    }
    let flags = auth_data[32];
    if flags & UP == 0 {
        return Err(WebAuthnError::UserPresence);
    }
    if flags & UV == 0 {
        return Err(WebAuthnError::UserVerification);
    }
    Ok(flags)
}

/// COSE_Key {1: 2 (EC2), 3: -7 (ES256), -1: 1 (P-256), -2: x, -3: y} → 04 || x || y.
fn cose_p256(key: &Cbor) -> Result<Vec<u8>, WebAuthnError> {
    let int = |k: i64| key.int_key(k).and_then(Cbor::int);
    if int(1) != Some(2) || int(3) != Some(-7) || int(-1) != Some(1) {
        return Err(WebAuthnError::Key);
    }
    let x = key
        .int_key(-2)
        .and_then(Cbor::bytes)
        .filter(|b| b.len() == 32)
        .ok_or(WebAuthnError::Key)?;
    let y = key
        .int_key(-3)
        .and_then(Cbor::bytes)
        .filter(|b| b.len() == 32)
        .ok_or(WebAuthnError::Key)?;
    let mut sec1 = Vec::with_capacity(65);
    sec1.push(4);
    sec1.extend_from_slice(x);
    sec1.extend_from_slice(y);
    VerifyingKey::from_sec1_bytes(&sec1).map_err(|_| WebAuthnError::Key)?;
    Ok(sec1)
}

/// The CBOR subset WebAuthn uses: integers, byte and text strings, arrays, maps, simple values.
#[derive(Debug, PartialEq)]
enum Cbor {
    Int(i64),
    Bytes(Vec<u8>),
    Text(String),
    // Parsed only to step over them; the contents are never needed.
    #[allow(dead_code)]
    Array(Vec<Cbor>),
    Map(Vec<(Cbor, Cbor)>),
    #[allow(dead_code)]
    Simple(u8),
}

impl Cbor {
    fn parse(data: &[u8]) -> Result<Cbor, WebAuthnError> {
        let (value, used) = Self::parse_prefix(data)?;
        if used != data.len() {
            return Err(WebAuthnError::Cbor);
        }
        Ok(value)
    }

    fn parse_prefix(data: &[u8]) -> Result<(Cbor, usize), WebAuthnError> {
        Self::item(data, 0)
    }

    fn item(data: &[u8], depth: u8) -> Result<(Cbor, usize), WebAuthnError> {
        if depth > 8 {
            return Err(WebAuthnError::Cbor);
        }
        let head = *data.first().ok_or(WebAuthnError::Cbor)?;
        let (major, info) = (head >> 5, head & 0x1f);
        let (arg, mut at) = match info {
            0..=23 => (info as u64, 1),
            24..=27 => {
                let n = 1usize << (info - 24);
                let bytes = data.get(1..1 + n).ok_or(WebAuthnError::Cbor)?;
                (
                    bytes.iter().fold(0u64, |acc, b| (acc << 8) | *b as u64),
                    1 + n,
                )
            }
            _ => return Err(WebAuthnError::Cbor), // indefinite lengths are not used by WebAuthn
        };
        let len = usize::try_from(arg).map_err(|_| WebAuthnError::Cbor)?;
        let value = match major {
            0 => Cbor::Int(i64::try_from(arg).map_err(|_| WebAuthnError::Cbor)?),
            1 => Cbor::Int(-1 - i64::try_from(arg).map_err(|_| WebAuthnError::Cbor)?),
            2 | 3 => {
                let bytes = data
                    .get(at..at.checked_add(len).ok_or(WebAuthnError::Cbor)?)
                    .ok_or(WebAuthnError::Cbor)?
                    .to_vec();
                at += len;
                if major == 2 {
                    Cbor::Bytes(bytes)
                } else {
                    Cbor::Text(String::from_utf8(bytes).map_err(|_| WebAuthnError::Cbor)?)
                }
            }
            4 | 5 => {
                if len > 64 {
                    return Err(WebAuthnError::Cbor);
                }
                let mut items = Vec::new();
                for _ in 0..len * if major == 5 { 2 } else { 1 } {
                    let (item, used) =
                        Self::item(data.get(at..).ok_or(WebAuthnError::Cbor)?, depth + 1)?;
                    items.push(item);
                    at += used;
                }
                if major == 4 {
                    Cbor::Array(items)
                } else {
                    let mut pairs = Vec::new();
                    let mut it = items.into_iter();
                    while let (Some(k), Some(v)) = (it.next(), it.next()) {
                        pairs.push((k, v));
                    }
                    Cbor::Map(pairs)
                }
            }
            7 if info < 24 => Cbor::Simple(info),
            _ => return Err(WebAuthnError::Cbor),
        };
        Ok((value, at))
    }

    fn text_key(&self, key: &str) -> Option<&Cbor> {
        match self {
            Cbor::Map(pairs) => pairs
                .iter()
                .find(|(k, _)| matches!(k, Cbor::Text(t) if t == key))
                .map(|(_, v)| v),
            _ => None,
        }
    }

    fn int_key(&self, key: i64) -> Option<&Cbor> {
        match self {
            Cbor::Map(pairs) => pairs
                .iter()
                .find(|(k, _)| *k == Cbor::Int(key))
                .map(|(_, v)| v),
            _ => None,
        }
    }

    fn bytes(&self) -> Option<&[u8]> {
        match self {
            Cbor::Bytes(b) => Some(b),
            _ => None,
        }
    }

    fn int(&self) -> Option<i64> {
        match self {
            Cbor::Int(i) => Some(*i),
            _ => None,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
    use p256::ecdsa::{signature::Signer, SigningKey};
    use p256::elliptic_curve::rand_core::OsRng;

    const RP: &str = "chudoskan.pages.dev";
    const ORIGIN: &str = "https://chudoskan.pages.dev";

    fn relying(origins: &[String]) -> Relying<'_> {
        Relying { rp_id: RP, origins }
    }

    fn client(kind: &str, challenge: &[u8], origin: &str) -> Vec<u8> {
        serde_json::json!({"type": kind, "challenge": URL_SAFE_NO_PAD.encode(challenge), "origin": origin, "crossOrigin": false})
            .to_string()
            .into_bytes()
    }

    fn auth(flags: u8, rp: &str) -> Vec<u8> {
        let mut data = Sha256::digest(rp.as_bytes()).to_vec();
        data.push(flags);
        data.extend_from_slice(&[0, 0, 0, 0]);
        data
    }

    fn bytes(out: &mut Vec<u8>, major: u8, b: &[u8]) {
        head(out, major, b.len() as u64);
        out.extend_from_slice(b);
    }

    fn head(out: &mut Vec<u8>, major: u8, n: u64) {
        if n < 24 {
            out.push(major << 5 | n as u8);
        } else if n < 256 {
            out.extend_from_slice(&[major << 5 | 24, n as u8]);
        } else {
            out.push(major << 5 | 25);
            out.extend_from_slice(&(n as u16).to_be_bytes());
        }
    }

    fn cose(key: &SigningKey, alg_minus_one: u8) -> Vec<u8> {
        let point = key.verifying_key().to_encoded_point(false);
        let mut out = vec![0xa5, 0x01, 0x02, 0x03, 0x20 | alg_minus_one, 0x20, 0x01];
        out.push(0x21);
        bytes(&mut out, 2, point.x().unwrap());
        out.push(0x22);
        bytes(&mut out, 2, point.y().unwrap());
        out
    }

    fn attestation(key: &SigningKey, flags: u8, rp: &str, alg_minus_one: u8) -> Vec<u8> {
        let mut auth_data = auth(flags, rp);
        auth_data.extend_from_slice(&[0u8; 16]);
        auth_data.extend_from_slice(&16u16.to_be_bytes());
        auth_data.extend_from_slice(&[7u8; 16]);
        auth_data.extend_from_slice(&cose(key, alg_minus_one));
        let mut out = vec![0xa3];
        bytes(&mut out, 3, b"fmt");
        bytes(&mut out, 3, b"none");
        bytes(&mut out, 3, b"attStmt");
        out.push(0xa0);
        bytes(&mut out, 3, b"authData");
        bytes(&mut out, 2, &auth_data);
        out
    }

    #[test]
    fn registers_a_passkey_and_returns_its_p256_key() {
        let key = SigningKey::random(&mut OsRng);
        let nonce = [9u8; 32];
        let origins = vec![ORIGIN.to_owned()];
        let passkey = registration(
            &client("webauthn.create", &nonce, ORIGIN),
            &attestation(&key, UP | UV | AT, RP, 6),
            &nonce,
            &relying(&origins),
        )
        .unwrap();
        assert_eq!(
            passkey.public_key,
            key.verifying_key().to_encoded_point(false).as_bytes()
        );
        assert_eq!(passkey.credential_id, [7u8; 16]);
    }

    #[test]
    fn registration_rejects_wrong_challenge_origin_site_and_missing_face_id() {
        let key = SigningKey::random(&mut OsRng);
        let nonce = [9u8; 32];
        let origins = vec![ORIGIN.to_owned()];
        let r = relying(&origins);
        let good = attestation(&key, UP | UV | AT, RP, 6);
        assert_eq!(
            registration(
                &client("webauthn.create", &[8u8; 32], ORIGIN),
                &good,
                &nonce,
                &r
            ),
            Err(WebAuthnError::Challenge)
        );
        assert_eq!(
            registration(
                &client("webauthn.create", &nonce, "https://evil.example"),
                &good,
                &nonce,
                &r
            ),
            Err(WebAuthnError::Origin)
        );
        assert_eq!(
            registration(&client("webauthn.get", &nonce, ORIGIN), &good, &nonce, &r),
            Err(WebAuthnError::Type)
        );
        assert_eq!(
            registration(
                &client("webauthn.create", &nonce, ORIGIN),
                &attestation(&key, UP | UV | AT, "evil.example", 6),
                &nonce,
                &r
            ),
            Err(WebAuthnError::RpId)
        );
        assert_eq!(
            registration(
                &client("webauthn.create", &nonce, ORIGIN),
                &attestation(&key, UP | AT, RP, 6),
                &nonce,
                &r
            ),
            Err(WebAuthnError::UserVerification)
        );
        // EdDSA (-8) or any algorithm other than ES256 (-7) is refused.
        assert_eq!(
            registration(
                &client("webauthn.create", &nonce, ORIGIN),
                &attestation(&key, UP | UV | AT, RP, 7),
                &nonce,
                &r
            ),
            Err(WebAuthnError::Key)
        );
        assert_eq!(
            registration(
                &client("webauthn.create", &nonce, ORIGIN),
                b"\xff",
                &nonce,
                &r
            ),
            Err(WebAuthnError::Cbor)
        );
    }

    fn sign(key: &SigningKey, auth_data: &[u8], client_data: &[u8]) -> Vec<u8> {
        let mut signed = auth_data.to_vec();
        signed.extend_from_slice(&Sha256::digest(client_data));
        let signature: Signature = key.sign(&signed);
        signature.to_der().as_bytes().to_vec()
    }

    #[test]
    fn accepts_the_enrolled_passkey_and_rejects_another_or_a_replay() {
        let enrolled = SigningKey::random(&mut OsRng);
        let stranger = SigningKey::random(&mut OsRng);
        let public = enrolled.verifying_key().to_encoded_point(false);
        let nonce = [5u8; 32];
        let origins = vec![ORIGIN.to_owned()];
        let r = relying(&origins);
        let data = auth(UP | UV, RP);
        let cd = client("webauthn.get", &nonce, ORIGIN);
        assert_eq!(
            assertion(
                &cd,
                &data,
                &sign(&enrolled, &data, &cd),
                &nonce,
                &r,
                public.as_bytes()
            ),
            Ok(())
        );
        assert_eq!(
            assertion(
                &cd,
                &data,
                &sign(&stranger, &data, &cd),
                &nonce,
                &r,
                public.as_bytes()
            ),
            Err(WebAuthnError::Signature)
        );
        // An old signature for another nonce is useless.
        let old = client("webauthn.get", &[4u8; 32], ORIGIN);
        assert_eq!(
            assertion(
                &old,
                &data,
                &sign(&enrolled, &data, &old),
                &nonce,
                &r,
                public.as_bytes()
            ),
            Err(WebAuthnError::Challenge)
        );
        let no_presence = auth(UV, RP);
        assert_eq!(
            assertion(
                &cd,
                &no_presence,
                &sign(&enrolled, &no_presence, &cd),
                &nonce,
                &r,
                public.as_bytes()
            ),
            Err(WebAuthnError::UserPresence)
        );
    }

    #[test]
    fn cbor_limits() {
        assert_eq!(Cbor::parse(&[0x1f]), Err(WebAuthnError::Cbor));
        assert_eq!(
            Cbor::parse(&[0x5a, 0xff, 0xff, 0xff, 0xff]),
            Err(WebAuthnError::Cbor)
        );
        assert_eq!(Cbor::parse(&[0x00, 0x00]), Err(WebAuthnError::Cbor));
        assert_eq!(Cbor::parse(&[0x38, 0x18]), Ok(Cbor::Int(-25)));
        let mut deep = vec![0x81; 20];
        deep.push(0x00);
        assert_eq!(Cbor::parse(&deep), Err(WebAuthnError::Cbor));
    }
}
