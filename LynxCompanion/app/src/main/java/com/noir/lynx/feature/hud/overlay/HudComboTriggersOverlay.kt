package com.noir.lynx.feature.hud.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.combo.ExecutionMode
import com.noir.lynx.feature.hud.combo.HudComboManager
import com.noir.lynx.feature.hud.combo.MacroCombo
import com.noir.lynx.feature.hud.combo.MacroComboCodec
import com.noir.lynx.feature.hud.ui.HudCyan
import com.noir.lynx.feature.hud.ui.HudOrange
import com.noir.lynx.feature.hud.ui.HudRed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * In-game floating combo buttons overlay (per-game isolated, cutout-safe).
 *
 * Uses one tiny `WRAP_CONTENT` WindowManager overlay per active combo button plus one
 * compact top-center running/OFF pill window — 100% public Android SDK APIs, ZERO hidden-API
 * reflection (`OnComputeInternalInsetsListener` is blocked on Android 14+ non-SDK restrictions).
 *
 * - Normal mode: true press-and-hold for HOLD_LOOP; single tap for ONE_SHOT / TOGGLE_LOOP.
 * - Move mode (`comboManager.moveMode`): drag any button freely and save separate Portrait/Landscape spot.
 */
internal class HudComboTriggersOverlay(
    private val context: Context,
    scope: CoroutineScope,
    private val lifecycle: LifecycleOwner,
    private val savedState: SavedStateRegistryOwner,
    private val comboManager: HudComboManager,
    private val isHudOpenFlow: StateFlow<Boolean>
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val prefs = context.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)

    private class ComboWindowEntry(
        val comboId: String,
        val host: FrameLayout,
        val compose: ComposeView,
        val params: WindowManager.LayoutParams,
        var currentCombo: MacroCombo
    )

    private val buttonWindows = linkedMapOf<String, ComboWindowEntry>()
    private var pillHost: FrameLayout? = null
    private var pillCompose: ComposeView? = null
    private val pillParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        title = "LynxComboRunPill"
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        applyFullscreenOverlayWindowFlags(this)
    }

    private var lastOverlayVisible = false
    private val visibilityJob: Job
    private val pillJob: Job

    init {
        visibilityJob = scope.launch {
            val baseFlow = combine(
                comboManager.gameConfig,
                comboManager.editingComboId,
                isHudOpenFlow,
                comboManager.activeGamePackage,
                comboManager.foreground
            ) { cfg, editingId, hudOpen, gamePkg, fg ->
                val fgLower = fg.trim().lowercase()
                val hiddenForeground = fgLower == "com.noir.lynx" ||
                    fgLower.startsWith("com.noir.lynx:") ||
                    fgLower == "com.android.systemui"
                if (cfg.masterEnabled && editingId == null && !hudOpen && gamePkg.isNotBlank() && !hiddenForeground) {
                    cfg.combos.filter { it.enabled && it.taps.isNotEmpty() }
                } else {
                    emptyList()
                }
            }
            combine(baseFlow, comboManager.moveMode) { activeCombos, _ -> activeCombos }
                .collect { activeCombos ->
                    lastOverlayVisible = activeCombos.isNotEmpty()
                    reconcileButtons(activeCombos)
                }
        }

        pillJob = scope.launch {
            combine(
                comboManager.activeRunning,
                comboManager.editingComboId,
                isHudOpenFlow,
                comboManager.foreground
            ) { runningId, editingId, hudOpen, fg ->
                val fgLower = fg.trim().lowercase()
                val hiddenForeground = fgLower == "com.noir.lynx" ||
                    fgLower.startsWith("com.noir.lynx:") ||
                    fgLower == "com.android.systemui"
                runningId != null && editingId == null && !hudOpen && !hiddenForeground
            }.distinctUntilChanged().collect { showPill ->
                if (showPill) attachPill() else detachPill()
            }
        }
    }

    private fun readBounds(): HudBadgeBounds {
        val bypassCutout = prefs.getBoolean("hud_bypass_cutout", true)
        val bypassStatusBar = prefs.getBoolean("hud_bypass_status_bar", true)
        return readHudBadgeBounds(windows, null, bypassCutout, bypassStatusBar)
    }

    private fun buttonPixelSize(combo: MacroCombo): Int {
        val density = context.resources.displayMetrics.density
        val extraDp = if (comboManager.moveMode.value) 14 else 4
        return ((combo.badgeSize.dp + extraDp) * density).roundToInt().coerceAtLeast(36)
    }

    private fun positionButton(entry: ComboWindowEntry, forceLayoutUpdate: Boolean = false) {
        val bounds = readBounds()
        val isLandscape = (bounds.frame.right - bounds.frame.left) >= (bounds.frame.bottom - bounds.frame.top)
        val wPx = entry.host.width.takeIf { it > 0 } ?: buttonPixelSize(entry.currentCombo)
        val hPx = entry.host.height.takeIf { it > 0 } ?: buttonPixelSize(entry.currentCombo)
        val placed = bounds.fromFractions(
            entry.currentCombo.triggerX(isLandscape),
            entry.currentCombo.triggerY(isLandscape),
            wPx,
            hPx
        )
        if (forceLayoutUpdate || entry.params.x != placed.x || entry.params.y != placed.y) {
            entry.params.x = placed.x
            entry.params.y = placed.y
            if (entry.host.isAttachedToWindow) {
                runCatching { windows.updateViewLayout(entry.host, entry.params) }
            }
        }
    }

    private fun reconcileButtons(activeCombos: List<MacroCombo>) {
        val desiredIds = activeCombos.mapTo(mutableSetOf()) { it.id }
        val toRemove = buttonWindows.keys.filter { it !in desiredIds }
        toRemove.forEach { removeButton(it) }

        activeCombos.forEach { combo ->
            val existing = buttonWindows[combo.id]
            if (existing == null) {
                addButton(combo)
            } else {
                existing.currentCombo = combo
                positionButton(existing)
            }
        }
    }

    private fun addButton(initialCombo: MacroCombo) {
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "LynxComboBtn_${initialCombo.id}"
            gravity = Gravity.TOP or Gravity.LEFT
            applyFullscreenOverlayWindowFlags(this)
        }

        lateinit var entry: ComboWindowEntry
        val host = object : FrameLayout(context) {
            private var downRawX = 0f
            private var downRawY = 0f
            private var startWinX = 0
            private var startWinY = 0
            private var downTimeMs = 0L
            private var dragging = false
            private var holdStarted = false

            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                val moveMode = comboManager.moveMode.value
                val combo = entry.currentCombo
                val density = resources.displayMetrics.density
                val dragSlop = maxOf(ViewConfiguration.get(context).scaledTouchSlop * 1.4f, 10f * density)

                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        downTimeMs = SystemClock.uptimeMillis()
                        startWinX = lp.x
                        startWinY = lp.y
                        dragging = false
                        holdStarted = false

                        if (moveMode) {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        } else if (combo.executionMode == ExecutionMode.HOLD_LOOP) {
                            holdStarted = true
                            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            comboManager.beginHoldLoop(combo.id)
                        }
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (moveMode) {
                            val dx = event.rawX - downRawX
                            val dy = event.rawY - downRawY
                            if (!dragging && hypot(dx, dy) >= dragSlop) dragging = true
                            if (dragging) {
                                val bounds = readBounds()
                                val wPx = width.takeIf { it > 0 } ?: buttonPixelSize(combo)
                                val hPx = height.takeIf { it > 0 } ?: buttonPixelSize(combo)
                                val placed = bounds.place((startWinX + dx).roundToInt(), (startWinY + dy).roundToInt(), wPx, hPx)
                                lp.x = placed.x
                                lp.y = placed.y
                                if (isAttachedToWindow) {
                                    runCatching { windows.updateViewLayout(this, lp) }
                                }
                            }
                        }
                    }

                    MotionEvent.ACTION_UP -> {
                        if (moveMode) {
                            if (dragging) {
                                val bounds = readBounds()
                                val isLandscape = (bounds.frame.right - bounds.frame.left) >= (bounds.frame.bottom - bounds.frame.top)
                                val wPx = width.takeIf { it > 0 } ?: buttonPixelSize(combo)
                                val hPx = height.takeIf { it > 0 } ?: buttonPixelSize(combo)
                                val (fx, fy) = bounds.fractions(lp.x, lp.y, wPx, hPx)
                                val updated = combo.withTriggerPosition(fx, fy, isLandscape)
                                entry.currentCombo = updated
                                comboManager.updateCombo(updated)
                            }
                        } else if (combo.executionMode == ExecutionMode.HOLD_LOOP) {
                            if (holdStarted) {
                                holdStarted = false
                                comboManager.endHoldLoop()
                            }
                        } else {
                            val elapsed = SystemClock.uptimeMillis() - downTimeMs
                            if (elapsed in 0L..1200L) {
                                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                comboManager.executeCombo(combo.id)
                            }
                        }
                        dragging = false
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        if (moveMode && dragging) {
                            val bounds = readBounds()
                            val isLandscape = (bounds.frame.right - bounds.frame.left) >= (bounds.frame.bottom - bounds.frame.top)
                            val wPx = width.takeIf { it > 0 } ?: buttonPixelSize(combo)
                            val hPx = height.takeIf { it > 0 } ?: buttonPixelSize(combo)
                            val (fx, fy) = bounds.fractions(lp.x, lp.y, wPx, hPx)
                            val updated = combo.withTriggerPosition(fx, fy, isLandscape)
                            entry.currentCombo = updated
                            comboManager.updateCombo(updated)
                        } else if (holdStarted) {
                            // Do not let a synthetic cmd-input tap cancel an active HOLD_LOOP mid-press.
                            if (!comboManager.isInjectingSyntheticTap()) {
                                holdStarted = false
                                comboManager.endHoldLoop()
                            }
                        }
                        dragging = false
                    }
                }
                return true
            }
        }.apply {
            setViewTreeLifecycleOwner(lifecycle)
            setViewTreeSavedStateRegistryOwner(savedState)
        }

        val compose = ComposeView(AppLocale.wrap(context)).apply {
            setContent {
                ComboSingleTriggerBadge(comboId = initialCombo.id, comboManager = comboManager)
            }
        }
        host.addView(compose)
        entry = ComboWindowEntry(initialCombo.id, host, compose, lp, initialCombo)

        host.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) {
                positionButton(entry, forceLayoutUpdate = true)
            }
        }
        host.setOnApplyWindowInsetsListener { _, insets ->
            host.post { positionButton(entry, forceLayoutUpdate = true) }
            insets
        }

        positionButton(entry, forceLayoutUpdate = false)
        runCatching {
            windows.addView(host, lp)
            buttonWindows[initialCombo.id] = entry
        }.onFailure { err ->
            android.util.Log.e("LynxComboTriggers", "addView failed for ${initialCombo.id}", err)
            compose.disposeComposition()
        }
    }

    private fun removeButton(id: String) {
        val entry = buttonWindows.remove(id) ?: return
        runCatching { windows.removeView(entry.host) }
        entry.compose.disposeComposition()
    }

    private fun attachPill() {
        if (pillHost != null) return
        val density = context.resources.displayMetrics.density
        val bounds = readBounds()
        pillParams.y = bounds.frame.top + (12f * density).roundToInt()
        val newHost = FrameLayout(context).apply {
            setViewTreeLifecycleOwner(lifecycle)
            setViewTreeSavedStateRegistryOwner(savedState)
        }
        val newCompose = ComposeView(AppLocale.wrap(context)).apply {
            setContent {
                ComboRunningPillContent(comboManager = comboManager)
            }
        }
        newHost.addView(newCompose)
        runCatching {
            windows.addView(newHost, pillParams)
            pillHost = newHost
            pillCompose = newCompose
        }.onFailure { err ->
            android.util.Log.e("LynxComboTriggers", "addView failed for run pill", err)
            newCompose.disposeComposition()
        }
    }

    private fun detachPill() {
        val currentHost = pillHost
        val currentCompose = pillCompose
        pillHost = null
        pillCompose = null
        if (currentHost != null) {
            runCatching { windows.removeView(currentHost) }
        }
        currentCompose?.disposeComposition()
    }

    fun close() {
        visibilityJob.cancel()
        pillJob.cancel()
        buttonWindows.keys.toList().forEach { removeButton(it) }
        detachPill()
    }
}

