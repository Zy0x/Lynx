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
 * Per-game ZoneTouch Master & Infinix-style Touch Sensitivity Manager.
 *
 * - Inherits global defaults from `lynx_hud_prefs` unless explicitly overridden per game in
 *   [HudPerGameConfigStore].
 * - Delegates all hardware reads/writes/snapshots to [ZoneTouchHardwareEngine].
 * - Serializes every apply/restore via [Mutex] + generation token so rapid toggles never race.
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

    private val mutableProfile = MutableStateFlow(ZoneTouchProfile())
    val profile = mutableProfile.asStateFlow()

    private val mutableAutoMaxHz = MutableStateFlow(false)
    val autoMaxHz = mutableAutoMaxHz.asStateFlow()

    private val mutableHardwareState = MutableStateFlow(ZoneTouchHardwareState())
    val hardwareState = mutableHardwareState.asStateFlow()

    private val watchedKeys = setOf(
        "hud_touch_esports",
        "hud_touch_sampling",
        "hud_touch_tap_boost",
        "hud_touch_swipe_gain",
        "hud_touch_micro_acc",
        "hud_touch_edge_guard",
        "hud_touch_auto_max_hz"
    )

    private val sharedListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        val pkg = activePackage ?: return@OnSharedPreferenceChangeListener
        if (key == null || key !in watchedKeys) return@OnSharedPreferenceChangeListener
        val cfg = perGameStore.load(pkg)
        when (key) {
            "hud_touch_esports" -> if (cfg.touchEsportsEnabled == null) {
                val enabled = sp.getBoolean("hud_touch_esports", false)
                mutableEsports.value = enabled
                if (!enabled) mutableSamplingBoost.value = false
                scheduleSync()
            }
            "hud_touch_sampling" -> if (cfg.touchSamplingBoost == null) {
                mutableSamplingBoost.value = sp.getBoolean("hud_touch_sampling", false)
                scheduleSync()
            }
            "hud_touch_tap_boost" -> if (cfg.touchTapBoostLevel == null) {
                mutableProfile.value = mutableProfile.value.copy(tapBoostLevel = sp.getInt(key, 2))
                scheduleSync()
            }
            "hud_touch_swipe_gain" -> if (cfg.touchSwipeGain == null) {
                mutableProfile.value = mutableProfile.value.copy(swipeGainLevel = sp.getInt(key, -1))
                scheduleSync()
            }
            "hud_touch_micro_acc" -> if (cfg.touchMicroAccuracy == null) {
                mutableProfile.value = mutableProfile.value.copy(microAccuracyLevel = sp.getInt(key, 0))
                scheduleSync()
            }
            "hud_touch_edge_guard" -> if (cfg.touchEdgeGuardPx == null) {
                mutableProfile.value = mutableProfile.value.copy(edgeGuardPx = sp.getInt(key, -1))
                scheduleSync()
            }
            "hud_touch_auto_max_hz" -> if (cfg.touchAutoMaxHz == null) {
                mutableAutoMaxHz.value = sp.getBoolean(key, false)
                scheduleSync()
            }
        }
    }

    init {
        sharedHudPrefs.registerOnSharedPreferenceChangeListener(sharedListener)
    }

    fun applyForGame(
        pkg: String,
        esports: Boolean,
        sampling: Boolean,
        touchProfile: ZoneTouchProfile = ZoneTouchProfile(),
        autoMaxHz: Boolean = false
    ) {
        activePackage = pkg
        val effectiveSampling = esports && sampling
        mutableEsports.value = esports
        mutableSamplingBoost.value = effectiveSampling
        mutableProfile.value = touchProfile.normalized()
        mutableAutoMaxHz.value = autoMaxHz
        if (esports) {
            scheduleSync()
        } else if (appliedAnyHardware || ZoneTouchHardwareEngine.hasOrphanedActiveState()) {
            restore()
        } else {
            scope.launch(Dispatchers.IO) {
                mutableHardwareState.value = ZoneTouchHardwareEngine.probe(context)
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
        if (!enabled) mutableSamplingBoost.value = false
        scheduleSync()
    }

    fun setSamplingBoost(enabled: Boolean) {
        val next = mutableEsports.value && enabled
        mutableSamplingBoost.value = next
        activePackage?.let { pkg -> perGameStore.update(pkg) { it.copy(touchSamplingBoost = next) } }
        scheduleSync()
    }

    fun setTapBoostLevel(level: Int) {
        val safe = level.coerceIn(0, 2)
        mutableProfile.value = mutableProfile.value.copy(tapBoostLevel = safe)
        activePackage?.let { pkg -> perGameStore.update(pkg) { it.copy(touchTapBoostLevel = safe) } }
        if (mutableEsports.value) scheduleSync()
    }

    fun setSwipeGain(level: Int) {
        val safe = if (level < 0) -1 else level.coerceIn(0, 12)
        mutableProfile.value = mutableProfile.value.copy(swipeGainLevel = safe)
        activePackage?.let { pkg -> perGameStore.update(pkg) { it.copy(touchSwipeGain = safe) } }
        if (mutableEsports.value) scheduleSync()
    }

    fun setMicroAccuracy(level: Int) {
        val safe = if (level < 0) -1 else level.coerceIn(0, 3)
        mutableProfile.value = mutableProfile.value.copy(microAccuracyLevel = safe)
        activePackage?.let { pkg -> perGameStore.update(pkg) { it.copy(touchMicroAccuracy = safe) } }
        if (mutableEsports.value) scheduleSync()
    }

    fun setEdgeGuardPx(px: Int) {
        val safe = if (px < 0) -1 else px.coerceIn(0, 240)
        mutableProfile.value = mutableProfile.value.copy(edgeGuardPx = safe)
        activePackage?.let { pkg -> perGameStore.update(pkg) { it.copy(touchEdgeGuardPx = safe) } }
        if (mutableEsports.value) scheduleSync()
    }

    fun setAutoMaxHz(enabled: Boolean) {
        mutableAutoMaxHz.value = enabled
        activePackage?.let { pkg -> perGameStore.update(pkg) { it.copy(touchAutoMaxHz = enabled) } }
        if (mutableEsports.value) scheduleSync()
    }

    fun refreshHardwareState() {
        scope.launch(Dispatchers.IO) {
            mutableHardwareState.value = ZoneTouchHardwareEngine.probe(context)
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
                mutableHardwareState.value = ZoneTouchHardwareEngine.restore(context)
            }
        }
    }

    private fun scheduleSync() {
        val gen = opGeneration.incrementAndGet()
        val esports = mutableEsports.value
        val sampling = esports && mutableSamplingBoost.value
        val prof = mutableProfile.value
        val maxHz = mutableAutoMaxHz.value
        scope.launch(Dispatchers.IO) {
            opMutex.withLock {
                if (gen != opGeneration.get()) return@withLock
                if (esports) {
                    val result = ZoneTouchHardwareEngine.apply(
                        esports = true,
                        sampling = sampling,
                        profile = prof,
                        context = context,
                        autoMaxHz = maxHz
                    )
                    appliedAnyHardware = result.lastApplyOk == true || result.zoneTouchFlagActive
                    mutableHardwareState.value = result
                } else if (appliedAnyHardware || ZoneTouchHardwareEngine.hasOrphanedActiveState()) {
                    appliedAnyHardware = false
                    mutableHardwareState.value = ZoneTouchHardwareEngine.restore(context)
                } else {
                    mutableHardwareState.value = ZoneTouchHardwareEngine.probe(context)
                }
            }
        }
    }
}
