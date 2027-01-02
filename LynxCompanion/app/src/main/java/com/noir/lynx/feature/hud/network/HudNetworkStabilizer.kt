package com.noir.lynx.feature.hud.network

import android.content.Context
import android.content.SharedPreferences
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.data.NetworkEngineInfo
import com.noir.lynx.feature.hud.data.HudPerGameConfigStore
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

internal const val PREF_USER_NETWORK_PRESET = "user_network_preset"
internal const val PREF_USER_NETWORK_BASELINE_JSON = "hud_net_user_baseline_json"
internal const val WIFI_LOCK_REASON_TURBO = "turbo"
internal const val WIFI_LOCK_REASON_MANUAL = "manual"

internal fun normalizeNetworkPreset(raw: String?): String? {
    val norm = raw?.trim()?.lowercase().orEmpty()
    return when (norm) {
        "oem", "default" -> "oem"
        "balance", "balanced" -> "balance"
        "gaming", "game", "esports" -> "gaming"
        "throughput", "download", "max_bandwidth" -> "throughput"
        else -> null
    }
}

internal data class HudNetworkBaselineSnapshot(
    val preset: String = "balance",
    val tcpAlgo: String = "",
    val qdisc: String = "",
    val lowLatency: Boolean = false,
    val scanGuard: Boolean = false,
    val rps: Boolean = false,
    val tcpBuffers: Boolean = false,
    val tcpFastopen: Boolean = false,
    val hwRadio: Boolean = false,
    val ipv6Disable: Boolean = false,
    val mobileStandby: Boolean = false,
    val tetherOffload: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("preset", normalizeNetworkPreset(preset) ?: "custom")
        if (tcpAlgo.isNotBlank()) put("tcp_algo", tcpAlgo.trim())
        if (qdisc.isNotBlank()) put("qdisc", qdisc.trim())
        put("low_latency", lowLatency)
        put("scan_guard", scanGuard)
        put("rps", rps)
        put("tcp_buffers", tcpBuffers)
        put("tcp_fastopen", tcpFastopen)
        put("hw_radio", hwRadio)
        put("ipv6_disable", ipv6Disable)
        put("mobile_standby", mobileStandby)
        put("tether_offload", tetherOffload)
    }

    companion object {
        fun fromJson(raw: String?): HudNetworkBaselineSnapshot? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val pRaw = obj.optString("preset", "custom").trim().lowercase()
                val preset = normalizeNetworkPreset(pRaw) ?: "custom"
                HudNetworkBaselineSnapshot(
                    preset = preset,
                    tcpAlgo = obj.optString("tcp_algo", "").trim(),
                    qdisc = obj.optString("qdisc", "").trim(),
                    lowLatency = obj.optBoolean("low_latency", false),
                    scanGuard = obj.optBoolean("scan_guard", false),
                    rps = obj.optBoolean("rps", false),
                    tcpBuffers = obj.optBoolean("tcp_buffers", false),
                    tcpFastopen = obj.optBoolean("tcp_fastopen", false),
                    hwRadio = obj.optBoolean("hw_radio", false),
                    ipv6Disable = obj.optBoolean("ipv6_disable", false),
                    mobileStandby = obj.optBoolean("mobile_standby", false),
                    tetherOffload = obj.optBoolean("tether_offload", true)
                )
            }.getOrNull()
        }

        fun fromEngineInfo(info: NetworkEngineInfo): HudNetworkBaselineSnapshot? {
            if (!info.isLoaded) return null
            val preset = normalizeNetworkPreset(info.activePreset) ?: "custom"
            return HudNetworkBaselineSnapshot(
                preset = preset,
                tcpAlgo = info.currentAlgo.trim(),
                qdisc = info.currentQdisc.trim(),
                lowLatency = info.lowLatencyActive,
                scanGuard = info.scanGuardActive,
                rps = info.rpsActive,
                tcpBuffers = info.tcpBuffersScaled,
                tcpFastopen = info.tcpFastopenActive,
                hwRadio = info.hwRadioActive,
                ipv6Disable = info.ipv6Disabled,
                mobileStandby = info.mobileStandbyActive,
                tetherOffload = info.tetherOffloadEnabled
            )
        }

        fun fromLynxdInfoJson(raw: String?): HudNetworkBaselineSnapshot? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val preset = normalizeNetworkPreset(obj.optString("active_preset", "")) ?: "custom"
                HudNetworkBaselineSnapshot(
                    preset = preset,
                    tcpAlgo = obj.optString("current_algo", "").trim(),
                    qdisc = obj.optString("current_qdisc", "").trim(),
                    lowLatency = obj.optBoolean("low_latency_active", false),
                    scanGuard = obj.optBoolean("scan_guard_active", false),
                    rps = obj.optBoolean("rps_active", false),
                    tcpBuffers = obj.optBoolean("tcp_buffers_scaled", false),
                    tcpFastopen = obj.optBoolean("tcp_fastopen_active", false),
                    hwRadio = obj.optBoolean("hw_radio_active", false),
                    ipv6Disable = obj.optBoolean("ipv6_disabled", false),
                    mobileStandby = obj.optBoolean("mobile_standby_active", false),
                    tetherOffload = obj.optBoolean("tether_offload_enabled", true)
                )
            }.getOrNull()
        }
    }
}

