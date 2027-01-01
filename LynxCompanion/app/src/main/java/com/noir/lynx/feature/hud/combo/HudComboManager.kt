package com.noir.lynx.feature.hud.combo

import android.content.Context
import android.content.SharedPreferences
import android.os.PowerManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Universal Macro Combo Manager.
 * Handles storage, live editing, TouchShare export/import, and low-latency root execution.
 */
class HudComboManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: SharedPreferences
) {
    private val sharedHudPrefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
    private val mutableCombos = MutableStateFlow(loadCombos())
    val combos = mutableCombos.asStateFlow()

    private val mutableActiveRunning = MutableStateFlow<String?>(null)
    val activeRunning = mutableActiveRunning.asStateFlow()

    private val mutableEditingComboId = MutableStateFlow<String?>(null)
    val editingComboId = mutableEditingComboId.asStateFlow()

    private val mutableForeground = MutableStateFlow("")
    val foreground = mutableForeground.asStateFlow()

    @Volatile private var screenWidth = 0
    @Volatile private var screenHeight = 0
    @Volatile private var hudOpen = false

    private var executionJob: Job? = null
    private val runToken = AtomicLong(0)

    private val sharedListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == "hud_macro_combos_v2") {
            val pkg = activeComboPackage
            val hasPerGameOverride = pkg != null && !perGameStore.load(pkg).macroCombosRaw.isNullOrBlank()
            if (!hasPerGameOverride) {
                val parsed = MacroComboCodec.parseList(sp.getString("hud_macro_combos_v2", null))
                mutableCombos.value = parsed
            }
        }
    }

    private val perGameStore by lazy { com.noir.lynx.feature.hud.data.HudPerGameConfigStore(context) }
    @Volatile private var activeComboPackage: String? = null

    init {
        runCatching {
            val dm = context.resources.displayMetrics
            screenWidth = dm.widthPixels
            screenHeight = dm.heightPixels
        }
        sharedHudPrefs.registerOnSharedPreferenceChangeListener(sharedListener)
    }

    private fun loadCombos(): List<MacroCombo> {
        val pkg = activeComboPackage
        if (pkg != null) {
            val perGameRaw = perGameStore.load(pkg).macroCombosRaw
            if (!perGameRaw.isNullOrBlank()) {
                return MacroComboCodec.parseList(perGameRaw)
            }
        }
        val raw = sharedHudPrefs.getString("hud_macro_combos_v2", null)
            ?: prefs.getString("macro_combos_v2", null)
        return MacroComboCodec.parseList(raw)
    }

    fun saveCombos(updated: List<MacroCombo>) {
        mutableCombos.value = updated
        val encoded = MacroComboCodec.encodeList(updated)
        val pkg = activeComboPackage
        if (pkg != null) {
            perGameStore.update(pkg) { it.copy(macroCombosRaw = encoded) }
        } else {
            prefs.edit().putString("macro_combos_v2", encoded).apply()
            sharedHudPrefs.edit().putString("hud_macro_combos_v2", encoded).apply()
        }
    }

    fun updateCombo(combo: MacroCombo) {
        val current = mutableCombos.value.toMutableList()
        val index = current.indexOfFirst { it.id == combo.id }
        if (index >= 0) {
            current[index] = combo
        } else {
            current.add(combo)
        }
        saveCombos(current)
    }

    fun addCombo(): MacroCombo {
        val current = mutableCombos.value
        val newCombo = MacroComboCodec.nextCombo(current)
        saveCombos(current + newCombo)
        return newCombo
    }

    fun removeCombo(id: String) {
        val current = mutableCombos.value
        if (current.size > 1) {
            saveCombos(current.filter { it.id != id })
        }
    }

    fun setEditing(comboId: String?) {
        stopExecution()
        mutableEditingComboId.value = comboId
    }

    fun updateDimensions(pkg: String, isHudOpen: Boolean, w: Int, h: Int) {
        val normPkg = com.noir.lynx.feature.hud.data.HudPerGameConfig.normalizePkgKey(pkg)
        if (normPkg != activeComboPackage) {
            stopExecution()
            activeComboPackage = normPkg
            mutableCombos.value = loadCombos()
        } else if (mutableActiveRunning.value != null && (pkg != mutableForeground.value || w != screenWidth || h != screenHeight)) {
            stopExecution()
        }
        mutableForeground.value = pkg
        hudOpen = isHudOpen
        screenWidth = w
        screenHeight = h
    }

    fun executeCombo(comboId: String, forceStopIfRunning: Boolean = true) {
        if (mutableActiveRunning.value == comboId) {
            if (forceStopIfRunning) {
                stopExecution()
            }
            return
        }

        stopExecution()
        val target = mutableCombos.value.find { it.id == comboId } ?: return
        val dm = runCatching { context.resources.displayMetrics }.getOrNull()
        val w = if (screenWidth > 0) screenWidth else (dm?.widthPixels ?: 1080).coerceAtLeast(1080)
        val h = if (screenHeight > 0) screenHeight else (dm?.heightPixels ?: 2400).coerceAtLeast(1920)
        if (target.taps.isEmpty() || w <= 0 || h <= 0) return

        val token = runToken.incrementAndGet()
        mutableActiveRunning.value = comboId
        android.util.Log.i("LynxCombo", "Executing combo ${target.id} (${target.name}) with ${target.taps.size} taps on ${w}x${h}")

        executionJob = scope.launch(Dispatchers.IO) {
            try {
                val expectedPkg = mutableForeground.value

                var loopCount = 0
                val maxLoops = if (target.executionMode == ExecutionMode.ONE_SHOT) 1 else 50

                while (isActive && loopCount < maxLoops && runToken.get() == token) {
                    val powerManager = context.getSystemService(PowerManager::class.java)
                    if (powerManager?.isInteractive != true) break
                    if (expectedPkg.isNotBlank() && expectedPkg != mutableForeground.value) break

                    for (touch in target.taps) {
                        if (!isActive || runToken.get() != token) break

                        if (touch.delayBeforeMs > 0L) {
                            delay(touch.delayBeforeMs.coerceIn(5L, 5000L))
                        }

                        val pixelX = touch.toPixelX(w)
                        val pixelY = touch.toPixelY(h)
                        val cmd = "input tap $pixelX $pixelY"

                        val success = runCatching {
                            Shell.cmd(cmd).submit()
                            true
                        }.getOrElse {
                            runInterruptible {
                                val suBin = com.noir.lynx.data.LynxRepository.getSuBinary()
                                val p = ProcessBuilder(suBin, "-c", cmd).redirectErrorStream(true).start()
                                try { p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0 }
                                finally { p.destroy() }
                            }
                        }
                        if (!success) break
                    }

                    loopCount++
                    if (target.executionMode == ExecutionMode.HOLD_LOOP && loopCount < maxLoops) {
                        delay(target.loopDelayMs.coerceIn(50L, 5000L))
                    }
                }
            } finally {
                if (runToken.get() == token) {
                    mutableActiveRunning.value = null
                }
            }
        }
    }

    fun stopExecution() {
        runToken.incrementAndGet()
        executionJob?.cancel()
        executionJob = null
        mutableActiveRunning.value = null
    }

    fun release() {
        stopExecution()
        runCatching { sharedHudPrefs.unregisterOnSharedPreferenceChangeListener(sharedListener) }
    }
}
