param(
    [string]$Version = "",
    [switch]$BuildApk,
    [switch]$SkipRust,
    [switch]$NoPrune,
    [switch]$NoSyncUpdateJson
)

$ErrorActionPreference = "Stop"
$rootDir = Split-Path -Parent $PSScriptRoot
Set-Location $rootDir

# 1. Read single-source metadata from module.prop
$propFile = Join-Path $rootDir "module.prop"
$moduleId = "Lynx"
$moduleVersion = "7.0.0"
$moduleVersionCode = 0
$releaseType = "rc"

if (Test-Path $propFile) {
    foreach ($line in (Get-Content $propFile)) {
        if ($line -match "^id=(.+)$") { $moduleId = $Matches[1].Trim() }
        elseif ($line -match "^version=(.+)$") { $moduleVersion = $Matches[1].Trim() }
        elseif ($line -match "^versionCode=(\d+)$") { $moduleVersionCode = [int]$Matches[1] }
        elseif ($line -match "^releaseType=(.+)$") { $releaseType = $Matches[1].Trim() }
    }
}
if (-not [string]::IsNullOrWhiteSpace($Version)) {
    $moduleVersion = $Version.Trim()
}

# Read companion APK metadata from LynxCompanion\app\build.gradle.kts
$gradleFile = Join-Path $rootDir "LynxCompanion\app\build.gradle.kts"
$appVersionCode = 0
$appVersionName = "0.0.0"
if (Test-Path $gradleFile) {
    $gradleText = Get-Content $gradleFile -Raw
    if ($gradleText -match 'val\s+companionVersionCode\s*=\s*(\d+)') {
        $appVersionCode = [int]$Matches[1]
    } elseif ($gradleText -match 'versionCode\s*=\s*(\d+)') {
        $appVersionCode = [int]$Matches[1]
    }
    if ($gradleText -match 'val\s+companionVersionName\s*=\s*"([^"]+)"') {
        $appVersionName = $Matches[1].Trim()
    } elseif ($gradleText -match 'versionName\s*=\s*"([^"]+)"') {
        $appVersionName = $Matches[1].Trim()
    }
}

$zipFileName = "Lynx-Deity-$moduleVersion.zip"
$distDir = Join-Path $rootDir "dist"
if (-not (Test-Path $distDir)) {
    New-Item -ItemType Directory -Force -Path $distDir | Out-Null
}
$zipPath = Join-Path $distDir $zipFileName

# 2. Keep update.json synchronized with module.prop
if (-not $NoSyncUpdateJson) {
    $updateJsonPath = Join-Path $rootDir "update.json"
    $updateObj = [ordered]@{
        version     = $moduleVersion
        versionCode = $moduleVersionCode
        zipUrl      = "https://github.com/Zy0x/Lynx/releases/download/$moduleVersion/$zipFileName"
        changelog   = "https://raw.githubusercontent.com/Zy0x/Lynx/main/changelog.md"
        releaseType = $releaseType
    }
    [System.IO.File]::WriteAllText($updateJsonPath, (($updateObj | ConvertTo-Json -Depth 4) + "`n"), [System.Text.UTF8Encoding]::new($false))
    Write-Host "  [*] Synced update.json -> $moduleVersion (code $moduleVersionCode)" -ForegroundColor Cyan
}

# 3. Verify & sync native lynxd binary parity across module and APK assets
$builtLynxd = Join-Path $rootDir "native\lynxd\target\aarch64-linux-android\release\lynxd"
$sysLynxd = Join-Path $rootDir "system\bin\lynxd"
$assetBinLynxd = Join-Path $rootDir "LynxCompanion\app\src\main\assets\bin\lynxd"
$assetRootLynxd = Join-Path $rootDir "LynxCompanion\app\src\main\assets\lynxd"

if (Test-Path $builtLynxd) {
    $builtHash = (Get-FileHash -Path $builtLynxd -Algorithm SHA256).Hash
    if (-not (Test-Path $sysLynxd) -or ((Get-FileHash -Path $sysLynxd -Algorithm SHA256).Hash -ne $builtHash)) {
        Copy-Item -Force $builtLynxd $sysLynxd
        Write-Host "  [*] Synced release lynxd -> system/bin/lynxd ($($builtHash.Substring(0, 12)))" -ForegroundColor Green
    }
}
if ((Test-Path $sysLynxd) -and (Test-Path $assetBinLynxd)) {
    $sysHash = (Get-FileHash -Path $sysLynxd -Algorithm SHA256).Hash
    $assetHash = (Get-FileHash -Path $assetBinLynxd -Algorithm SHA256).Hash
    if ($sysHash -ne $assetHash) {
        if ($BuildApk) {
            Copy-Item -Force $sysLynxd $assetBinLynxd
            if (Test-Path $assetRootLynxd) { Copy-Item -Force $sysLynxd $assetRootLynxd }
            Write-Host "  [*] Synced system/bin/lynxd -> APK assets before build ($($sysHash.Substring(0, 12)))" -ForegroundColor Green
        } else {
            throw "lynxd hash mismatch: system/bin/lynxd ($($sysHash.Substring(0, 12))) != assets/bin/lynxd ($($assetHash.Substring(0, 12))). Pass -BuildApk to rebuild APK in sync."
        }
    }
}

