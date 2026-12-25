package com.noir.lynx.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.util.Log
import com.noir.lynx.LynxApp
import com.noir.lynx.hardware.NodeWriter
import com.noir.lynx.hardware.WriteResult
import com.noir.lynx.hardware.gpu.GpuBackendManager
import com.noir.lynx.service.LynxAppAutomationService
import com.topjohnwu.superuser.Shell
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

private const val TAG = "LynxRepository"
private const val CONFIG_PATH = "/data/adb/modules/Lynx/config.json"
internal const val MODULE_DIR = "/data/adb/modules/Lynx"
private const val LOCAL_CONFIG_PATH = "/data/user/0/com.noir.lynx/files/config.json"
private const val LOCAL_CONFIG_PATH_DEBUG = "/data/user/0/com.noir.lynx.debug/files/config.json"
private const val TARGET_SOC_PATH = "$MODULE_DIR/target_soc"
private const val LXCORE_PATH = "$MODULE_DIR/system/bin/Lxcore"
internal val LYNXD_PATH: String
    get() = LynxRepository.getLynxdPath()

/**
 * LynxRepository: Single source of truth for reading/writing module state.
 *
 * All operations run via LibSU root shell. config.json is the central state file,
 * read by Smart-AI.sh, service.sh, WebUI, and this Native APK.
 *
 * Two-way sync flow:
 *   - APK → Module:  readState() / writeStateKey() / runCommand()
 *   - Module → APK:  StateFileObserver (inotify on config.json parent dir)
 */
object LynxRepository {

    @Volatile
    var appContext: Context? = null

    val chargingRepository by lazy { com.noir.lynx.feature.battery.data.ChargingRepository(this) }
    val batteryRepository by lazy { com.noir.lynx.feature.battery.data.BatteryRepository(this) }

    // ----------------------------------------------------------------
    //  LibSU Reset & Direct Root Probing (KernelSU / Rekisuki / Magisk / APatch)
    // ----------------------------------------------------------------

    @Volatile
    private var cachedSuBinary: String? = null

    /**
     * Resolves the working su executable path across KernelSU, APatch, Magisk, and standard Linux bins.
     * Prevents ProcessBuilder("su") failures on ROMs/environments where su is not in default app PATH.
     */
    fun getSuBinary(): String {
        cachedSuBinary?.let { return it }

        // 1. If LibSU has an active root shell, ask it directly for su path
        try {
            val cached = Shell.getCachedShell()
            if (cached != null && cached.isAlive && cached.isRoot) {
                val res = Shell.cmd("which su 2>/dev/null").exec()
                if (res.isSuccess) {
                    val resolved = res.out.firstOrNull { it.isNotBlank() && it.startsWith("/") }?.trim()
                    if (resolved != null && File(resolved).canExecute()) {
                        cachedSuBinary = resolved
                        return resolved
                    }
                }
            }
        } catch (_: Throwable) {}

        // 2. Candidate scan order for KernelSU, APatch, Magisk, and system bins
        val candidates = listOf(
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/magisk/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "su"
        )
        for (bin in candidates) {
            try {
                val p = ProcessBuilder(bin, "-c", "id").redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText()
                val exit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    if (p.waitFor(300, java.util.concurrent.TimeUnit.MILLISECONDS)) p.exitValue() else {
                        p.destroyForcibly()
                        -1
                    }
                } else {
                    p.waitFor()
                }
                if (exit == 0 && out.contains("uid=0")) {
                    cachedSuBinary = bin
                    return bin
                }
            } catch (_: Throwable) {}
        }

