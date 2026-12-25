param(
    [string]$Client='C:\Games\Genshin Impact\GenshinImpact.exe',
    [switch]$Full,
    [string]$Jdk='C:\Program Files\Java\jdk-21.0.12.1',
    [string]$ServerJar='C:\Games\GI 7.2 Asta\AstaPS-7.3-test\grasscutter-7.3.0.jar'
)
$ErrorActionPreference='Stop'
$root=Join-Path $PSScriptRoot ("build\QuickLockTest-"+[guid]::NewGuid().ToString('N').Substring(0,8))
$clientDir=Join-Path $root 'Sample Game'
$app=Join-Path $root 'Test Server'
New-Item -Type Directory $clientDir | Select-Object -ExpandProperty FullName
if ((Get-FileHash $Client).Hash -ne 'c4710d789c15879e99c9239d96ed2b8f78fe4d500bfac5e626e50dc63de8b7dc'){throw 'Wrong test executable'}
Copy-Item -LiteralPath $Client -Destination "$clientDir\GenshinImpact.exe"
$original="chainload = ['Another.dll'] # keep this comment`r`n[settings]`r`nsample=true`r`n"
$config=Join-Path $clientDir 'config.toml'
$dll=Join-Path $clientDir 'AstaQuickLock73.dll'
[IO.File]::WriteAllText($config,$original)
if ($Full) {
    $setup=Join-Path $PSScriptRoot 'dist\AstaPS-7.3-Setup-x64.exe'
} else {
    # Use the actual wizard and uninstall code, omitting the large server payload.
    $lines=(Get-Content "$PSScriptRoot\Server.iss") | Where-Object {
        ($_ -notmatch '^Source:' -or $_ -match 'quick-lock-setup.exe|Getting started.txt') -and
        $_ -notmatch '^(Name: "\{|Filename:|SetupIconFile=|ExtraDiskSpaceRequired=)'
    }
    $fixture=($lines -join [Environment]::NewLine).Replace('OutputDir=dist','OutputDir=build\fixture').Replace('AstaPS.LocalServer.73','AstaPS.LocalServer.Fixture').Replace('OutputBaseFilename=AstaPS-7.3-Setup-x64','OutputBaseFilename=RegistrationTest').Replace('Source: "build\','Source: "..\build\').Replace('Source: "Getting started.txt"','Source: "..\Getting started.txt"')
    Set-Content "$PSScriptRoot\build\QuickTest.iss" -Value $fixture -Encoding ascii
    & "$PSScriptRoot\build\tools\ISCC.exe" /Q "$PSScriptRoot\build\QuickTest.iss"
    if ($LASTEXITCODE) {throw 'Test installer build failed'}
    $setup=Join-Path $PSScriptRoot 'build\build\fixture\RegistrationTest.exe'
}
$log=Join-Path $root 'installer.log'
$argsSetup='/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /PORTABLE=1 /DIR="'+$app+'" /QUICKLOCKDIR="'+$clientDir+'" /LOG="'+$log+'"'
$proc=Start-Process -FilePath $setup -ArgumentList $argsSetup -WindowStyle Hidden -Wait -PassThru
if ($proc.ExitCode -or !(Test-Path "$app\quick-lock-state.toml")) {Get-Content $log -Tail 10; throw "Failed install, code $($proc.ExitCode)"}
if ((Get-FileHash $dll).Hash -ne (Get-FileHash "$PSScriptRoot\build\quick-lock\release\quick_lock_73.dll").Hash) {throw 'DLL mismatch'}
$registered=[IO.File]::ReadAllText($config)
if($registered -cne $original.Replace("'Another.dll'", "'Another.dll', "+'"AstaQuickLock73.dll"')){throw 'Unexpected config change'}
if ((Get-Content "$clientDir\config.before-quick-lock-*.toml" -Raw) -cne $original) {throw 'Backup mismatch'}
'PASS - registered plugin beside a copy of the supported game and verified backup'
if ($Full) {
    $count=(Get-ChildItem "$app\resources" -Recurse -File|Measure-Object).Count
    if ($count -ne 70375) {throw "Unexpected resource count $count"}
    if ((Get-FileHash "$app\launcher.jar").Hash -ne (Get-FileHash "$PSScriptRoot\build\launcher.jar").Hash){throw 'Launcher hash mismatch'}
    if ((Get-FileHash "$app\extras\Quick Lock 7.3\AstaQuickLock73.dll").Hash -ne (Get-FileHash $dll).Hash) {throw 'Bundled DLL mismatch'}
    "PASS - $count resources, launcher and DLL verified"
}
[IO.File]::WriteAllText($config,$registered.Replace('sample=true','sample=false'))
$proc=Start-Process -FilePath "$app\unins000.exe" -ArgumentList ('/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /LOG="'+$root+'\uninstaller.log"') -WindowStyle Hidden -Wait -PassThru
if ($proc.ExitCode -or (Test-Path $dll) -or (Test-Path "$app\quick-lock-state.toml") -or [IO.File]::ReadAllText($config) -cne $original.Replace('sample=true','sample=false')) {throw 'Uninstall failed'}
'PASS - uninstall removed only the managed plugin and kept the other plugin and new settings'
$cp="$PSScriptRoot\build\launcher.jar;$ServerJar;$root"
Copy-Item "$PSScriptRoot\build\plugin-helper\release\quick-lock-setup.exe" $root
& "$Jdk\bin\javac.exe" -proc:none -cp $cp -d $root "$PSScriptRoot\QuickWindowTest.java"
if ($LASTEXITCODE) {throw 'Launcher test compilation failed'}
$proc=Start-Process -FilePath "$PSScriptRoot\build\jdk-21.0.13.1+2-jre\bin\javaw.exe" -ArgumentList ('-Xmx128m -cp "'+$cp+'" QuickWindowTest') -WindowStyle Hidden -WorkingDirectory $root -RedirectStandardOutput "$root\window.out" -RedirectStandardError "$root\window.err" -Wait -PassThru
Get-Content "$root\window.out","$root\window.err"
if ($proc.ExitCode -or !(Select-String -Quiet -Path "$root\window.out" -Pattern 'PASS - launcher')) {throw 'Launcher registration test failed'}
$copy=Join-Path $clientDir 'GenshinImpact.exe'
if ((Resolve-Path -LiteralPath $copy).Path -eq "$root\Sample Game\GenshinImpact.exe" -and (Get-FileHash $copy).Hash -eq (Get-FileHash $Client).Hash) {
    Remove-Item -LiteralPath $copy
}
