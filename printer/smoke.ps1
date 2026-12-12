# Run only on the disposable GitHub Windows runner. No shop or printer is connected.
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:RUNNER_TEMP 'Print smoke'
$setup = (Resolve-Path "printer/installer/Output/ChudoScanPrint-$env:VERSION-x64.exe").Path
$flags = @('/VERYSILENT','/SUPPRESSMSGBOXES','/NORESTART','/NOCLOSEAPPLICATIONS',"/DIR=`"$dir`"")
$p = Start-Process -FilePath $setup -ArgumentList $flags -PassThru -Wait
if ($p.ExitCode -ne 0 -or !(Test-Path "$dir/ChudoScanPrint.exe")) { throw 'First install failed' }
$mutex = [Threading.Mutex]::new($false,'Local\ChudoScanPrint')
try {
    $p = Start-Process -FilePath $setup -ArgumentList ($flags + '/AUTOUPDATE=1') -PassThru
    Start-Sleep 4
    if ($p.HasExited) { throw 'Setup did not wait for exit' }
} finally { $mutex.Dispose() }
if (!$p.WaitForExit(90000) -or $p.ExitCode -ne 0) { throw 'Silent upgrade failed' }
Start-Sleep 6
$app = Get-CimInstance Win32_Process -Filter "Name = 'ChudoScanPrint.exe'" |
    Where-Object { $_.ExecutablePath -eq "$dir\ChudoScanPrint.exe" -and $_.CommandLine -like '*--hidden*' }
if (!$app) { throw 'No tray process after upgrade' }
Stop-Process -Id $app.ProcessId
