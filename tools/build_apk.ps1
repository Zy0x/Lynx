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

# Guard anti-drift: pastikan biner lynxd sinkron di 3 lokasi & selaras dengan module.prop sebelum membungkus APK.
$modPropPath = Join-Path $repoRoot "module.prop"
if (Test-Path $modPropPath) {
    $modLines = Get-Content $modPropPath
    $modVer = ($modLines | Where-Object { $_ -like "version=*" } | Select-Object -First 1) -replace "^version=", ""
    $modCode = ($modLines | Where-Object { $_ -like "versionCode=*" } | Select-Object -First 1) -replace "^versionCode=", ""
    $expectedBanner = "lynxd v"
    $expectedSuffix = "($($modVer.Trim()) rev=$($modCode.Trim()))"
    $lynxdPaths = @(
        (Join-Path $repoRoot "system\bin\lynxd"),
        (Join-Path $repoRoot "LynxCompanion\app\src\main\assets\bin\lynxd")
    )
    $hashes = @()
    foreach ($lp in $lynxdPaths) {
        if (-not (Test-Path $lp)) {
            throw "[GUARD] Biner lynxd hilang: $lp. Build dan sinkronkan lynxd terlebih dahulu."
        }
        $hashes += (Get-FileHash $lp -Algorithm SHA256).Hash.ToLower()
    }
    if (($hashes | Select-Object -Unique).Count -ne 1) {
        throw "[GUARD] Hash SHA-256 biner lynxd tidak identik di 2 lokasi: $($hashes -join ', ')"
    }
    $bytes = [System.IO.File]::ReadAllBytes($lynxdPaths[1])
    $ascii = [System.Text.Encoding]::ASCII.GetString($bytes)
    $verPat = "version=$([regex]::Escape($modVer.Trim()))(?:\r|\n|$)"
    $codePat = "versionCode=$([regex]::Escape($modCode.Trim()))(?:\r|\n|$)"
    $verOk = ($ascii -match $verPat) -and ($ascii -match $codePat)
    if (-not $verOk) {
        throw "[GUARD] module.prop tertanam di assets/bin/lynxd TIDAK cocok dengan $expectedSuffix! Rebuild lynxd setelah update module.prop."
    }
    Write-Host "[GUARD] lynxd sinkron & cocok dengan module.prop $expectedSuffix (SHA-256: $($hashes[0].Substring(0,12))...)" -ForegroundColor Green
}