/** Pure reason-tracked state machine so multiple callers share one physical WifiLock safely. */
internal class WifiLockReasonTracker {
    private val reasons = LinkedHashSet<String>()

    @Synchronized fun setReason(reason: String, active: Boolean): Boolean {
        if (active) reasons.add(reason) else reasons.remove(reason)
        return reasons.isNotEmpty()
    }

    @Synchronized fun clear(): Boolean {
        reasons.clear()
        return false
    }

    @Synchronized fun snapshot(): Set<String> = reasons.toSet()
    @Synchronized fun shouldHold(): Boolean = reasons.isNotEmpty()
}

private fun sanitizeNetToken(raw: String): String =
    raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "")

/**
 * Generates exact, ordered `lynxd network ...` shell commands to restore the user's Tuning
 * baseline (including `"custom"`, manual TCP algo, qdisc, and individual feature flags).
 * If [reengageLiteTurbo] is true, applies lightweight `low_latency` + `scan_guard` +
 * `mobile_standby` ON TOP without clobbering the user's TCP/qdisc/radio choices.
 */
internal fun buildNetworkRestoreCommands(
    bin: String,
    snapshot: HudNetworkBaselineSnapshot,
    reengageLiteTurbo: Boolean = false,
    liteCellularStandby: Boolean = false
): List<String> {
    val qBin = ShellEscape.quote(bin)
    val cmds = mutableListOf<String>()
    val normPreset = normalizeNetworkPreset(snapshot.preset)

    if (normPreset != null) {
        cmds.add("$qBin network preset ${ShellEscape.quote(normPreset)} >/dev/null 2>&1")
        // Ensure explicit user preferences win over preset hardcoded defaults (e.g. mobile_standby=0)
        val wantStandby = if (reengageLiteTurbo) liteCellularStandby else snapshot.mobileStandby
        cmds.add("$qBin network feature mobile_standby ${if (wantStandby) "on" else "off"} >/dev/null 2>&1")
    } else {
        // Custom baseline: restore every individual flag cleanly instead of collapsing to "balance"
        val wantLowLat = if (reengageLiteTurbo) true else snapshot.lowLatency
        val wantScan = if (reengageLiteTurbo) true else snapshot.scanGuard
        val wantStandby = if (reengageLiteTurbo) liteCellularStandby else snapshot.mobileStandby
        cmds.add("$qBin network feature low_latency ${if (wantLowLat) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature scan_guard ${if (wantScan) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature rps_only ${if (snapshot.rps) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature tcp_buffers ${if (snapshot.tcpBuffers) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature tcp_fastopen ${if (snapshot.tcpFastopen) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature hw_radio ${if (snapshot.hwRadio) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature ipv6_disable ${if (snapshot.ipv6Disable) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature tether_offload ${if (snapshot.tetherOffload) "on" else "off"} >/dev/null 2>&1")
        cmds.add("$qBin network feature mobile_standby ${if (wantStandby) "on" else "off"} >/dev/null 2>&1")
    }

    val safeTcp = sanitizeNetToken(snapshot.tcpAlgo)
    if (safeTcp.isNotEmpty()) {
        cmds.add("echo ${ShellEscape.quote(safeTcp)} > /proc/sys/net/ipv4/tcp_congestion_control 2>/dev/null")
    }
    val safeQdisc = sanitizeNetToken(snapshot.qdisc)
    if (safeQdisc.isNotEmpty()) {
        cmds.add("$qBin network set-qdisc ${ShellEscape.quote(safeQdisc)} >/dev/null 2>&1")
    }

    if (normPreset != null && reengageLiteTurbo) {
        cmds.add("$qBin network feature low_latency on >/dev/null 2>&1")
        cmds.add("$qBin network feature scan_guard on >/dev/null 2>&1")
    }
    return cmds
}