@Composable
private fun ComboSingleTriggerBadge(
    comboId: String,
    comboManager: HudComboManager
) {
    val gameCfg by comboManager.gameConfig.collectAsState()
    val activeRunningId by comboManager.activeRunning.collectAsState()
    val moveMode by comboManager.moveMode.collectAsState()
    val combo = gameCfg.combos.firstOrNull { it.id == comboId } ?: return
    val isRunning = activeRunningId == combo.id
    val sizeDp = combo.badgeSize.dp.dp

    val borderColor by animateColorAsState(
        targetValue = when {
            moveMode -> HudOrange
            isRunning -> HudCyan
            else -> Color.White.copy(alpha = 0.65f)
        },
        animationSpec = tween(160),
        label = "comboBorder"
    )

    Box(
        modifier = Modifier
            .padding(2.dp)
            .alpha(if (moveMode) 1f else combo.badgeOpacityPct.coerceIn(40, 100) / 100f),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = if (isRunning) Color(0xF0003322) else Color(0xE0111216),
            border = BorderStroke(if (isRunning || moveMode) 2.dp else 1.3.dp, borderColor),
            shadowElevation = if (isRunning || moveMode) 8.dp else 4.dp,
            modifier = Modifier.size(sizeDp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = combo.displayBadge,
                    fontSize = if (combo.displayBadge.length >= 3) 12.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        moveMode -> HudOrange
                        isRunning -> HudCyan
                        else -> Color.White
                    }
                )
            }
        }
        if (moveMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .clip(RoundedCornerShape(4.dp))
                    .background(HudOrange)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text("Geser", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
        }
    }
}

