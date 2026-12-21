#!/bin/sh
# ==============================================================================
# Lynx Universal - Module Packaging Script (POSIX / Bash)
# Synchronized twin of tools/pack_module.ps1 (2-way App <-> Module sync).
# ==============================================================================

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

MODULE_ID="Lynx"
VERSION="7.0.0"
VERSION_CODE="0"
RELEASE_TYPE="rc"
if [ -f "module.prop" ]; then
    MODULE_ID=$(grep '^id=' module.prop | head -n1 | cut -d= -f2 | tr -d '\r\n')
    VERSION=$(grep '^version=' module.prop | head -n1 | cut -d= -f2 | tr -d '\r\n')
    VERSION_CODE=$(grep '^versionCode=' module.prop | head -n1 | cut -d= -f2 | tr -dc '0-9')
    RELEASE_TYPE=$(grep '^releaseType=' module.prop | head -n1 | cut -d= -f2 | tr -d '\r\n')
fi
[ -z "$VERSION_CODE" ] && VERSION_CODE="0"
[ -z "$RELEASE_TYPE" ] && RELEASE_TYPE="rc"

APP_VERSION_CODE="0"
APP_VERSION_NAME="0.0.0"
GRADLE_FILE="$SCRIPT_DIR/LynxCompanion/app/build.gradle.kts"
if [ -f "$GRADLE_FILE" ]; then
    APP_VERSION_CODE=$(grep -E 'val[[:space:]]+companionVersionCode[[:space:]]*=' "$GRADLE_FILE" | head -n1 | tr -dc '0-9')
    APP_VERSION_NAME=$(grep -E 'val[[:space:]]+companionVersionName[[:space:]]*=' "$GRADLE_FILE" | head -n1 | sed 's/.*"\([^"]*\)".*/\1/')
fi
[ -z "$APP_VERSION_CODE" ] && APP_VERSION_CODE="0"

OUTPUT_DIR="$SCRIPT_DIR/dist"
mkdir -p "$OUTPUT_DIR"
ZIP_NAME="Lynx-Deity-${VERSION}.zip"
ZIP_FILE="$OUTPUT_DIR/$ZIP_NAME"
rm -f "$ZIP_FILE" "${ZIP_FILE}.sha256"

# Sync update.json from module.prop
cat > "$SCRIPT_DIR/update.json" <<EOF
{
  "version": "${VERSION}",
  "versionCode": ${VERSION_CODE},
  "zipUrl": "https://github.com/Zy0x/Lynx/releases/download/${VERSION}/${ZIP_NAME}",
  "changelog": "https://raw.githubusercontent.com/Zy0x/Lynx/main/changelog.md",
  "releaseType": "${RELEASE_TYPE}"
}
EOF

# Verify lynxd binary parity between module and APK assets
SYS_LYNXD="$SCRIPT_DIR/system/bin/lynxd"
ASSET_LYNXD="$SCRIPT_DIR/LynxCompanion/app/src/main/assets/bin/lynxd"
if [ -f "$SYS_LYNXD" ] && [ -f "$ASSET_LYNXD" ] && command -v sha256sum >/dev/null 2>&1; then
    H1=$(sha256sum "$SYS_LYNXD" | awk '{print $1}')
    H2=$(sha256sum "$ASSET_LYNXD" | awk '{print $1}')
    if [ "$H1" != "$H2" ]; then
        echo "[ERROR] lynxd hash mismatch between system/bin/lynxd and assets/bin/lynxd!"
        exit 1
    fi
fi

# Stage Companion APK if built
if [ -f "$SCRIPT_DIR/LynxCompanion/app/build/outputs/apk/release/app-release.apk" ]; then
    cp -af "$SCRIPT_DIR/LynxCompanion/app/build/outputs/apk/release/app-release.apk" "$SCRIPT_DIR/LynxKernelManager.apk"
    cp -af "$SCRIPT_DIR/LynxCompanion/app/build/outputs/apk/release/app-release.apk" "$OUTPUT_DIR/LynxKernelManager.apk"
    echo "  [*] Bundled release LynxKernelManager.apk staged (v${APP_VERSION_NAME} / ${APP_VERSION_CODE})."