# 4. Optional 2-way APK build (bundles assets/module/ + module_manifest.json into APK first)
if ($BuildApk) {
    $buildApkScript = Join-Path $PSScriptRoot "build_apk.ps1"
    $buildArgs = @{ Variant = "Release" }
    if ($SkipRust) { $buildArgs["SkipRust"] = $true }
    & $buildApkScript @buildArgs
}

# 5. Stage Companion APK for self-contained module ZIP
$releaseApk = Join-Path $rootDir "LynxCompanion\app\build\outputs\apk\release\app-release.apk"
$stagedApk = Join-Path $rootDir "LynxKernelManager.apk"
$distApk = Join-Path $distDir "LynxKernelManager.apk"
$hasApk = $false
if (Test-Path $releaseApk) {
    Copy-Item -Force $releaseApk $stagedApk
    Copy-Item -Force $releaseApk $distApk
    $hasApk = $true
    Write-Host "  [*] Bundled release LynxKernelManager.apk staged (v$appVersionName / $appVersionCode)." -ForegroundColor Green
} elseif (Test-Path $stagedApk) {
    Copy-Item -Force $stagedApk $distApk
    $hasApk = $true
    Write-Host "  [*] Reusing existing LynxKernelManager.apk (v$appVersionName / $appVersionCode)." -ForegroundColor Yellow
} else {
    Write-Warning "  [!] No LynxKernelManager.apk found; packaging module ZIP without bundled APK."
}

Write-Host "====================================================" -ForegroundColor Cyan
Write-Host "  [+] Packaging 2-Way Synced Module: $zipFileName" -ForegroundColor Yellow
Write-Host "      Module: $moduleId $moduleVersion (code $moduleVersionCode)"
Write-Host "      App   : v$appVersionName (code $appVersionCode)"
Write-Host "====================================================" -ForegroundColor Cyan

