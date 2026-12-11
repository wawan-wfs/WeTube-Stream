param(
    [switch]$Arm64Only
)

$ErrorActionPreference = 'Stop'
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Resolve-Path (Join-Path $scriptDir '..\..')

function Find-NdkHome {
    if ($env:ANDROID_NDK_HOME -and (Test-Path $env:ANDROID_NDK_HOME)) {
        return $env:ANDROID_NDK_HOME
    }
    foreach ($sdk in @($env:ANDROID_HOME, 'C:\Android\Sdk', "$env:LOCALAPPDATA\Android\Sdk")) {
        if ($sdk -and (Test-Path "$sdk\ndk")) {
            $first = Get-ChildItem "$sdk\ndk" -Directory | Sort-Object Name -Descending | Select-Object -First 1
            if ($first) { return $first.FullName }
        }
    }
    throw "Android NDK not found. Install NDK 27+ or set ANDROID_NDK_HOME."
}

$ndk = Find-NdkHome
$toolchainBin = Join-Path $ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin'
if (-not (Test-Path $toolchainBin)) {
    throw "NDK LLVM toolchain not found at: $toolchainBin"
}

$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = Join-Path $toolchainBin 'aarch64-linux-android26-clang.cmd'
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS = '-C link-arg=-Wl,-z,max-page-size=16384'
$env:CC_aarch64_linux_android = Join-Path $toolchainBin 'aarch64-linux-android26-clang.cmd'
$env:AR_aarch64_linux_android = Join-Path $toolchainBin 'llvm-ar.exe'

$env:CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER = Join-Path $toolchainBin 'armv7a-linux-androideabi26-clang.cmd'
$env:CC_armv7_linux_androideabi = Join-Path $toolchainBin 'armv7a-linux-androideabi26-clang.cmd'
$env:AR_armv7_linux_androideabi = Join-Path $toolchainBin 'llvm-ar.exe'

$env:CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER = Join-Path $toolchainBin 'x86_64-linux-android26-clang.cmd'
$env:CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS = '-C link-arg=-Wl,-z,max-page-size=16384'
$env:CC_x86_64_linux_android = Join-Path $toolchainBin 'x86_64-linux-android26-clang.cmd'
$env:AR_x86_64_linux_android = Join-Path $toolchainBin 'llvm-ar.exe'

Push-Location $repoRoot
try {
    $targets = @(@{ Triple = 'aarch64-linux-android'; Abi = 'arm64-v8a' })
    if (-not $Arm64Only) {
        $targets += @{ Triple = 'armv7-linux-androideabi'; Abi = 'armeabi-v7a' }
        $targets += @{ Triple = 'x86_64-linux-android'; Abi = 'x86_64' }
    }

    foreach ($t in $targets) {
        Write-Host "==> Building wetube-android-ffi for $($t.Triple) ($($t.Abi))..." -ForegroundColor Cyan
        cargo build -p wetube-android-ffi --release --target $t.Triple
        if ($LASTEXITCODE -ne 0) {
            throw "cargo build failed for $($t.Triple)"
        }
        $soSrc = Join-Path $repoRoot "target\$($t.Triple)\release\libwetube_android_ffi.so"
        $jniOut = Join-Path $scriptDir "app\src\main\jniLibs\$($t.Abi)"
        New-Item -ItemType Directory -Force -Path $jniOut | Out-Null
        Copy-Item -Force $soSrc (Join-Path $jniOut 'libwetube_android_ffi.so')
        $len = (Get-Item (Join-Path $jniOut 'libwetube_android_ffi.so')).Length
        Write-Host "    Copied libwetube_android_ffi.so ($len bytes) -> $jniOut" -ForegroundColor Green
    }
} finally {
    Pop-Location
}
