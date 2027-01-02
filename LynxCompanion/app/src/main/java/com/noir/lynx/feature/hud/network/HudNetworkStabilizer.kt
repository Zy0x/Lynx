package com.noir.lynx.feature.hud.network

import android.content.Context
import android.content.SharedPreferences
import android.net.wifi.WifiManager
import android.os.Build
import com.noir.lynx.feature.hud.data.HudPerGameConfigStore
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

/**
 * Per-game Dual-Channel Network Turbo Manager.
 * Every game stores its own turbo/standby/TCP settings via [HudPerGameConfigStore]
 * and restores OEM/user networking automatically when exiting the game or closing the HUD.
 */
class HudNetworkStabilizer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: SharedPreferences,
    private val perGameStore: HudPerGameConfigStore = HudPerGameConfigStore(context),
) {
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private val applyLock = Any()
    @Volatile private var activePackage: String? = null
    @Volatile private var turboApplied: Boolean = false
    @Volatile private var gamingPresetApplied: Boolean = false

    private val mutableTurbo = MutableStateFlow(false)
    val turboEnabled = mutableTurbo.asStateFlow()

    private val mutableCellularStandby = MutableStateFlow(false)
    val cellularStandby = mutableCellularStandby.asStateFlow()

    private val mutableTcpTuning = MutableStateFlow(false)
    val tcpTuning = mutableTcpTuning.asStateFlow()

    private val mutableApplied = MutableStateFlow(false)
    val isTurboApplied = mutableApplied.asStateFlow()

    private var wifiLock: WifiManager.WifiLock? = null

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
        if (turboApplied || gamingPresetApplied || wifiLock?.isHeld == true) {
            applyNetworkTurbo(false)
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

    private fun resolveUserNetworkPreset(): String {
        val saved = normalizeNetworkPreset(sharedHudPrefs.getString("user_network_preset", null))
        if (saved != null) return saved

        // 1. Prefer live daemon active preset marker written by lynxd
        val liveMarker = runCatching {
            Shell.cmd("cat /dev/.lynx_net_active_preset 2>/dev/null").exec().out.firstOrNull()
        }.getOrNull()
        val fromMarker = normalizeNetworkPreset(liveMarker)
        if (fromMarker != null) {
            sharedHudPrefs.edit().putString("user_network_preset", fromMarker).apply()
            return fromMarker
        }

        // 2. Fallback to config.json network.preset / network.active_preset
        val cfgRaw = runCatching {
            Shell.cmd(
                "if [ -s /data/adb/modules/Lynx/config.json ]; then cat /data/adb/modules/Lynx/config.json; " +
                    "elif [ -s /data/adb/lynx/config.json ]; then cat /data/adb/lynx/config.json; fi"
            ).exec().out.joinToString("\n")
        }.getOrDefault("")
        if (cfgRaw.isNotBlank()) {
            val fromCfg = runCatching {
                val net = org.json.JSONObject(cfgRaw).optJSONObject("network")
                normalizeNetworkPreset(net?.optString("preset", "")?.ifBlank { net.optString("active_preset", "") })
            }.getOrNull()
            if (fromCfg != null) {
                sharedHudPrefs.edit().putString("user_network_preset", fromCfg).apply()
                return fromCfg
            }
        }
        return "balance"
    }

    fun recordUserNetworkPreset(preset: String) {
        val norm = normalizeNetworkPreset(preset) ?: return
        sharedHudPrefs.edit().putString("user_network_preset", norm).apply()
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
        if (enable) {
            // Snapshot user's baseline preset & mobile_data_always_on before engaging per-game turbo
            if (!turboApplied) {
                val live = runCatching {
                    Shell.cmd("cat /dev/.lynx_net_active_preset 2>/dev/null").exec().out.firstOrNull()
                }.getOrNull()
                val baseline = normalizeNetworkPreset(live) ?: resolveUserNetworkPreset()
                if (baseline != "gaming" || !sharedHudPrefs.contains("user_network_preset")) {
                    recordUserNetworkPreset(baseline)
                }
                snapshotFallbackMobileDataBaseline()
            }
            turboApplied = true
            mutableApplied.value = true
            if (Build.VERSION.SDK_INT >= 29 && wifiLock?.isHeld != true) {
                runCatching {
                    val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
                    wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Lynx:NetworkTurbo")?.apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                }
            }
            val standbyVal = if (mutableCellularStandby.value) "on" else "off"
            val tcpOn = mutableTcpTuning.value
            val bin = com.noir.lynx.data.LynxSystemControlRepository.resolveNetworkBinary()
            if (bin != null) {
                val qBin = com.noir.lynx.core.shell.ShellEscape.quote(bin)
                val qStandby = com.noir.lynx.core.shell.ShellEscape.quote(standbyVal)
                if (tcpOn) {
                    Shell.cmd("$qBin network preset gaming >/dev/null 2>&1; $qBin network feature mobile_standby $qStandby >/dev/null 2>&1").exec()
                    gamingPresetApplied = true
                } else {
                    // Roll back gaming preset side-effects (tcp_buffers/fastopen/RPS/XPS/CAM 1/dbgLevel)
                    // before applying lightweight low_latency + scan_guard flags.
                    val rollbackPrefix = if (gamingPresetApplied) {
                        val qPreset = com.noir.lynx.core.shell.ShellEscape.quote(resolveUserNetworkPreset())
                        gamingPresetApplied = false
                        "$qBin network preset $qPreset >/dev/null 2>&1; "
                    } else ""
                    Shell.cmd("${rollbackPrefix}$qBin network feature low_latency on >/dev/null 2>&1; $qBin network feature scan_guard on >/dev/null 2>&1; $qBin network feature mobile_standby $qStandby >/dev/null 2>&1").exec()
                }
            } else {
                val standbyCmd = "settings put global mobile_data_always_on ${if (mutableCellularStandby.value) 1 else 0} 2>/dev/null"
                Shell.cmd("cmd wifi force-low-latency-mode enabled 2>/dev/null; settings put global wifi_scan_always_enabled 0 2>/dev/null; $standbyCmd").exec()
            }
        } else {
            turboApplied = false
            gamingPresetApplied = false
            mutableApplied.value = false
            runCatching {
                if (wifiLock?.isHeld == true) {
                    wifiLock?.release()
                }
                wifiLock = null
            }
            val bin = com.noir.lynx.data.LynxSystemControlRepository.resolveNetworkBinary()
            if (bin != null) {
                val qBin = com.noir.lynx.core.shell.ShellEscape.quote(bin)
                val qPreset = com.noir.lynx.core.shell.ShellEscape.quote(resolveUserNetworkPreset())
                Shell.cmd("$qBin network preset $qPreset >/dev/null 2>&1").exec()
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
        }
    }

    fun release() {
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedListener) }
        if (turboApplied || gamingPresetApplied || wifiLock?.isHeld == true) {
            applyNetworkTurboSync(false)
        }
    }
}
