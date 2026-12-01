; «ЧудоСкан Друк» — установник без прав адміністратора і без жодних ключів.
; Збірка: iscc /DArch=x64 /DAppVersion=1.0.0 /DSourceDir=..\publish\win-x64 ChudoScanPrint.iss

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
InfoBeforeFile=info-uk.txt
DisableWelcomePage=no
DefaultDirName={localappdata}\Programs\ChudoScan Print
DefaultGroupName=ЧудоСкан Друк
DisableProgramGroupPage=yes
DisableDirPage=yes
PrivilegesRequired=lowest
OutputDir=Output
OutputBaseFilename=ChudoScanPrint-{#AppVersion}-{#Arch}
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
Filename: "{app}\ChudoScanPrint.exe"; Description: "Запустити «ЧудоСкан Друк»"; Flags: nowait postinstall

[UninstallRun]
Filename: "{cmd}"; Parameters: "/C taskkill /IM ChudoScanPrint.exe /F"; Flags: runhidden; RunOnceId: "StopApp"
