//! Device proof verification for a trusted Rust request handler.
//! The handler verifies identity and obtains IP from its trusted transport.

use std::net::IpAddr;

use p256::ecdsa::VerifyingKey;
use postgres::{Client, GenericClient};

use crate::webauthn::{self, Passkey, Relying, WebAuthnError};
use crate::{Challenge, DeviceUse, InvalidProof};

#[derive(Debug)]
pub enum GatewayError {
    Proof(InvalidProof),
    Unavailable,
    Passkey(WebAuthnError),
    Database(postgres::Error),
}

impl From<WebAuthnError> for GatewayError {
    fn from(error: WebAuthnError) -> Self {
        Self::Passkey(error)
    }
}

impl From<postgres::Error> for GatewayError {
    fn from(error: postgres::Error) -> Self {
        Self::Database(error)
    }
}

impl From<InvalidProof> for GatewayError {
    fn from(error: InvalidProof) -> Self {
        Self::Proof(error)
    }
}

#[derive(Debug, PartialEq, Eq)]
pub enum Enrollment {
    Pending,
    Approved,
    Blocked,
    AnotherPending,
}

/// Call after verifying the Firebase identity and hardware attestation for this exact key.
pub fn request_enrollment(
    db: &mut impl GenericClient,
    account: &str,
    purpose: DeviceUse,
    attested_key: &[u8],
    observed_ip: IpAddr,
) -> Result<Enrollment, GatewayError> {
    VerifyingKey::from_sec1_bytes(attested_key).map_err(|_| InvalidProof::Key)?;
    if attested_key.len() != 65 || attested_key.first() != Some(&4) {
        return Err(InvalidProof::Key.into());
    }
    let ip = observed_ip.to_string();
    let status: String = db
        .query_one(
            "select app.request_device_enrollment($1,$2,$3,$4::text::inet)",
            &[&account, &(purpose as i32), &attested_key, &ip],
        )?
        .get(0);
    match status.as_str() {
        "pending" => Ok(Enrollment::Pending),
        "approved" => Ok(Enrollment::Approved),
        "blocked" => Ok(Enrollment::Blocked),
        "another_pending" => Ok(Enrollment::AnotherPending),
        _ => Err(GatewayError::Unavailable),
    }
}

/// Check every protected request against the verified account and device purpose.
pub fn session_valid(
    db: &mut Client,
    account: &str,
    purpose: DeviceUse,
    session: &str,
) -> Result<bool, GatewayError> {
    Ok(db
        .query_one(
            "select app.device_session_valid($1,$2,$3::text::uuid)",
            &[&account, &(purpose as i32), &session],
        )?
        .get(0))
}

/// The account is the UID extracted from a verified Firebase token.
pub fn issue(
    db: &mut Client,
    account: &str,
    purpose: DeviceUse,
) -> Result<([u8; 32], Vec<u8>), GatewayError> {
    let (nonce, expires_at) = issue_with_expiry(db, account, purpose)?;
    let challenge = Challenge::from_storage(account, purpose, nonce, expires_at)?;
    Ok((nonce, challenge.payload()))
}

pub fn issue_with_expiry(
    db: &mut Client,
    account: &str,
    purpose: DeviceUse,
) -> Result<([u8; 32], u64), GatewayError> {
    let nonce = Challenge::random_nonce()?;
    let expires_at: Option<i64> = db
        .query_one(
            "select app.issue_device_challenge($1,$2,$3)",
            &[&account, &(purpose as i32), &&nonce[..]],
        )?
        .get(0);
    Ok((
        nonce,
        deadline(expires_at.ok_or(GatewayError::Unavailable)?)?,
    ))
}

