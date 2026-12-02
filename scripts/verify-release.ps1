param(
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

try {
    Write-Host "==> Checking LICENSE notices..." -ForegroundColor Cyan
    $license = Get-Content -Raw -Path (Join-Path $root 'LICENSE')
    if ($license -notmatch 'Avaneesh Inamdar' -or $license -notmatch 'WFS Project') {
        throw "LICENSE must retain both 'Avaneesh Inamdar' and 'WFS Project' copyright notices."
    }

    Write-Host "==> Checking updater repository config..." -ForegroundColor Cyan
    $updater = Get-Content -Raw -Path (Join-Path $root 'src\updater.rs')
    if ($updater -notmatch 'const\s+REPO\s*:\s*&str\s*=\s*"wawan-wfs/WeTube-Stream";') {
        throw "src/updater.rs REPO must point to wawan-wfs/WeTube-Stream."
    }

    Write-Host "==> Checking installer script..." -ForegroundColor Cyan
    $iss = Join-Path $root 'installer\wetube-stream.iss'
    if (-not (Test-Path $iss)) {
        throw "Missing installer script: $iss"
    }

    Write-Host "==> Running workspace tests (wetube-core, wetube-android-ffi, wetube-stream)..." -ForegroundColor Cyan
    cargo test -p wetube-core --locked
    if ($LASTEXITCODE -ne 0) {
        throw "cargo test -p wetube-core --locked failed with exit code $LASTEXITCODE"
    }
    Start-Sleep -Seconds 2
    cargo test -p wetube-android-ffi --lib --locked
    if ($LASTEXITCODE -ne 0) {
        throw "cargo test -p wetube-android-ffi --lib --locked failed with exit code $LASTEXITCODE"
    }
    Start-Sleep -Seconds 2
    cargo test -p wetube-stream --locked
    if ($LASTEXITCODE -ne 0) {
        throw "cargo test -p wetube-stream --locked failed with exit code $LASTEXITCODE"
    }

    if (-not $SkipBuild) {
        Write-Host "==> Running cargo build --release --locked..." -ForegroundColor Cyan
        cargo build --release --locked
        if ($LASTEXITCODE -ne 0) {
            throw "cargo build --release --locked failed with exit code $LASTEXITCODE"
        }

        $exe = Join-Path $root 'target\release\wetube-stream.exe'
        $dll = Join-Path $root 'third_party\mpv\libmpv-2.dll'
        foreach ($bin in @($exe, $dll)) {
            if (Test-Path $bin) {
                $hash = (Get-FileHash -Algorithm SHA256 -Path $bin).Hash
                $len = (Get-Item $bin).Length
                Write-Host ("SHA256  {0}  ({1} bytes)  {2}" -f $hash, $len, (Resolve-Path -Relative $bin))
            } else {
                Write-Host "Missing release artifact: $bin" -ForegroundColor Yellow
            }
        }
    }

    $cargoVer = (Select-String -Path (Join-Path $root 'Cargo.toml') -Pattern '^\s*version\s*=\s*"([^"]+)"' | Select-Object -First 1).Matches[0].Groups[1].Value
    $iscc = Get-Command iscc -ErrorAction SilentlyContinue
    if ($iscc) {
        Write-Host "Inno Setup compiler detected: $($iscc.Source)" -ForegroundColor Green
        Write-Host "Run manually when ready: iscc /DAppVersion=$cargoVer installer\wetube-stream.iss"
    } else {
        Write-Host "Note: Inno Setup (iscc) not in PATH; skipped installer compilation check."
    }

    Write-Host "Release verification checks completed successfully." -ForegroundColor Green
} finally {
    Pop-Location
}
