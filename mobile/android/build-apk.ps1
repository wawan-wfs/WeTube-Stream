$ErrorActionPreference = "Stop"

if (-not $env:JAVA_HOME -and (Test-Path "C:\Android\jdk-17")) {
    $env:JAVA_HOME = "C:\Android\jdk-17"
}
if (-not $env:ANDROID_HOME -and (Test-Path "C:\Android\Sdk")) {
    $env:ANDROID_HOME = "C:\Android\Sdk"
}
if (-not $env:ANDROID_NDK_HOME -and (Test-Path "C:\Android\Sdk\ndk\27.2.12479018")) {
    $env:ANDROID_NDK_HOME = "C:\Android\Sdk\ndk\27.2.12479018"
}
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"

$androidRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
& "$androidRoot\build-rust.ps1"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Push-Location $androidRoot
try {
    & "$androidRoot\gradlew.bat" assembleDebug assembleRelease --no-daemon
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}

$apks = Get-ChildItem -Path (Join-Path $androidRoot "app\build\outputs\apk") -Recurse -Filter "*.apk"
foreach ($apk in $apks) {
    $hash = (Get-FileHash $apk.FullName -Algorithm SHA256).Hash
    Write-Host ("==> Built {0} ({1} bytes) SHA256={2}" -f $apk.FullName, $apk.Length, $hash)
}