/// Return a session only after a valid signature and atomic consumption.
pub fn open_session(
    db: &mut Client,
    account: &str,
    purpose: DeviceUse,
    nonce: [u8; 32],
    signature_der: &[u8],
    observed_ip: Option<IpAddr>,
) -> Result<String, GatewayError> {
    let kind = purpose as i32;
    let nonce_bytes = &nonce[..];
    let row = db
        .query_opt(
            "select public_key, expires_at, floor(extract(epoch from statement_timestamp()))::bigint
             from app.device_challenge($1,$2,$3)",
            &[&account, &kind, &nonce_bytes],
        )?
        .ok_or(GatewayError::Unavailable)?;
    let public_key: &[u8] = row.get(0);
    let expires_at = deadline(row.get(1))?;
    let now = deadline(row.get(2))?;
    let challenge = Challenge::from_storage(account, purpose, nonce, expires_at)?;
    challenge.verify(now, account, purpose, public_key, signature_der)?;

    let ip = observed_ip.map(|addr| addr.to_string());
    let session: Option<String> = db
        .query_one(
            "select app.finish_device_challenge($1,$2,$3,$4::text::inet)::text",
            &[&account, &kind, &nonce_bytes, &ip],
        )?
        .get(0);
    session.ok_or(GatewayError::Unavailable)
}

/// iPhone / web: a passkey registration already verified by `webauthn::registration`
/// for a consumed enrollment challenge. Same decision flow as Android keys.
pub fn request_passkey_enrollment(
    db: &mut impl GenericClient,
    account: &str,
    passkey: &Passkey,
    observed_ip: IpAddr,
) -> Result<Enrollment, GatewayError> {
    VerifyingKey::from_sec1_bytes(&passkey.public_key).map_err(|_| InvalidProof::Key)?;
    let ip = observed_ip.to_string();
    let status: String = db
        .query_one(
            "select app.request_passkey_enrollment($1,$2,$3,$4::text::inet)",
            &[&account, &passkey.public_key, &passkey.credential_id, &ip],
        )?
        .get(0);
    match status.as_str() {
        "pending" => Ok(Enrollment::Pending),
        "approved" => Ok(Enrollment::Approved),
        "blocked" => Ok(Enrollment::Blocked),
        "another_pending" => Ok(Enrollment::AnotherPending),
        _ => Err(GatewayError::Unavailable),
    }
}

/// The browser's signed answer to a stored sign-in challenge.
pub struct PasskeyAssertion<'a> {
    pub client_data_json: &'a [u8],
    pub authenticator_data: &'a [u8],
    pub signature_der: &'a [u8],
}

/// Return a session only after the enrolled passkey signed this exact, unexpired challenge.
pub fn open_passkey_session(
    db: &mut Client,
    account: &str,
    nonce: [u8; 32],
    proof: &PasskeyAssertion,
    relying: &Relying,
    observed_ip: Option<IpAddr>,
) -> Result<String, GatewayError> {
    let kind = DeviceUse::WebPasskey as i32;
    let nonce_bytes = &nonce[..];
    let row = db
        .query_opt(
            "select public_key, expires_at, floor(extract(epoch from statement_timestamp()))::bigint
             from app.device_challenge($1,$2,$3)",
            &[&account, &kind, &nonce_bytes],
        )?
        .ok_or(GatewayError::Unavailable)?;
    let public_key: &[u8] = row.get(0);
    if deadline(row.get(2))? >= deadline(row.get(1))? {
        return Err(InvalidProof::Expired.into());
    }
    webauthn::assertion(
        proof.client_data_json,
        proof.authenticator_data,
        proof.signature_der,
        &nonce,
        relying,
        public_key,
    )?;
    let ip = observed_ip.map(|addr| addr.to_string());
    let session: Option<String> = db
        .query_one(
            "select app.finish_device_challenge($1,$2,$3,$4::text::inet)::text",
            &[&account, &kind, &nonce_bytes, &ip],
        )?
        .get(0);
    session.ok_or(GatewayError::Unavailable)
}

fn deadline(value: i64) -> Result<u64, GatewayError> {
    u64::try_from(value).map_err(|_| GatewayError::Unavailable)
}

/// Phone model reported by the attested app, for administrators only.
/// Control characters become spaces; at most 80 characters remain.
pub fn device_label(value: Option<&str>) -> Option<String> {
    let mut label = String::new();
    for ch in value?.chars() {
        let ch = if ch.is_control() { ' ' } else { ch };
        if ch == ' ' && (label.is_empty() || label.ends_with(' ')) {
            continue;
        }
        label.push(ch);
    }
    let label: String = label.trim_end().chars().take(80).collect();
    let label = label.trim_end().to_owned();
    (!label.is_empty()).then_some(label)
}

