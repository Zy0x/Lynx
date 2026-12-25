param(
    [ValidateSet("Release", "Debug")]
    [string]$Variant = "Release",
    [switch]$DisableBuildCache,
    [switch]$RunUnitTests,
    [switch]$SkipRust,
    [switch]$ForceLowRam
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
# Compact launcher JVM; real worker heap is controlled by LynxCompanion/gradle.properties (Rule 21).
$launcherXmxMb = 1024
$twoWorkersMinRamGb = 5.0
$lowRamWarnGb = 2.0
$lowRamAbortGb = 1.5
$maxWorkersCap = 2
$sharedManifestPath = "E:\Data\GitHub\Shared\AndroidToolchain\toolchain.json"
if (Test-Path $sharedManifestPath) {
    $bp = (Get-Content $sharedManifestPath -Raw | ConvertFrom-Json).buildProfile
    if ($bp) {
        if ($bp.launcherXmxMb) { $launcherXmxMb = [int]$bp.launcherXmxMb }
        if ($bp.adaptiveTwoWorkersMinFreeRamGb) { $twoWorkersMinRamGb = [double]$bp.adaptiveTwoWorkersMinFreeRamGb }
        if ($bp.lowRamWarnGb) { $lowRamWarnGb = [double]$bp.lowRamWarnGb }
        if ($bp.lowRamAbortGb) { $lowRamAbortGb = [double]$bp.lowRamAbortGb }
        if ($bp.maxWorkersCap) { $maxWorkersCap = [int]$bp.maxWorkersCap }
    }
}
$env:GRADLE_OPTS = "-Djava.io.tmpdir=$tempDir -Dorg.gradle.user.home=$gradleCache -Xmx${launcherXmxMb}m -XX:+UseG1GC"

try {
    [System.Diagnostics.Process]::GetCurrentProcess().PriorityClass = [System.Diagnostics.ProcessPriorityClass]::BelowNormal
    Write-Host "[SAFETY] Prioritas proses build diatur ke BelowNormal demi kestabilan sistem." -ForegroundColor Cyan
} catch {}

$freeRam = [math]::Round((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1MB, 2)
$javaCount = @(Get-Process -Name java -ErrorAction SilentlyContinue).Count
if ($javaCount -gt 2) {
    Write-Warning "[SAFETY] $javaCount proses Java aktif. Hindari build Gradle paralel bersamaan!"
}
if ($freeRam -lt $lowRamAbortGb -and -not $ForceLowRam) {
    throw "[SAFETY] Sisa RAM fisik terlalu rendah ($freeRam GB < $lowRamAbortGb GB). Tutup aplikasi berat/tunggu build aktif, atau gunakan -ForceLowRam."
}
$workers = if ($freeRam -ge $twoWorkersMinRamGb -and $javaCount -le 2) { $maxWorkersCap } else { 1 }
if ($freeRam -lt $lowRamWarnGb) {
    Write-Warning "[SAFETY] Peringatan: Sisa RAM fisik rendah ($freeRam GB). Menjaga worker tunggal (--max-workers=1)..."
} else {
    Write-Host "[SAFETY] Sisa RAM: $freeRam GB | Java aktif: $javaCount | Launcher: -Xmx${launcherXmxMb}m | Workers: $workers" -ForegroundColor Gray
}

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location "$repoRoot\LynxCompanion"
$buildOptions = @("--no-daemon", "--no-configuration-cache", "--max-workers=$workers")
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
