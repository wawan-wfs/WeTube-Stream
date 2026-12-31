; WeTube Stream installer (Inno Setup 6)
; Build:  ISCC.exe /DAppVersion=1.0.0 installer\wetube-stream.iss
; Needs a release build, third_party\mpv\libmpv-2.dll, and
; third_party\vulkan\vulkan-1.dll + LICENSE.txt (see README).

#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif
#ifndef Arch
  #define Arch "x64"
#endif
#define AppName "WeTube Stream"
#define AppExe "wetube-stream.exe"
#define Root ".."

[Setup]
AppId={{E0EC8E07-B3BA-49AB-9E57-C615E4C58978}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher=WFS Project
AppPublisherURL=https://github.com/wawan-wfs/WeTube-Stream
AppSupportURL=https://github.com/wawan-wfs/WeTube-Stream/issues
AppUpdatesURL=https://github.com/wawan-wfs/WeTube-Stream/releases
AppComments=WeTube Stream by WFS Project
; per-user install: no admin prompt
PrivilegesRequired=lowest
DefaultDirName={localappdata}\Programs\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
DisableDirPage=auto
OutputDir={#Root}\dist
OutputBaseFilename=WeTubeStream-{#AppVersion}-windows-{#Arch}-setup
SetupIconFile={#Root}\assets\wetube-stream.ico
UninstallDisplayIcon={app}\{#AppExe}
UninstallDisplayName={#AppName}
LicenseFile={#Root}\LICENSE
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
#if Arch == "arm64"
ArchitecturesAllowed=arm64
ArchitecturesInstallIn64BitMode=arm64
#else
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#endif
MinVersion=10.0
CloseApplications=yes
RestartApplications=yes

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#Root}\target\release\{#AppExe}"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#Root}\third_party\mpv\libmpv-2.dll"; DestDir: "{app}"; Flags: ignoreversion
; Khronos Vulkan loader, used only when Windows has no vulkan-1.dll (see src/player/mpv.rs)
Source: "{#Root}\third_party\vulkan\vulkan-1.dll"; DestDir: "{app}\vulkan"; Flags: ignoreversion
Source: "{#Root}\third_party\vulkan\LICENSE.txt"; DestDir: "{app}\vulkan"; Flags: ignoreversion
Source: "{#Root}\LICENSE"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\{#AppExe}"
Name: "{group}\Uninstall {#AppName}"; Filename: "{uninstallexe}"
Name: "{userdesktop}\{#AppName}"; Filename: "{app}\{#AppExe}"; Tasks: desktopicon

[Registry]
; wetube-stream:// links (used by the browser userscript) open the app
Root: HKCU; Subkey: "Software\Classes\wetube-stream"; ValueType: string; ValueName: ""; ValueData: "URL:WeTube Stream"; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Classes\wetube-stream"; ValueType: string; ValueName: "URL Protocol"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\wetube-stream\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: "{app}\{#AppExe},0"
Root: HKCU; Subkey: "Software\Classes\wetube-stream\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\{#AppExe}"" ""%1"""

[Run]
; offer to launch after installation
Filename: "{app}\{#AppExe}"; Description: "{cm:LaunchProgram,{#AppName}}"; Flags: nowait postinstall

[UninstallDelete]
Type: filesandordirs; Name: "{app}\vulkan"