/// Best effort: a missing label never blocks enrollment.
pub fn label_enrollment(
    db: &mut impl GenericClient,
    account: &str,
    purpose: DeviceUse,
    attested_key: &[u8],
    label: Option<&str>,
) {
    if let Some(label) = label {
        if let Err(error) = db.execute(
            "select app.label_device_enrollment($1,$2,$3,$4)",
            &[&account, &(purpose as i32), &attested_key, &label],
        ) {
            eprintln!("Device label not saved (SQLSTATE {:?})", error.code());
        }
    }
}

/// Телефон з застосунку (SHA-256 від Android ID): рівно 64 малі шістнадцяткові символи, інакше нічого.
pub fn device_id(value: Option<&str>) -> Option<String> {
    value
        .filter(|id| id.len() == 64 && id.bytes().all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f')))
        .map(str::to_owned)
}

/// «Один телефон — один обліковий запис»: None — можна далі; Some("device_taken" | "update_app") — ні.
pub fn device_gate(
    db: &mut impl GenericClient,
    account: &str,
    device_id: Option<&str>,
) -> Result<Option<String>, GatewayError> {
    match db.query_one(
        "select app.android_device_gate($1,$2)",
        &[&account, &device_id],
    ) {
        Ok(row) => Ok(row.get(0)),
        // Шлюз розгорнули раніше за міграцію 20261130110000: правила ще немає — пускаємо як раніше.
        Err(error) if error.code() == Some(&postgres::error::SqlState::UNDEFINED_FUNCTION) => {
            Ok(None)
        }
        Err(error) => Err(error.into()),
    }
}

/// Best effort: запам'ятати телефон заявки (для правила й «Доступ пристроїв»).
pub fn label_enrollment_device(
    db: &mut impl GenericClient,
    account: &str,
    purpose: DeviceUse,
    attested_key: &[u8],
    device_id: Option<&str>,
) {
    if let Some(id) = device_id {
        if let Err(error) = db.execute(
            "select app.label_enrollment_device_id($1,$2,$3,$4)",
            &[&account, &(purpose as i32), &attested_key, &id],
        ) {
            eprintln!("Device id not saved (SQLSTATE {:?})", error.code());
        }
    }
}

/// Best effort: прив'язка, створена до оновлення застосунку, дізнається свій телефон.
pub fn label_session_device(
    db: &mut impl GenericClient,
    account: &str,
    purpose: DeviceUse,
    session: &str,
    device_id: Option<&str>,
) {
    if let Some(id) = device_id {
        if let Err(error) = db.execute(
            "select app.label_session_device_id($1,$2,$3::text::uuid,$4)",
            &[&account, &(purpose as i32), &session, &id],
        ) {
            eprintln!("Device id not saved (SQLSTATE {:?})", error.code());
        }
    }
}

/// Best effort: the session is already verified; the label only describes it.
pub fn label_session(
    db: &mut impl GenericClient,
    account: &str,
    purpose: DeviceUse,
    session: &str,
    label: Option<&str>,
) {
    if let Some(label) = label {
        if let Err(error) = db.execute(
            "select app.label_device_session($1,$2,$3::text::uuid,$4)",
            &[&account, &(purpose as i32), &session, &label],
        ) {
            eprintln!("Device label not saved (SQLSTATE {:?})", error.code());
        }
    }
}

#[cfg(test)]
mod device_id_tests {
    use super::device_id;

    #[test]
    fn device_id_accepts_only_lowercase_sha256_hex() {
        let good = "ab".repeat(32);
        assert_eq!(device_id(Some(&good)).as_deref(), Some(good.as_str()));
        assert_eq!(device_id(Some(&"AB".repeat(32))), None);
        assert_eq!(device_id(Some(&"ab".repeat(31))), None);
        assert_eq!(device_id(Some(&format!("{}zz", "ab".repeat(31)))), None);
        assert_eq!(device_id(None), None);
    }
}

#[cfg(test)]
mod tests {
    use super::device_label;

    #[test]
    fn device_label_removes_control_characters_and_limits_length() {
        assert_eq!(
            device_label(Some("  Samsung SM-A525F\n\t, Android 14 ")).as_deref(),
            Some("Samsung SM-A525F , Android 14")
        );
        assert_eq!(
            device_label(Some(&"я".repeat(200))).map(|l| l.chars().count()),
            Some(80)
        );
        assert_eq!(device_label(Some("\u{0}\n ")), None);
        assert_eq!(device_label(None), None);
    }
}
