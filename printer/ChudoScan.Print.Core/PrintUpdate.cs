using System.Security.Cryptography;
using System.Text.Json;

namespace ChudoScan.Print.Core;

public sealed record PrintUpdate(string FileName, string Sha256, Version Version)
{
    public const string Releases = "https://github.com/Nikifor3663636/chudoskan/releases/download/";
    public const string Feed = Releases + "printer-updates/updates.json";
    public string Url => $"{Releases}printer-v{Version}/{FileName}";

    public static PrintUpdate? Read(byte[] envelope, RSA key, Version current, bool legacy, bool x64)
    {
        using var doc = JsonDocument.Parse(envelope);
        var payload = doc.RootElement.GetProperty("payload").GetBytesFromBase64();
        var signature = doc.RootElement.GetProperty("signature").GetBytesFromBase64();
        if (!key.VerifyData(payload, signature, HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1))
            throw new CryptographicException("Невірний підпис оновлення.");
        using var signed = JsonDocument.Parse(payload);
        string? text = signed.RootElement.GetProperty("version").GetString();
        if (!Version.TryParse(text, out var version) || version.Build < 0 || version.Revision >= 0 || version.ToString() != text)
            throw new InvalidDataException("Невірна версія.");
        if (version <= current) return null;
        var name = $"ChudoScanPrint-{version}-{(legacy ? "win7-" : "")}{(x64 ? "x64" : "x86")}.exe";
        var hash = signed.RootElement.GetProperty("files").GetProperty(name).GetString();
        if (hash is null || hash.Length != 64 || !hash.All(Uri.IsHexDigit))
            throw new InvalidDataException("Невірна контрольна сума.");
        return new PrintUpdate(name, hash, version);
    }

    public void Verify(Stream file)
    {
        using var sha = SHA256.Create();
        if (!Convert.ToHexString(sha.ComputeHash(file)).Equals(Sha256, StringComparison.OrdinalIgnoreCase))
            throw new CryptographicException("Пошкоджено файл оновлення.");
    }
}