/**
 * Per-game Dual-Channel Network Turbo Manager.
 * Acts strictly as a temporary per-game session overlay over Tuning → Jaringan & Wi-Fi,
 * preserving full preset/custom/TCP/qdisc/mobile_standby snapshots across game exit.
 * Shares a single physical WifiLock via [onWifiLockReasonChanged].
 */
class HudNetworkStabilizer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: SharedPreferences,
    private val perGameStore: HudPerGameConfigStore = HudPerGameConfigStore(context),
    private val onWifiLockReasonChanged: (reason: String, active: Boolean) -> Unit = { _, _ -> }
) {
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private val applyLock = Any()
    @Volatile private var activePackage: String? = null
    @Volatile private var turboApplied: Boolean = false
    @Volatile private var gamingPresetApplied: Boolean = false
    @Volatile private var sessionBaseline: HudNetworkBaselineSnapshot? = null

    private val mutableTurbo = MutableStateFlow(false)
    val turboEnabled = mutableTurbo.asStateFlow()

    private val mutableCellularStandby = MutableStateFlow(false)
    val cellularStandby = mutableCellularStandby.asStateFlow()

    private val mutableTcpTuning = MutableStateFlow(false)
    val tcpTuning = mutableTcpTuning.asStateFlow()

    private val mutableApplied = MutableStateFlow(false)
    val isTurboApplied = mutableApplied.asStateFlow()

    private val sharedListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        when (key) {
            "hud_net_turbo" -> {
                val enabled = sp.getBoolean("hud_net_turbo", false)
                val pkg = activePackage ?: run {
                    mutableTurbo.value = enabled
                    return@OnSharedPreferenceChangeListener
                }
                if (mutableTurbo.value == enabled && turboApplied == enabled) return@OnSharedPreferenceChangeListener
                mutableTurbo.value = enabled
                perGameStore.update(pkg) { it.copy(netTurboEnabled = enabled, netExplicit = true) }
                applyNetworkTurbo(enabled)
            }
            "hud_net_cellular_standby" -> {
                val enabled = sp.getBoolean("hud_net_cellular_standby", false)
                val pkg = activePackage ?: run {
                    mutableCellularStandby.value = enabled
                    return@OnSharedPreferenceChangeListener
                }
                if (mutableCellularStandby.value == enabled) return@OnSharedPreferenceChangeListener
                mutableCellularStandby.value = enabled
                perGameStore.update(pkg) { it.copy(netCellularStandby = enabled, netExplicit = true) }
                if (mutableTurbo.value) applyNetworkTurbo(true)
            }
            "hud_net_tcp_tuning" -> {
                val enabled = sp.getBoolean("hud_net_tcp_tuning", false)
                val pkg = activePackage ?: run {
                    mutableTcpTuning.value = enabled
                    return@OnSharedPreferenceChangeListener
                }
                if (mutableTcpTuning.value == enabled) return@OnSharedPreferenceChangeListener
                mutableTcpTuning.value = enabled
                perGameStore.update(pkg) { it.copy(netTcpTuning = enabled, netExplicit = true) }
                if (mutableTurbo.value) applyNetworkTurbo(true)
            }
            PREF_USER_NETWORK_BASELINE_JSON -> {
                // If user changed Tuning → Jaringan & Wi-Fi while inside a game, adopt it as the new restore target.
                HudNetworkBaselineSnapshot.fromJson(sp.getString(PREF_USER_NETWORK_BASELINE_JSON, null))?.let { fresh ->
                    sessionBaseline = fresh
                }
            }
        }
    }

    init {
        sharedHudPrefs.registerOnSharedPreferenceChangeListener(sharedListener)
    }

    fun applyForGame(pkg: String, turbo: Boolean, cellular: Boolean, tcp: Boolean) {
        activePackage = pkg
        mutableTurbo.value = turbo
        mutableCellularStandby.value = cellular
        mutableTcpTuning.value = tcp
        if (turbo) {
            applyNetworkTurbo(true)
        } else if (turboApplied || gamingPresetApplied) {
            applyNetworkTurbo(false)
        }
    }

    fun exitGameScope() {
        activePackage = null
        mutableTurbo.value = false
        mutableCellularStandby.value = false
        mutableTcpTuning.value = false
        if (turboApplied || gamingPresetApplied) {
            applyNetworkTurbo(false)
        } else {
            onWifiLockReasonChanged(WIFI_LOCK_REASON_TURBO, false)
        }
    }

    fun setTurboEnabled(enabled: Boolean) {
        mutableTurbo.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(netTurboEnabled = enabled, netExplicit = true) }
        } else {
            sharedHudPrefs.edit().putBoolean("hud_net_turbo", enabled).apply()
        }
        applyNetworkTurbo(enabled)
    }

    fun setCellularStandby(enabled: Boolean) {
        mutableCellularStandby.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(netCellularStandby = enabled, netExplicit = true) }
        } else {
            sharedHudPrefs.edit().putBoolean("hud_net_cellular_standby", enabled).apply()
        }
        if (mutableTurbo.value) {
            applyNetworkTurbo(true)
        }
    }

    fun setTcpTuning(enabled: Boolean) {
        mutableTcpTuning.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(netTcpTuning = enabled, netExplicit = true) }
        } else {
            sharedHudPrefs.edit().putBoolean("hud_net_tcp_tuning", enabled).apply()
        }
        if (mutableTurbo.value) {
            applyNetworkTurbo(true)
        }
    }

    private fun applyNetworkTurbo(enable: Boolean) {
        scope.launch(Dispatchers.IO) { applyNetworkTurboSync(enable) }
    }

    private fun readLiveBaseline(bin: String?): HudNetworkBaselineSnapshot? {
        if (bin != null) {
            val qBin = ShellEscape.quote(bin)
            val rawInfo = runCatching {
                Shell.cmd("$qBin network info 2>/dev/null").exec().out.joinToString("\n")
            }.getOrDefault("")
            HudNetworkBaselineSnapshot.fromLynxdInfoJson(rawInfo)?.let { return it }
        }
        val liveMarker = runCatching {
            Shell.cmd("cat /dev/.lynx_net_active_preset 2>/dev/null").exec().out.firstOrNull()
        }.getOrNull()
        val fromMarker = normalizeNetworkPreset(liveMarker)
        if (fromMarker != null) return HudNetworkBaselineSnapshot(preset = fromMarker)
        val cfgRaw = runCatching {
            Shell.cmd(
                "if [ -s /data/adb/modules/Lynx/config.json ]; then cat /data/adb/modules/Lynx/config.json; " +
                    "elif [ -s /data/adb/lynx/config.json ]; then cat /data/adb/lynx/config.json; fi"
            ).exec().out.joinToString("\n")
        }.getOrDefault("")
        if (cfgRaw.isNotBlank()) {
            val fromCfg = runCatching {
                val net = JSONObject(cfgRaw).optJSONObject("network")
                normalizeNetworkPreset(net?.optString("preset", "")?.ifBlank { net.optString("active_preset", "") })
            }.getOrNull()
            if (fromCfg != null) return HudNetworkBaselineSnapshot(preset = fromCfg)
        }
        return null
    }

    private fun resolveRestoreBaseline(bin: String?): HudNetworkBaselineSnapshot {
        sessionBaseline?.let { return it }
        HudNetworkBaselineSnapshot.fromJson(sharedHudPrefs.getString(PREF_USER_NETWORK_BASELINE_JSON, null))
            ?.let { return it }
        val savedPreset = normalizeNetworkPreset(sharedHudPrefs.getString(PREF_USER_NETWORK_PRESET, null))
        if (savedPreset != null) return HudNetworkBaselineSnapshot(preset = savedPreset)
        return readLiveBaseline(bin) ?: HudNetworkBaselineSnapshot(preset = "balance")
    }

    private fun snapshotFallbackMobileDataBaseline() {
        if (sharedHudPrefs.contains("net_mobile_data_before")) return
        val cur = runCatching {
            Shell.cmd("settings get global mobile_data_always_on 2>/dev/null").exec().out.firstOrNull()?.trim()
        }.getOrNull()
        if (cur in setOf("0", "1", "null")) {
            sharedHudPrefs.edit().putString("net_mobile_data_before", cur).commit()
        }
    }

    private fun applyNetworkTurboSync(enable: Boolean) = synchronized(applyLock) {
        val bin = com.noir.lynx.data.LynxSystemControlRepository.resolveNetworkBinary()
        if (enable) {
            if (!turboApplied) {
                // Capture Tuning's explicit snapshot first; otherwise read live state before applying Turbo.
                val stored = HudNetworkBaselineSnapshot.fromJson(
                    sharedHudPrefs.getString(PREF_USER_NETWORK_BASELINE_JSON, null)
                )
                val live = readLiveBaseline(bin)
                val chosen = when {
                    stored != null && (live == null || live.preset == "gaming" || stored.preset == "custom") -> stored
                    live != null && live.preset != "gaming" -> live
                    stored != null -> stored
                    else -> live ?: HudNetworkBaselineSnapshot(preset = "balance")
                }
                sessionBaseline = chosen
                if (stored == null) {
                    recordBaseline(context, chosen)
                }
                snapshotFallbackMobileDataBaseline()
            }
            turboApplied = true
            mutableApplied.value = true
            onWifiLockReasonChanged(WIFI_LOCK_REASON_TURBO, true)

            val standbyOn = mutableCellularStandby.value
            val tcpOn = mutableTcpTuning.value
            if (bin != null) {
                val qBin = ShellEscape.quote(bin)
                if (tcpOn) {
                    // Apply gaming preset, then honor explicit cellularStandby & preserve user's custom TCP/qdisc if desired
                    val base = sessionBaseline
                    val restoreTcp = base?.tcpAlgo?.takeIf { it.isNotBlank() }?.let(::sanitizeNetToken)
                    val restoreQdisc = base?.qdisc?.takeIf { it.isNotBlank() }?.let(::sanitizeNetToken)
                    val preserveCustom = base?.preset == "custom"
                    val cmds = mutableListOf(
                        "$qBin network preset gaming >/dev/null 2>&1",
                        // Override network.rs hardcoded mobile_data_always_on=1 with user's explicit choice
                        "$qBin network feature mobile_standby ${if (standbyOn) "on" else "off"} >/dev/null 2>&1"
                    )
                    if (preserveCustom && !restoreTcp.isNullOrEmpty()) {
                        cmds.add("echo ${ShellEscape.quote(restoreTcp)} > /proc/sys/net/ipv4/tcp_congestion_control 2>/dev/null")
                    }
                    if (preserveCustom && !restoreQdisc.isNullOrEmpty()) {
                        cmds.add("$qBin network set-qdisc ${ShellEscape.quote(restoreQdisc)} >/dev/null 2>&1")
                    }
                    Shell.cmd(cmds.joinToString("; ")).exec()
                    gamingPresetApplied = true
                } else if (gamingPresetApplied) {
                    // Switching TCP tuning OFF while staying in Turbo: restore Tuning's exact baseline (including custom),
                    // then re-engage lightweight low_latency + scan_guard + mobile_standby without clobbering TCP/qdisc!
                    gamingPresetApplied = false
                    val cmds = buildNetworkRestoreCommands(
                        bin = bin,
                        snapshot = resolveRestoreBaseline(bin),
                        reengageLiteTurbo = true,
                        liteCellularStandby = standbyOn
                    )
                    Shell.cmd(cmds.joinToString("; ")).exec()
                } else {
                    Shell.cmd(
                        "$qBin network feature low_latency on >/dev/null 2>&1; " +
                            "$qBin network feature scan_guard on >/dev/null 2>&1; " +
                            "$qBin network feature mobile_standby ${if (standbyOn) "on" else "off"} >/dev/null 2>&1"
                    ).exec()
                }
            } else {
                val standbyCmd = "settings put global mobile_data_always_on ${if (standbyOn) 1 else 0} 2>/dev/null"
                Shell.cmd("cmd wifi force-low-latency-mode enabled 2>/dev/null; settings put global wifi_scan_always_enabled 0 2>/dev/null; $standbyCmd").exec()
            }
        } else {
            val wasGaming = gamingPresetApplied
            val baseline = resolveRestoreBaseline(bin)
            turboApplied = false
            gamingPresetApplied = false
            mutableApplied.value = false
            onWifiLockReasonChanged(WIFI_LOCK_REASON_TURBO, false)
            if (bin != null) {
                val cmds = buildNetworkRestoreCommands(
                    bin = bin,
                    snapshot = baseline,
                    reengageLiteTurbo = false
                )
                Shell.cmd(cmds.joinToString("; ")).exec()
                // Also ensure we never leave stale gaming override behind when baseline was custom
                if (wasGaming && baseline.preset == "custom") {
                    Shell.cmd("printf 'custom' > /dev/.lynx_net_active_preset 2>/dev/null").exec()
                }
            } else {
                val beforeMobile = sharedHudPrefs.getString("net_mobile_data_before", null)
                val restoreMobile = when (beforeMobile) {
                    "0", "1" -> "settings put global mobile_data_always_on $beforeMobile 2>/dev/null"
                    "null" -> "settings delete global mobile_data_always_on 2>/dev/null"
                    else -> ""
                }
                Shell.cmd("cmd wifi force-low-latency-mode disabled 2>/dev/null; settings put global wifi_scan_always_enabled 1 2>/dev/null; $restoreMobile").exec()
            }
            sharedHudPrefs.edit().remove("net_mobile_data_before").apply()
            sessionBaseline = null
        }
    }

    fun release() {
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedListener) }
        if (turboApplied || gamingPresetApplied) {
            applyNetworkTurboSync(false)
        } else {
            onWifiLockReasonChanged(WIFI_LOCK_REASON_TURBO, false)
        }
    }

    companion object {
        /** Called whenever the user changes Tuning → Jaringan & Wi-Fi so HUD restores back to it verbatim. */
        internal fun recordBaseline(context: Context, snapshot: HudNetworkBaselineSnapshot) {
            val sp = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
            val editor = sp.edit().putString(PREF_USER_NETWORK_BASELINE_JSON, snapshot.toJson().toString())
            val norm = normalizeNetworkPreset(snapshot.preset)
            if (norm != null) {
                editor.putString(PREF_USER_NETWORK_PRESET, norm)
            } else {
                editor.remove(PREF_USER_NETWORK_PRESET)
            }
            editor.apply()
        }

        fun recordBaselineFromEngine(context: Context, info: NetworkEngineInfo) {
            val snap = HudNetworkBaselineSnapshot.fromEngineInfo(info) ?: return
            recordBaseline(context, snap)
        }
    }
}
