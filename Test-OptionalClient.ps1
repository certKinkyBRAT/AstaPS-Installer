param([switch]$Full)
$ErrorActionPreference='Stop'
$setup=Join-Path $PSScriptRoot 'build\build\fixture\RegistrationTest.exe'
if($Full){$setup=Join-Path $PSScriptRoot 'dist\AstaPS-7.3-Setup-x64.exe'}
$root=Join-Path "$PSScriptRoot\build" ("Skipped-"+[guid]::NewGuid().ToString('N').Substring(0,6))
New-Item -Type Directory -Path "$root\game" | Out-Null
Set-Content "$root\game\GenshinImpact.exe" -Value "test fixture only"
Set-Content "$root\game\config.toml" -Value 'chainload = []'
foreach($mode in 'unsupported','absent') {
  $dest=Join-Path $root $mode
  $arg='/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /PORTABLE=1 /DIR="'+$dest+'" /LOG="'+$dest+'.log"'
  if ($mode -eq 'unsupported') {$arg+=' /QUICKLOCKDIR="'+$root+'\game"'}
  $proc=Start-Process -FilePath $setup -ArgumentList $arg -WindowStyle Hidden -Wait -PassThru
  if ($proc.ExitCode -or !(Test-Path "$dest\AstaPS-local.ini") -or (Test-Path "$dest\quick-lock-state.toml") -or (Test-Path "$root\game\AstaQuickLock73.dll")) {throw "Unexpected result $mode"}
  Get-Content "$dest.log" | Select-String 'Quick Lock result|Installation process succeeded' | ForEach-Object {$_.Line}
  $proc=Start-Process -FilePath "$dest\unins000.exe" -ArgumentList '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART' -WindowStyle Hidden -Wait -PassThru
  if ($proc.ExitCode) {throw 'Uninstall failed'}
  "PASS - $mode"
}
