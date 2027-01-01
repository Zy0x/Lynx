package com.noir.lynx.feature.hud.touch

import android.content.Context
import android.content.SharedPreferences
import com.noir.lynx.feature.hud.data.HudPerGameConfigStore
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Per-game ZoneTouch Master & Esports Touch Engine Manager.
 *
 * - Inherits global defaults from `lynx_hud_prefs` unless explicitly overridden per game in
 *   [HudPerGameConfigStore] (so touching Auto-Skip or Network never silently disables ZoneTouch).
 * - Delegates all hardware reads/writes/snapshots to [ZoneTouchHardwareEngine].
 * - Serializes every apply/restore via [Mutex] + generation token so rapid toggles never race.
 * - Strictly gates Sampling Rate Maximize on Esports Master ON.
 */
class HudZoneTouchManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: SharedPreferences,
    private val perGameStore: HudPerGameConfigStore = HudPerGameConfigStore(context),
) {
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private val opMutex = Mutex()
    private val opGeneration = AtomicLong(0L)

    @Volatile private var activePackage: String? = null
    @Volatile private var appliedAnyHardware: Boolean = false

    private val mutableEsports = MutableStateFlow(false)
    val esportsEnabled = mutableEsports.asStateFlow()

    private val mutableSamplingBoost = MutableStateFlow(false)
    val samplingBoost = mutableSamplingBoost.asStateFlow()

    private val mutableHardwareState = MutableStateFlow(ZoneTouchHardwareState())
    val hardwareState = mutableHardwareState.asStateFlow()

    private val sharedListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        val pkg = activePackage ?: return@OnSharedPreferenceChangeListener
        if (key != "hud_touch_esports" && key != "hud_touch_sampling") return@OnSharedPreferenceChangeListener
        val cfg = perGameStore.load(pkg)
        // Never overwrite an explicit per-game override when global defaults change in the Companion app.
        when (key) {
            "hud_touch_esports" -> if (cfg.touchEsportsEnabled == null) {
                val enabled = sp.getBoolean("hud_touch_esports", false)
                mutableEsports.value = enabled
                if (!enabled) mutableSamplingBoost.value = false
                scheduleSync()
            }
            "hud_touch_sampling" -> if (cfg.touchSamplingBoost == null) {
                val enabled = sp.getBoolean("hud_touch_sampling", false)
                mutableSamplingBoost.value = enabled
                scheduleSync()
            }
        }
    }

    init {
        sharedHudPrefs.registerOnSharedPreferenceChangeListener(sharedListener)
    }

    fun applyForGame(pkg: String, esports: Boolean, sampling: Boolean) {
        activePackage = pkg
        val effectiveSampling = esports && sampling
        mutableEsports.value = esports
        mutableSamplingBoost.value = effectiveSampling
        if (esports) {
            scheduleSync()
        } else if (appliedAnyHardware || ZoneTouchHardwareEngine.hasOrphanedActiveState()) {
            restore()
        } else {
            scope.launch(Dispatchers.IO) {
                mutableHardwareState.value = ZoneTouchHardwareEngine.probe()
            }
        }
    }

    fun exitGameScope() {
        activePackage = null
        mutableEsports.value = false
        mutableSamplingBoost.value = false
        if (appliedAnyHardware) {
            restore()
        }
    }

    fun setEsportsEnabled(enabled: Boolean) {
        mutableEsports.value = enabled
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { cfg ->
                cfg.copy(
                    touchEsportsEnabled = enabled,
                    touchSamplingBoost = if (enabled) (cfg.touchSamplingBoost ?: mutableSamplingBoost.value) else false
                )
            }
        }
        if (!enabled) {
            mutableSamplingBoost.value = false
        }
        scheduleSync()
    }

    fun setSamplingBoost(enabled: Boolean) {
        val next = mutableEsports.value && enabled
        mutableSamplingBoost.value = next
        val pkg = activePackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(touchSamplingBoost = next) }
        }
        scheduleSync()
    }

    fun refreshHardwareState() {
        scope.launch(Dispatchers.IO) {
            mutableHardwareState.value = ZoneTouchHardwareEngine.probe()
        }
    }

    fun release() {
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedListener) }
        opGeneration.incrementAndGet()
        if (appliedAnyHardware) {
            appliedAnyHardware = false
            ZoneTouchHardwareEngine.restoreSyncBlocking()
        }
    }

    fun restore() {
        val gen = opGeneration.incrementAndGet()
        scope.launch(Dispatchers.IO) {
            opMutex.withLock {
                if (gen != opGeneration.get()) return@withLock
                appliedAnyHardware = false
                mutableHardwareState.value = ZoneTouchHardwareEngine.restore()
            }
        }
    }

    private fun scheduleSync() {
        val gen = opGeneration.incrementAndGet()
        val esports = mutableEsports.value
        val sampling = esports && mutableSamplingBoost.value
        scope.launch(Dispatchers.IO) {
            opMutex.withLock {
                if (gen != opGeneration.get()) return@withLock
                if (esports) {
                    val result = ZoneTouchHardwareEngine.apply(esports = true, sampling = sampling)
                    appliedAnyHardware = result.lastApplyOk == true || result.zoneTouchFlagActive
                    mutableHardwareState.value = result
                } else if (appliedAnyHardware || ZoneTouchHardwareEngine.hasOrphanedActiveState()) {
                    appliedAnyHardware = false
                    mutableHardwareState.value = ZoneTouchHardwareEngine.restore()
                } else {
                    mutableHardwareState.value = ZoneTouchHardwareEngine.probe()
                }
            }
        }
    }
}
