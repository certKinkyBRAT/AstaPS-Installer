param(
  [string]$Server='C:\Games\GI 7.2 Asta\AstaPS-7.3-test',
  [string]$Repo="$PSScriptRoot\..\trials73-local",
  [string]$Mongo='C:\Program Files\MongoDB\Server\9.0',
  [string]$CRT='C:\Program Files\Microsoft Visual Studio\2022\Community\VC\Redist\MSVC\14.44.35112\x64\Microsoft.VC143.CRT',
  [string]$Jdk='C:\Program Files\Java\jdk-21.0.12.1',
  [switch]$LauncherOnly
)
$ErrorActionPreference='Stop'
Set-Location -LiteralPath $PSScriptRoot
function Get-PinnedArchive($name,$url,$sha) {
  $path="build\$name.zip"
  if (!(Test-Path $path)) {
    & curl.exe -fLsS --retry 2 -o $path $url
    if ($LASTEXITCODE) { throw "Download failed for $name" }
  }
  if ((Get-FileHash $path).Hash -ne $sha) { throw "Unexpected archive hash for $name" }
  & tar.exe -xf $path -C build
  if ($LASTEXITCODE) { throw "Cannot extract $name" }
}
New-Item -ItemType Directory -Force build,build\classes,dist | Out-Null
$env:ASTA_SOURCE=(Resolve-Path $Server).Path
$env:ASTA_REPO=(Resolve-Path $Repo).Path
$env:ASTA_MONGO=(Resolve-Path $Mongo).Path
$env:ASTA_CRT=(Resolve-Path $CRT).Path
$jar="$Server\grasscutter-7.3.0.jar"
& "$Jdk\bin\javac.exe" --release 21 -proc:none -cp $jar -d build\classes Launcher.java Updates.java
if ($LASTEXITCODE) {throw 'Launcher compilation failed'}
Copy-Item logo.png build\classes
"Main-Class: Launcher" + [Environment]::NewLine + "Class-Path: grasscutter-7.3.0.jar" | Set-Content build\manifest.txt -Encoding ascii
& "$Jdk\bin\jar.exe" cfm build\launcher.jar build\manifest.txt -C build\classes .
if ($LASTEXITCODE) {throw 'Could not package launcher'}
if ($LauncherOnly) {return}
$quick="$PSScriptRoot\extras\quick-lock-73"
& cargo build --locked --release --manifest-path "$quick\Cargo.toml" --target-dir "$PSScriptRoot\build\quick-lock"
if ($LASTEXITCODE) {throw 'Quick Lock build failed'}
$env:ASTA_QUICK_LOCK_DLL=(Resolve-Path 'build\quick-lock\release\quick_lock_73.dll').Path
& cargo test --locked --release --manifest-path quick-lock-setup\Cargo.toml --target-dir build\plugin-helper
if ($LASTEXITCODE) {throw 'Quick Lock installer tests failed'}
& cargo build --locked --release --manifest-path quick-lock-setup\Cargo.toml --target-dir build\plugin-helper
if ($LASTEXITCODE) {throw 'Quick Lock installer build failed'}
Get-PinnedArchive 'inno' 'https://api.nuget.org/v3-flatcontainer/tools.innosetup/6.7.3/tools.innosetup.6.7.3.nupkg' 'F780898E402FF80612CC8D9FCB8C6E02932BD1CB4C900FFDAA31F9341CFB49F4'
Get-PinnedArchive 'java' 'https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jre_x64_windows_hotspot_21.0.13.1_2.zip' 'e15ee1e54a5a3b38027a09cedfa87bc3348d7dd3ce50866dd3d9671d7fffc6c1'
if ((Get-FileHash "$Mongo\bin\mongod.exe").Hash -ne 'DF2BC22D477D2B6B9AE54187141D2DF34472DD5A9E0887122E999D07EB03C2D0') {throw 'Expected MongoDB 9.0.8 x64'}
$before=(Get-FileHash $jar).Hash
& .\build\tools\ISCC.exe /Q Server.iss
if ($LASTEXITCODE) { throw 'Setup compilation failed' }
if ((Get-FileHash $jar).Hash -ne $before) { throw 'Server changed during packaging. Rebuild.' }
$out=Get-Item dist\AstaPS-7.3-Setup-x64.exe
$hash=(Get-FileHash $out).Hash
"$hash  $($out.Name)" | Set-Content "$($out.FullName).sha256" -Encoding ascii
"Server $before"
"Installer $hash  $($out.Length) bytes"
