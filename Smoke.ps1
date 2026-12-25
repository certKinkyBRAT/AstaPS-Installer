param([switch]$KeepTestInstall,[string]$ReuseTest)
$ErrorActionPreference='Stop'
$setup=(Resolve-Path "$PSScriptRoot\dist\AstaPS-7.3-Setup-x64.exe").Path
$root=Join-Path "$PSScriptRoot\build" ("Test "+[guid]::NewGuid().ToString('N').Substring(0,8))
if ($ReuseTest) {
    if ($ReuseTest -notmatch '^Test [a-f0-9]{8}$') {throw 'Specify a test folder name'}
    $root=Join-Path "$PSScriptRoot\build" $ReuseTest
    if (!(Test-Path "$root\AstaPS-local.ini")) {throw 'Missing test installation'}
}
$base='http://127.0.0.1:18088'
function Install-TestServer {
    $proc=Start-Process -FilePath $setup -ArgumentList ('/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /PORTABLE=1 /DIR="'+$root+'" /LOG="'+$root+'.log"') -WindowStyle Hidden -Wait -PassThru
    if($proc.ExitCode){throw "Setup failed $($proc.ExitCode). See $root.log"}
    if(!(Test-Path "$root\AstaPS-local.ini")){throw 'Missing install marker'}
}
function Start-TestLauncher {
    $info=[Diagnostics.ProcessStartInfo]::new()
    $info.FileName="$root\runtime\bin\java.exe"
    $info.Arguments='-Xmx128m -jar launcher.jar --console'
    $info.UseShellExecute=$false
    $info.RedirectStandardInput=$true
    $info.RedirectStandardOutput=$true
    $info.RedirectStandardError=$true
    $info.WorkingDirectory=$root
    $info.CreateNoWindow=$true
    $script:app=[Diagnostics.Process]::Start($info)
    $script:stdout=$app.StandardOutput.ReadToEndAsync()
    $script:stderr=$app.StandardError.ReadToEndAsync()
}
function Stop-TestLauncher {
    if (!$app.HasExited) {$app.StandardInput.WriteLine('stop')}
    if (!$app.WaitForExit(210000)){throw 'Launcher did not close'}
    Write-Host ($stdout.Result + $stderr.Result)
    if ($app.ExitCode) { throw "Server failed. See $root\logs" }
    if (Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object LocalPort -in 18088,27373) {throw 'Test ports still open'}
    if (Get-NetUDPEndpoint -LocalPort 32101 -ErrorAction SilentlyContinue) {throw 'Test game port still open'}
}
function Test-Start {
    $timeout=(Get-Date).AddMinutes(5)
    do {
        if ($app.HasExited) {throw "Launcher exited early"}
        if ((Get-Date) -gt $timeout) {throw 'Server did not start'}
        Start-Sleep -Seconds 2
        try {$status=Invoke-RestMethod "$base/api/status" -TimeoutSec 3} catch {continue}
    } until ($status.game.tick.completedCount -gt 0)
    Write-Host "Game $($status.game.gameVersion), ticks $($status.game.tick.completedCount), health $($status.health)"
    foreach ($port in 18088,27373) {
        $conn=Get-NetTCPConnection -State Listen -LocalPort $port
        if ($conn.LocalAddress -ne '127.0.0.1') {throw "Nonlocal TCP binding on $port"}
    }
    $udp=Get-NetUDPEndpoint -LocalPort 32101
    if ($udp.LocalAddress -notin '127.0.0.1','::ffff:127.0.0.1') {throw "Nonlocal UDP binding $($udp.LocalAddress)"}
}
function Invoke-LocalLogin($password) {
    $body=@{account="installtest&&$password";password='unused';is_crypto=$false} | ConvertTo-Json
    $result=Invoke-RestMethod "$base/hk4e_global/mdk/shield/api/login" -Method Post -ContentType 'application/json' -Body $body -TimeoutSec 15
    if ($result.retcode -ne 0) {throw "Login failed $($result.retcode) $($result.message)"}
    return $result.data.account.uid
}
Write-Host $root
foreach ($port in 18088,27373) {
    if (Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) {throw "Port $port is in use"}
}
if(Get-NetUDPEndpoint -LocalPort 32101 -ErrorAction SilentlyContinue) {throw 'Port 32101 is in use'}
if (!$ReuseTest) {
    Install-TestServer
    Write-Host 'Installed'
    if (Test-Path "$root\saves") {throw 'Unexpected prepackaged database'}
}
if (Get-ChildItem "$root\resources" -File -Recurse | Where-Object Extension -notin '.json','.lua') {throw 'Unexpected resource files'}
$cfg=Get-Content "$root\config.json" -Raw | ConvertFrom-Json
$cfg.server.http.bindPort=18088
$cfg.server.game.bindPort=32101
[IO.File]::WriteAllText("$root\config.json",($cfg|ConvertTo-Json -Depth 20),[Text.UTF8Encoding]::new($false))
$pass=[guid]::NewGuid().ToString('N')
foreach ($cycle in 1,2) {
    Start-TestLauncher
    try {
        Test-Start
        $uid=Invoke-LocalLogin $pass
        if (!$uid) {throw 'No test account ID returned'}
        if ($cycle -eq 1) {$first=$uid}
        elseif ($uid -ne $first) {throw 'Account changed after restart'}
        Write-Host "Local login succeeded on run $cycle (UID $uid)"
    } finally {Stop-TestLauncher}
}
if (!$KeepTestInstall) {
    $uninstall=Get-Item "$root\unins000.exe"
    $proc=Start-Process -FilePath $uninstall.FullName -ArgumentList '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART' -WindowStyle Hidden -Wait -PassThru
    if($proc.ExitCode -or (Test-Path "$root\runtime\bin\java.exe") -or !(Test-Path "$root\saves\WiredTiger") -or !(Test-Path "$root\config.json")) {throw 'Uninstall did not preserve the expected files'}
    Write-Host 'Uninstalled. Test saves and settings preserved.'
}
