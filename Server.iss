#define Product "AstaPS Server 7.3"
#define Live GetEnv("ASTA_SOURCE")
#define Mongo GetEnv("ASTA_MONGO")
#define CRT GetEnv("ASTA_CRT")
#define Repo GetEnv("ASTA_REPO")
[Setup]
AppId=AstaPS.LocalServer.73
AppName={#Product}
AppVersion=7.3.0.2
AppPublisher=AstaPS
DefaultDirName={localappdata}\Programs\AstaPS Server 7.3
DefaultGroupName={#Product}
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
WizardStyle=modern
DisableProgramGroupPage=yes
DisableDirPage=yes
DisableWelcomePage=no
OutputDir=dist
OutputBaseFilename=AstaPS-7.3-Setup-x64
Compression=lzma2/fast
SolidCompression=yes
ExtraDiskSpaceRequired=2147483648
UninstallDisplayIcon={app}\AstaPS.ico
CloseApplications=no
SetupIconFile=AstaPS.ico
SetupLogging=yes
CreateUninstallRegKey=not IsPortable

[Messages]
WelcomeLabel1=Install AstaPS Server 7.3
WelcomeLabel2=Run a private server on this PC. Setup includes Java 21, MongoDB and the 7.3 server resources.%n%nYou will need a compatible 7.3 client to play. Setup can register the optional Quick Lock fix if your client already supports plugins.%n%nClose the game and any running copy of AstaPS before installing. Your accounts and settings are kept when you reinstall.
FinishedLabel=Your local server is installed. Start AstaPS and wait for Online before connecting your 7.3 client.

[Tasks]
Name: desktopicon; Description: "Create a &desktop shortcut"; Flags: checkedonce

[Files]
Source: "{#Live}\resources\*.json"; DestDir: "{app}\resources"; Flags: recursesubdirs ignoreversion
Source: "{#Live}\resources\*.lua"; DestDir: "{app}\resources"; Flags: recursesubdirs ignoreversion
Source: "{#Live}\data\Shop.json"; DestDir: "{app}\data"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "{#Live}\data\ExpeditionReward.json"; DestDir: "{app}\data"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "{#Live}\rewards\blossoms.lcss"; DestDir: "{app}\rewards"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "{#Live}\rewards\chests.lcss"; DestDir: "{app}\rewards"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "{#Live}\rewards\transpoints.lcss"; DestDir: "{app}\rewards"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "{#Live}\rewards\world-boss.lcss"; DestDir: "{app}\rewards"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "{#Live}\rewards\loot.yaml"; DestDir: "{app}\rewards"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "{#Live}\rewards\registry.tsv"; DestDir: "{app}\rewards"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "config.json"; DestDir: "{app}"; Flags: onlyifdoesntexist uninsneveruninstall
Source: "build\jdk-21.0.13.1+2-jre\*"; DestDir: "{app}\runtime"; Flags: recursesubdirs createallsubdirs ignoreversion
Source: "{#Mongo}\bin\mongod.exe"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#Mongo}\LICENSE-Community.txt"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#Mongo}\THIRD-PARTY-NOTICES"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#Mongo}\MPL-2"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#Mongo}\README"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#CRT}\msvcp140.dll"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#CRT}\msvcp140_1.dll"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#CRT}\vcruntime140.dll"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#CRT}\vcruntime140_1.dll"; DestDir: "{app}\mongo"; Flags: ignoreversion
Source: "{#Repo}\LICENSE*"; DestDir: "{app}\licenses"; Flags: ignoreversion
Source: "{#Live}\grasscutter-7.3.0.jar"; DestDir: "{app}"; Flags: ignoreversion solidbreak
Source: "launcher-logging.xml"; DestDir: "{app}"; Flags: ignoreversion
Source: "build\launcher.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "AstaPS.ico"; DestDir: "{app}"; Flags: ignoreversion
Source: "Getting started.txt"; DestDir: "{app}"; Flags: ignoreversion
Source: "resource-revision.txt"; DestDir: "{app}"; Flags: ignoreversion
Source: "build\plugin-helper\release\quick-lock-setup.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "build\quick-lock\release\quick_lock_73.dll"; DestDir: "{app}\extras\Quick Lock 7.3"; DestName: "AstaQuickLock73.dll"; Flags: ignoreversion
Source: "extras\quick-lock-73\Cargo.toml"; DestDir: "{app}\extras\Quick Lock 7.3\source"; Flags: ignoreversion
Source: "extras\quick-lock-73\Cargo.lock"; DestDir: "{app}\extras\Quick Lock 7.3\source"; Flags: ignoreversion
Source: "extras\quick-lock-73\LICENSE"; DestDir: "{app}\extras\Quick Lock 7.3\source"; Flags: ignoreversion
Source: "extras\quick-lock-73\src\lib.rs"; DestDir: "{app}\extras\Quick Lock 7.3\source\src"; Flags: ignoreversion

[Icons]
Name: "{group}\{#Product}"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-Xmx128m -jar launcher.jar"; WorkingDir: "{app}"; IconFilename: "{app}\AstaPS.ico"; Check: not IsPortable
Name: "{group}\Getting started"; Filename: "{app}\Getting started.txt"; Check: not IsPortable
Name: "{userdesktop}\{#Product}"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-Xmx128m -jar launcher.jar"; WorkingDir: "{app}"; IconFilename: "{app}\AstaPS.ico"; Tasks: desktopicon; Check: not IsPortable

[Run]
Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-Xmx128m -jar launcher.jar"; WorkingDir: "{app}"; Description: "Start AstaPS Server"; Flags: postinstall nowait skipifsilent

[Code]
var
  ClientPage: TWizardPage;
  ClientFolder: TNewEdit;
  BrowseClient: TNewButton;
  ClientHint: TNewStaticText;
  EnableQuickLock: TNewCheckBox;
  QuickLockResult: String;

function IsPortable: Boolean;
begin
  Result := ExpandConstant('{param:PORTABLE|0}') = '1';
end;

function DetectClient: String;
var
  Dir: String;
begin
  Result := '';
  if RegQueryStringValue(HKCU, 'Software\Cognosphere\HYP\1_0\hk4e_global',
      'GameInstallPath', Dir) and FileExists(AddBackslash(Dir) + 'GenshinImpact.exe') then
    Result := Dir
  else if FileExists('C:\Games\Genshin Impact\GenshinImpact.exe') then
    Result := 'C:\Games\Genshin Impact';
end;

procedure ToggleClient(Sender: TObject);
begin
  ClientFolder.Enabled := EnableQuickLock.Checked;
  BrowseClient.Enabled := EnableQuickLock.Checked;
end;

procedure SelectClientFolder(Sender: TObject);
var
  Dir: String;
begin
  Dir := ClientFolder.Text;
  if BrowseForFolder('Choose the folder containing GenshinImpact.exe', Dir, False) then
    ClientFolder.Text := Dir;
end;

procedure InitializeWizard;
var
  Dir: String;
begin
  Dir := ExpandConstant('{param:QUICKLOCKDIR|}');
  if (Dir = '') and not WizardSilent and not IsPortable then Dir := DetectClient;
  ClientPage := CreateCustomPage(wpSelectTasks, 'Quick Lock for 7.3',
    'Optional artifact filter fix');
  ClientHint := TNewStaticText.Create(ClientPage);
  ClientHint.Parent := ClientPage.Surface;
  ClientHint.AutoSize := False;
  ClientHint.WordWrap := True;
  ClientHint.Width := ClientPage.SurfaceWidth;
  ClientHint.Caption := 'Quick Lock counts CRIT Rate and CRIT DMG only as substats. Setup can add it to an existing plugin list on supported 7.3 clients. It backs up your settings and keeps your other plugins.' + #13#10 + #13#10 +
    'You can skip this step and use Quick Lock in the server window later.';
  ClientHint.AdjustHeight;
  EnableQuickLock := TNewCheckBox.Create(ClientPage);
  EnableQuickLock.Parent := ClientPage.Surface;
  EnableQuickLock.Top := ClientHint.Top + ClientHint.Height + ScaleY(18);
  EnableQuickLock.Width := ClientPage.SurfaceWidth;
  EnableQuickLock.Caption := 'Enable Quick Lock when the game next starts';
  EnableQuickLock.Checked := (Dir <> '') and FileExists(AddBackslash(Dir)+'config.toml');
  ClientHint := TNewStaticText.Create(ClientPage);
  ClientHint.Parent := ClientPage.Surface;
  ClientHint.Caption := 'Game folder containing GenshinImpact.exe and config.toml';
  ClientHint.Top := EnableQuickLock.Top + EnableQuickLock.Height + ScaleY(16);
  BrowseClient := TNewButton.Create(ClientPage);
  BrowseClient.Parent := ClientPage.Surface;
  BrowseClient.Caption := 'Browse...';
  BrowseClient.Width := ScaleX(80);
  BrowseClient.Height := WizardForm.NextButton.Height;
  BrowseClient.Left := ClientPage.SurfaceWidth - BrowseClient.Width;
  BrowseClient.Top := ClientHint.Top + ClientHint.Height + ScaleY(4);
  BrowseClient.OnClick := @SelectClientFolder;
  ClientFolder := TNewEdit.Create(ClientPage);
  ClientFolder.Parent := ClientPage.Surface;
  ClientFolder.Width := BrowseClient.Left - ScaleX(8);
  ClientFolder.Top := BrowseClient.Top + ScaleY(1);
  ClientFolder.Text := Dir;
  EnableQuickLock.OnClick := @ToggleClient;
  ToggleClient(nil);
end;

function NextButtonClick(CurPageID: Integer): Boolean;
var
  Dir: String;
begin
  Result := True;
  if (CurPageID <> ClientPage.ID) or not EnableQuickLock.Checked or WizardSilent then exit;
  Dir := Trim(ClientFolder.Text);
  Result := (Dir <> '') and FileExists(AddBackslash(Dir)+'GenshinImpact.exe')
    and FileExists(AddBackslash(Dir)+'config.toml');
  if not Result then
    MsgBox('Select a compatible game folder or clear the Quick Lock checkbox to continue with server setup.', mbInformation, MB_OK);
end;

procedure RegisterQuickLock;
var
  Code: Integer;
  Status, Dir: String;
begin
  if not EnableQuickLock.Checked then exit;
  Dir := RemoveBackslashUnlessRoot(Trim(ClientFolder.Text));
  if (Dir = '') or (Pos('"', Dir) <> 0) then exit;
  if not Exec(ExpandConstant('{app}\quick-lock-setup.exe'), 'install "' + Dir + '"',
    ExpandConstant('{app}'), SW_HIDE, ewWaitUntilTerminated, Code) then Code := 6;
  case Code of
    0: Status := 'Quick Lock registered. Restart the game to load it.';
    1: Status := 'Quick Lock was already registered. Kept your existing copy.';
    2: Status := 'Quick Lock skipped. No compatible plugin list found.';
    3: Status := 'Quick Lock skipped. This game build is unsupported.';
    4: Status := 'Quick Lock skipped. A different copy already exists.';
    5: Status := 'Quick Lock is already managed. See Getting started for help.';
  else
    Status := 'Quick Lock could not be registered. Check folder access and close the game.';
  end;
  Log('Quick Lock result ' + IntToStr(Code) + ' - ' + Status);
  QuickLockResult := Status;
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if (CurPageID = wpFinished) and (QuickLockResult <> '') then begin
    WizardForm.FinishedLabel.Caption := 'AstaPS Server is installed.' + #13#10 + #13#10 + QuickLockResult;
    WizardForm.FinishedLabel.AdjustHeight;
  end;
end;

function ServerBusy: Boolean;
var
  Path: String;
begin
  Path := ExpandConstant('{app}\running.lock');
  Result := FileExists(Path) and not DeleteFile(Path);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  Result := '';
  if ServerBusy then
    Result := 'Close AstaPS Server and wait for shutdown before installing.';
  if FileExists(ExpandConstant('{app}\config.json')) and
    not FileExists(ExpandConstant('{app}\AstaPS-local.ini')) then
    Result := 'An existing server uses this folder. Choose a separate installation folder.';
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssPostInstall then begin
    SaveStringToFile(ExpandConstant('{app}\AstaPS-local.ini'), '[AstaPS73]', False);
    RegisterQuickLock;
  end;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  Code: Integer;
begin
  if (CurUninstallStep <> usUninstall) or
    not FileExists(ExpandConstant('{app}\quick-lock-state.toml')) then exit;
  if not Exec(ExpandConstant('{app}\quick-lock-setup.exe'), 'remove', ExpandConstant('{app}'),
      SW_HIDE, ewWaitUntilTerminated, Code) then Code := 6;
  Log('Quick Lock removal result ' + IntToStr(Code));
  if (Code <> 0) and (Code <> 4) and not UninstallSilent then
    MsgBox('Quick Lock cleanup was incomplete. Close the game and check the game folder for AstaQuickLock73.dll.', mbInformation, MB_OK);
end;

function InitializeUninstall: Boolean;
begin
  Result := not ServerBusy;
  if not Result then
    MsgBox('Stop AstaPS Server before uninstalling.', mbError, MB_OK);
end;