# Anti-Regression Guard (AGENTS.md §1.3 — RC646/RC647/RC648): gagalkan build bila invarian charging/gaming/default=100 ter-revert.
$guardChecks = @(
    @{ Path = "config.json"; Pattern = '"max_battery_percent"\s*:\s*100'; Label = "config.json max_battery_percent=100 (RC648)" },
    @{ Path = "config.json"; Pattern = '"high_current_target_percent"\s*:\s*100'; Label = "config.json high_current_target_percent=100 (RC648)" },
    @{ Path = "native\lynxd\src\state\config_store.rs"; Pattern = 'max_battery_percent:\s*100'; Label = "config_store.rs default max_battery_percent=100 (RC648)" },
    @{ Path = "native\lynxd\src\state\config_store.rs"; Pattern = 'high_current_target_percent:\s*100'; Label = "config_store.rs default high_current_target_percent=100 (RC648)" },
    @{ Path = "native\lynxd\src\state\config_store.rs"; Pattern = '"max_battery_percent"\s*:\s*100'; Label = "config_store.rs template max_battery_percent=100 (RC648)" },
    @{ Path = "native\lynxd\src\state\config_store.rs"; Pattern = '"high_current_target_percent"\s*:\s*100'; Label = "config_store.rs template high_current_target_percent=100 (RC648)" },
    @{ Path = "native\lynxd\src\hardware\charging.rs"; Pattern = 'fn has_native_kernel_hyper_thermal'; Label = "charging.rs native kernel Hyper delegation (RC647)" },
    @{ Path = "native\lynxd\src\hardware\charging.rs"; Pattern = 'fn evaluate_universal_thermal_cap_ma_ex'; Label = "charging.rs universal 4-tier thermal ladder (RC647)" },
    @{ Path = "native\lynxd\src\hardware\charging.rs"; Pattern = 'fn evaluate_hyper_screen_on_thermal_cap_ex'; Label = "charging.rs Hyper Screen-ON delegation (RC647)" },
    @{ Path = "native\lynxd\src\subsystems\game.rs"; Pattern = 'AudioOut_D'; Label = "game.rs AudioOut_D FIFO-1 guard (RC646)" },
    @{ Path = "native\lynxd\src\subsystems\game.rs"; Pattern = 'js_scheduling_period'; Label = "game.rs js_scheduling_period=100 (RC646)" },
    @{ Path = "native\lynxd\src\subsystems\game.rs"; Pattern = 'mali-cmar-backe'; Label = "game.rs mali-cmar-backe worker pin (RC646)" },
    @{ Path = "native\lynxd\src\subsystems\system.rs"; Pattern = 'compute_adaptive_egl_blobcache_limit_bytes'; Label = "system.rs EGL blobcache preservation (RC646)" },
    @{ Path = "LynxCompanion\app\src\main\java\com\noir\lynx\data\LynxModels.kt"; Pattern = 'val maxBatteryPercent:\s*Int\s*=\s*100'; Label = "LynxModels.kt maxBatteryPercent=100 (RC648)" },
    @{ Path = "LynxCompanion\app\src\main\java\com\noir\lynx\data\LynxModels.kt"; Pattern = 'val highCurrentTargetPercent:\s*Int\s*=\s*100'; Label = "LynxModels.kt highCurrentTargetPercent=100 (RC648)" },
    @{ Path = "LynxCompanion\app\src\main\java\com\noir\lynx\data\LynxStateParser.kt"; Pattern = 'optInt\("max_battery_percent",\s*100\)'; Label = "LynxStateParser.kt max_battery_percent=100 (RC648)" },
    @{ Path = "LynxCompanion\app\src\main\java\com\noir\lynx\data\LynxStateParser.kt"; Pattern = 'optInt\("high_current_target_percent",\s*100\)'; Label = "LynxStateParser.kt high_current_target_percent=100 (RC648)" },
    @{ Path = "LynxCompanion\app\src\main\java\com\noir\lynx\data\LynxAppStateRepository.kt"; Pattern = '"max_battery_percent"\s*:\s*100'; Label = "LynxAppStateRepository.kt max_battery_percent=100 (RC648)" },
    @{ Path = "LynxCompanion\app\src\main\java\com\noir\lynx\data\LynxAppStateRepository.kt"; Pattern = '"high_current_target_percent"\s*:\s*100'; Label = "LynxAppStateRepository.kt high_current_target_percent=100 (RC648)" },
    @{ Path = "webroot\app.js"; Pattern = 'state\.charging\.max_battery_percent\s*:\s*100'; Label = "webroot/app.js max_battery_percent=100 (RC648)" }
)
foreach ($chk in $guardChecks) {
    $fullPath = Join-Path $repoRoot $chk.Path
    if (-not (Test-Path $fullPath)) {
        throw "[ANTI-REGRESSION GUARD] Berkas wajib hilang: $($chk.Path) ($($chk.Label)). Lihat AGENTS.md §1.3!"
    }
    $text = [System.IO.File]::ReadAllText($fullPath)
    if ($text -notmatch $chk.Pattern) {
        throw "[ANTI-REGRESSION GUARD] Invarian terlanggar: $($chk.Label) di $($chk.Path). Commit acuan: RC646 (2be7e9ca), RC647 (900e0e1f), RC648 (08eb2e80). Lihat AGENTS.md §1.3!"
    }
}
Write-Host "[GUARD] Anti-regression invariants (RC646-RC648 charging/gaming/defaults=100) VERIFIED OK." -ForegroundColor Green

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