@Composable
private fun ComboRunningPillContent(comboManager: HudComboManager) {
    val gameCfg by comboManager.gameConfig.collectAsState()
    val activeRunningId by comboManager.activeRunning.collectAsState()
    val runningStepIdx by comboManager.runningStepIndex.collectAsState()
    val runningHoldMs by comboManager.runningHoldMs.collectAsState()
    val runningCombo = gameCfg.combos.firstOrNull { it.id == activeRunningId } ?: return

    val statusText = if (runningHoldMs >= 100L) {
        "${runningCombo.displayBadge} tahan ${MacroComboCodec.formatSecondsDisplay(runningHoldMs)} · ${runningStepIdx + 1}/${runningCombo.taps.size}"
    } else {
        val idx = (runningStepIdx + 1).coerceAtLeast(1)
        "${runningCombo.displayBadge} jalan · $idx/${runningCombo.taps.size}"
    }

    Surface(
        shape = CircleShape,
        color = Color(0xEB121418),
        border = BorderStroke(1.2.dp, HudCyan),
        shadowElevation = 10.dp,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (runningHoldMs >= 100L) HudOrange else HudCyan)
            )
            Text(
                text = statusText,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Surface(
                onClick = { comboManager.stopExecution() },
                shape = CircleShape,
                color = HudRed,
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("OFF", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
