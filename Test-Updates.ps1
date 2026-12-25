param(
    [string]$ServerJar='C:\Games\GI 7.2 Asta\AstaPS-7.3-test\grasscutter-7.3.0.jar',
    [string]$Jdk='C:\Program Files\Java\jdk-21.0.12.1'
)
$ErrorActionPreference='Stop'
$cp="$PSScriptRoot\build\launcher.jar;$ServerJar"
foreach ($class in 'UpdateTest','PromptTest') {
    $dir=Join-Path $PSScriptRoot ("build\"+$class+"-"+[guid]::NewGuid().ToString('N').Substring(0,6))
    New-Item -Type Directory $dir | Select-Object -ExpandProperty FullName
    & "$Jdk\bin\javac.exe" --release 21 -proc:none -classpath $cp -d $dir "$PSScriptRoot\$class.java"
    if ($LASTEXITCODE) {throw "$class compile failed"}
    $proc=Start-Process -FilePath "$PSScriptRoot\build\jdk-21.0.13.1+2-jre\bin\java.exe" -ArgumentList ('-Xmx128m -cp "'+$cp+';." '+$class) -WorkingDirectory $dir -WindowStyle Hidden -RedirectStandardOutput "$dir\test.out" -RedirectStandardError "$dir\test.err" -PassThru
    if (!$proc.WaitForExit(180000)) {
        $proc.Kill()
        throw "$class timed out"
    }
    Get-Content "$dir\test.out","$dir\test.err"
    if($proc.ExitCode -ne 0){throw "$class failed"}
}
