; «ЧудоСкан Друк» — установник без прав адміністратора і без жодних ключів.
; Збірка: iscc /DArch=x64 /DAppVersion=1.0.0 /DSourceDir=..\publish\win-x64 ChudoScanPrint.iss
; /DWin7 — установник збірки для Windows 7 SP1 / 8.1 (.NET 6, dotnet publish -p:Win7=true).

#ifndef Arch
  #define Arch "x64"
#endif
#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif
#ifndef SourceDir
  #define SourceDir "..\publish\win-" + Arch
#endif

[Setup]
AppId={{6B0E7C1E-5D3A-4F7B-9C2E-1A8F0D4C2B51}
AppName=ЧудоСкан Друк
AppVersion={#AppVersion}
AppPublisher=ЧудоСкан
AppComments=Друк етикеток із телефонів ЧудоСкан на Godex магазину
VersionInfoDescription=Установник «ЧудоСкан Друк»
VersionInfoProductName=ЧудоСкан Друк
; Логотип: значок установника, ліва панель і шапка (1× і 2× для екранів зі збільшенням).
; Картинки генерує printer/tools/IconGen.
SetupIconFile=..\ChudoScan.Print\Assets\ChudoScanPrint.ico
WizardImageFile=..\ChudoScan.Print\Assets\wizard-large.bmp,..\ChudoScan.Print\Assets\wizard-large-2x.bmp
WizardSmallImageFile=..\ChudoScan.Print\Assets\wizard-small.bmp,..\ChudoScan.Print\Assets\wizard-small-2x.bmp
; Перед встановленням — що це за програма, що зробить установник і як підключити до магазину.
#ifdef Win7
InfoBeforeFile=info-uk-win7.txt
#else
InfoBeforeFile=info-uk.txt
#endif
DisableWelcomePage=no
DefaultDirName={localappdata}\Programs\ChudoScan Print
DefaultGroupName=ЧудоСкан Друк
DisableProgramGroupPage=yes
DisableDirPage=yes
PrivilegesRequired=lowest
OutputDir=Output
#ifdef Win7
OutputBaseFilename=ChudoScanPrint-{#AppVersion}-win7-{#Arch}
MinVersion=6.1sp1
#else
OutputBaseFilename=ChudoScanPrint-{#AppVersion}-{#Arch}
; .NET 8 не працює на Windows 7/8.1 — для них окремий установник «…-win7-…».
MinVersion=10.0
#endif
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
UninstallDisplayIcon={app}\ChudoScanPrint.exe
UninstallDisplayName=ЧудоСкан Друк
CloseApplications=yes
RestartApplications=no
#if Arch == "x64"
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#endif

[Languages]
Name: "ukrainian"; MessagesFile: "compiler:Languages\Ukrainian.isl"

[Files]
Source: "{#SourceDir}\ChudoScanPrint.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#SourceDir}\appsettings.json"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{userprograms}\ЧудоСкан Друк"; Filename: "{app}\ChudoScanPrint.exe"; Comment: "Друк етикеток із телефонів на Godex"
Name: "{userdesktop}\ЧудоСкан Друк"; Filename: "{app}\ChudoScanPrint.exe"; Comment: "Друк етикеток із телефонів на Godex"

[Registry]
; Автозапуск для поточного користувача — у трей.
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "ChudoScanPrint"; ValueData: """{app}\ChudoScanPrint.exe"" --hidden"; Flags: uninsdeletevalue

[Run]
Filename: "{app}\ChudoScanPrint.exe"; Description: "Запустити «ЧудоСкан Друк»"; Flags: nowait postinstall skipifsilent
Filename: "{app}\ChudoScanPrint.exe"; Parameters: "--hidden"; Flags: nowait skipifnotsilent; Check: IsAutoUpdate

[UninstallRun]
Filename: "{cmd}"; Parameters: "/C taskkill /IM ChudoScanPrint.exe /F"; Flags: runhidden; RunOnceId: "StopApp"

[Code]
function IsAutoUpdate(): Boolean;
begin
  Result := ExpandConstant('{param:AUTOUPDATE|0}') = '1';
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  I: Integer;
begin
  Result := '';
  if not IsAutoUpdate() then Exit;
  for I := 1 to 120 do
  begin
    if not CheckForMutexes('Local\ChudoScanPrint') then
    begin
      Sleep(500);
      Exit;
    end;
    Sleep(250);
  end;
  Result := 'ЧудоСкан Друк ще працює. Повторіть пізніше.';
end;

#ifdef Win7
// .NET 6 на Windows 7 потребує Universal C Runtime (оновлення KB2999226 або Visual C++ 2015–2022).
function InitializeSetup(): Boolean;
begin
  Result := True;
  if not FileExists(ExpandConstant('{sys}\ucrtbase.dll')) then
    Result := MsgBox('На цьому комп''ютері немає компонента Windows «Universal C Runtime» — без нього програма не запуститься.' + #13#10#13#10 +
      'Встановіть оновлення Windows (Windows Update) або «Microsoft Visual C++ 2015–2022 Redistributable» ' +
      '(x86 для 32-бітної Windows, x64 для 64-бітної), а потім запустіть цей установник ще раз.' + #13#10#13#10 +
      'Продовжити встановлення все одно?', mbConfirmation, MB_YESNO) = IDYES;
end;
#endif