        cachedSuBinary = "su"
        return "su"
    }

    private fun canExecuteSuDirectly(): Boolean {
        return try {
            val suBin = getSuBinary()
            val p = ProcessBuilder(suBin, "-c", "id").redirectErrorStream(true).start()
            val reader = p.inputStream.bufferedReader()
            val out = reader.readText()
            val exit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (p.waitFor(300, java.util.concurrent.TimeUnit.MILLISECONDS)) p.exitValue() else {
                    p.destroyForcibly()
                    -1
                }
            } else {
                p.waitFor()
            }
            exit == 0 && out.contains("uid=0")
        } catch (_: Exception) {
            false
        }
    }

    fun forceResetRoot() {
        try {
            // 1. Close and nullify cached Shell in MainShell
            val mainShellClass = Class.forName("com.topjohnwu.superuser.internal.MainShell")
            val mainShellField = mainShellClass.getDeclaredField("mainShell")
            mainShellField.isAccessible = true
            val arr = mainShellField.get(null) as? Array<Any?>
            if (arr != null && arr.isNotEmpty()) {
                val oldShell = arr[0]
                if (oldShell is java.io.Closeable) {
                    try {
                        oldShell.close()
                    } catch (_: Throwable) {}
                }
                arr[0] = null
            }

            // 2. Reset isInitMain to allow fresh initialization of main shell
            val isInitMainField = mainShellClass.getDeclaredField("isInitMain")
            isInitMainField.isAccessible = true
            isInitMainField.setBoolean(null, false)

            // 3. Reset currentRootState in Utils so LibSU forgets that root was previously denied
            val utilsClass = Class.forName("com.topjohnwu.superuser.internal.Utils")
            val currentRootStateField = utilsClass.getDeclaredField("currentRootState")
            currentRootStateField.isAccessible = true
            currentRootStateField.setInt(null, -1) // -1 = UNKNOWN / re-probe

            isRootVerified = false
            cachedModuleInstalled = null
            resolvedLynxdPath = null
            cachedSuBinary = null
            Log.d(TAG, "LibSU internals successfully reset for fresh su acquisition")
        } catch (e: Throwable) {
            Log.w(TAG, "LibSU reflection reset: ${e.message}")
        }
    }

    // ----------------------------------------------------------------
    //  Root & Module Availability Check
    // ----------------------------------------------------------------

    @Volatile
    private var isRootVerified: Boolean = false
    private val initialBootCleanupDone = java.util.concurrent.atomic.AtomicBoolean(false)

    fun isRootVerifiedFast(): Boolean = isRootVerified

    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        if (isRootVerified) {
            val cached = Shell.getCachedShell()
            if (cached != null && cached.isAlive && cached.isRoot) {
                return@withContext true
            }
        }
        try {
            // 1. If we already have an active, validated root shell, fast-path return true
            val cached = Shell.getCachedShell()
            if (cached != null && cached.isAlive && cached.isRoot) {
                val test = Shell.cmd("id").exec()
                if (test.isSuccess && test.out.any { it.contains("uid=0") }) {
                    isRootVerified = true
                    CoroutineScope(Dispatchers.IO).launch { performOneTimeBootCleanup() }
                    return@withContext true
                }
            }

            // 2. Execute root probe via LibSU fresh shell first (<50ms fast-path)
            val result = Shell.cmd("id").exec()
            val libSuOk = result.isSuccess && result.out.any { it.contains("uid=0") }
            val available = libSuOk || canExecuteSuDirectly()

            if (available) {
                isRootVerified = true
                CoroutineScope(Dispatchers.IO).launch { performOneTimeBootCleanup() }
            }
            available
        } catch (e: Exception) {
            Log.w(TAG, "Root check failed: ${e.message}")
            canExecuteSuDirectly()
        }
    }

    private fun performOneTimeBootCleanup() {
        if (!initialBootCleanupDone.compareAndSet(false, true)) return
        try {
            // Safety Guard: Eliminate any legacy or rogue service.d scripts that cause bootloops,
            // purge stale locks, and terminate orphan runaway legacy shell loops without harming active lynxd
            Shell.cmd("""
                rm -f /data/adb/service.d/lynx* 2>/dev/null
                rm -f /dev/lynx_mode.lock 2>/dev/null
                pkill -9 -f "Smart-AI.sh" 2>/dev/null
                pkill -9 -f "AI_performance.sh" 2>/dev/null
                pkill -9 -f "AI_balance.sh" 2>/dev/null
                killall -CONT thermal-engine thermal-engine-v2 2>/dev/null
                if [ ! -f /data/local/tmp/thermal-engine.conf ] && [ -f /data/adb/modules/Lynx/platforms/qcom/system/vendor/etc/thermal-engine.conf ]; then
                    cp -af /data/adb/modules/Lynx/platforms/qcom/system/vendor/etc/thermal-engine.conf /data/local/tmp/thermal-engine.conf 2>/dev/null
                fi
                if [ -f /data/local/tmp/thermal-engine.conf ]; then
                    mkdir -p /data/adb/modules/Lynx/platforms/qcom/system/vendor/etc 2>/dev/null
                    cp -af /data/local/tmp/thermal-engine.conf /data/adb/modules/Lynx/platforms/qcom/system/vendor/etc/thermal-engine.conf 2>/dev/null
                    if ! grep -qE " (/vendor/etc/thermal-engine\.conf|/system/vendor/etc/thermal-engine\.conf) " /proc/1/mountinfo 2>/dev/null; then
                        [ -e /vendor/etc/thermal-engine.conf ] && mount --bind /data/local/tmp/thermal-engine.conf /vendor/etc/thermal-engine.conf 2>/dev/null
                    fi
                    if [ ! -f /dev/lynx_thermal_reloaded ]; then
                        touch /dev/lynx_thermal_reloaded 2>/dev/null
                        killall thermal-engine 2>/dev/null
                    fi
                fi
                for c in /sys/devices/system/cpu/cpu[0-9]*; do
                    [ -f "${'$'}c/isolate" ] && echo 0 > "${'$'}c/isolate" 2>/dev/null
                    [ -f "${'$'}c/online" ] && echo 1 > "${'$'}c/online" 2>/dev/null
                done
                for cd in /sys/class/thermal/cooling_device*; do
                    if [ -f "${'$'}cd/type" ]; then
                        read -r t < "${'$'}cd/type" 2>/dev/null
                        case "${'$'}t" in
                            *sysrst*|*shutdown*|*rst*) ;; # CRITICAL: NEVER write to kernel reset devices!
                            *isolate*|*thermal-cpufreq*|battery|*bcct*|*abcct*) echo 0 > "${'$'}cd/cur_state" 2>/dev/null ;;
                        esac
                    fi
                done
            """.trimIndent()).submit()

            // Preserve and safely disable any legacy Lynx module (v4/v5/v6)
            // Note: Only migrate if it was an ACTUAL installed module (has module.prop).
            // Do NOT touch or create Lynx_legacy if /data/adb/modules/Lynx is just an orphan non-module folder!
            Shell.cmd("""
                if [ -d "$MODULE_DIR" ] && [ -f "$MODULE_DIR/module.prop" ] && [ ! -f "$MODULE_DIR/system/bin/lynxd" ]; then
                    mkdir -p /data/adb/modules/Lynx_legacy 2>/dev/null
                    cp -af $MODULE_DIR/* /data/adb/modules/Lynx_legacy/ 2>/dev/null
                    touch /data/adb/modules/Lynx_legacy/disable 2>/dev/null
                fi
                # Clean up any ghost non-module folders created prematurely
                if [ -d "$MODULE_DIR" ] && [ ! -f "$MODULE_DIR/module.prop" ]; then
                    rm -rf "$MODULE_DIR" 2>/dev/null
                fi
                if [ -d "/data/adb/modules/Lynx_legacy" ] && [ ! -f "/data/adb/modules/Lynx_legacy/module.prop" ]; then
                    rm -rf /data/adb/modules/Lynx_legacy 2>/dev/null
                fi
            """.trimIndent()).submit()
        } catch (_: Exception) {}
    }

    @Volatile
    private var cachedModuleInstalled: Boolean? = null

    suspend fun isModuleInstalled(): Boolean = withContext(Dispatchers.IO) {
        cachedModuleInstalled?.let { return@withContext it }
        try {
            val result = Shell.cmd("[ -d '$MODULE_DIR' ] && [ -f '$MODULE_DIR/module.prop' ] && echo 1 || echo 0").exec()
            val installed = result.out.firstOrNull()?.trim() == "1"
            cachedModuleInstalled = installed
            installed
        } catch (e: Exception) {
            false
        }
    }

    fun invalidateModuleInstalledCache() {
        cachedModuleInstalled = null
    }

    fun resetLynxdCache() {
        resolvedLynxdPath = null
        lynxdBinarySyncedThisSession = false
    }

    fun getLocalConfigPath(): String = LynxAppStateRepository.getLocalConfigPath()
    private suspend fun getActiveConfigPath(): String = LynxAppStateRepository.getActiveConfigPath()
    internal suspend fun getActiveConfigPathForFeature(): String = LynxAppStateRepository.getActiveConfigPath()
    fun writeTextToFileSafely(targetPath: String, text: String, permissions: String = "660"): Boolean =
        LynxAppStateRepository.writeTextToFileSafely(targetPath, text, permissions)

    suspend fun readKernelProfileCatalog(): com.noir.lynx.profiles.KernelProfileCatalog =
        LynxKernelProfileCatalogRepository.read()

    suspend fun saveKernelProfile(
        profile: com.noir.lynx.profiles.KernelPerformanceProfile,
        replaceBuiltIn: Boolean = false,
        replaceExistingCustom: Boolean = false,
    ): Result<com.noir.lynx.profiles.KernelProfileCatalog> =
        LynxKernelProfileCatalogRepository.save(profile, replaceBuiltIn, replaceExistingCustom)

    suspend fun deleteKernelProfile(id: String): Boolean = LynxKernelProfileCatalogRepository.delete(id)

    suspend fun duplicateKernelProfile(id: String): Result<com.noir.lynx.profiles.KernelProfileCatalog> =
        LynxKernelProfileCatalogRepository.duplicate(id)

    suspend fun restoreBuiltInKernelProfile(id: String): Boolean = LynxKernelProfileCatalogRepository.restoreBuiltIn(id)

    suspend fun setActiveKernelProfile(id: String): Boolean = LynxKernelProfileCatalogRepository.setActive(id)
    suspend fun readState(): LynxState = LynxAppStateRepository.readState()
    suspend fun writeStateKey(key: String, value: String, type: String = "str"): Boolean =
        LynxAppStateRepository.writeStateKey(key, value, type)
    suspend fun setProfile(profile: String, caller: String = "user"): Boolean = LynxAppStateRepository.setProfile(profile, caller)
    suspend fun verifyProfile(profile: String? = null): String = LynxAppStateRepository.verifyProfile(profile)
    suspend fun readProfileAuditJson(profile: String? = null): String? = LynxAppStateRepository.readProfileAuditJson(profile)

    suspend fun runMaintenance(): String = LynxMaintenanceRepository.runMaintenance()

    suspend fun exportBugReport(): String = LynxMaintenanceRepository.exportBugReport()

    suspend fun runCCleaner(): String = LynxMaintenanceRepository.runCCleaner()

    suspend fun getQuickStatus(): Map<String, String> = LynxMaintenanceRepository.getQuickStatus()

    // ----------------------------------------------------------------
    //  Lynx Kernel Manager: Telemetry & Dynamic Clusters (Dual-Mode)
    // ----------------------------------------------------------------

    /**
     * Parses standard / unified Lynx telemetry JSON snapshot into TelemetryData.
     */
    fun parseTelemetryJson(raw: String): TelemetryData? = LynxTelemetryMapper.parseTelemetryJson(raw)

    /**
     * Fetch sub-millisecond hardware telemetry snapshot.
     * Works both with Lynx module (via zero-fork RAM snapshot / lynxd) and standalone root.
     */
    suspend fun readTelemetry(): TelemetryData? = LynxTelemetryReader.readTelemetry()

    /**
     * Map TelemetryData directly to CpuCoreInfo list in-memory without shell/sysfs IO overhead.
     */
    fun mapTelemetryToCpuCores(
        tel: TelemetryData,
        currentClusters: List<CpuClusterInfo>,
        existingCores: List<CpuCoreInfo> = emptyList(),
        perCoreLoads: Map<Int, Int> = latestPerCoreLoads
    ): List<CpuCoreInfo> = LynxTelemetryMapper.mapTelemetryToCpuCores(tel, currentClusters, existingCores, perCoreLoads)

    /**
     * Map TelemetryData directly to BatteryDetails in-memory without shell/sysfs IO overhead.
     */
    fun mapTelemetryToBatteryDetails(
        tel: TelemetryData,
        existingBatt: BatteryDetails? = null,
        historySamples: List<Float> = emptyList()
    ): BatteryDetails = LynxTelemetryMapper.mapTelemetryToBatteryDetails(tel, existingBatt, historySamples)

    /**
     * Map TelemetryData directly to GpuInfo in-memory without shell/sysfs IO overhead.
     */
    fun mapTelemetryToGpuInfo(tel: TelemetryData, existingGpu: GpuInfo): GpuInfo =
        LynxTelemetryMapper.mapTelemetryToGpuInfo(tel, existingGpu, gpuLoadRingBuffer, cachedTopGraphicsProcesses)

    /**
     * Read full Native Engine status snapshot from lynxd binary.
     * Emits JSON: {"daemon":{...},"profile":{...},"runtime":{...},"health":{...}}
     */
    suspend fun readNativeStatus(): NativeEngineStatus? = LynxNativeStatusRepository.readNativeStatus()

    @Volatile
    private var resolvedLynxdPath: String? = null

    fun isLynxdAvailable(): Boolean {
        val path = getLynxdPath()
        return Shell.cmd("[ -x '$path' ]").exec().isSuccess
    }

    fun getLynxdPath(): String {
        resolvedLynxdPath?.let { return it }
        try {
            val res = Shell.cmd("""
                if [ -x '$MODULE_DIR/system/bin/lynxd' ]; then
                    echo "mod"
                elif [ -x '/data/local/tmp/lynxd' ]; then
                    echo "tmp"
                else
                    echo "none"
                fi
            """.trimIndent()).exec()
            when (res.out.firstOrNull()?.trim()) {
                "mod" -> {
                    val p = "$MODULE_DIR/system/bin/lynxd"
                    resolvedLynxdPath = p
                    return p
                }
                "tmp" -> {
                    val p = "/data/local/tmp/lynxd"
                    resolvedLynxdPath = p
                    return p
                }
            }
        } catch (_: Exception) {}
        return "/data/local/tmp/lynxd"
    }

    @Volatile
    private var lynxdBinarySyncedThisSession: Boolean = false
    private val ensureDaemonMutex = Mutex()
    @Volatile
    private var lastDaemonVerifiedElapsedMs: Long = 0L
    @Volatile
    private var lastDaemonRestartElapsedMs: Long = 0L

    internal fun isInDaemonRestartCooldown(
        lastRestartElapsedMs: Long,
        nowElapsedMs: Long,
        cooldownMs: Long = 10_000L,
    ): Boolean = lastRestartElapsedMs > 0L && (nowElapsedMs - lastRestartElapsedMs) in 0L until cooldownMs

    internal fun parseLynxdRev(versionOutput: String): Int {
        return Regex("""rev=(\d+)""").find(versionOutput)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    /**
     * Prevents an older LynxCompanion APK from silently downgrading or clobbering
     * a newer `lynxd` binary installed on disk (e.g., after flashing an updated module ZIP
     * or pushing an updated daemon binary directly).
     */
    internal fun shouldAllowBundledLynxdSync(
        diskExists: Boolean,
        diskRev: Int,
        pendingUpdateRev: Int,
        bundledRev: Int
    ): Boolean {
        if (pendingUpdateRev > bundledRev) return false
        if (!diskExists) return true
        return diskRev < bundledRev
    }

    internal fun shouldRestartRunningDaemon(
        runningExe: String?,
        runningVer: String?,
        targetPath: String,
        bundledRev: Int,
        moduleInstalled: Boolean,
    ): Boolean {
        val exe = runningExe?.trim().orEmpty()
        if (exe.contains("(deleted)", ignoreCase = true)) return true
        if (!moduleInstalled) {
            if (exe.isNotEmpty() && exe != targetPath) return true
            val runningRev = parseLynxdRev(runningVer.orEmpty())
            if (runningRev < bundledRev) return true
        }
        return false
    }

    suspend fun ensureDaemonRunning(forceVerify: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!isRootAvailable()) return@withContext false
        ensureDaemonMutex.withLock {
            try {
                // First check if a fresh binary was pushed via ADB to /data/local/tmp/lynxd_new
                val hadNewBinary = Shell.cmd("[ -f /data/local/tmp/lynxd_new ]").exec().isSuccess
                val nowBeforeProbe = android.os.SystemClock.elapsedRealtime()
                if (!forceVerify && !hadNewBinary && lynxdBinarySyncedThisSession &&
                    isInDaemonRestartCooldown(lastDaemonVerifiedElapsedMs, nowBeforeProbe, cooldownMs = 10_000L)
                ) {
                    return@withLock true
                }
                if (hadNewBinary) {
                    Shell.cmd("""
                        pkill -9 -f "lynxd daemon" 2>/dev/null
                        pkill -9 lynxd 2>/dev/null
                        if [ -d "$MODULE_DIR/system/bin" ]; then
                            rm -f "$MODULE_DIR/system/bin/lynxd" 2>/dev/null
                            cp -f /data/local/tmp/lynxd_new "$MODULE_DIR/system/bin/lynxd" 2>/dev/null
                            chmod 755 "$MODULE_DIR/system/bin/lynxd" 2>/dev/null
                        fi
                        rm -f /data/local/tmp/lynxd 2>/dev/null
                        cp -f /data/local/tmp/lynxd_new /data/local/tmp/lynxd 2>/dev/null
                        chmod 755 /data/local/tmp/lynxd 2>/dev/null
                        chcon u:object_r:system_file:s0 /data/local/tmp/lynxd 2>/dev/null
                        rm -f /data/local/tmp/lynxd_new 2>/dev/null
                        resolvedLynxdPath = null
                    """.trimIndent()).exec()
                    lynxdBinarySyncedThisSession = true
                    lastDaemonRestartElapsedMs = android.os.SystemClock.elapsedRealtime()
                }

                // Sync embedded asset to storage only if missing or strictly upgrading an older binary
                if (!lynxdBinarySyncedThisSession) {
                    lynxdBinarySyncedThisSession = true
                    try {
                        val probeRes = Shell.cmd("""
                            MOD_BIN="$MODULE_DIR/system/bin/lynxd"
                            UPD_BIN="/data/adb/modules_update/Lynx/system/bin/lynxd"
                            TMP_BIN="/data/local/tmp/lynxd"
                            if [ -x "${'$'}MOD_BIN" ]; then
                                echo "MOD_EXISTS=1"
                                echo "MOD_VER=${'$'}("${'$'}MOD_BIN" --version 2>/dev/null || true)"
                            else
                                echo "MOD_EXISTS=0"
                            fi
                            if [ -x "${'$'}UPD_BIN" ]; then
                                echo "UPD_VER=${'$'}("${'$'}UPD_BIN" --version 2>/dev/null || true)"
                            fi
                            if [ -x "${'$'}TMP_BIN" ]; then
                                echo "TMP_EXISTS=1"
                                echo "TMP_VER=${'$'}("${'$'}TMP_BIN" --version 2>/dev/null || true)"
                            else
                                echo "TMP_EXISTS=0"
                            fi
                        """.trimIndent()).exec().out

                        val modExists = probeRes.any { it.trim() == "MOD_EXISTS=1" }
                        val modVerLine = probeRes.firstOrNull { it.startsWith("MOD_VER=") }?.substringAfter("MOD_VER=") ?: ""
                        val updVerLine = probeRes.firstOrNull { it.startsWith("UPD_VER=") }?.substringAfter("UPD_VER=") ?: ""
                        val tmpExists = probeRes.any { it.trim() == "TMP_EXISTS=1" }
                        val tmpVerLine = probeRes.firstOrNull { it.startsWith("TMP_VER=") }?.substringAfter("TMP_VER=") ?: ""

                        val diskRev = parseLynxdRev(modVerLine)
                        val pendingUpdateRev = parseLynxdRev(updVerLine)
                        val tmpRev = parseLynxdRev(tmpVerLine)
                        val bundledRev = com.noir.lynx.BuildConfig.BUNDLED_LYNXD_REV

                        val syncModuleBin = shouldAllowBundledLynxdSync(modExists, diskRev, pendingUpdateRev, bundledRev)
                        val syncTmpBin = (shouldAllowBundledLynxdSync(tmpExists, tmpRev, pendingUpdateRev, bundledRev) ||
                            (!modExists && tmpRev == bundledRev && pendingUpdateRev <= bundledRev)) &&
                            (!modExists || diskRev <= bundledRev)

                        if (!syncModuleBin && modExists) {
                            Log.i(TAG, "Preserving existing lynxd (diskRev=$diskRev, pendingRev=$pendingUpdateRev, bundledRev=$bundledRev)")
                            if (diskRev > bundledRev && (!tmpExists || tmpRev < diskRev)) {
                                Shell.cmd("""
                                    cp -f "$MODULE_DIR/system/bin/lynxd" /data/local/tmp/lynxd.tmp 2>/dev/null && \
                                        chmod 755 /data/local/tmp/lynxd.tmp 2>/dev/null && \
                                        chcon u:object_r:system_file:s0 /data/local/tmp/lynxd.tmp 2>/dev/null && \
                                        mv -f /data/local/tmp/lynxd.tmp /data/local/tmp/lynxd 2>/dev/null
                                """.trimIndent()).exec()
                                resolvedLynxdPath = null
                            }
                        }

                        if (syncModuleBin || syncTmpBin) {
                            val ctx = appContext ?: com.noir.lynx.LynxApp.instance
                            ctx.assets.open("bin/lynxd").use { input ->
                                val tmpAppFile = File(ctx.cacheDir, "lynxd_tmp")
                                tmpAppFile.outputStream().use { out -> input.copyTo(out) }
                                tmpAppFile.setReadable(true, false)
                                tmpAppFile.setExecutable(true, false)
                                val modUpdateCmd = if (syncModuleBin) {
                                    """
                                    if [ -d "$MODULE_DIR/system/bin" ]; then
                                        if ! cmp -s '${tmpAppFile.absolutePath}' '$MODULE_DIR/system/bin/lynxd' 2>/dev/null; then
                                            pkill -9 -f "[l]ynxd daemon" 2>/dev/null
                                            pkill -9 lynxd 2>/dev/null
                                            cp -f '${tmpAppFile.absolutePath}' '$MODULE_DIR/system/bin/lynxd.tmp' 2>/dev/null && \
                                                chmod 755 '$MODULE_DIR/system/bin/lynxd.tmp' 2>/dev/null && \
                                                mv -f '$MODULE_DIR/system/bin/lynxd.tmp' '$MODULE_DIR/system/bin/lynxd' 2>/dev/null
                                        fi
                                    fi
                                    """.trimIndent()
                                } else ""
                                val tmpUpdateCmd = if (syncTmpBin) {
                                    """
                                    if ! cmp -s '${tmpAppFile.absolutePath}' /data/local/tmp/lynxd 2>/dev/null; then
                                        pkill -9 -f "[l]ynxd daemon" 2>/dev/null
                                        pkill -9 lynxd 2>/dev/null
                                        cp -f '${tmpAppFile.absolutePath}' /data/local/tmp/lynxd.tmp 2>/dev/null && \
                                            chmod 755 /data/local/tmp/lynxd.tmp 2>/dev/null && \
                                            chcon u:object_r:system_file:s0 /data/local/tmp/lynxd.tmp 2>/dev/null
                                        mv -f /data/local/tmp/lynxd.tmp /data/local/tmp/lynxd 2>/dev/null
                                    fi
                                    """.trimIndent()
                                } else ""
                                Shell.cmd("$modUpdateCmd\n$tmpUpdateCmd".trim()).exec()
                                tmpAppFile.delete()
                                resolvedLynxdPath = null
                                lastDaemonRestartElapsedMs = android.os.SystemClock.elapsedRealtime()
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed extracting embedded lynxd asset", e)
                    }
                }
                val targetPath = getLynxdPath()
                val bundledRev = com.noir.lynx.BuildConfig.BUNDLED_LYNXD_REV
                // Combine module check + live daemon probe into one root shell call to minimize startup latency
                val procProbe = Shell.cmd("""
                    [ -f '$MODULE_DIR/module.prop' ] && echo "MOD_INST=1" || echo "MOD_INST=0"
                    RPID=${'$'}(pgrep -f "[l]ynxd daemon run" 2>/dev/null | head -n 1)
                    if [ -n "${'$'}RPID" ]; then
                        echo "RPID=${'$'}RPID"
                        echo "REXE=${'$'}(readlink /proc/${'$'}RPID/exe 2>/dev/null || true)"
                        echo "RVER=${'$'}(cat /dev/lynxd_running_ver 2>/dev/null || true)"
                    fi
                """.trimIndent()).exec().out
                val moduleInstalled = procProbe.any { it.trim() == "MOD_INST=1" }
                val rpid = procProbe.firstOrNull { it.startsWith("RPID=") }?.substringAfter("RPID=")?.trim().orEmpty()
                val rexe = procProbe.firstOrNull { it.startsWith("REXE=") }?.substringAfter("REXE=")?.trim().orEmpty()
                val rver = procProbe.firstOrNull { it.startsWith("RVER=") }?.substringAfter("RVER=")?.trim().orEmpty()
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                val isDeletedExe = rexe.contains("(deleted)", ignoreCase = true)
                if (rpid.isNotEmpty() && shouldRestartRunningDaemon(rexe, rver, targetPath, bundledRev, moduleInstalled)) {
                    if (!hadNewBinary && !isDeletedExe && isInDaemonRestartCooldown(lastDaemonRestartElapsedMs, nowElapsed)) {
                        Log.i(TAG, "Skipping duplicate lynxd restart during cooldown (PID=$rpid, ver=$rver -> rev=$bundledRev)")
                    } else {
                        Log.i(TAG, "Restarting stale lynxd PID=$rpid (exe=$rexe, ver=$rver -> target=$targetPath rev=$bundledRev)")
                        Shell.cmd("""
                            pkill -9 -f "[l]ynxd daemon" 2>/dev/null
                            pkill -9 lynxd 2>/dev/null
                            sleep 0.2
                        """.trimIndent()).exec()
                        lastDaemonRestartElapsedMs = android.os.SystemClock.elapsedRealtime()
                    }
                }
                // Ensure daemon background runner is active (use [l] regex to avoid self-matching + setsid for session detach)
                val ok = Shell.cmd("""
                    if [ -x '$targetPath' ]; then
                        if ! pgrep -f "[l]ynxd daemon run" >/dev/null 2>&1; then
                            mkdir -p /data/adb/lynx 2>/dev/null
                            LOGF="/data/adb/lynx/lynxd.log"
                            if [ -f "${'$'}LOGF" ] && [ ${'$'}(wc -c < "${'$'}LOGF" 2>/dev/null || echo 0) -gt 1048576 ]; then
                                mv -f "${'$'}LOGF" "${'$'}LOGF.1" 2>/dev/null || true
                            fi
                            if command -v setsid >/dev/null 2>&1; then
                                PATH="/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:/system/xbin:/vendor/bin:${'$'}PATH" setsid '$targetPath' daemon run </dev/null >> "${'$'}LOGF" 2>&1 &
                            else
                                PATH="/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:/system/bin:/system/xbin:/vendor/bin:${'$'}PATH" nohup '$targetPath' daemon run </dev/null >> "${'$'}LOGF" 2>&1 &
                            fi
                        fi
                    fi
                """.trimIndent()).exec().isSuccess
                if (ok) {
                    lastDaemonVerifiedElapsedMs = android.os.SystemClock.elapsedRealtime()
                }
                ok
            } catch (e: Exception) {
                Log.w(TAG, "ensureDaemonRunning exception: ${e.message}")
                false
            }
        }
    }

    val lockedClusterBounds = java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, Long>>()
    val explicitlyUnlockedClusters = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    fun reapplyClusterLock(policyId: Int, minFreq: Long, maxFreq: Long) = LynxCpuClusterRepository.reapplyClusterLock(policyId, minFreq, maxFreq)

    suspend fun readClusters(): List<CpuClusterInfo> = LynxCpuClusterRepository.readClusters()

    suspend fun setClusterFreq(policyId: Int, minFreq: Long?, maxFreq: Long?): Boolean = LynxCpuClusterRepository.setClusterFreq(policyId, minFreq, maxFreq)

    suspend fun setClusterLock(policyId: Int, lock: Boolean, minFreq: Long? = null, maxFreq: Long? = null): Boolean = LynxCpuClusterRepository.setClusterLock(policyId, lock, minFreq, maxFreq)

    suspend fun setClusterGov(policyId: Int, gov: String): Boolean = LynxCpuClusterRepository.setClusterGov(policyId, gov)

    suspend fun applyCpuBatchProfile(params: CpuBatchProfileParams, context: Context? = null): Boolean = LynxCpuClusterRepository.applyCpuBatchProfile(params, context)

    suspend fun probeCpuSysfsNodes(clusters: List<CpuClusterInfo>, isQcomPlatform: Boolean): List<CpuSysfsNodeProbe> =
        LynxCpuClusterRepository.probeCpuSysfsNodes(clusters, isQcomPlatform)
    internal val gpuLoadRingBuffer = mutableListOf<Int>()
    internal var cachedTopGraphicsProcesses: List<GpuProcessInfo> = emptyList()
    internal var lastTopGraphicsScanMs = 0L

    suspend fun readTopGraphicsProcesses(force: Boolean = false): List<GpuProcessInfo> = LynxGpuTelemetryRepository.readTopGraphicsProcesses(force)
    suspend fun readGpuInfo(): GpuInfo = LynxGpuTelemetryRepository.readGpuInfo()
    suspend fun writeGpuFeature(nodePath: String, value: String): WriteResult = LynxGpuControlRepository.writeGpuFeature(nodePath, value)
    suspend fun setGpuBoostLevel(level: Int): Boolean = LynxGpuControlRepository.setGpuBoostLevel(level)
    suspend fun setGpuFreq(minHz: Long?, maxHz: Long?): Boolean = LynxGpuControlRepository.setGpuFreq(minHz, maxHz)
    suspend fun setGpuGovernor(governor: String): Boolean = LynxGpuControlRepository.setGpuGovernor(governor)
    suspend fun setGpuThermalBypass(enabled: Boolean): Boolean = LynxGpuControlRepository.setGpuThermalBypass(enabled)
    suspend fun setGpuBusAlwaysOn(enabled: Boolean): Boolean = LynxGpuControlRepository.setGpuBusAlwaysOn(enabled)
    suspend fun setGpuFramePacing(enabled: Boolean): Boolean = LynxGpuControlRepository.setGpuFramePacing(enabled)
    suspend fun setGpuIdleTimer(ms: Int): Boolean = LynxGpuControlRepository.setGpuIdleTimer(ms)
    suspend fun setMaliDvfsMargin(margin: Int): Boolean = LynxGpuControlRepository.setMaliDvfsMargin(margin)
    suspend fun setAdrenoPwrLevel(pwrLevel: Int): Boolean = LynxGpuControlRepository.setAdrenoPwrLevel(pwrLevel)
    suspend fun setAdrenoTzTargetLoad(targetLoad: Int): Boolean = LynxGpuControlRepository.setAdrenoTzTargetLoad(targetLoad)
    suspend fun setAdrenoForceRail(enabled: Boolean): Boolean = LynxGpuControlRepository.setAdrenoForceRail(enabled)
    suspend fun setFpsgoUltraRescue(enabled: Boolean): Boolean = LynxGpuControlRepository.setFpsgoUltraRescue(enabled)
    suspend fun setMaliCoreMask(unmaskAll: Boolean): Boolean = LynxGpuControlRepository.setMaliCoreMask(unmaskAll)
    suspend fun setMaliPowerPolicy(policy: String): Boolean = LynxGpuControlRepository.setMaliPowerPolicy(policy)
    suspend fun setGpuPowerPolicy(policy: String): Boolean = LynxGpuControlRepository.setGpuPowerPolicy(policy)
    suspend fun setSurfaceFlingerLatchUnsignaled(enabled: Boolean): Boolean = LynxGpuControlRepository.setSurfaceFlingerLatchUnsignaled(enabled)
    suspend fun setSurfaceFlingerDisableBackpressure(enabled: Boolean): Boolean = LynxGpuControlRepository.setSurfaceFlingerDisableBackpressure(enabled)
    suspend fun setGlBackpressure(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setGlBackpressure(enabled)
    suspend fun setTextureCacheSize(mb: Int): Boolean = LynxGpuControlRepository.setTextureCacheSize(mb)
    suspend fun setAsyncShaderPipeline(enabled: Boolean): Boolean = LynxGpuControlRepository.setAsyncShaderPipeline(enabled)
    suspend fun setPureHwVsync(enabled: Boolean): Boolean = LynxGpuControlRepository.setPureHwVsync(enabled)
    suspend fun setEglMultifileBlobCache(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setEglMultifileBlobCache(enabled)
    suspend fun setHwuiHintManager(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setHwuiHintManager(enabled)
    suspend fun setHwuiSkipEmptyDamage(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setHwuiSkipEmptyDamage(enabled)
    suspend fun setDisplayRenderScale(preset: String): Boolean = LynxGpuControlRepository.setDisplayRenderScale(preset)
    suspend fun readNativeResolution(): Triple<String, String, Int> = LynxGpuControlRepository.readNativeResolution()
    suspend fun applyGpuProfile(profile: String, gpu: GpuInfo): Boolean = LynxGpuControlRepository.applyGpuProfile(profile, gpu)
    suspend fun readKsmStats(forceRefresh: Boolean = false): KsmStats = LynxSystemTuningRepository.readKsmStats(forceRefresh)

    suspend fun setKsmEnabled(enabled: Boolean): Boolean = LynxSystemTuningRepository.setKsmEnabled(enabled)

    suspend fun setKsmTunables(pagesToScan: Int, sleepMs: Int): Boolean = LynxSystemTuningRepository.setKsmTunables(pagesToScan, sleepMs)

    suspend fun readIoDevices(forceRefresh: Boolean = false): List<IoDeviceInfo> = LynxSystemTuningRepository.readIoDevices(forceRefresh)

    suspend fun readStorageVolumes(forceRefresh: Boolean = false): List<StorageVolumeInfo> = LynxSystemTuningRepository.readStorageVolumes(forceRefresh)

    suspend fun setIoScheduler(device: String, scheduler: String): Boolean = LynxSystemTuningRepository.setIoScheduler(device, scheduler)

    suspend fun setReadAheadKb(device: String, kb: Int): Boolean = LynxSystemTuningRepository.setReadAheadKb(device, kb)

    suspend fun setIoQueueTunable(device: String, key: String, value: Int): Boolean = LynxSystemTuningRepository.setIoQueueTunable(device, key, value)

    suspend fun tuneBlockGroup(groupOrTarget: String, memberDevices: List<String>, param: String, value: String): Pair<Boolean, Int> =
        LynxSystemTuningRepository.tuneBlockGroup(groupOrTarget, memberDevices, param, value)

    suspend fun applyBlockGroupPreset(groupId: String, devices: List<IoDeviceInfo>, preset: String): Pair<Boolean, Int> =
        LynxSystemTuningRepository.applyBlockGroupPreset(groupId, devices, preset)

    suspend fun setMountXOverride(unlock: Boolean): Boolean = LynxSystemTuningRepository.setMountXOverride(unlock)

    suspend fun readAvailableTcpAlgorithms(): List<String> = LynxSystemTuningRepository.readAvailableTcpAlgorithms()

    suspend fun readCurrentTcpCongestion(): String = LynxSystemTuningRepository.readCurrentTcpCongestion()

    suspend fun setTcpCongestion(algorithm: String): Boolean = LynxSystemTuningRepository.setTcpCongestion(algorithm)

    suspend fun readGovernorTunables(policyId: Int, governor: String): List<GovernorTunable> = LynxSystemTuningRepository.readGovernorTunables(policyId, governor)

    suspend fun setGovernorTunable(policyId: Int, governor: String, key: String, value: String): Boolean = LynxSystemTuningRepository.setGovernorTunable(policyId, governor, key, value)

    suspend fun applyGovernorPreset(preset: String, policyId: Int? = null): Boolean = LynxSystemTuningRepository.applyGovernorPreset(preset, policyId)

    suspend fun setSchedutilRateLimits(policyId: Int?, upRateUs: Long, downRateUs: Long): Boolean =
        LynxSystemTuningRepository.setSchedutilRateLimits(policyId, upRateUs, downRateUs)

    suspend fun applyLmkPreset(preset: String): Boolean = LynxSystemTuningRepository.applyLmkPreset(preset)

    suspend fun backupBoot(): String = LynxKernelPackageRepository.backupBoot()

    suspend fun listBackups(): List<BootBackupInfo> = LynxKernelPackageRepository.listBackups()

    suspend fun restoreBoot(backupPath: String): String = LynxKernelPackageRepository.restoreBoot(backupPath)

    suspend fun flashKernel(zipPath: String): String = LynxKernelPackageRepository.flashKernel(zipPath)

    suspend fun installLynxModule(zipPath: String = ""): String = LynxKernelPackageRepository.installLynxModule(zipPath)

    // ----------------------------------------------------------------
    //  Phase 2: Game Mode & Per-App Profiles (applist_perf)
    // ----------------------------------------------------------------

    @Volatile
    private var cachedApplistPerfPath: String? = null

    private fun getApplistPerfPath(): String {
        cachedApplistPerfPath?.let { return it }
        val path = if (Shell.cmd("[ -f '$MODULE_DIR/core/applist_perf.txt' ]").exec().isSuccess) {
            "$MODULE_DIR/core/applist_perf.txt"
        } else {
            "/data/adb/lynx/applist_perf.txt"
        }
        cachedApplistPerfPath = path
        return path
    }

    suspend fun readApplistPerf(): List<String> = LynxAppProfileRulesRepository.readApplistPerf()

    suspend fun addAppToPerf(pkg: String): Boolean = LynxAppProfileRulesRepository.addAppToPerf(pkg)

    suspend fun removeAppFromPerf(pkg: String): Boolean = LynxAppProfileRulesRepository.removeAppFromPerf(pkg)

    suspend fun readInstalledApps(): List<String> = LynxAppProfileRulesRepository.readInstalledApps()

    // ----------------------------------------------------------------
    //  Phase 2: Wakelock & Deep Sleep Monitor (Universal Kernel Wake Guard)
    // ----------------------------------------------------------------

    suspend fun readTopWakelocks(): List<WakelockItem> = LynxWakelockRepository.readTopWakelocks()

    suspend fun readWakelocks(): List<String> = LynxWakelockRepository.readWakelocks()

    // ----------------------------------------------------------------
    //  Phase 2: Battery Stop-At-% (Boeffla charge level)
    // ----------------------------------------------------------------

    suspend fun setMaxBatteryPercent(percent: Int): Boolean = chargingRepository.setMaxBatteryPercent(percent)

    suspend fun setAutoCutEnabled(enabled: Boolean): Boolean = chargingRepository.setAutoCutEnabled(enabled)

    suspend fun setChargingMode(mode: String, customMa: Int = 2000): Boolean = chargingRepository.setChargingMode(mode, customMa)

    suspend fun applyChargingMode(
        bypass: Boolean,
        extremeCharging: Boolean,
        limitMa: Int = 6000,
        highTargetPercent: Int = 90,
        lockoutBypass: Boolean = true,
        tempGuard: Boolean = true,
        maxBatteryPercent: Int = 80,
        isUnconstrainedMaxHw: Boolean = false,
        isLaptopPort: Boolean = false
    ): Boolean = chargingRepository.applyChargingMode(
        bypass = bypass,
        extremeCharging = extremeCharging,
        limitMa = limitMa,
        highTargetPercent = highTargetPercent,
        lockoutBypass = lockoutBypass,
        tempGuard = tempGuard,
        maxBatteryPercent = maxBatteryPercent,
        isUnconstrainedMaxHw = isUnconstrainedMaxHw,
        isLaptopPort = isLaptopPort
    )

    suspend fun applyMasterFastCharging(
        enabled: Boolean,
        targetMa: Int = 6000,
        isUnconstrainedMaxHw: Boolean = false,
        lockoutBypass: Boolean = true,
        highTargetPercent: Int = 100,
        isLaptopPort: Boolean = false
    ): Boolean = chargingRepository.applyMasterFastCharging(
        enabled = enabled,
        targetMa = targetMa,
        isUnconstrainedMaxHw = isUnconstrainedMaxHw,
        lockoutBypass = lockoutBypass,
        highTargetPercent = highTargetPercent,
        isLaptopPort = isLaptopPort
    )

    suspend fun forceMaxSuperCharge(): Boolean = chargingRepository.forceMaxSuperCharge()

    suspend fun reapplyExtremeChargingLock(): Boolean = chargingRepository.reapplyExtremeChargingLock()

    suspend fun handlePowerDisconnected(): Boolean = chargingRepository.handlePowerDisconnected()

    suspend fun applySavedChargingConfig(): Boolean = chargingRepository.applySavedChargingConfig()

    suspend fun setExtremeCharging(enabled: Boolean): Boolean = chargingRepository.setExtremeCharging(enabled)

    suspend fun setHighCurrentTarget(percent: Int): Boolean = chargingRepository.setHighCurrentTarget(percent)

    suspend fun setEmergencyTempGuard(enabled: Boolean): Boolean = chargingRepository.setEmergencyTempGuard(enabled)

    suspend fun setThermalLockoutBypass(enabled: Boolean): Boolean = chargingRepository.setThermalLockoutBypass(enabled)

    suspend fun setSmartTapering(enabled: Boolean): Boolean = chargingRepository.setSmartTapering(enabled)

    // ----------------------------------------------------------------
    //  Modern M3 & Multi-SoC Flexibility
    // ----------------------------------------------------------------

    suspend fun scanKernelCapabilities(): KernelCapabilityReport = LynxKernelCapabilityRepository.scanKernelCapabilities()

    suspend fun readDisplayRefreshRate(): Int = LynxDisplayRepository.readDisplayRefreshRate()
    suspend fun readIsAutoRefreshRate(): Boolean = LynxDisplayRepository.readIsAutoRefreshRate()
    suspend fun setDisplayRefreshRate(hz: Int, isAuto: Boolean = false, persistConfig: Boolean = true): Boolean = LynxDisplayRepository.setDisplayRefreshRate(hz, isAuto, persistConfig)
    suspend fun readGraphicsCapabilities(): com.noir.lynx.hardware.GraphicsCapabilities = LynxDisplayRepository.readGraphicsCapabilities()
    suspend fun readDisplayPipeline(): com.noir.lynx.display.DisplayPipelineInfo = LynxDisplayRepository.readDisplayPipeline()
    suspend fun startLabRecording(pkg: String, scope: kotlinx.coroutines.CoroutineScope) = LynxDisplayRepository.startLabRecording(pkg, scope)
    suspend fun stopLabRecording(context: android.content.Context, targetHz: Int): com.noir.lynx.lab.FrameSessionReport = LynxDisplayRepository.stopLabRecording(context, targetHz)
    suspend fun listLabSessions(context: android.content.Context): List<com.noir.lynx.lab.FrameSessionReport> = LynxDisplayRepository.listLabSessions(context)
    suspend fun exportLabSession(context: android.content.Context, report: com.noir.lynx.lab.FrameSessionReport): String? = LynxDisplayRepository.exportLabSession(context, report)
    suspend fun readGraphicsHwuiInfo(): GraphicsHwuiInfo = LynxGraphicsEngineRepository.readGraphicsHwuiInfo()
    suspend fun setUpdatableGameDriver(mode: String): Boolean = LynxGraphicsEngineRepository.setUpdatableGameDriver(mode)
    suspend fun setHwuiRenderer(backend: String): Boolean = LynxGraphicsEngineRepository.setHwuiRenderer(backend)
    suspend fun readPerAppGraphicsRules(context: Context): List<PerAppGraphicsRule> = LynxGraphicsEngineRepository.readPerAppGraphicsRules(context)
    suspend fun savePerAppGraphicsRule(rule: PerAppGraphicsRule, context: Context): Boolean = LynxGraphicsEngineRepository.savePerAppGraphicsRule(rule, context)
    suspend fun deletePerAppGraphicsRule(packageName: String, context: Context): Boolean = LynxGraphicsEngineRepository.deletePerAppGraphicsRule(packageName, context)
    suspend fun setSurfaceFlingerLatch(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setSurfaceFlingerLatch(enabled)
    suspend fun setForceMsaa(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setForceMsaa(enabled)
    suspend fun setOemThrottlerShield(oemThrottler: String, disable: Boolean): Boolean = LynxGraphicsEngineRepository.setOemThrottlerShield(oemThrottler, disable)
    suspend fun setDcDimming(enabled: Boolean): Boolean = LynxGraphicsEngineRepository.setDcDimming(enabled)
    suspend fun setForcedFpsUnlocker(hz: Int): Boolean = LynxDisplayRepository.setForcedFpsUnlocker(hz)
    suspend fun readForcedFpsUnlocker(): Int = LynxDisplayRepository.readForcedFpsUnlocker()
    suspend fun readSocOverride(): String = LynxSystemTuningRepository.readSocOverride()

    suspend fun setSocOverride(soc: String): Boolean = LynxSystemTuningRepository.setSocOverride(soc)

    suspend fun readZramCompAlgorithms(): Pair<String, List<String>> = LynxSystemTuningRepository.readZramCompAlgorithms()

    suspend fun setZramCompAlgorithm(algo: String, zramSizeMb: Int): Boolean = LynxSystemTuningRepository.setZramCompAlgorithm(algo, zramSizeMb)

    suspend fun applyZramConfiguration(algo: String, zramSizeMb: Int): ZramApplyResult = LynxSystemTuningRepository.applyZramConfiguration(algo, zramSizeMb)

    suspend fun readSupportedRefreshRates(): List<Int> = LynxDisplayRepository.readSupportedRefreshRates()

    suspend fun readDisplayCapabilityInfo(): DisplayCapabilityInfo = LynxDisplayRepository.readDisplayCapabilityInfo()

    // ----------------------------------------------------------------
    //  Dynamic Hardware Thermal Zones Discovery
    // ----------------------------------------------------------------

    suspend fun readThermalZones(): List<ThermalZoneInfo> = LynxThermalControlRepository.readThermalZones()
    fun getLastKnownThermalZones(): List<ThermalZoneInfo> = LynxThermalControlRepository.getLastKnownThermalZones()

    // ----------------------------------------------------------------
    //  Custom Sysfs Rules & Boot Script Editor (custom_rules.sh)
    // ----------------------------------------------------------------

    suspend fun readCustomRules(): String = LynxCustomScriptRepository.readCustomRules()

    suspend fun saveCustomRules(script: String): Boolean = LynxCustomScriptRepository.saveCustomRules(script)

    suspend fun executeCustomRules(): String = LynxCustomScriptRepository.executeCustomRules()

    // ----------------------------------------------------------------
    //  Friendly App Resolver (Native Label + Package Name)
    // ----------------------------------------------------------------

    suspend fun readInstalledAppInfos(): List<AppInfo> = LynxAppProfileRulesRepository.readInstalledAppInfos()

    // ----------------------------------------------------------------
    //  VM Cache & Dirty Ratio Tuning
    // ----------------------------------------------------------------

    suspend fun cleanRam(): RamReclaimResult = LynxVmTuningRepository.cleanRam()
    suspend fun flushZramToRam(onProgress: ((ZramFlushProgress) -> Unit)? = null): ZramFlushResult =
        LynxVmTuningRepository.flushZramToRam(onProgress)
    suspend fun stopFlushZramToRam(): Boolean = LynxVmTuningRepository.stopFlushZramToRam()
    suspend fun dropCaches(): Boolean = LynxVmTuningRepository.dropCaches()
    suspend fun readDirtyRatio(): Int = LynxVmTuningRepository.readDirtyRatio()
    suspend fun setDirtyRatio(ratio: Int): Boolean = LynxVmTuningRepository.setDirtyRatio(ratio)
    suspend fun readVfsCachePressure(): Int = LynxVmTuningRepository.readVfsCachePressure()
    suspend fun setVfsCachePressure(pressure: Int): Boolean = LynxVmTuningRepository.setVfsCachePressure(pressure)
    suspend fun readDirtyBackgroundRatio(): Int = LynxVmTuningRepository.readDirtyBackgroundRatio()
    suspend fun setDirtyBackgroundRatio(ratio: Int): Boolean = LynxVmTuningRepository.setDirtyBackgroundRatio(ratio)
    suspend fun readDirtyExpireCentisecs(): Int = LynxVmTuningRepository.readDirtyExpireCentisecs()
    suspend fun setDirtyExpireCentisecs(cs: Int): Boolean = LynxVmTuningRepository.setDirtyExpireCentisecs(cs)
    suspend fun readDirtyWritebackCentisecs(): Int = LynxVmTuningRepository.readDirtyWritebackCentisecs()
    suspend fun setDirtyWritebackCentisecs(cs: Int): Boolean = LynxVmTuningRepository.setDirtyWritebackCentisecs(cs)
    suspend fun readVmStatInterval(): Int = LynxVmTuningRepository.readVmStatInterval()
    suspend fun setVmStatInterval(interval: Int): Boolean = LynxVmTuningRepository.setVmStatInterval(interval)
    suspend fun readVirtualMemoryAdvancedConfig(forceRefresh: Boolean = false): VirtualMemoryAdvancedConfig = LynxVmTuningRepository.readVirtualMemoryAdvancedConfig(forceRefresh)
    suspend fun applyVmPreset(preset: String): Boolean = LynxVmTuningRepository.applyVmPreset(preset)
    suspend fun setMglruEnabled(enabled: Boolean): Boolean = LynxVmTuningRepository.setMglruEnabled(enabled)
    suspend fun setMglruMinTtlMs(ttlMs: Int): Boolean = LynxVmTuningRepository.setMglruMinTtlMs(ttlMs)
    suspend fun setPageCluster(cluster: Int): Boolean = LynxVmTuningRepository.setPageCluster(cluster)
    suspend fun setSwappinessUnified(value: Int): Boolean = LynxVmTuningRepository.setSwappinessUnified(value)
    suspend fun setCustomLmkMinfreeMb(tiersMb: List<Int>): Boolean = LynxMemoryTuningRepository.setCustomLmkMinfreeMb(tiersMb)
    suspend fun readWakelockBlockerInfo(): WakelockBlockerInfo = LynxWakelockRepository.readWakelockBlockerInfo()

    suspend fun setWakelockBlocked(name: String, blocked: Boolean): Boolean = LynxWakelockRepository.setWakelockBlocked(name, blocked)

    suspend fun toggleAggressiveDoze(enabled: Boolean): Boolean = LynxWakelockRepository.toggleAggressiveDoze(enabled)

    // ----------------------------------------------------------------
    //  SELinux & Kernel Printk Mode
    // ----------------------------------------------------------------

    suspend fun readSelinuxMode(): String = LynxSystemControlRepository.readSelinuxMode()

    suspend fun setSelinuxMode(enforcing: Boolean): Boolean = LynxSystemControlRepository.setSelinuxMode(enforcing)

    suspend fun readPrintkSilent(): Boolean = LynxSystemControlRepository.readPrintkSilent()

    suspend fun setPrintkSilent(silent: Boolean): Boolean = LynxSystemControlRepository.setPrintkSilent(silent)

    suspend fun readSystemFrameworkSummary(): SystemFrameworkSummary = LynxSystemControlRepository.readSystemFrameworkSummary()
    suspend fun readAnimationScale(): Float = LynxSystemControlRepository.readAnimationScale()
    suspend fun applyAnimationScale(scale: Float): Boolean = LynxSystemControlRepository.applyAnimationScale(scale)
    suspend fun readDisableWindowBlurs(): Boolean = LynxSystemControlRepository.readDisableWindowBlurs()
    suspend fun applyDisableWindowBlurs(disabled: Boolean): Boolean = LynxSystemControlRepository.applyDisableWindowBlurs(disabled)
    suspend fun readDisablePhantomProcesses(): Boolean = LynxSystemControlRepository.readDisablePhantomProcesses()
    suspend fun applyDisablePhantomProcesses(disabled: Boolean): Boolean = LynxSystemControlRepository.applyDisablePhantomProcesses(disabled)
    suspend fun readQemuMainkeys(): Boolean = LynxSystemControlRepository.readQemuMainkeys()
    suspend fun applyQemuMainkeys(showNavbar: Boolean): Boolean = LynxSystemControlRepository.applyQemuMainkeys(showNavbar)
    suspend fun executeArtSpeedProfileDexopt(): Pair<Boolean, String> = LynxSystemControlRepository.executeArtSpeedProfileDexopt()
    suspend fun triggerDozeDeepSleep(): Pair<Boolean, String> = LynxSystemControlRepository.triggerDozeDeepSleep()
    suspend fun restoreDozeTimer(): Pair<Boolean, String> = LynxSystemControlRepository.restoreDozeTimer()

    suspend fun readNetworkEngineInfo(): NetworkEngineInfo = LynxSystemControlRepository.readNetworkEngineInfo()
    suspend fun applyNetworkFeature(key: String, enabled: Boolean): NetworkFeatureResult =
        LynxSystemControlRepository.applyNetworkFeature(key, enabled)
    suspend fun applyNetworkPreset(preset: String): NetworkFeatureResult =
        LynxSystemControlRepository.applyNetworkPreset(preset)
    suspend fun setNetworkQdisc(qdisc: String): NetworkFeatureResult =
        LynxSystemControlRepository.setNetworkQdisc(qdisc)
    suspend fun benchmarkDnsLatency(hosts: List<String>): Map<String, Float> =
        LynxSystemControlRepository.benchmarkDnsLatency(hosts)
    suspend fun applyWifiPingStabilizer(enabled: Boolean): Boolean = LynxSystemControlRepository.applyWifiPingStabilizer(enabled)
    suspend fun applyAntiJitterScan(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAntiJitterScan(enabled)
    suspend fun applyFqCodel(enabled: Boolean): Boolean = LynxSystemControlRepository.applyFqCodel(enabled)
    suspend fun applyTcpBuffers16m(enabled: Boolean): Boolean = LynxSystemControlRepository.applyTcpBuffers16m(enabled)
    suspend fun applyTcpFastOpen(enabled: Boolean): Boolean = LynxSystemControlRepository.applyTcpFastOpen(enabled)
    suspend fun applyMtkHardwareAggregation(enabled: Boolean): Boolean = LynxSystemControlRepository.applyMtkHardwareAggregation(enabled)
    suspend fun readWifiTelemetry(includePing: Boolean = true): WifiTelemetryInfo =
        LynxSystemControlRepository.readWifiTelemetry(includePing)
    suspend fun readPrivateDns(): Pair<String, String> = LynxSystemControlRepository.readPrivateDns()
    suspend fun applyPrivateDns(mode: String, specifier: String): Boolean = LynxSystemControlRepository.applyPrivateDns(mode, specifier)

    suspend fun readAudioTelemetry(): AudioTelemetryInfo = LynxSystemControlRepository.readAudioTelemetry()
    suspend fun applyAudioMmap(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioMmap(enabled)
    suspend fun applyAudioDeepBufferBypass(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioDeepBufferBypass(enabled)
    suspend fun applyAudioDirectDacOffload(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioDirectDacOffload(enabled)
    suspend fun applyAudioBtCrackleGuard(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioBtCrackleGuard(enabled)
    suspend fun applyAudioA2dpHwOffloadDisabled(disabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioA2dpHwOffloadDisabled(disabled)
    suspend fun applyAudioSystemBtAudioHal(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioSystemBtAudioHal(enabled)
    suspend fun applyAudioDisableAbsoluteVolume(disabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioDisableAbsoluteVolume(disabled)
    suspend fun applyAudioLdacQualityMode(mode: String): Boolean = LynxSystemControlRepository.applyAudioLdacQualityMode(mode)
    suspend fun applyAudioSbcDualChannelHd(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioSbcDualChannelHd(enabled)
    suspend fun applyAudioAvrcpVersion(version: String): Boolean = LynxSystemControlRepository.applyAudioAvrcpVersion(version)
    suspend fun applyAudioDisableUsbRouting(disabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioDisableUsbRouting(disabled)
    suspend fun applyAudioPhhDisableEffects(disabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioPhhDisableEffects(disabled)
    suspend fun applyAudioPhhCafPolicy(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioPhhCafPolicy(enabled)
    suspend fun applyAudioPhhDisableVolumeListener(disabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioPhhDisableVolumeListener(disabled)
    suspend fun applyAudioPhhVoiceCallRouteFix(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioPhhVoiceCallRouteFix(enabled)
    suspend fun applyAudioVendorBesLoudness(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioVendorBesLoudness(enabled)
    suspend fun applyAudioHiresResampler24Bit(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioHiresResampler24Bit(enabled)
    suspend fun applyAudioCodecIdlePopGuard(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioCodecIdlePopGuard(enabled)
    suspend fun applyAudioSpatializerBoost(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioSpatializerBoost(enabled)
    suspend fun applyAudioAptxAdaptiveLowLatency(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioAptxAdaptiveLowLatency(enabled)
    suspend fun applyAudioLeAudioLc3(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioLeAudioLc3(enabled)
    suspend fun applyAudioBtHfpHdVoiceNrecBypass(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioBtHfpHdVoiceNrecBypass(enabled)
    suspend fun applyAudioPhhIncomingCallBinder(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioPhhIncomingCallBinder(enabled)
    suspend fun applyAudioQcomFluenceBypass(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioQcomFluenceBypass(enabled)
    suspend fun applyAudioFineVolumeSteps30(enabled: Boolean): Boolean = LynxSystemControlRepository.applyAudioFineVolumeSteps30(enabled)
    suspend fun reloadAudioServerAndHal(): Boolean = LynxSystemControlRepository.reloadAudioServerAndHal()
    suspend fun restoreAudioOemBaseline(): Boolean = LynxSystemControlRepository.restoreAudioOemBaseline()

    suspend fun readAdbKeepAliveConfig(): Pair<Boolean, Int> = LynxSystemControlRepository.readAdbKeepAliveConfig()

    suspend fun setAdbKeepAlive(enabled: Boolean, port: Int): Boolean = LynxSystemControlRepository.setAdbKeepAlive(enabled, port)

    suspend fun setAdbPort(port: Int): Boolean = LynxSystemControlRepository.setAdbPort(port)

    suspend fun getAdbStatus(): String = LynxSystemControlRepository.getAdbStatus()

    suspend fun applyJoyoseNeutralizer(enabled: Boolean): Boolean = LynxSystemControlRepository.applyJoyoseNeutralizer(enabled)

    suspend fun applyThermalBypass(enabled: Boolean): Boolean = LynxThermalControlRepository.applyThermalBypass(enabled)
    suspend fun applyThermalMode(mode: String, customTempLimit: Int = 52): Boolean = LynxThermalControlRepository.applyThermalMode(mode, customTempLimit)
    suspend fun applyCustomTempLimitLive(tempC: Int): Boolean = LynxThermalControlRepository.applyCustomTempLimitLive(tempC)
    suspend fun applyOverclock(enabled: Boolean): Boolean = LynxThermalControlRepository.applyOverclock(enabled)
    internal var prevCpuStats: Map<String, Pair<Long, Long>> = emptyMap()
    @Volatile
    var latestTotalCpuLoadPercent: Int = 0
        internal set
    @Volatile
    var latestPerCoreLoads: Map<Int, Int> = emptyMap()
        internal set
    internal val cpuStatLock = Any()
    @Volatile
    var latestStreamSnapshot: CpuMonitorSnapshot? = null
        internal set
    suspend fun sampleCpuStatLoads(): Pair<Int, Map<Int, Int>> = LynxCpuTelemetryRepository.sampleCpuStatLoads()
    suspend fun readCpuStatLoads(): Pair<Int, Map<Int, Int>> = LynxCpuTelemetryRepository.readCpuStatLoads()
    fun getTotalCpuCores(): Int = LynxCpuTelemetryRepository.getTotalCpuCores()
    fun streamCpuMonitor(totalCores: Int = getTotalCpuCores().coerceAtLeast(1)): Flow<CpuMonitorSnapshot> = LynxCpuTelemetryRepository.streamCpuMonitor(totalCores)
    fun getCachedTopProcesses(): List<CpuProcessInfo> = LynxCpuTelemetryRepository.getCachedTopProcesses()
    suspend fun readTopCpuProcesses(): List<CpuProcessInfo> = LynxCpuTelemetryRepository.readTopCpuProcesses()
    suspend fun getSocPlatformName(): String = LynxCpuTelemetryRepository.getSocPlatformName()
    fun getSocTopology(clusters: List<CpuClusterInfo>, totalCores: Int = 8): String = LynxCpuTelemetryRepository.getSocTopology(clusters, totalCores)
    suspend fun readCpuSiliconTopologyDetails(clusters: List<CpuClusterInfo>): CpuSiliconTopologyDetails = LynxCpuTelemetryRepository.readCpuSiliconTopologyDetails(clusters)
    suspend fun readCpuCores(): List<CpuCoreInfo> = LynxCpuCoreRepository.readCpuCores()
    suspend fun setCpuCoreOnline(coreId: Int, online: Boolean): Boolean = LynxCpuCoreRepository.setCpuCoreOnline(coreId, online)
    suspend fun setAllCpuCoresOnline(): Boolean = LynxCpuCoreRepository.setAllCpuCoresOnline()
    suspend fun readBatteryDetails(includeDeepAdcAndTz: Boolean = false): BatteryDetails? = LynxBatteryTelemetryRepository.readBatteryDetails(includeDeepAdcAndTz)
    suspend fun readBatteryInfoStats(currentDetails: BatteryDetails?): BatteryInfoStats = LynxBatteryInfoStatsRepository.readBatteryInfoStats(currentDetails)

    suspend fun runCableQualityBenchmark(multiplier: Int = 1): CableBenchmarkResult = LynxBatteryControlRepository.runCableQualityBenchmark(multiplier)
    suspend fun calibrateBatteryStats(): Boolean = LynxBatteryControlRepository.calibrateBatteryStats()
    suspend fun setNightSleepGuard(enabled: Boolean): Boolean = LynxBatteryControlRepository.setNightSleepGuard(enabled)
    suspend fun setDualCellMultiplier(multiplier: Int): Boolean = LynxBatteryControlRepository.setDualCellMultiplier(multiplier)
    // ----------------------------------------------------------------
    //  Deep Sysfs Inspector & Smart Comment Interpreter
    // ----------------------------------------------------------------


    suspend fun loadCachedDeepTunables(): List<DeepTunable> = LynxDeepTunableRepository.loadCachedDeepTunables()

    suspend fun saveDeepTunablesToConfig(tunables: List<DeepTunable>) = LynxDeepTunableRepository.saveDeepTunablesToConfig(tunables)

    fun isTunableSafe(path: String, value: String): Boolean = LynxDeepTunableRepository.isTunableSafe(path, value)

    suspend fun scanDeepTunables(): List<DeepTunable> = LynxDeepTunableRepository.scanDeepTunables()

    suspend fun inspectNode(path: String): DeepTunable? = LynxDeepTunableRepository.inspectNode(path)

    suspend fun setDeepTunable(path: String, value: String): Boolean = LynxDeepTunableRepository.setDeepTunable(path, value)

    fun resolveFriendlyMetadata(tunable: DeepTunable): DeepTunable = LynxDeepTunableRepository.resolveFriendlyMetadata(tunable)

    @Volatile
    private var cachedAppRulesPath: String? = null

    private fun getAppRulesPath(): String {
        cachedAppRulesPath?.let { return it }
        val path = if (Shell.cmd("[ -d '$MODULE_DIR' ]").exec().isSuccess) {
            "$MODULE_DIR/core/app_rules.json"
        } else {
            "/data/adb/lynx/app_rules.json"
        }
        cachedAppRulesPath = path
        return path
    }

    internal fun getAppRulesPathForFeature(): String = getAppRulesPath()
    internal fun getApplistPerfPathForFeature(): String = getApplistPerfPath()

    suspend fun readAppProfileRules(): List<AppProfileRule> = LynxAppProfileRulesRepository.readAppProfileRules()
    suspend fun saveAllAppProfileRules(rules: List<AppProfileRule>): Boolean = LynxAppProfileRulesRepository.saveAllAppProfileRules(rules)
    suspend fun saveAppProfileRule(rule: AppProfileRule): Boolean = LynxAppProfileRulesRepository.saveAppProfileRule(rule)
    suspend fun deleteAppProfileRule(packageName: String): Boolean = LynxAppProfileRulesRepository.deleteAppProfileRule(packageName)
    suspend fun toggleAppProfileRule(packageName: String, enabled: Boolean): Boolean = LynxAppProfileRulesRepository.toggleAppProfileRule(packageName, enabled)
    suspend fun clearAllAppProfileRules(): Boolean = LynxAppProfileRulesRepository.clearAllAppProfileRules()
    suspend fun autoDetectAndSyncInstalledRules(): Pair<Int, List<AppProfileRule>> = LynxAppProfileRulesRepository.autoDetectAndSyncInstalledRules()
    suspend fun grantOverlayPermission(): Boolean = LynxAppProfileRepository.grantOverlayPermission()
    suspend fun grantBackgroundKeepAlive(): Boolean = LynxAppProfileRepository.grantBackgroundKeepAlive()
    suspend fun grantUsageStatsPermission(): Boolean = LynxAppProfileRepository.grantUsageStatsPermission()
    suspend fun deployWatcherScripts(): Boolean = LynxAppProfileRepository.deployWatcherScripts()
    suspend fun startAppAutomation(context: Context): Boolean = LynxAppProfileRepository.startAppAutomation(context)

    suspend fun stopAppAutomation(context: Context): Boolean = LynxAppProfileRepository.stopAppAutomation(context)

    suspend fun isAppAutomationRunning(): Boolean = LynxAppProfileRepository.isAppAutomationRunning()

    suspend fun isWatcherDaemonAlive(): Boolean = LynxAppProfileRepository.isWatcherDaemonAlive()

    data class FloatingHudTelemetry(
        val renderFps: Int = 0,
        val refreshRateHz: Int = 60,
        val fps: Int = 0,
        val avgFps: Float = 0f,
        val fps1PercentLow: Float = 0f,
        val frametimeMs: Float = 0f,
        val avgFrametimeMs: Float = 0f,
        val frametimeJitterMs: Float = 0f,
        val frametimeHistory: List<Float> = emptyList(),
        val cpuFreqMhz: Int = 0,
        val cpuLoadPct: Int = 0,
        val cpuCoresSummary: String = "",
        val cpuTempC: Float = 0f,
        val gpuFreqMhz: Int = 0,
        val gpuLoadPct: Int = 0,
        val gpuTempC: Float = 0f,
        val ramUsedGb: Float = 0f,
        val ramTotalGb: Float = 0f,
        val ramPct: Int = 0,
        val zramUsedGb: Float = 0f,
        val battTempC: Float = 0f,
        val battCurrentMa: Int = 0,
        val battVoltMv: Int = 0,
        val battWatt: Float = 0f,
        val isCharging: Boolean = false,
        val battLevelPct: Int = 0,
        val activeProfile: String = "balance"
    )

    suspend fun readFloatingHudTelemetry(displayHz: Int = 60): FloatingHudTelemetry =
        LynxHudTelemetryRepository.readFloatingHudTelemetry(displayHz)

    // ============================================================
    //  LIVE HARDWARE BENCHMARK & FRAME PACING PROFILER
    // ============================================================

    suspend fun getTopAppPackage(): String = LynxBenchmarkRepository.getTopAppPackage()

    suspend fun runHardwareBenchmark(
        durationSeconds: Int = 10,
        targetPackage: String? = null,
        onProgress: (remainingSeconds: Int) -> Unit = {}
    ): LynxBenchmarkResult = LynxBenchmarkRepository.runHardwareBenchmark(durationSeconds, targetPackage, onProgress)

    @Volatile
    var cachedBaselineProfile: String? = null

    fun readCurrentProfile(): String = readCurrentProfileFast()

    fun readBaselineProfile(): String {
        cachedBaselineProfile?.let { return it }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return lastActiveProfile ?: "balance"
        }
        return try {
            val direct = Shell.cmd("cat /data/adb/lynx/baseline_profile 2>/dev/null").exec()
            val directProf = direct.out.firstOrNull()?.trim()?.lowercase() ?: ""
            if (directProf.isNotBlank() && directProf != "auto") {
                cachedBaselineProfile = directProf
                if (directProf != "dormant") {
                    LynxAppAutomationService.cachedBaseline = directProf
                }
                return directProf
            }
            val activePath = runCatching { getLocalConfigPath() }.getOrDefault(LOCAL_CONFIG_PATH_DEBUG)
            val r = Shell.cmd("cat /data/adb/modules/Lynx/config.json 2>/dev/null || cat '$activePath' 2>/dev/null").exec()
            val text = r.out.joinToString("\n")
            if (text.contains("\"active_profile\"")) {
                val match = Regex("\"active_profile\"\\s*:\\s*\"([^\"]+)\"").find(text)
                val p = match?.groupValues?.get(1)?.lowercase() ?: "dormant"
                val res = if (p.isNotBlank() && p != "auto") p else "balance"
                cachedBaselineProfile = res
                if (res != "dormant") {
                    LynxAppAutomationService.cachedBaseline = res
                }
                res
            } else "dormant"
        } catch (e: Exception) { "balance" }
    }

    @Volatile
    var lastActiveProfile: String? = null

    fun invalidateCurrentProfileCache() {
        lastActiveProfile = null
    }

    @Volatile
    private var kgslPermsChecked = false

    fun ensureKgslPermissions() {
        if (kgslPermsChecked) return
        kgslPermsChecked = true
        try {
            Shell.cmd("chmod 644 /sys/class/kgsl/kgsl-3d0/gpuclk /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage /sys/class/kgsl/kgsl-3d0/devfreq/cur_freq 2>/dev/null").submit()
        } catch (_: Exception) {}
    }

    fun normalizeProfileKey(p: String?): String = when (p?.trim()?.lowercase()) {
        "powersave", "power_save", "battery", "hemat" -> "powersave"
        "performance", "perf", "game", "kinerja" -> "performance"
        "extreme", "ekstrem" -> "extreme"
        "balance", "balanced", "seimbang", "normal" -> "balance"
        "auto" -> "auto"
        "dormant" -> "dormant"
        else -> p?.trim()?.takeIf { com.noir.lynx.profiles.KernelPerformanceProfile.ID_PATTERN.matches(it) } ?: "balance"
    }

    fun getSystemProp(key: String, default: String = ""): String {
        return try {
            val c = Class.forName("android.os.SystemProperties")
            val m = c.getMethod("get", String::class.java, String::class.java)
            m.invoke(null, key, default) as? String ?: default
        } catch (_: Throwable) {
            default
        }
    }

    fun readCurrentProfileFast(): String {
        // Fast path 1: Return lastActiveProfile if non-null.
        // CRITICAL: This must be checked BEFORE SystemProperties because lastActiveProfile
        // is always updated atomically in setProfile() before setprop is called.
        // SystemProperties (lynx.mode) has async propagation delay (up to 200ms on some ROMs),
        // and can hold stale values from previous automation/watcher sessions.
        lastActiveProfile?.let { if (it.isNotBlank()) return it }

        // Fast path 2: Read live Android system property (may be stale on first read after profile change)
        val sysProp = getSystemProp("lynx.mode").trim().lowercase()
        if (sysProp.isNotBlank()) {
            val normalized = normalizeProfileKey(sysProp)
            lastActiveProfile = normalized
            return normalized
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            return "balance"
        }
        return try {
            val direct = Shell.cmd("m=\$(getprop lynx.mode 2>/dev/null); [ -n \"\$m\" ] && echo \"\$m\" || cat /data/adb/lynx/active_profile 2>/dev/null").exec()
            val directProf = direct.out.firstOrNull()?.trim()?.lowercase() ?: ""
            if (directProf.isNotBlank()) {
                val normalized = normalizeProfileKey(directProf)
                lastActiveProfile = normalized
                return normalized
            }
            val activePath = runCatching { getLocalConfigPath() }.getOrDefault(LOCAL_CONFIG_PATH_DEBUG)
            val r = Shell.cmd("cat /data/adb/modules/Lynx/config.json 2>/dev/null || cat '$activePath' 2>/dev/null").exec()
            val text = r.out.joinToString("\n")
            if (text.contains("\"active_profile\"")) {
                val match = Regex("\"active_profile\"\\s*:\\s*\"([^\"]+)\"").find(text)
                val p = match?.groupValues?.get(1)?.lowercase() ?: "balance"
                val normalized = normalizeProfileKey(p)
                lastActiveProfile = normalized
                normalized
            } else "balance"
        } catch (e: Exception) { "balance" }
    }

    // ============================================================
    //  FKM ADVANCED SUBSYSTEMS: VOLTAGE CONTROL
    // ============================================================

    suspend fun readVoltageInfo(): VoltageTableInfo = LynxBatteryDiagnosticsRepository.readVoltageInfo()

    suspend fun applyVoltageOffset(offsetMv: Int): Boolean = LynxBatteryDiagnosticsRepository.applyVoltageOffset(offsetMv)

    suspend fun readBatteryHealth(): BatteryHealthStats = LynxBatteryDiagnosticsRepository.readBatteryHealth()

    // ============================================================
    //  FKM ADVANCED SUBSYSTEMS: DISPLAY CALIBRATION (KCAL)
    // ============================================================

    suspend fun readDisplayCalibration(): DisplayCalibrationInfo = LynxDisplayRepository.readDisplayCalibration()

    suspend fun setKcalParams(enabled: Boolean, r: Int, g: Int, b: Int, sat: Int, v: Int, cont: Int, hue: Int): Boolean =
        LynxDisplayRepository.setKcalParams(enabled, r, g, b, sat, v, cont, hue)

    // ============================================================
    //  FKM ADVANCED SUBSYSTEMS: SOUND CONTROL
    // ============================================================

    suspend fun readSoundControl(): SoundControlInfo = LynxSoundControlRepository.readSoundControl()

    suspend fun setSoundGain(hpL: Int, hpR: Int, spk: Int, mic: Int, highPerf: Boolean): Boolean =
        LynxSoundControlRepository.setSoundGain(hpL, hpR, spk, mic, highPerf)

    // ============================================================
    //  UNIVERSAL HAPTIC & VIBRATOR CONTROL
    // ============================================================

    suspend fun readHapticControl(): HapticControlInfo = LynxHapticRepository.readHapticControl()

    suspend fun applyHapticStrength(
        info: HapticControlInfo,
        strengthPct: Int,
        applyOnBoot: Boolean = info.applyOnBoot
    ): Boolean = LynxHapticRepository.applyHapticStrength(info, strengthPct, applyOnBoot)

    suspend fun setHapticVbatCompensation(info: HapticControlInfo, enabled: Boolean): Boolean =
        LynxHapticRepository.setVbatCompensation(info, enabled)

    suspend fun triggerHapticPulse(durationMs: Int): Boolean =
        LynxHapticRepository.triggerHardwarePulse(durationMs)

    // ============================================================
    //  FKM ADVANCED SUBSYSTEMS: MEMORY LMK & ENTROPY TUNER
    // ============================================================

    suspend fun readMemoryEntropy(): MemoryEntropyInfo = LynxMemoryTuningRepository.readMemoryEntropy()

    suspend fun setEntropyThresholds(readThresh: Int, writeThresh: Int): Boolean =
        LynxMemoryTuningRepository.setEntropyThresholds(readThresh, writeThresh)

    // ============================================================
    //  FKM ADVANCED SUBSYSTEMS: CUSTOM SHELL SCRIPT MANAGER
    // ============================================================

    suspend fun readCustomScripts(): List<CustomScriptItem> = LynxCustomScriptRepository.readCustomScripts()

    suspend fun saveCustomScripts(scripts: List<CustomScriptItem>): Boolean = LynxCustomScriptRepository.saveCustomScripts(scripts)

    suspend fun executeCustomScript(item: CustomScriptItem): CustomScriptItem = LynxCustomScriptRepository.executeCustomScript(item)

    // ============================================================
    //  FKM ADVANCED SUBSYSTEMS: KERNEL DMESG LOG VIEWER
    // ============================================================

    suspend fun readDmesgLog(limit: Int = 300, filter: String = ""): List<String> = LynxKernelDiagnosticsRepository.readDmesgLog(limit, filter)

    suspend fun exportDmesgToFile(): String? = LynxKernelDiagnosticsRepository.exportDmesgToFile()

    suspend fun resetKernelToStock(): String = LynxKernelDiagnosticsRepository.resetKernelToStock()

    suspend fun readKernelSummary(): KernelEnvironmentSummary = LynxKernelDiagnosticsRepository.readKernelSummary()

    suspend fun executeQuickMaintenance(action: String): Pair<Boolean, String> = LynxKernelDiagnosticsRepository.executeQuickMaintenance(action)

    // ============================================================
    //  KERNEL SCHEDULER & GOVERNOR DEEP TUNABLES (CFS / EAS / BORE)
    // ============================================================

    suspend fun readSchedulerInfo(context: Context? = null): SchedulerInfo = LynxSchedulerInfoRepository.readSchedulerInfo(context)

    suspend fun setSchedulerArchitectureMode(mode: String, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setSchedulerArchitectureMode(mode, context)
    suspend fun setSchedulerTunable(tunable: String, value: Long, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setSchedulerTunable(tunable, value, context)
    suspend fun setPpmPolicy(policyIdx: Int, enabled: Boolean, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setPpmPolicy(policyIdx, enabled, context)
    suspend fun setUniversalBusBandwidthProfile(profile: String, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setUniversalBusBandwidthProfile(profile, context)
    suspend fun setUniversalTouchBoost(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setUniversalTouchBoost(enabled, context)
    suspend fun setUniversalAntiThrottlingGuard(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setUniversalAntiThrottlingGuard(enabled, context)
    suspend fun setMtkInterconnectBusBoost(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setMtkInterconnectBusBoost(enabled, context)
    suspend fun setMtkCpuPowerMode(mode: Int, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setMtkCpuPowerMode(mode, context)
    suspend fun setSchedLoadBoost(littleBoost: Int, bigBoost: Int, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setSchedLoadBoost(littleBoost, bigBoost, context)
    suspend fun setMtkDlptImaxBypass(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setMtkDlptImaxBypass(enabled, context)
    suspend fun setQcomDevfreqBusBoost(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setQcomDevfreqBusBoost(enabled, context)
    suspend fun readProcessDetail(pid: Int, fallbackName: String = "", fallbackPkg: String = ""): CpuProcessDetail = LynxCpuSchedulerControlRepository.readProcessDetail(pid, fallbackName, fallbackPkg)
    suspend fun setProcessPriority(pid: Int, nice: Int): Boolean = LynxCpuSchedulerControlRepository.setProcessPriority(pid, nice)
    suspend fun setProcessAffinity(pid: Int, hexMask: String): Boolean = LynxCpuSchedulerControlRepository.setProcessAffinity(pid, hexMask)
    suspend fun terminateProcess(pid: Int, packageName: String): Boolean = LynxCpuSchedulerControlRepository.terminateProcess(pid, packageName)
    suspend fun setQcomTouchboost(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setQcomTouchboost(enabled, context)
    suspend fun setQcomInputBoost(freq: Long, durationMs: Int, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setQcomInputBoost(freq, durationMs, context)
    suspend fun setSchedulerHysteresis(upmigrate: Int, downmigrate: Int, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.setSchedulerHysteresis(upmigrate, downmigrate, context)
    suspend fun applySavedSchedulerConfig(context: Context): Boolean = LynxCpuSchedulerControlRepository.applySavedSchedulerConfig(context)
    suspend fun applySchedulerPreset(preset: String, context: Context? = null): Boolean = LynxCpuSchedulerControlRepository.applySchedulerPreset(preset, context)
    suspend fun readCpuSetsInfo(context: Context? = null, forceRefresh: Boolean = false): CpuSetsInfo = LynxCpuSetsRepository.readCpuSetsInfo(context, forceRefresh)
    fun updateCpuSetsCache(transform: (CpuSetsInfo) -> CpuSetsInfo) = LynxCpuSetsRepository.updateCache(transform)
    suspend fun applyCpuSetPreset(preset: String, totalCores: Int = 8, context: Context? = null): Boolean = LynxCpuSetsRepository.applyCpuSetPreset(preset, totalCores, context)
    suspend fun setCpuSetCores(group: String, cores: String, context: Context? = null): Boolean = LynxCpuSetsRepository.setCpuSetCores(group, cores, context)
    suspend fun setCpuSetApplyOnBoot(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSetsRepository.setCpuSetApplyOnBoot(enabled, context)
    suspend fun setSchedtuneBoost(group: String, boost: Int, context: Context? = null): Boolean = LynxCpuSetsRepository.setSchedtuneBoost(group, boost, context)
    suspend fun setSchedtunePreferIdle(group: String, preferIdle: Boolean, context: Context? = null): Boolean = LynxCpuSetsRepository.setSchedtunePreferIdle(group, preferIdle, context)
    suspend fun setSchedulerHint(hintKey: String, enabled: Boolean, context: Context? = null): Boolean = LynxCpuSetsRepository.setSchedulerHint(hintKey, enabled, context)
    suspend fun setWorkqueuePowerEfficient(enabled: Boolean, context: Context? = null): Boolean = LynxCpuSetsRepository.setWorkqueuePowerEfficient(enabled, context)
    suspend fun readCpuIdleInfo(context: Context? = null, forceRefresh: Boolean = false): CpuIdleInfo = LynxCpuIdleRepository.readCpuIdleInfo(context, forceRefresh)
    fun updateCpuIdleCache(transform: (CpuIdleInfo) -> CpuIdleInfo) = LynxCpuIdleRepository.updateCache(transform)
    suspend fun setCpuIdleStateDisabled(stateIndex: Int, disabled: Boolean, context: Context? = null): Boolean = LynxCpuIdleRepository.setCpuIdleStateDisabled(stateIndex, disabled, context)
    suspend fun applyCpuIdlePreset(preset: String, context: Context? = null): Boolean = LynxCpuIdleRepository.applyCpuIdlePreset(preset, context)
    suspend fun setCoreParkingMode(mode: String, totalCores: Int = 8, context: Context? = null): Boolean = LynxCpuIdleRepository.setCoreParkingMode(mode, totalCores, context)
    suspend fun setCpuIdleApplyOnBoot(enabled: Boolean, context: Context? = null): Boolean = LynxCpuIdleRepository.setCpuIdleApplyOnBoot(enabled, context)
    suspend fun setArmPllMode(enabled: Boolean): Boolean = LynxCpuIdleRepository.setArmPllMode(enabled)

}


