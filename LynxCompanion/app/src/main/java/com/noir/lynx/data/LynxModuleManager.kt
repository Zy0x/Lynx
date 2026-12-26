package com.noir.lynx.data

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.util.Log
import com.noir.lynx.BuildConfig
import com.topjohnwu.superuser.Shell
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * MountX-inspired self-contained 2-way App <-> Module sync manager for Lynx Universal.
 *
 * - App -> Module: installs or silently upgrades `/data/adb/modules/Lynx` directly from
 *   the bundled `assets/module/` payload + single-sourced `assets/bin/lynxd` (zero-reboot,
 *   anti-spoof SoC HAL injection, config/profile/rules preservation, Zero-Residue cleanup).
 * - Export: rebuilds a complete self-contained flashable `Lynx-Deity-<ver>.zip` into
 *   `/sdcard/Download/` using the running Companion APK + bundled module assets.
 */
object LynxModuleManager {

    private const val TAG = "LynxModuleManager"
    private const val MODULE_ID = "Lynx"
    private const val MODULE_ASSETS_ROOT = "module"
    private const val MANIFEST_ASSET_PATH = "module/module_manifest.json"
    private const val LIVE_MOD_DIR = "/data/adb/modules/Lynx"
    private const val LEGACY_MOD_DIR = "/data/adb/modules/Lynx_legacy"
    private const val PENDING_MOD_DIR = "/data/adb/modules_update/Lynx"
    private const val LYNX_DATA_DIR = "/data/adb/lynx"

    data class BundledModuleManifest(
        val moduleId: String,
        val moduleVersion: String,
        val moduleVersionCode: Int,
        val appVersionName: String,
        val appVersionCode: Int,
        val trackedFiles: Map<String, String>
    )

