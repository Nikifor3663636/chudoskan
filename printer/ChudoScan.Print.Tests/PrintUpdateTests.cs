using System.Security.Cryptography;
using System.Text.Json;
using ChudoScan.Print.Core;
using Xunit;

public class PrintUpdateTests
{
    [Theory]
    [InlineData(false, false, "x86")]
    [InlineData(false, true, "x64")]
    [InlineData(true, false, "win7-x86")]
    [InlineData(true, true, "win7-x64")]
    public void OnlyNewerSignedMatchingInstaller(bool legacy, bool x64, string suffix)
    {
        using var key = RSA.Create(2048);
        var file = new byte[] { 1, 2, 3 };
        var name = $"ChudoScanPrint-1.10.0-{suffix}.exe";
        var files = new Dictionary<string,string> { [name] = Convert.ToHexString(SHA256.HashData(file)) };
        var payload = JsonSerializer.SerializeToUtf8Bytes(new { version = "1.10.0", files });
        var signature = key.SignData(payload, HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1);
        PrintUpdate? Read(string current) => PrintUpdate.Read(JsonSerializer.SerializeToUtf8Bytes(new { payload, signature }),
            key, Version.Parse(current), legacy, x64);
        var update = Assert.IsType<PrintUpdate>(Read("1.9.0"));
        Assert.Equal(PrintUpdate.Releases + "printer-v1.10.0/" + name, update.Url);
        update.Verify(new MemoryStream(file));
        Assert.Throws<CryptographicException>(() => update.Verify(new MemoryStream()));
        Assert.Null(Read("1.10.0"));
        Assert.Null(Read("2.0.0"));
        payload[1] ^= 1;
        Assert.Throws<CryptographicException>(() => Read("1.9.0"));
    }
}
