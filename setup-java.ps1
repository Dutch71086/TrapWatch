# TrapWatch Java setup for Windows (PowerShell).
# Downloads Eclipse Temurin JDK 17 into %USERPROFILE%\.jdks\temurin-17 when it is missing,
# sets JAVA_HOME for this window and for new windows, then can run the build.
#
#   .\setup-java.ps1            install JDK 17 and set JAVA_HOME
#   .\setup-java.ps1 -Build     install, then run .\gradlew.bat assembleDebug
#
# If PowerShell blocks the script, run:
#   powershell -ExecutionPolicy Bypass -File .\setup-java.ps1 -Build
param([switch]$Build)

$ErrorActionPreference = "Stop"

$jdkDir = Join-Path $env:USERPROFILE ".jdks\temurin-17"
$javaExe = Join-Path $jdkDir "bin\java.exe"

function Test-Jdk17([string]$dir) {
    $exe = Join-Path $dir "bin\java.exe"
    if (-not (Test-Path $exe)) { return $false }
    $out = & $exe -version 2>&1 | Out-String
    return $out -match '"17\.'
}

if (-not (Test-Jdk17 $jdkDir)) {
    $url = "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse"
    $zip = Join-Path $env:TEMP "temurin17.zip"
    $tmp = Join-Path $env:TEMP "temurin17"
    Write-Host "Downloading JDK 17 (Temurin) for Windows x64 ..."
    Invoke-WebRequest -Uri $url -OutFile $zip
    if (Test-Path $tmp) { Remove-Item -Recurse -Force $tmp }
    Write-Host "Unpacking to $jdkDir ..."
    Expand-Archive -Path $zip -DestinationPath $tmp -Force
    $inner = Get-ChildItem -Path $tmp -Directory | Where-Object { $_.Name -like "jdk-17*" } | Select-Object -First 1
    if ($null -eq $inner) { throw "Unpack failed: no jdk-17 folder in the download." }
    New-Item -ItemType Directory -Force -Path (Split-Path $jdkDir) | Out-Null
    if (Test-Path $jdkDir) { Remove-Item -Recurse -Force $jdkDir }
    Move-Item -Path $inner.FullName -Destination $jdkDir
    Remove-Item -Force $zip
    Remove-Item -Recurse -Force $tmp
    if (-not (Test-Jdk17 $jdkDir)) { throw "JDK 17 check failed in $jdkDir." }
    Write-Host "JDK 17 installed in $jdkDir"
}

$env:JAVA_HOME = $jdkDir
if (($env:Path -split ';') -notcontains (Join-Path $jdkDir "bin")) {
    $env:Path = (Join-Path $jdkDir "bin") + ";" + $env:Path
}
# Keep JAVA_HOME for new PowerShell windows and other apps.
[Environment]::SetEnvironmentVariable("JAVA_HOME", $jdkDir, "User")

Write-Host "JAVA_HOME=$env:JAVA_HOME"
& $javaExe -version 2>&1 | Select-Object -First 1

if ($Build) {
    Push-Location $PSScriptRoot
    try {
        & .\gradlew.bat assembleDebug
        if ($LASTEXITCODE -ne 0) { throw "Gradle build failed." }
        Write-Host "APK: $(Join-Path $PSScriptRoot 'app\build\outputs\apk\debug\app-debug.apk')"
    } finally {
        Pop-Location
    }
}