    fun hasBundledModule(context: Context): Boolean {
        return try {
            context.assets.open("$MODULE_ASSETS_ROOT/module.prop").use { input ->
                val buf = ByteArray(16)
                input.read(buf) > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    fun readBundledManifest(context: Context): BundledModuleManifest? {
        return try {
            val raw = context.assets.open(MANIFEST_ASSET_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(raw)
            val trackedObj = json.optJSONObject("trackedFiles")
            val tracked = linkedMapOf<String, String>()
            if (trackedObj != null) {
                val keys = trackedObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val hash = trackedObj.optString(key, "").trim().lowercase()
                    if (isSafeManifestRelPath(key) && hash.matches(Regex("^[0-9a-f]{64}$"))) {
                        tracked[key] = hash
                    }
                }
            }
            BundledModuleManifest(
                moduleId = json.optString("moduleId", MODULE_ID),
                moduleVersion = json.optString("moduleVersion", BuildConfig.MODULE_VERSION_NAME),
                moduleVersionCode = json.optInt("moduleVersionCode", BuildConfig.BUNDLED_LYNXD_REV),
                appVersionName = json.optString("appVersionName", BuildConfig.VERSION_NAME),
                appVersionCode = json.optInt("appVersionCode", BuildConfig.VERSION_CODE),
                trackedFiles = tracked
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read bundled module manifest: ${e.message}")
            null
        }
    }

    private fun isSafeManifestRelPath(path: String): Boolean {
        if (path.isBlank() || path.startsWith("/") || path.contains("\\") || path.contains("..")) return false
        if (path.contains('\u0000') || path.contains('\n') || path.contains('\r')) return false
        if (!path.matches(Regex("^[a-zA-Z0-9._\\-/]+$"))) return false
        return path.split("/").none { it.isEmpty() || it == "." || it == ".." }
    }

    private fun copyAssetFolderRecursively(context: Context, assetPath: String, target: File) {
        val items = context.assets.list(assetPath) ?: emptyArray()
        if (items.isEmpty()) {
            target.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        } else {
            target.mkdirs()
            for (item in items) {
                val subAsset = if (assetPath.isEmpty()) item else "$assetPath/$item"
                copyAssetFolderRecursively(context, subAsset, File(target, item))
            }
        }
    }

    private fun zipAssetFolderRecursively(
        context: Context,
        assetPath: String,
        zos: ZipOutputStream,
        zipPrefix: String = "",
        skipRelativePaths: Set<String> = emptySet()
    ) {
        val items = context.assets.list(assetPath) ?: emptyArray()
        if (items.isEmpty()) {
            val entryName = if (zipPrefix.isEmpty()) assetPath.substringAfterLast("/") else zipPrefix
            if (entryName in skipRelativePaths) return
            zos.putNextEntry(ZipEntry(entryName))
            context.assets.open(assetPath).use { it.copyTo(zos) }
            zos.closeEntry()
        } else {
            for (item in items) {
                val subAsset = if (assetPath.isEmpty()) item else "$assetPath/$item"
                val subPrefix = if (zipPrefix.isEmpty()) item else "$zipPrefix/$item"
                zipAssetFolderRecursively(context, subAsset, zos, subPrefix, skipRelativePaths)
            }
        }
    }

    private fun copySingleSourceLynxd(context: Context, targetFile: File): Boolean {
        return try {
            targetFile.parentFile?.mkdirs()
            context.assets.open("bin/lynxd").use { input ->
                FileOutputStream(targetFile).use { output -> input.copyTo(output) }
            }
            targetFile.setReadable(true, false)
            targetFile.setExecutable(true, false)
            targetFile.length() > 0L
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting single-source assets/bin/lynxd: ${e.message}")
            false
        }
    }

    /**
     * Installs or upgrades `/data/adb/modules/Lynx` directly from bundled APK assets.
     * Works offline, zero-reboot, preserves user config/profiles/rules, and enforces Zero-Residue cleanup.
     */
    suspend fun installModuleDirectly(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasBundledModule(context)) {
                throw IllegalStateException("Bundled module assets not found in APK.")
            }
            val manifest = readBundledManifest(context)
            val stagingDir = File(context.cacheDir, "lynx_module_staging")
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            try {
                copyAssetFolderRecursively(context, MODULE_ASSETS_ROOT, stagingDir)
                val lynxdTarget = File(stagingDir, "system/bin/lynxd")
                if (!copySingleSourceLynxd(context, lynxdTarget)) {
                    throw IllegalStateException("Failed to extract bundled lynxd binary.")
                }

                val qStaging = com.noir.lynx.core.shell.ShellEscape.quote(stagingDir.absolutePath)
                val bundledVc = manifest?.moduleVersionCode ?: BuildConfig.BUNDLED_LYNXD_REV
                val installScript = """
                    set -e
                    STAGE=$qStaging
                    MODDIR='$LIVE_MOD_DIR'
                    LEGACY_DIR='$LEGACY_MOD_DIR'
                    PENDING_DIR='$PENDING_MOD_DIR'
                    DATA_DIR='$LYNX_DATA_DIR'
                    BUNDLED_VC='$bundledVc'
                    BAK="${'$'}DATA_DIR/sync_bak.${'$'}${'$'}"
                    SWAP_DIR="${'$'}MODDIR.stage_swap"
                    OLD_BAK="${'$'}MODDIR.old_bak.${'$'}${'$'}"

                    if [ ! -s "${'$'}STAGE/module.prop" ] || [ ! -s "${'$'}STAGE/system/bin/lynxd" ]; then
                        echo "ERROR: Staging payload incomplete."
                        exit 2
                    fi

                    mkdir -p "${'$'}DATA_DIR" /data/adb/modules 2>/dev/null || true
                    chmod 700 "${'$'}DATA_DIR" 2>/dev/null || true

                    # 1. Legacy v4/v5/v6 migration safety (module exists without lynxd)
                    if [ -d "${'$'}MODDIR" ] && [ -f "${'$'}MODDIR/module.prop" ] && [ ! -f "${'$'}MODDIR/system/bin/lynxd" ]; then
                        mkdir -p "${'$'}LEGACY_DIR" 2>/dev/null || true
                        cp -af "${'$'}MODDIR"/* "${'$'}LEGACY_DIR"/ 2>/dev/null || true
                        touch "${'$'}LEGACY_DIR/disable" 2>/dev/null || true
                    fi

                    # 2. Backup existing user state, configs, rules & stock baseline into root-only /data/adb/lynx/
                    HAS_BAK=0
                    rm -rf "${'$'}BAK" 2>/dev/null || true
                    if [ -d "${'$'}MODDIR" ] && [ ! -f "${'$'}DATA_DIR/reset_config" ]; then
                        mkdir -p "${'$'}BAK/core" "${'$'}BAK/state" "${'$'}BAK/logs" "${'$'}BAK/stock_state" 2>/dev/null || true
                        chmod 700 "${'$'}BAK" 2>/dev/null || true
                        [ -s "${'$'}MODDIR/config.json" ] && { cp -af "${'$'}MODDIR/config.json" "${'$'}BAK/config.json"; HAS_BAK=1; } || true
                        [ -s "${'$'}MODDIR/kernel_profiles.json" ] && cp -af "${'$'}MODDIR/kernel_profiles.json" "${'$'}BAK/kernel_profiles.json" 2>/dev/null || true
                        [ -s "${'$'}MODDIR/haptic_boot.conf" ] && cp -af "${'$'}MODDIR/haptic_boot.conf" "${'$'}BAK/haptic_boot.conf" 2>/dev/null || true
                        [ -s "${'$'}MODDIR/target_soc" ] && cp -af "${'$'}MODDIR/target_soc" "${'$'}BAK/target_soc" 2>/dev/null || true
                        [ -d "${'$'}MODDIR/state" ] && cp -af "${'$'}MODDIR/state/." "${'$'}BAK/state/" 2>/dev/null || true
                        [ -d "${'$'}MODDIR/logs" ] && cp -af "${'$'}MODDIR/logs/." "${'$'}BAK/logs/" 2>/dev/null || true
                        [ -d "${'$'}MODDIR/stock_state" ] && cp -af "${'$'}MODDIR/stock_state/." "${'$'}BAK/stock_state/" 2>/dev/null || true
                        for rule_file in app_rules.json app_rules.tsv applist_perf.txt; do
                            if [ -s "${'$'}MODDIR/core/${'$'}rule_file" ]; then
                                cp -af "${'$'}MODDIR/core/${'$'}rule_file" "${'$'}BAK/core/${'$'}rule_file" 2>/dev/null || true
                            elif [ -s "${'$'}DATA_DIR/${'$'}rule_file" ]; then
                                cp -af "${'$'}DATA_DIR/${'$'}rule_file" "${'$'}BAK/core/${'$'}rule_file" 2>/dev/null || true
                            fi
                        done
                    fi

                    # 3. Verify PENDING_DIR version before removing (never delete a newer staged update)
                    if [ -d "${'$'}PENDING_DIR" ]; then
                        PVC=0
                        if [ -f "${'$'}PENDING_DIR/module.prop" ]; then
                            PVC=${'$'}(grep -E '^versionCode=' "${'$'}PENDING_DIR/module.prop" 2>/dev/null | head -n1 | cut -d= -f2 | tr -dc '0-9')
                        fi
                        if [ "${'$'}{PVC:-0}" -le "${'$'}BUNDLED_VC" ] 2>/dev/null; then
                            rm -rf "${'$'}PENDING_DIR" 2>/dev/null || true
                        fi
                    fi

                    # 4. Prepare complete new module inside same-filesystem staging dir before touching live MODDIR
                    rm -rf "${'$'}SWAP_DIR" "${'$'}OLD_BAK" 2>/dev/null || true
                    mkdir -p "${'$'}SWAP_DIR" 2>/dev/null || true
                    if ! cp -af "${'$'}STAGE/." "${'$'}SWAP_DIR/"; then
                        rm -rf "${'$'}SWAP_DIR" "${'$'}BAK" 2>/dev/null || true
                        echo "ERR|COPY_STAGE_FAILED"
                        exit 1
                    fi

                    # 5. Hardware Anti-Spoofing Ground Truth SoC Detection (strict DT/driver ground truth)
                    TARGET_SOC="generic"
                    IS_SPOOFED=false
                    HW_SOC="unknown"
                    DT_COMPAT=""
                    if [ -f "/sys/firmware/devicetree/base/compatible" ]; then
                        DT_COMPAT=${'$'}(tr -d '\0' < /sys/firmware/devicetree/base/compatible 2>/dev/null | tr '[:upper:]' '[:lower:]')
                    elif [ -f "/proc/device-tree/compatible" ]; then
                        DT_COMPAT=${'$'}(tr -d '\0' < /proc/device-tree/compatible 2>/dev/null | tr '[:upper:]' '[:lower:]')
                    fi
                    if echo "${'$'}DT_COMPAT" | grep -q "mediatek" || [ -d "/proc/ppm" ] || [ -d "/proc/ged" ] || [ -c "/dev/ged" ]; then
                        HW_SOC="mtk"
                    elif echo "${'$'}DT_COMPAT" | grep -qE "qcom|qualcomm" || [ -d "/sys/class/kgsl" ] || [ -c "/dev/kgsl-3d0" ] || [ -d "/sys/devices/soc0" ]; then
                        HW_SOC="qcom"
                    fi
                    PROP_MANUF=${'$'}(getprop ro.soc.manufacturer 2>/dev/null | tr '[:upper:]' '[:lower:]')
                    PROP_PLAT=${'$'}(getprop ro.board.platform 2>/dev/null | tr '[:upper:]' '[:lower:]')
                    if [ "${'$'}HW_SOC" = "mtk" ]; then
                        TARGET_SOC="mtk"
                        if echo "${'$'}PROP_MANUF" | grep -q "qualcomm" || echo "${'$'}PROP_PLAT" | grep -qE "^(sm|sdm|msm|kona|taro|kalama)"; then
                            IS_SPOOFED=true
                        fi
                    elif [ "${'$'}HW_SOC" = "qcom" ]; then
                        TARGET_SOC="qcom"
                        if echo "${'$'}PROP_MANUF" | grep -q "mediatek" || echo "${'$'}PROP_PLAT" | grep -qE "^mt"; then
                            IS_SPOOFED=true
                        fi
                    else
                        if echo "${'$'}PROP_MANUF" | grep -q "mediatek" || echo "${'$'}PROP_PLAT" | grep -qE "^mt"; then
                            TARGET_SOC="mtk"
                        elif echo "${'$'}PROP_MANUF" | grep -q "qualcomm" || echo "${'$'}PROP_PLAT" | grep -qE "^(sm|sdm|msm|kona|taro|kalama)"; then
                            TARGET_SOC="qcom"
                        fi
                    fi
                    echo "${'$'}TARGET_SOC" > "${'$'}SWAP_DIR/target_soc"

                    # 6. Dynamic module.prop metadata & conditional HAL injection inside SWAP_DIR
                    PROP_PLAT_LC=${'$'}(getprop ro.board.platform 2>/dev/null | tr '[:upper:]' '[:lower:]')
                    case "${'$'}TARGET_SOC" in
                        mtk)
                            sed -i 's/^name=.*/name=Lynx - Deity (MediaTek)/' "${'$'}SWAP_DIR/module.prop" 2>/dev/null || true
                            sed -i 's/^description=.*/description=[ MediaTek Dimensity\/Helio Engine Active ]/' "${'$'}SWAP_DIR/module.prop" 2>/dev/null || true
                            [ -d "${'$'}SWAP_DIR/platforms/mtk/system" ] && cp -af "${'$'}SWAP_DIR/platforms/mtk/system/"* "${'$'}SWAP_DIR/system/" 2>/dev/null || true
                            IS_MT6785=0
                            case "${'$'}DT_COMPAT" in *mt6785*) IS_MT6785=1 ;; esac
                            if [ "${'$'}IS_MT6785" != "1" ]; then
                                rm -rf "${'$'}SWAP_DIR/system/vendor/etc/.tp" "${'$'}SWAP_DIR/vendor/etc/.tp" 2>/dev/null || true
                            fi
                            rm -f "${'$'}SWAP_DIR/system/vendor/firmware/wifi.cfg" "${'$'}SWAP_DIR/vendor/firmware/wifi.cfg" 2>/dev/null || true
                            if [ -f "${'$'}SWAP_DIR/platforms/mtk/system.prop" ]; then
                                echo "" >> "${'$'}SWAP_DIR/system.prop"
                                cat "${'$'}SWAP_DIR/platforms/mtk/system.prop" >> "${'$'}SWAP_DIR/system.prop"
                            fi
                            ;;
                        qcom)
                            sed -i 's/^name=.*/name=Lynx - Deity (Qualcomm)/' "${'$'}SWAP_DIR/module.prop" 2>/dev/null || true
                            sed -i 's/^description=.*/description=[ Qualcomm Snapdragon Engine Active ]/' "${'$'}SWAP_DIR/module.prop" 2>/dev/null || true
                            [ -d "${'$'}SWAP_DIR/platforms/qcom/system" ] && cp -af "${'$'}SWAP_DIR/platforms/qcom/system/"* "${'$'}SWAP_DIR/system/" 2>/dev/null || true
                            if [ -d "${'$'}SWAP_DIR/platforms/qcom/system/vendor" ]; then
                                mkdir -p "${'$'}SWAP_DIR/vendor" 2>/dev/null || true
                                cp -af "${'$'}SWAP_DIR/platforms/qcom/system/vendor/"* "${'$'}SWAP_DIR/vendor/" 2>/dev/null || true
                            fi
                            IS_SDM660=0
                            case "${'$'}DT_COMPAT" in *sdm660*) IS_SDM660=1 ;; esac
                            if [ "${'$'}IS_SDM660" != "1" ]; then
                                rm -f "${'$'}SWAP_DIR/system/vendor/etc/thermal-engine.conf" "${'$'}SWAP_DIR/vendor/etc/thermal-engine.conf" 2>/dev/null || true
                            fi
                            if [ -f "${'$'}SWAP_DIR/platforms/qcom/system.prop" ]; then
                                echo "" >> "${'$'}SWAP_DIR/system.prop"
                                cat "${'$'}SWAP_DIR/platforms/qcom/system.prop" >> "${'$'}SWAP_DIR/system.prop"
                            fi
                            ;;
                        *)
                            sed -i 's/^name=.*/name=Lynx - Deity (Universal)/' "${'$'}SWAP_DIR/module.prop" 2>/dev/null || true
                            sed -i 's/^description=.*/description=[ Generic Linux Engine Active ]/' "${'$'}SWAP_DIR/module.prop" 2>/dev/null || true
                            ;;
                    esac
                    [ -d "${'$'}SWAP_DIR/system/vendor" ] && find "${'$'}SWAP_DIR/system/vendor" -type d -empty -delete 2>/dev/null || true
                    [ -d "${'$'}SWAP_DIR/vendor" ] && find "${'$'}SWAP_DIR/vendor" -type d -empty -delete 2>/dev/null || true

                    # 7. Restore preserved user configs, profiles, rules, logs & stock baseline into SWAP_DIR
                    mkdir -p "${'$'}SWAP_DIR/logs" "${'$'}SWAP_DIR/state" "${'$'}SWAP_DIR/stock_state" 2>/dev/null || true
                    if [ "${'$'}HAS_BAK" = "1" ] && [ -s "${'$'}BAK/config.json" ]; then
                        cp -af "${'$'}BAK/config.json" "${'$'}SWAP_DIR/config.json" 2>/dev/null || true
                    fi
                    if [ -d "${'$'}BAK" ]; then
                        [ -s "${'$'}BAK/kernel_profiles.json" ] && cp -af "${'$'}BAK/kernel_profiles.json" "${'$'}SWAP_DIR/kernel_profiles.json" 2>/dev/null || true
                        [ -s "${'$'}BAK/haptic_boot.conf" ] && cp -af "${'$'}BAK/haptic_boot.conf" "${'$'}SWAP_DIR/haptic_boot.conf" 2>/dev/null || true
                        [ -d "${'$'}BAK/state" ] && cp -af "${'$'}BAK/state/." "${'$'}SWAP_DIR/state/" 2>/dev/null || true
                        [ -d "${'$'}BAK/logs" ] && cp -af "${'$'}BAK/logs/." "${'$'}SWAP_DIR/logs/" 2>/dev/null || true
                        [ -d "${'$'}BAK/stock_state" ] && cp -af "${'$'}BAK/stock_state/." "${'$'}SWAP_DIR/stock_state/" 2>/dev/null || true
                        for rule_file in app_rules.json app_rules.tsv applist_perf.txt; do
                            [ -s "${'$'}BAK/core/${'$'}rule_file" ] && cp -af "${'$'}BAK/core/${'$'}rule_file" "${'$'}SWAP_DIR/core/${'$'}rule_file" 2>/dev/null || true
                        done
                    fi

                    # Capture stock baseline values if missing
                    for n in /proc/sys/vm/dirty_ratio /proc/sys/vm/dirty_background_ratio /proc/sys/vm/vfs_cache_pressure /proc/sys/vm/swappiness /proc/sys/kernel/sched_util_clamp_min /proc/sys/kernel/sched_util_clamp_max; do
                        if [ -f "${'$'}n" ]; then
                            bname=${'$'}(basename "${'$'}n")
                            [ ! -s "${'$'}SWAP_DIR/stock_state/${'$'}bname" ] && cat "${'$'}n" > "${'$'}SWAP_DIR/stock_state/${'$'}bname" 2>/dev/null || true
                        fi
                    done

                    # Copy user docs to /storage/emulated/0/Lynx once
                    mkdir -p /storage/emulated/0/Lynx 2>/dev/null || true
                    [ -f "${'$'}SWAP_DIR/README.md" ] && cp -af "${'$'}SWAP_DIR/README.md" /storage/emulated/0/Lynx/ 2>/dev/null || true
                    [ ! -f /storage/emulated/0/Lynx/applist_perf.txt ] && [ -f "${'$'}SWAP_DIR/core/applist_perf.txt" ] && cp -af "${'$'}SWAP_DIR/core/applist_perf.txt" /storage/emulated/0/Lynx/ 2>/dev/null || true

                    # 8. Zero-Residue Policy & permissions inside SWAP_DIR prior to atomic swap
                    rm -rf "${'$'}SWAP_DIR/META-INF" "${'$'}SWAP_DIR/addon" "${'$'}SWAP_DIR/archive" "${'$'}SWAP_DIR/docs" "${'$'}SWAP_DIR/references" "${'$'}SWAP_DIR/tests" 2>/dev/null || true
                    rm -f "${'$'}SWAP_DIR/customize.sh" "${'$'}SWAP_DIR/module_manifest.json" "${'$'}SWAP_DIR/core/locale.sh" 2>/dev/null || true
                    rm -f "${'$'}SWAP_DIR/changelog.md" "${'$'}SWAP_DIR/UserGuide-EN.html" "${'$'}SWAP_DIR/UserGuide-ID.html" "${'$'}SWAP_DIR/README.md" "${'$'}SWAP_DIR/LynxKernelManager.apk" 2>/dev/null || true
                    rm -f "${'$'}SWAP_DIR"/*.bak* "${'$'}SWAP_DIR"/*.tmp "${'$'}SWAP_DIR/disable" "${'$'}SWAP_DIR/remove" 2>/dev/null || true

                    find "${'$'}SWAP_DIR" -type d -exec chmod 755 {} + 2>/dev/null || true
                    find "${'$'}SWAP_DIR" -type f -exec chmod 644 {} + 2>/dev/null || true
                    [ -d "${'$'}SWAP_DIR/system/bin" ] && find "${'$'}SWAP_DIR/system/bin" -type f -exec chmod 755 {} + 2>/dev/null || true
                    [ -d "${'$'}SWAP_DIR/system/vendor/bin" ] && find "${'$'}SWAP_DIR/system/vendor/bin" -type f -exec chmod 755 {} + 2>/dev/null || true
                    chmod 755 "${'$'}SWAP_DIR/post-fs-data.sh" "${'$'}SWAP_DIR/service.sh" "${'$'}SWAP_DIR/uninstall.sh" "${'$'}SWAP_DIR/action.sh" "${'$'}SWAP_DIR/core/audio_policy_guard.sh" "${'$'}SWAP_DIR/core/freezer_profile_guard.sh" 2>/dev/null || true
                    chcon -R u:object_r:system_file:s0 "${'$'}SWAP_DIR/system" "${'$'}SWAP_DIR/core" "${'$'}SWAP_DIR/zygisk" "${'$'}SWAP_DIR/platforms" 2>/dev/null || true
                    chcon u:object_r:system_file:s0 "${'$'}SWAP_DIR/game_unlocker.conf" 2>/dev/null || true
                    chown -R 0:0 "${'$'}SWAP_DIR" 2>/dev/null || true

                    # 9. Gracefully stop running lynxd daemon (SIGTERM + grace wait, SIGKILL only as fallback)
                    pkill -TERM -f "[l]ynxd daemon run" 2>/dev/null || true
                    pkill -TERM -x lynxd 2>/dev/null || true
                    GRACE=0
                    while [ "${'$'}GRACE" -lt 20 ]; do
                        if ! pgrep -f "[l]ynxd daemon run" >/dev/null 2>&1 && ! pgrep -x lynxd >/dev/null 2>&1; then
                            break
                        fi
                        sleep 0.1
                        GRACE=${'$'}((GRACE + 1))
                    done
                    if pgrep -f "[l]ynxd daemon run" >/dev/null 2>&1 || pgrep -x lynxd >/dev/null 2>&1; then
                        pkill -KILL -f "[l]ynxd daemon run" 2>/dev/null || true
                        pkill -KILL -x lynxd 2>/dev/null || true
                        sleep 0.1
                    fi
                    rm -f /dev/lynxd.pid /dev/lynx_mode.lock 2>/dev/null || true

                    # 10. Atomic directory swap with automatic rollback on failure
                    if [ -d "${'$'}MODDIR" ]; then
                        if ! mv "${'$'}MODDIR" "${'$'}OLD_BAK"; then
                            rm -rf "${'$'}SWAP_DIR" "${'$'}BAK" 2>/dev/null || true
                            echo "ERR|BACKUP_MOVE_FAILED"
                            exit 1
                        fi
                    fi
                    if ! mv "${'$'}SWAP_DIR" "${'$'}MODDIR"; then
                        if [ -d "${'$'}OLD_BAK" ]; then
                            mv "${'$'}OLD_BAK" "${'$'}MODDIR" 2>/dev/null || true
                        fi
                        rm -rf "${'$'}SWAP_DIR" "${'$'}BAK" 2>/dev/null || true
                        echo "ERR|ATOMIC_SWAP_FAILED"
                        exit 1
                    fi
                    rm -rf "${'$'}OLD_BAK" "${'$'}BAK" 2>/dev/null || true

                    if [ -f "${'$'}MODDIR/config.json" ] && [ -x "${'$'}MODDIR/system/bin/lynxd" ]; then
                        "${'$'}MODDIR/system/bin/lynxd" state set target_soc "${'$'}TARGET_SOC" >/dev/null 2>&1 || true
                        "${'$'}MODDIR/system/bin/lynxd" state set hardware.soc_type "${'$'}TARGET_SOC" >/dev/null 2>&1 || true
                        "${'$'}MODDIR/system/bin/lynxd" state set is_spoofed "${'$'}IS_SPOOFED" >/dev/null 2>&1 || true
                        if [ "${'$'}HAS_BAK" = "0" ] || grep -qE '"soc_name"[[:space:]]*:[[:space:]]*"(generic|mtk|qcom|unknown)?"' "${'$'}MODDIR/config.json" 2>/dev/null; then
                            "${'$'}MODDIR/system/bin/lynxd" state set hardware.soc_name "${'$'}TARGET_SOC" >/dev/null 2>&1 || true
                        fi
                    fi

                    rm -f "${'$'}DATA_DIR/auto_install" "${'$'}DATA_DIR/staging/Lynx_install.zip" 2>/dev/null || true

                    # Keep root-owned standalone /data/adb/lynx/bin/lynxd synced (never write executable to /data/local/tmp)
                    mkdir -p "${'$'}DATA_DIR/bin" 2>/dev/null && chmod 700 "${'$'}DATA_DIR" "${'$'}DATA_DIR/bin" 2>/dev/null || true
                    cp -f "${'$'}MODDIR/system/bin/lynxd" "${'$'}DATA_DIR/bin/lynxd.tmp" 2>/dev/null && chown 0:0 "${'$'}DATA_DIR/bin/lynxd.tmp" 2>/dev/null && chmod 755 "${'$'}DATA_DIR/bin/lynxd.tmp" 2>/dev/null && chcon u:object_r:system_file:s0 "${'$'}DATA_DIR/bin/lynxd.tmp" 2>/dev/null && mv -f "${'$'}DATA_DIR/bin/lynxd.tmp" "${'$'}DATA_DIR/bin/lynxd" 2>/dev/null || true
                    rm -f /data/local/tmp/lynxd /data/local/tmp/lynxd_new 2>/dev/null || true

                    # Reconcile dynamic Zygote/USAP safety state
                    PATH="/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:${'$'}PATH" \
                        "${'$'}MODDIR/system/bin/lynxd" zygote-guard reconcile --install >/dev/null 2>&1 || true

                    # Sync root manager enable state
                    if [ -x /data/adb/ksu/bin/ksud ]; then
                        /data/adb/ksu/bin/ksud module enable Lynx >/dev/null 2>&1 || true
                    elif command -v ksud >/dev/null 2>&1; then
                        ksud module enable Lynx >/dev/null 2>&1 || true
                    elif [ -x /data/adb/ap/bin/apd ]; then
                        /data/adb/ap/bin/apd module enable Lynx >/dev/null 2>&1 || true
                    elif command -v apd >/dev/null 2>&1; then
                        apd module enable Lynx >/dev/null 2>&1 || true
                    fi

                    # Zero-Reboot Live Daemon Relaunch (detached from shell)
                    LOGF="${'$'}DATA_DIR/lynxd.log"
                    if [ -f "${'$'}LOGF" ] && [ ${'$'}(wc -c < "${'$'}LOGF" 2>/dev/null || echo 0) -gt 1048576 ]; then
                        mv -f "${'$'}LOGF" "${'$'}LOGF.1" 2>/dev/null || true
                    fi
                    if command -v setsid >/dev/null 2>&1; then
                        PATH="/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:/system/xbin:/vendor/bin:${'$'}PATH" setsid "${'$'}MODDIR/system/bin/lynxd" daemon run </dev/null >> "${'$'}LOGF" 2>&1 &
                    else
                        PATH="/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:/system/xbin:/vendor/bin:${'$'}PATH" nohup "${'$'}MODDIR/system/bin/lynxd" daemon run </dev/null >> "${'$'}LOGF" 2>&1 &
                    fi
                    echo "OK|SOC=${'$'}TARGET_SOC|SPOOF=${'$'}IS_SPOOFED"
                """.trimIndent()

                val res = Shell.cmd(installScript).exec()
                val out = res.out.joinToString("\n").trim()
                if (!res.isSuccess || !out.contains("OK|")) {
                    throw IllegalStateException(out.ifBlank { "Exit code ${res.code}" })
                }

                LynxRepository.invalidateModuleInstalledCache()
                LynxRepository.resetLynxdCache()
                runCatching {
                    LynxRepository.grantOverlayPermission()
                    LynxRepository.grantBackgroundKeepAlive()
                }
                val ver = manifest?.moduleVersion ?: BuildConfig.MODULE_VERSION_NAME
                val rev = manifest?.moduleVersionCode ?: BuildConfig.BUNDLED_LYNXD_REV
                val socTag = out.substringAfter("SOC=", "").substringBefore("|").ifBlank { "auto" }
                Log.i(TAG, "Direct module sync succeeded: v$ver (rev $rev, soc=$socTag)")
                "Modul Lynx Deity $ver (rev $rev, SoC: $socTag) berhasil dipasang & diaktifkan langsung tanpa reboot!"
            } finally {
                stagingDir.deleteRecursively()
            }
        }
    }

    /**
     * Checks whether an already-installed `/data/adb/modules/Lynx` is outdated or has modified
     * runtime files compared to the bundled APK assets. Never downgrades a newer installed module
     * and never forces installation on users running standalone without the module.
     */
    suspend fun checkAndSyncModuleSilently(context: Context): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasBundledModule(context)) return@runCatching false
            val manifest = readBundledManifest(context) ?: return@runCatching false
            val probe = Shell.cmd("""
                if [ ! -f '$LIVE_MOD_DIR/module.prop' ]; then
                    echo "INSTALLED=0"
                    exit 0
                fi
                echo "INSTALLED=1"
                IVC=${'$'}(grep -E '^versionCode=' '$LIVE_MOD_DIR/module.prop' 2>/dev/null | head -n1 | cut -d= -f2 | tr -dc '0-9')
                echo "IVC=${'$'}{IVC:-0}"
                PVC=0
                if [ -f '$PENDING_MOD_DIR/module.prop' ]; then
                    PVC=${'$'}(grep -E '^versionCode=' '$PENDING_MOD_DIR/module.prop' 2>/dev/null | head -n1 | cut -d= -f2 | tr -dc '0-9')
                fi
                echo "PVC=${'$'}{PVC:-0}"
                MISS=0
                for req in system/bin/lynxd service.sh post-fs-data.sh uninstall.sh sepolicy.rule; do
                    [ -s "$LIVE_MOD_DIR/${'$'}req" ] || MISS=1
                done
                echo "MISS=${'$'}MISS"
                RESIDUE=0
                for res_item in META-INF addon customize.sh module_manifest.json LynxKernelManager.apk; do
                    [ -e "$LIVE_MOD_DIR/${'$'}res_item" ] && RESIDUE=1
                done
                echo "RESIDUE=${'$'}RESIDUE"
            """.trimIndent()).exec().out

            if (probe.firstOrNull { it.startsWith("INSTALLED=") }?.substringAfter("=") != "1") {
                return@runCatching false
            }

            val installedVc = probe.firstOrNull { it.startsWith("IVC=") }?.substringAfter("=")?.toIntOrNull() ?: 0
            val pendingVc = probe.firstOrNull { it.startsWith("PVC=") }?.substringAfter("=")?.toIntOrNull() ?: 0
            val hasMissingCore = probe.firstOrNull { it.startsWith("MISS=") }?.substringAfter("=") == "1"
            val hasResidue = probe.firstOrNull { it.startsWith("RESIDUE=") }?.substringAfter("=") == "1"
            val bundledVc = manifest.moduleVersionCode

            if (hasResidue) {
                Shell.cmd("""
                    rm -rf '$LIVE_MOD_DIR/META-INF' '$LIVE_MOD_DIR/addon' 2>/dev/null || true
                    rm -f '$LIVE_MOD_DIR/customize.sh' '$LIVE_MOD_DIR/module_manifest.json' '$LIVE_MOD_DIR/LynxKernelManager.apk' 2>/dev/null || true
                """.trimIndent()).exec()
            }

            // Anti-downgrade guard: respect newer flashed modules or pending updates
            if (installedVc > bundledVc || pendingVc > bundledVc) {
                Log.i(TAG, "Skipping silent module sync: installed=$installedVc, pending=$pendingVc > bundled=$bundledVc")
                return@runCatching false
            }

            var needsSync = hasMissingCore || installedVc < bundledVc
            if (!needsSync && manifest.trackedFiles.isNotEmpty()) {
                val safeEntries = manifest.trackedFiles.filterKeys { isSafeManifestRelPath(it) }
                if (safeEntries.isNotEmpty()) {
                    val verifyLoop = safeEntries.keys.joinToString(" ") {
                        com.noir.lynx.core.shell.ShellEscape.quote("$LIVE_MOD_DIR/$it")
                    }
                    val hashOut = Shell.cmd(
                        "for f in $verifyLoop; do [ -f \"\$f\" ] && [ ! -L \"\$f\" ] && sha256sum \"\$f\"; done 2>/dev/null"
                    ).exec().out
                    val installedHashes = hashOut.mapNotNull { line ->
                        val parts = line.trim().split(Regex("\\s+"), limit = 2)
                        if (parts.size == 2 && parts[0].length == 64) {
                            parts[1].trim().removePrefix("$LIVE_MOD_DIR/") to parts[0].lowercase()
                        } else null
                    }.toMap()
                    needsSync = safeEntries.any { (rel, expectedHash) ->
                        installedHashes[rel] != expectedHash
                    }
                }
            }

            if (needsSync) {
                Log.i(TAG, "Auto-syncing Lynx module (installed=$installedVc, bundled=$bundledVc, missing=$hasMissingCore)")
                val _unused = installModuleDirectly(context).getOrThrow()
                true
            } else {
                hasResidue
            }
        }
    }

    /**
     * Rebuilds a self-contained, flashable `Lynx-Deity-<version>.zip` straight from the running APK
     * into `/sdcard/Download/` (including `LynxKernelManager.apk` for full 2-way portability).
     */
    suspend fun exportModuleZip(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasBundledModule(context)) {
                throw IllegalStateException("Bundled module assets not found in APK.")
            }
            val manifest = readBundledManifest(context)
            val versionName = manifest?.moduleVersion ?: BuildConfig.MODULE_VERSION_NAME
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadDir.exists()) downloadDir.mkdirs()

            val targetZip = File(downloadDir, "Lynx-Deity-$versionName.zip")
            if (targetZip.exists()) targetZip.delete()

            FileOutputStream(targetZip).use { fos ->
                ZipOutputStream(fos).use { zos ->
                    // 1. Add all bundled module assets (META-INF, addon, core, platforms, system, webroot, zygisk, scripts, module_manifest.json)
                    zipAssetFolderRecursively(
                        context = context,
                        assetPath = MODULE_ASSETS_ROOT,
                        zos = zos,
                        zipPrefix = "",
                        skipRelativePaths = setOf("system/bin/lynxd")
                    )

                    // 2. Inject single-sourced lynxd binary at system/bin/lynxd
                    zos.putNextEntry(ZipEntry("system/bin/lynxd"))
                    context.assets.open("bin/lynxd").use { it.copyTo(zos) }
                    zos.closeEntry()

                    // 3. Bundle the running Companion APK itself so the exported ZIP is 100% self-contained
                    val appSourceApk = File(context.applicationInfo.sourceDir)
                    if (appSourceApk.exists() && appSourceApk.canRead()) {
                        zos.putNextEntry(ZipEntry("LynxKernelManager.apk"))
                        appSourceApk.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }

            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetZip.absolutePath),
                arrayOf("application/zip"),
                null
            )
            Log.i(TAG, "Exported flashable module ZIP to ${targetZip.absolutePath}")
            targetZip
        }
    }
}
