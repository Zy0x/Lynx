param(
    [ValidateSet("Release", "Debug")]
    [string]$Variant = "Release",
    [switch]$DisableBuildCache,
    [switch]$RunUnitTests,
    [switch]$SkipRust
)

$ErrorActionPreference = "Stop"

# Rule 17: Shared Toolchain, Build Cache & Disposable Temp Root under F:\Dev\
# Unified Latest Build JDK: Temurin 25 LTS (fallback to jdk-17 if absent)
if (Test-Path "F:\Dev\toolchains\jdk-25") {
    $env:JAVA_HOME = "F:\Dev\toolchains\jdk-25"
    $env:PATH = "F:\Dev\toolchains\jdk-25\bin;" + $env:PATH
} elseif (Test-Path "F:\Dev\toolchains\jdk-17") {
    $env:JAVA_HOME = "F:\Dev\toolchains\jdk-17"
    $env:PATH = "F:\Dev\toolchains\jdk-17\bin;" + $env:PATH
}
if (Test-Path "F:\Dev\toolchains\android-sdk") {
    $env:ANDROID_HOME = "F:\Dev\toolchains\android-sdk"
    $env:ANDROID_SDK_ROOT = "F:\Dev\toolchains\android-sdk"
}

$gradleCache = "F:\Dev\build-cache\gradle"
$androidHome = "F:\Dev\build-cache\android-user-home"
$tempDir = "F:\Dev\temp\Lynx"
foreach ($dir in @($gradleCache, $androidHome, $tempDir)) {
    if (-not (Test-Path $dir)) {
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
    }
}

$env:ANDROID_USER_HOME = $androidHome
$env:GRADLE_USER_HOME = $gradleCache
$env:GRADLE_OPTS = "-Djava.io.tmpdir=$tempDir -Dorg.gradle.user.home=$gradleCache -Xmx3072m -XX:+UseG1GC"

try {
    [System.Diagnostics.Process]::GetCurrentProcess().PriorityClass = [System.Diagnostics.ProcessPriorityClass]::BelowNormal
    Write-Host "[SAFETY] Prioritas proses build diatur ke BelowNormal demi kestabilan sistem." -ForegroundColor Cyan
} catch {}

$freeRam = (Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1MB
if ($freeRam -lt 2.0) {
    Write-Warning "[SAFETY] Peringatan: Sisa RAM fisik rendah ($([math]::Round($freeRam, 2)) GB). Menjaga worker tunggal..."
}

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location "$repoRoot\LynxCompanion"
$buildOptions = @("--no-daemon", "--no-configuration-cache", "--max-workers=1")
if ($DisableBuildCache) { $buildOptions += "--no-build-cache" }
if ($SkipRust) { $buildOptions += @("-x", ":app:buildHudCollector") }
$unitTasks = @()
if ($RunUnitTests) { $unitTasks += ":app:testDebugUnitTest" }

try {
    if ($Variant -eq "Debug") {
        Write-Host "[BUILD] Membangun varian DEBUG (Khusus troubleshooting)..." -ForegroundColor Yellow
        $taskArguments = @("assembleDebug") + $unitTasks + $buildOptions
        & .\gradlew.bat @taskArguments
        if ($LASTEXITCODE -ne 0) { throw "Debug build failed: $LASTEXITCODE" }
        Copy-Item "app\build\outputs\apk\debug\app-debug.apk" "$repoRoot\LynxKernelManager.apk" -Force
        Write-Host "[OK] APK Debug berhasil disalin ke $repoRoot\LynxKernelManager.apk" -ForegroundColor Green
    } else {
        Write-Host "[BUILD] Membangun varian RELEASE (Standar Wajib Lynx - Minifikasi R8 & Shrink + Bundled Module)..." -ForegroundColor Cyan
        $taskArguments = @("assembleRelease") + $unitTasks + $buildOptions
        & .\gradlew.bat @taskArguments
        if ($LASTEXITCODE -ne 0) { throw "Release build failed: $LASTEXITCODE" }
        Copy-Item "app\build\outputs\apk\release\app-release.apk" "$repoRoot\LynxKernelManager.apk" -Force
        Write-Host "[OK] APK Release berhasil disalin ke $repoRoot\LynxKernelManager.apk" -ForegroundColor Green
    }
} finally {
    Set-Location $repoRoot
}