# 6. Build clean staging directory under F:\Dev\temp\Lynx\ (Rule 17/18)
$tempParent = "F:\Dev\temp\Lynx"
if (-not (Test-Path $tempParent)) {
    New-Item -ItemType Directory -Force -Path $tempParent | Out-Null
}
$stageDir = Join-Path $tempParent ("pack_" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $stageDir | Out-Null

try {
    $includeItems = @(
        "META-INF",
        "addon",
        "core",
        "platforms",
        "system",
        "webroot",
        "zygisk",
        "action.sh",
        "changelog.md",
        "config.json",
        "credit.md",
        "customize.sh",
        "LICENSE",
        "module.prop",
        "post-fs-data.sh",
        "README.md",
        "sepolicy.rule",
        "service.sh",
        "system.prop",
        "uninstall.sh",
        "update.json",
        "UserGuide-EN.html",
        "UserGuide-ID.html"
    )
    if ($hasApk) { $includeItems += "LynxKernelManager.apk" }

    foreach ($item in $includeItems) {
        $src = Join-Path $rootDir $item
        if (Test-Path $src) {
            Copy-Item -Path $src -Destination (Join-Path $stageDir $item) -Recurse -Force
        }
    }

    # Include markdown user guides preserving docs/userguides/ path
    foreach ($ug in @("docs\userguides\UserGuide-EN.md", "docs\userguides\UserGuide-ID.md")) {
        $srcUg = Join-Path $rootDir $ug
        if (Test-Path $srcUg) {
            $dstUg = Join-Path $stageDir $ug
            $dstParent = Split-Path -Parent $dstUg
            if (-not (Test-Path $dstParent)) { New-Item -ItemType Directory -Force -Path $dstParent | Out-Null }
            Copy-Item -Path $srcUg -Destination $dstUg -Force
        }
    }

    # Strip any stray junk inside staged folders (anti-recursion guard)
    Get-ChildItem -Path $stageDir -Recurse -File | Where-Object {
        $_.Name -match '\.(bak|tmp|log|sha256)$' -or
        $_.Name -eq '.DS_Store' -or
        ($_.Extension -eq '.zip') -or
        ($_.Extension -eq '.apk' -and $_.DirectoryName -ne $stageDir)
    } | Remove-Item -Force

    # Generate module_manifest.json at staging root (consumed by customize.sh for exact downgrade guard)
    $trackedCandidates = @(
        "service.sh", "post-fs-data.sh", "sepolicy.rule", "uninstall.sh", "action.sh",
        "system/bin/lynxd",
        "core/audio_policy_guard.sh", "core/bypass_charging.sh",
        "core/freezer_profile_guard.sh", "core/network_turbo.sh", "core/ufs_hotcache.sh",
        "webroot/app.js", "webroot/index.html", "webroot/style.css",
        "webroot/locales.js", "webroot/locale-data.js", "webroot/media-decoder.js"
    )
    $tracked = [ordered]@{}
    foreach ($rel in $trackedCandidates) {
        $fp = Join-Path $stageDir ($rel -replace '/', '\')
        if (Test-Path $fp -PathType Leaf) {
            $tracked[$rel] = (Get-FileHash -Path $fp -Algorithm SHA256).Hash.ToLower()
        }
    }
    $manifest = [ordered]@{
        moduleId          = $moduleId
        moduleVersion     = $moduleVersion
        moduleVersionCode = $moduleVersionCode
        appVersionName    = $appVersionName
        appVersionCode    = $appVersionCode
        trackedFiles      = $tracked
    }
    [System.IO.File]::WriteAllText((Join-Path $stageDir "module_manifest.json"), (($manifest | ConvertTo-Json -Depth 4) + "`n"), [System.Text.UTF8Encoding]::new($false))

    if (Test-Path $zipPath) { Remove-Item -Force $zipPath }

    $7zCmd = Get-Command "7z.exe" -ErrorAction SilentlyContinue
    if ($7zCmd) {
        Write-Host "  [+] Compressing with 7-Zip (-mx=9)..." -ForegroundColor Green
        Push-Location $stageDir
        try {
            & $7zCmd.Source a -tzip -mx=9 $zipPath * | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "7-Zip failed with exit code $LASTEXITCODE" }
        } finally {
            Pop-Location
        }
    } else {
        Write-Host "  [+] Compressing with System.IO.Compression.ZipFile..." -ForegroundColor Green
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        [System.IO.Compression.ZipFile]::CreateFromDirectory($stageDir, $zipPath, [System.IO.Compression.CompressionLevel]::Optimal, $false)
    }

    # 7. Verify ZIP integrity & anti-recursion
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zr = [System.IO.Compression.ZipFile]::OpenRead($zipPath)
    try {
        $entryNames = @($zr.Entries | ForEach-Object { $_.FullName -replace '\\', '/' })
        foreach ($req in @("module.prop", "customize.sh", "service.sh", "system/bin/lynxd", "module_manifest.json")) {
            if ($entryNames -notcontains $req) {
                throw "Verification failed: missing required entry '$req' in $zipFileName"
            }
        }
        $nestedBins = @($entryNames | Where-Object { $_ -match '\.zip$' -or ($_ -match '\.apk$' -and $_ -ne 'LynxKernelManager.apk') })
        if ($nestedBins.Count -gt 0) {
            throw "Anti-recursion violation! Nested archives/APKs found: $($nestedBins -join ', ')"
        }
        Write-Host "  [OK] Verified $($entryNames.Count) ZIP entries (zero recursion, manifest synced)." -ForegroundColor Green
    } finally {
        $zr.Dispose()
    }

    # 8. Emit SHA256 checksum
    $sha256 = (Get-FileHash -Path $zipPath -Algorithm SHA256).Hash.ToLower()
    $shaFile = "$zipPath.sha256"
    "$sha256  $zipFileName" | Set-Content -Path $shaFile -Encoding ASCII

    # 9. Rule 18: Keep max 2 latest releases in dist/
    if (-not $NoPrune) {
        $oldLegacy = Get-ChildItem -Path $distDir -File -ErrorAction SilentlyContinue | Where-Object {
            $_.Name -match '^Lynx-v.+\.zip(\.sha256)?$'
        }
        foreach ($f in $oldLegacy) {
            Remove-Item -Force $f.FullName -ErrorAction SilentlyContinue
        }
        $allZips = @(Get-ChildItem -Path $distDir -Filter "Lynx-Deity-*.zip" -File | Sort-Object LastWriteTime -Descending)
        if ($allZips.Count -gt 2) {
            $toDelete = $allZips | Select-Object -Skip 2
            foreach ($oldZip in $toDelete) {
                Remove-Item -Force $oldZip.FullName -ErrorAction SilentlyContinue
                $oldSha = "$($oldZip.FullName).sha256"
                if (Test-Path $oldSha) { Remove-Item -Force $oldSha -ErrorAction SilentlyContinue }
                Write-Host "  [*] Pruned old release: $($oldZip.Name)" -ForegroundColor DarkGray
            }
        }
    }

    $fi = Get-Item $zipPath
    $sizeMB = [math]::Round($fi.Length / 1MB, 2)
    Write-Host "  [OK] Packaged: $zipPath ($sizeMB MB)" -ForegroundColor Green
    Write-Host "       SHA256  : $sha256" -ForegroundColor Cyan
    Write-Host "====================================================" -ForegroundColor Cyan
} finally {
    if (Test-Path $stageDir) {
        Remove-Item -Path $stageDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
