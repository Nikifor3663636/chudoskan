# Build a signed, versioned list of the four installers. Only the tag job receives the key.
$ErrorActionPreference = 'Stop'
if ($env:VERSION -notmatch '^\d+\.\d+\.\d+$') { throw 'Expected X.Y.Z' }
$key = [Security.Cryptography.RSA]::Create()
try {
    $n = 0
    $key.ImportPkcs8PrivateKey([Convert]::FromBase64String($env:PRINT_UPDATE_SIGNING_KEY), [ref]$n)
    if ([Convert]::ToBase64String($key.ExportSubjectPublicKeyInfo()) -cne (Get-Content "$PSScriptRoot/ChudoScan.Print/update-key.txt" -Raw).Trim()) {
        throw 'Signing key does not match application'
    }
    $files = [ordered]@{}
    foreach ($suffix in 'x64','x86','win7-x64','win7-x86') {
        $name = "ChudoScanPrint-$env:VERSION-$suffix.exe"
        $files[$name] = (Get-FileHash "$PSScriptRoot/installer/Output/$name" -Algorithm SHA256).Hash
    }
    $payload = [Text.Encoding]::UTF8.GetBytes((@{version=$env:VERSION; files=$files} | ConvertTo-Json -Compress))
    $signature = $key.SignData($payload, [Security.Cryptography.HashAlgorithmName]::SHA256, [Security.Cryptography.RSASignaturePadding]::Pkcs1)
    @{payload=[Convert]::ToBase64String($payload); signature=[Convert]::ToBase64String($signature)} |
        ConvertTo-Json -Compress | Set-Content -Encoding utf8NoBOM "$PSScriptRoot/installer/Output/updates.json"
} finally { $key.Dispose() }