fi

# Build temporary staging folder and emit module_manifest.json
STAGE_DIR="$(mktemp -d)"
trap 'rm -rf "$STAGE_DIR"' EXIT

for item in META-INF addon core platforms system webroot zygisk action.sh changelog.md config.json credit.md customize.sh LICENSE module.prop post-fs-data.sh README.md sepolicy.rule service.sh system.prop uninstall.sh update.json UserGuide-EN.html UserGuide-ID.html LynxKernelManager.apk; do
    if [ -e "$SCRIPT_DIR/$item" ]; then
        cp -af "$SCRIPT_DIR/$item" "$STAGE_DIR/"
    fi
done
for ug in docs/userguides/UserGuide-EN.md docs/userguides/UserGuide-ID.md; do
    if [ -f "$SCRIPT_DIR/$ug" ]; then
        mkdir -p "$STAGE_DIR/$(dirname "$ug")"
        cp -af "$SCRIPT_DIR/$ug" "$STAGE_DIR/$ug"
    fi
done

if command -v python3 >/dev/null 2>&1; then
    python3 - "$STAGE_DIR" "$MODULE_ID" "$VERSION" "$VERSION_CODE" "$APP_VERSION_NAME" "$APP_VERSION_CODE" <<'PY'
import hashlib, json, os, sys
stage, mod_id, ver, vc, app_ver, app_vc = sys.argv[1:7]
candidates = [
    "service.sh", "post-fs-data.sh", "sepolicy.rule", "uninstall.sh", "action.sh",
    "system/bin/lynxd",
    "core/audio_policy_guard.sh", "core/bypass_charging.sh",
    "core/freezer_profile_guard.sh", "core/network_turbo.sh", "core/ufs_hotcache.sh",
    "webroot/app.js", "webroot/index.html", "webroot/style.css",
    "webroot/locales.js", "webroot/locale-data.js", "webroot/media-decoder.js",
]
tracked = {}
for rel in candidates:
    fp = os.path.join(stage, rel)
    if os.path.isfile(fp):
        h = hashlib.sha256()
        with open(fp, "rb") as f:
            for chunk in iter(lambda: f.read(16384), b""):
                h.update(chunk)
        tracked[rel] = h.hexdigest()
manifest = {
    "moduleId": mod_id,
    "moduleVersion": ver,
    "moduleVersionCode": int(vc),
    "appVersionName": app_ver,
    "appVersionCode": int(app_vc),
    "trackedFiles": tracked,
}
with open(os.path.join(stage, "module_manifest.json"), "w", encoding="utf-8") as f:
    json.dump(manifest, f, indent=2)
    f.write("\n")
PY
fi

echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "  [+] Building 2-Way Synced Module: ${ZIP_NAME}"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"

(
    cd "$STAGE_DIR"
    if command -v zip >/dev/null 2>&1; then
        zip -r9 "$ZIP_FILE" . >/dev/null
    elif command -v 7z >/dev/null 2>&1; then
        7z a -tzip -mx=9 "$ZIP_FILE" . >/dev/null
    elif command -v python3 >/dev/null 2>&1; then
        python3 - "$ZIP_FILE" <<'PY'
import os, sys, zipfile
out = sys.argv[1]
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for root, dirs, files in os.walk("."):
        for fn in files:
            fp = os.path.join(root, fn)
            z.write(fp, os.path.relpath(fp, "."))
PY
    else
        echo "[ERROR] Neither zip, 7z, nor python3 found in PATH."
        exit 1
    fi
)

if command -v sha256sum >/dev/null 2>&1; then
    (cd "$OUTPUT_DIR" && sha256sum "$ZIP_NAME" > "${ZIP_NAME}.sha256")
fi

SIZE_KB=$(du -k "$ZIP_FILE" | cut -f1)
echo "  [OK] Module successfully packaged: $ZIP_FILE (${SIZE_KB} KB)"
