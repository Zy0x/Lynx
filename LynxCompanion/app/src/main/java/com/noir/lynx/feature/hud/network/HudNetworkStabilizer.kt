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

/**
 * Per-game Dual-Channel Network Turbo Manager.
 * Every game stores its own turbo/standby/TCP settings via [HudPerGameConfigStore]
 * and restores OEM networking automatically when exiting the game or closing the HUD.
 */
class HudNetworkStabilizer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: SharedPreferences,
    private val perGameStore: HudPerGameConfigStore = HudPerGameConfigStore(context),
) {
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    @Volatile private var activePackage: String? = null
    @Volatile private var turboApplied: Boolean = false

    private val mutableTurbo = MutableStateFlow(false)
    val turboEnabled = mutableTurbo.asStateFlow()

    private val mutableCellularStandby = MutableStateFlow(false)
    val cellularStandby = mutableCellularStandby.asStateFlow()

    private val mutableTcpTuning = MutableStateFlow(false)
    val tcpTuning = mutableTcpTuning.asStateFlow()

    private var wifiLock: WifiManager.WifiLock? = null

    private val sharedListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        val pkg = activePackage ?: return@OnSharedPreferenceChangeListener
        when (key) {
            "hud_net_turbo" -> {
                val enabled = sp.getBoolean("hud_net_turbo", false)
                mutableTurbo.value = enabled
                perGameStore.update(pkg) { it.copy(netTurboEnabled = enabled) }
                applyNetworkTurbo(enabled)
            }
            "hud_net_cellular_standby" -> {
                val enabled = sp.getBoolean("hud_net_cellular_standby", false)
                mutableCellularStandby.value = enabled
                perGameStore.update(pkg) { it.copy(netCellularStandby = enabled) }
                if (mutableTurbo.value) applyNetworkTurbo(true)
            }
            "hud_net_tcp_tuning" -> {
                val enabled = sp.getBoolean("hud_net_tcp_tuning", false)
                mutableTcpTuning.value = enabled
                perGameStore.update(pkg) { it.copy(netTcpTuning = enabled) }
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
        } else if (turboApplied) {
            applyNetworkTurbo(false)
        }
    }

    fun exitGameScope() {
        activePackage = null
        mutableTurbo.value = false
        mutableCellularStandby.value = false
        mutableTcpTuning.value = false
        if (turboApplied || wifiLock?.isHeld == true) {
            applyNetworkTurbo(false)
        }
    }

    fun setTurboEnabled(enabled: Boolean) {
        mutableTurbo.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(netTurboEnabled = enabled) }
        } else {
            prefs.edit().putBoolean("net_turbo_enabled", enabled).apply()
        }
        applyNetworkTurbo(enabled)
    }

    fun setCellularStandby(enabled: Boolean) {
        mutableCellularStandby.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(netCellularStandby = enabled) }
        } else {
            prefs.edit().putBoolean("net_cellular_standby", enabled).apply()
        }
        if (mutableTurbo.value) {
            applyNetworkTurbo(true)
        }
    }

    fun setTcpTuning(enabled: Boolean) {
        mutableTcpTuning.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(netTcpTuning = enabled) }
        } else {
            prefs.edit().putBoolean("net_tcp_tuning", enabled).apply()
        }
        if (mutableTurbo.value) {
            applyNetworkTurbo(true)
        }
    }

    private fun applyNetworkTurbo(enable: Boolean) {
        scope.launch(Dispatchers.IO) { applyNetworkTurboSync(enable) }
    }

    private fun resolveUserNetworkPreset(): String {
        val valid = setOf("oem", "balanced", "gaming", "powersave")
        val saved = sharedHudPrefs.getString("user_network_preset", null)?.trim()?.lowercase()
        if (!saved.isNullOrBlank() && saved in valid) return saved
        // Fallback to config.json network.preset / network.active_preset before defaulting to "balanced"
        val cfgRaw = runCatching {
            Shell.cmd(
                "if [ -s /data/adb/modules/Lynx/config.json ]; then cat /data/adb/modules/Lynx/config.json; " +
                    "elif [ -s /data/adb/lynx/config.json ]; then cat /data/adb/lynx/config.json; fi"
            ).exec().out.joinToString("\n")
        }.getOrDefault("")
        if (cfgRaw.isNotBlank()) {
            val fromCfg = runCatching {
                val net = org.json.JSONObject(cfgRaw).optJSONObject("network")
                (net?.optString("preset", "")?.ifBlank { net.optString("active_preset", "") })
                    ?.trim()?.lowercase()
            }.getOrNull()
            if (!fromCfg.isNullOrBlank() && fromCfg in valid) {
                sharedHudPrefs.edit().putString("user_network_preset", fromCfg).apply()
                return fromCfg
            }
        }
        return "balanced"
    }

    fun recordUserNetworkPreset(preset: String) {
        val norm = preset.trim().lowercase()
        if (norm in setOf("oem", "balanced", "gaming", "powersave")) {
            sharedHudPrefs.edit().putString("user_network_preset", norm).apply()
        }
    }

    private fun applyNetworkTurboSync(enable: Boolean) {
        if (enable) {
            // Snapshot user's baseline preset before engaging per-game turbo
            if (!turboApplied && !sharedHudPrefs.contains("user_network_preset")) {
                recordUserNetworkPreset(resolveUserNetworkPreset())
            }
            turboApplied = true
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
            val bin = com.noir.lynx.data.LynxSystemControlRepository.resolveNetworkBinary()
            if (bin != null) {
                val qBin = com.noir.lynx.core.shell.ShellEscape.quote(bin)
                val qStandby = com.noir.lynx.core.shell.ShellEscape.quote(standbyVal)
                val presetCmd = if (mutableTcpTuning.value) {
                    "$qBin network preset gaming >/dev/null 2>&1"
                } else {
                    "$qBin network feature low_latency on >/dev/null 2>&1; $qBin network feature scan_guard on >/dev/null 2>&1"
                }
                Shell.cmd("$presetCmd; $qBin network feature mobile_standby $qStandby >/dev/null 2>&1").exec()
            } else {
                val standbyCmd = "settings put global mobile_data_always_on ${if (mutableCellularStandby.value) 1 else 0} 2>/dev/null"
                Shell.cmd("cmd wifi force-low-latency-mode enabled 2>/dev/null; settings put global wifi_scan_always_enabled 0 2>/dev/null; $standbyCmd").exec()
            }
        } else {
            turboApplied = false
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
                Shell.cmd("cmd wifi force-low-latency-mode disabled 2>/dev/null; settings put global wifi_scan_always_enabled 1 2>/dev/null").exec()
            }
        }
    }

    fun release() {
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedListener) }
        if (turboApplied || wifiLock?.isHeld == true) {
            applyNetworkTurboSync(false)
        }
    }
}
