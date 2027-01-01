package com.noir.lynx.feature.hud.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.autoskip.RootFrameProbeClient
import com.noir.lynx.feature.hud.autoskip.RootTapPipeClient
import com.noir.lynx.feature.hud.combo.ComboSnapshotHelper
import com.noir.lynx.feature.hud.combo.HudComboManager
import com.noir.lynx.feature.hud.combo.MacroCombo
import com.noir.lynx.feature.hud.combo.MacroComboCodec
import com.noir.lynx.feature.hud.combo.MacroLimits
import com.noir.lynx.feature.hud.combo.RecordedTouch
import com.noir.lynx.feature.hud.ui.HudCyan
import com.noir.lynx.feature.hud.ui.HudOrange
import com.noir.lynx.feature.hud.ui.HudRed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.roundToInt

/**
 * In-Game Precision Combo Recorder & Editor Window (Infinix Game Booster / XArena style).
 *
 * Uses pure in-overlay modal cards (NEVER `Dialog()` / sub-windows) so `:hud` never throws
 * `WindowManager$BadTokenException` when opening Rename or Timing editors.
 */
internal class HudComboRecorderWindow(
    private val context: Context,
    private val scope: CoroutineScope,
    private val lifecycle: LifecycleOwner,
    private val savedState: SavedStateRegistryOwner,
    private val comboManager: HudComboManager,
    private val onClosePlacer: (reopenPanel: Boolean) -> Unit
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val frameProbe = RootFrameProbeClient(scope)
    private val tapPipe = RootTapPipeClient(scope)

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        title = "LynxComboRecorderOverlay"
        gravity = Gravity.TOP or Gravity.START
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        applyFullscreenOverlayWindowFlags(this)
    }

    private var host: FrameLayout? = null
    private var compose: ComposeView? = null
    private var attached = false
    private val visibilityJob = scope.launch {
        comboManager.editingComboId.map { it != null }.distinctUntilChanged().collect { editing ->
            if (editing) attach() else detach()
        }
    }

    fun setWindowFocusable(focusable: Boolean) {
        val apply = {
            if (focusable) {
                params.flags = params.flags and
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() and
                    WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM.inv() and
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
                params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            } else {
                params.flags = (params.flags or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
            }
            val currentHost = host
            if (attached && currentHost != null && currentHost.isAttachedToWindow) {
                val res = runCatching { windows.updateViewLayout(currentHost, params) }
                if (res.isFailure) {
                    android.util.Log.e("LynxComboFocus", "updateViewLayout failed focusable=$focusable", res.exceptionOrNull())
                } else {
                    android.util.Log.i("LynxComboFocus", "updateViewLayout OK focusable=$focusable flags=0x${params.flags.toString(16)} sim=0x${params.softInputMode.toString(16)}")
                }
                if (focusable) {
                    currentHost.isFocusable = true
                    currentHost.isFocusableInTouchMode = true
                    if (currentHost.findFocus() == null) currentHost.requestFocus()
                } else {
                    runCatching {
                        val imm = context.getSystemService(InputMethodManager::class.java)
                        imm?.hideSoftInputFromWindow(currentHost.windowToken, 0)
                    }
                }
            } else {
                android.util.Log.w("LynxComboFocus", "Skipped setWindowFocusable($focusable) attached=$attached host=${currentHost != null} isAttached=${currentHost?.isAttachedToWindow}")
            }
        }
        val currentHost = host
        if (currentHost != null) currentHost.post { apply() } else apply()
    }

    private suspend fun captureCleanScreenshot(pkg: String, comboId: String): Triple<String, Long, Boolean>? {
        val currentHost = host ?: return null
        val slug = GameSkipProfileRegistry.sanitizeSceneSlug(pkg.ifBlank { "game" })
        withContext(Dispatchers.Main) { currentHost.visibility = View.INVISIBLE }
        delay(180L)
        return try {
            withContext(Dispatchers.IO) {
                frameProbe.captureFrame { stream ->
                    val hdr = ByteArray(16)
                    if (readExact(stream, hdr, 0, 16) < 16) return@captureFrame null
                    val parsed = GenshinSkipEngine.parseScreencapHeader(hdr) ?: return@captureFrame null
                    if (parsed.width <= 0 || parsed.height <= 0) return@captureFrame null
                    val rowStride = parsed.width * 4
                    val scale = if (maxOf(parsed.width, parsed.height) > 1400) 2 else 1
                    val outW = (parsed.width / scale).coerceAtLeast(1)
                    val outH = (parsed.height / scale).coerceAtLeast(1)
                    val outPixels = IntArray(outW * outH)
                    val rowBuf = ByteArray(rowStride)
                    val rOff = if (parsed.isBgra) 2 else 0
                    val bOff = if (parsed.isBgra) 0 else 2
                    for (y in 0 until parsed.height) {
                        if (readExact(stream, rowBuf, 0, rowStride) < rowStride) break
                        if (y % scale != 0) continue
                        val dstY = y / scale
                        if (dstY >= outH) continue
                        val dstBase = dstY * outW
                        for (x in 0 until outW) {
                            val p = (x * scale) * 4
                            if (p + 3 < rowBuf.size) {
                                val r = rowBuf[p + rOff].toInt() and 0xFF
                                val g = rowBuf[p + 1].toInt() and 0xFF
                                val b = rowBuf[p + bOff].toInt() and 0xFF
                                outPixels[dstBase + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }
                    val dir = ComboSnapshotHelper.snapshotDir(context)
                    val file = File(dir, "${slug}_${comboId}_${System.currentTimeMillis()}.jpg")
                    val bmp = Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
                    FileOutputStream(file).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
                    }
                    bmp.recycle()
                    Triple(file.absolutePath, System.currentTimeMillis(), parsed.width >= parsed.height)
                }
            }
        } finally {
            withContext(Dispatchers.Main) {
                if (attached && host === currentHost) {
                    currentHost.visibility = View.VISIBLE
                }
            }
        }
    }

    /** Fast live pass-through forwarding (~60ms, no heavy per-tap screencap!) */
    private suspend fun forwardTouchFast(pixelX: Int, pixelY: Int, holdMs: Long) {
        val currentHost = host ?: return
        withContext(Dispatchers.Main) { currentHost.visibility = View.INVISIBLE }
        delay(55L)
        try {
            withContext(Dispatchers.IO) {
                tapPipe.executeTapOrHoldSync(Build.VERSION.SDK_INT, pixelX, pixelY, holdMs)
            }
        } finally {
            withContext(Dispatchers.Main) {
                if (attached && host === currentHost) {
                    currentHost.visibility = View.VISIBLE
                }
            }
        }
    }

    private suspend fun testRunDraft(draft: MacroCombo) {
        val currentHost = host ?: return
        withContext(Dispatchers.Main) { currentHost.visibility = View.INVISIBLE }
        delay(100L)
        try {
            comboManager.executeCombo(draft.id, forceStopIfRunning = false, dryRun = true, overrideCombo = draft)
            withTimeoutOrNull(25_000L) {
                while (comboManager.activeRunning.value != null) {
                    delay(100L)
                }
            }
            if (comboManager.activeRunning.value != null) {
                comboManager.stopExecution()
            }
        } finally {
            withContext(Dispatchers.Main) {
                if (attached && host === currentHost) {
                    currentHost.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun readExact(stream: InputStream, dst: ByteArray, offset: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val n = stream.read(dst, offset + total, len - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun attach() {
        if (attached) return
        val newHost = FrameLayout(context).apply {
            setViewTreeLifecycleOwner(lifecycle)
            setViewTreeSavedStateRegistryOwner(savedState)
        }
        val newCompose = ComposeView(AppLocale.wrap(context)).apply {
            setContent {
                ComboRecorderContent(
                    comboManager = comboManager,
                    onSetFocusable = { this@HudComboRecorderWindow.setWindowFocusable(it) },
                    onCaptureScreenshot = { pkg, id -> captureCleanScreenshot(pkg, id) },
                    onForwardTouch = { px, py, holdMs -> forwardTouchFast(px, py, holdMs) },
                    onTestRun = { draft -> testRunDraft(draft) },
                    onSave = { updated ->
                        comboManager.updateCombo(updated.copy(enabled = true))
                        comboManager.setMasterEnabled(true)
                        comboManager.setEditing(null)
                        Toast.makeText(context, "${updated.displayBadge} tersimpan", Toast.LENGTH_SHORT).show()
                        onClosePlacer(true)
                    },
                    onCancel = { sessionTempPaths ->
                        sessionTempPaths.forEach { MacroComboCodec.deleteScreenshotFile(it) }
                        this@HudComboRecorderWindow.setWindowFocusable(false)
                        comboManager.setEditing(null)
                        onClosePlacer(true)
                    }
                )
            }
        }
        newHost.addView(newCompose)
        params.flags = (params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()) or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        runCatching {
            windows.addView(newHost, params)
            host = newHost
            compose = newCompose
            attached = true
        }.onFailure {
            newCompose.disposeComposition()
        }
    }

    private fun detach() {
        if (!attached && host == null) return
        val currentHost = host
        val currentCompose = compose
        host = null
        compose = null
        attached = false
        if (currentHost != null) {
            runCatching { windows.removeView(currentHost) }
        }
        currentCompose?.disposeComposition()
        frameProbe.closeAsync()
        tapPipe.closeAsync()
    }

    fun close() {
        visibilityJob.cancel()
        detach()
    }
}

@Composable
private fun ComboRecorderContent(
    comboManager: HudComboManager,
    onSetFocusable: (Boolean) -> Unit,
    onCaptureScreenshot: suspend (pkg: String, comboId: String) -> Triple<String, Long, Boolean>?,
    onForwardTouch: suspend (px: Int, py: Int, holdMs: Long) -> Unit,
    onTestRun: suspend (MacroCombo) -> Unit,
    onSave: (MacroCombo) -> Unit,
    onCancel: (List<String>) -> Unit
) {
    val editingId by comboManager.editingComboId.collectAsState()
    val startRecFlag by comboManager.editingStartRecording.collectAsState()
    val allCombos by comboManager.combos.collectAsState()
    val activePkg by comboManager.activeGamePackage.collectAsState()
    val currentCombo = remember(editingId, allCombos) {
        allCombos.find { it.id == editingId } ?: MacroCombo()
    }

    val uiScope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val context = view.context

    var draftName by remember(currentCombo.id) { mutableStateOf(currentCombo.name) }
    var draftShortLabel by remember(currentCombo.id) { mutableStateOf(currentCombo.shortLabel) }
    var draftTaps by remember(currentCombo.id) { mutableStateOf(if (startRecFlag) emptyList() else currentCombo.taps) }
    var triggerLandX by remember(currentCombo.id) { mutableFloatStateOf(currentCombo.triggerXRatio) }
    var triggerLandY by remember(currentCombo.id) { mutableFloatStateOf(currentCombo.triggerYRatio) }
    var triggerPortX by remember(currentCombo.id) { mutableFloatStateOf(currentCombo.triggerPortraitXRatio) }
    var triggerPortY by remember(currentCombo.id) { mutableFloatStateOf(currentCombo.triggerPortraitYRatio) }
    var snapPath by remember(currentCombo.id) { mutableStateOf(currentCombo.screenshotPath) }
    var snapAtMs by remember(currentCombo.id) { mutableLongStateOf(currentCombo.screenshotAtMs) }
    var snapLand by remember(currentCombo.id) { mutableStateOf(currentCombo.screenshotLandscape) }
    val sessionTempSnaps = remember(currentCombo.id) { mutableListOf<String>() }

    var isRecording by rememberSaveable(currentCombo.id) { mutableStateOf(startRecFlag) }
    var isBusyForward by remember { mutableStateOf(false) }
    var lastTapEndMs by remember { mutableLongStateOf(0L) }
    var selectedTapIndex by rememberSaveable(currentCombo.id) { mutableIntStateOf(-1) }
    var showRenameModal by rememberSaveable { mutableStateOf(false) }
    var timingModalIndex by rememberSaveable { mutableIntStateOf(-1) }

    // Measured bar position & size for pixel-exact screen clamping on 360dp portrait or landscape!
    var barXRatio by rememberSaveable { mutableFloatStateOf(0.50f) }
    var barYRatio by rememberSaveable { mutableFloatStateOf(0.18f) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(showRenameModal, timingModalIndex) {
        onSetFocusable(showRenameModal || timingModalIndex in draftTaps.indices)
    }

    // Auto-capture a clean background screenshot on first open so App Lynx has exact button references
    LaunchedEffect(currentCombo.id) {
        if (activePkg.isNotBlank()) {
            val captured = onCaptureScreenshot(activePkg, currentCombo.id)
            if (captured != null) {
                sessionTempSnaps.add(captured.first)
                snapPath = captured.first
                snapAtMs = captured.second
                snapLand = captured.third
            }
        }
    }

    val badgeSizeDp = 44.dp
    val badgeRadiusPx = with(density) { (badgeSizeDp / 2).toPx() }
    val dotSizeDp = 38.dp
    val dotRadiusPx = with(density) { (dotSizeDp / 2).toPx() }
    val anyModalOpen = showRenameModal || timingModalIndex in draftTaps.indices

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val isLandscape = maxW >= maxH

        // Background pass-through touch surface BEHIND bars & dots
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isRecording, isBusyForward, anyModalOpen, draftTaps.size) {
                    awaitPointerEventScope {
                        while (true) {
                            val downEvent = awaitPointerEvent()
                            val downChange = downEvent.changes.firstOrNull { it.pressed && !it.previousPressed && !it.isConsumed } ?: continue
                            if (isBusyForward || anyModalOpen) continue

                            val startPos = downChange.position
                            val downTime = SystemClock.uptimeMillis()

                            if (!isRecording) {
                                selectedTapIndex = -1
                                continue
                            }

                            var upTime = downTime
                            while (true) {
                                val ev = awaitPointerEvent()
                                val tracked = ev.changes.firstOrNull { it.id == downChange.id } ?: break
                                if (!tracked.pressed) {
                                    upTime = SystemClock.uptimeMillis()
                                    tracked.consume()
                                    break
                                }
                            }

                            if (draftTaps.size >= MacroLimits.MAX_STEPS) {
                                isRecording = false
                                Toast.makeText(context, "Maksimal ${MacroLimits.MAX_STEPS} titik tercapai", Toast.LENGTH_SHORT).show()
                                continue
                            }

                            val ratioX = (startPos.x / maxW).coerceIn(0.005f, 0.995f)
                            val ratioY = (startPos.y / maxH).coerceIn(0.005f, 0.995f)
                            val holdMs = (upTime - downTime).let { if (it >= 200L) it.coerceAtMost(MacroLimits.MAX_HOLD_MS) else 0L }
                            val delayMs = if (lastTapEndMs == 0L || draftTaps.isEmpty()) 0L else (downTime - lastTapEndMs).coerceIn(0L, MacroLimits.MAX_WAIT_MS)
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

                            isBusyForward = true
                            val px = startPos.x.roundToInt().coerceIn(1, maxW.roundToInt() - 1)
                            val py = startPos.y.roundToInt().coerceIn(1, maxH.roundToInt() - 1)
                            uiScope.launch {
                                onForwardTouch(px, py, holdMs)
                                // Record tap completion after forwarding so next delay reflects real user wait!
                                lastTapEndMs = SystemClock.uptimeMillis()
                                val nextIndex = draftTaps.size + 1
                                draftTaps = draftTaps + RecordedTouch(
                                    xRatio = ratioX,
                                    yRatio = ratioY,
                                    delayBeforeMs = delayMs,
                                    holdDurationMs = holdMs,
                                    label = "Titik $nextIndex",
                                    waitForVisual = false,
                                    signatureHex = ""
                                )
                                isBusyForward = false
                            }
                        }
                    }
                }
        )

        val curTrigX = if (isLandscape) triggerLandX else triggerPortX
        val curTrigY = if (isLandscape) triggerLandY else triggerPortY
        val displayBadge = draftShortLabel.trim().take(MacroLimits.MAX_SHORT_LABEL_LEN)
            .ifBlank { currentCombo.defaultBadge }

        // 1. Soft dotted connector lines
        if (draftTaps.size >= 2) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)
                for (i in 0 until draftTaps.lastIndex) {
                    val a = draftTaps[i]
                    val b = draftTaps[i + 1]
                    drawLine(
                        color = HudCyan.copy(alpha = 0.65f),
                        start = Offset(a.xRatio * size.width, a.yRatio * size.height),
                        end = Offset(b.xRatio * size.width, b.yRatio * size.height),
                        strokeWidth = 4f,
                        pathEffect = dash
                    )
                }
            }
        }

        // 2. Draggable trigger marker
        val triggerLeft = (maxW * curTrigX - badgeRadiusPx).roundToInt().coerceIn(0, (maxW - badgeRadiusPx * 2f).roundToInt().coerceAtLeast(0))
        val triggerTop = (maxH * curTrigY - badgeRadiusPx).roundToInt().coerceIn(0, (maxH - badgeRadiusPx * 2f).roundToInt().coerceAtLeast(0))
        Column(
            modifier = Modifier.offset { IntOffset(triggerLeft, triggerTop) },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier
                    .size(badgeSizeDp)
                    .pointerInput(isLandscape, maxW, maxH, anyModalOpen) {
                        if (anyModalOpen) return@pointerInput
                        detectDragGestures(
                            onDragStart = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val nx = ((maxW * (if (isLandscape) triggerLandX else triggerPortX) + dragAmount.x) / maxW).coerceIn(0.02f, 0.98f)
                                val ny = ((maxH * (if (isLandscape) triggerLandY else triggerPortY) + dragAmount.y) / maxH).coerceIn(0.04f, 0.96f)
                                if (isLandscape) { triggerLandX = nx; triggerLandY = ny }
                                else { triggerPortX = nx; triggerPortY = ny }
                            }
                        )
                    },
                shape = CircleShape,
                color = Color(0xEB121216),
                border = BorderStroke(2.dp, HudCyan),
                shadowElevation = 10.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = displayBadge,
                        fontSize = if (displayBadge.length >= 3) 12.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = HudCyan
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xD90A0A0E))
                    .border(0.7.dp, HudCyan, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text("Tombol", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = HudCyan)
            }
        }

        // 3. Numbered recorded touch markers
        draftTaps.forEachIndexed { index, touch ->
            val isSelected = index == selectedTapIndex
            val accent = if (touch.waitForVisual || touch.isHold) HudOrange else HudCyan
            val left = (maxW * touch.xRatio - dotRadiusPx).roundToInt().coerceIn(0, (maxW - dotRadiusPx * 2f).roundToInt().coerceAtLeast(0))
            val top = (maxH * touch.yRatio - dotRadiusPx).roundToInt().coerceIn(0, (maxH - dotRadiusPx * 2f).roundToInt().coerceAtLeast(0))

            Column(
                modifier = Modifier.offset { IntOffset(left, top) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    modifier = Modifier
                        .size(dotSizeDp)
                        .pointerInput(index, maxW, maxH, anyModalOpen) {
                            if (anyModalOpen) return@pointerInput
                            detectDragGestures(
                                onDragStart = {
                                    selectedTapIndex = index
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val cur = draftTaps.getOrNull(index) ?: return@detectDragGestures
                                    val nx = ((maxW * cur.xRatio + dragAmount.x) / maxW).coerceIn(0.005f, 0.995f)
                                    val ny = ((maxH * cur.yRatio + dragAmount.y) / maxH).coerceIn(0.005f, 0.995f)
                                    draftTaps = draftTaps.toMutableList().also { list ->
                                        list[index] = cur.copy(xRatio = nx, yRatio = ny)
                                    }
                                }
                            )
                        }
                        .clickable {
                            if (!isRecording && !anyModalOpen) {
                                selectedTapIndex = index
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            }
                        },
                    shape = CircleShape,
                    color = Color(0xE0181A20),
                    border = BorderStroke(if (isSelected) 2.2.dp else 1.5.dp, if (isSelected) Color.White else accent),
                    shadowElevation = if (isSelected) 8.dp else 4.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${index + 1}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
                val labelText = buildString {
                    if (touch.delayBeforeMs > 0L) append("+${MacroComboCodec.formatSecondsDisplay(touch.delayBeforeMs)}")
                    if (touch.isHold) {
                        if (isNotEmpty()) append(" · ")
                        append("tahan ${MacroComboCodec.formatSecondsDisplay(touch.holdDurationMs)}")
                    }
                }
                if (labelText.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xE00A0A0E))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(labelText, fontSize = 9.sp, color = Color.White)
                    }
                }
            }
        }

        // 4. FREELY DRAGGABLE CONTROL BAR (pixel-exact clamping via onSizeChanged!)
        val marginPx = with(density) { 8.dp.roundToPx() }
        val halfBarW = if (barSize.width > 0) barSize.width / 2f else with(density) { (if (isRecording) 95.dp else 170.dp).toPx() }
        val halfBarH = if (barSize.height > 0) barSize.height / 2f else with(density) { 26.dp.toPx() }
        val barLeft = (maxW * barXRatio - halfBarW).roundToInt().coerceIn(marginPx, (maxW - halfBarW * 2f - marginPx).roundToInt().coerceAtLeast(marginPx))
        val barTop = (maxH * barYRatio - halfBarH).roundToInt().coerceIn(marginPx, (maxH - halfBarH * 2f - marginPx).roundToInt().coerceAtLeast(marginPx))

        if (!anyModalOpen) {
            Surface(
                shape = CircleShape,
                color = Color(0xEB15161B),
                border = BorderStroke(if (isRecording) 1.6.dp else 1.dp, if (isRecording) HudRed else Color.White.copy(alpha = 0.25f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .offset { IntOffset(barLeft, barTop) }
                    .widthIn(max = with(density) { (maxW - marginPx * 2).toDp() })
                    .onSizeChanged { barSize = it }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 5.dp else 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.1f))
                            .pointerInput(maxW, maxH) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    barXRatio = ((maxW * barXRatio + dragAmount.x) / maxW).coerceIn(0.05f, 0.95f)
                                    barYRatio = ((maxH * barYRatio + dragAmount.y) / maxH).coerceIn(0.04f, 0.96f)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = "Geser bar",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (isRecording) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(HudRed))
                        Text("${draftTaps.size} titik", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Surface(
                            onClick = { isRecording = false },
                            shape = CircleShape,
                            color = HudRed,
                            modifier = Modifier.heightIn(min = 38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                Text("Berhenti", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    } else {
                        Surface(
                            onClick = { onCancel(sessionTempSnaps.toList()) },
                            shape = CircleShape,
                            color = HudRed.copy(alpha = 0.22f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Close, contentDescription = "Batal", tint = HudRed, modifier = Modifier.size(17.dp))
                            }
                        }

                        Surface(
                            onClick = {
                                onSetFocusable(true)
                                showRenameModal = true
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.1f),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (isLandscape) 10.dp else 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = draftName,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = if (isLandscape) 120.dp else 60.dp)
                                )
                                Icon(Icons.Default.Edit, contentDescription = null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(12.dp))
                            }
                        }

                        Surface(
                            onClick = {
                                uiScope.launch {
                                    val captured = onCaptureScreenshot(activePkg, currentCombo.id)
                                    if (captured != null) {
                                        sessionTempSnaps.add(captured.first)
                                        snapPath = captured.first
                                        snapAtMs = captured.second
                                        snapLand = captured.third
                                        Toast.makeText(context, "Foto layar diperbarui", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.1f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.CameraAlt, contentDescription = "Foto ulang", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }

                        Surface(
                            onClick = {
                                draftTaps = emptyList()
                                selectedTapIndex = -1
                                lastTapEndMs = 0L
                                isRecording = true
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, HudRed),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = if (isLandscape) 10.dp else 8.dp)) {
                                Text(
                                    text = if (draftTaps.isEmpty()) "Rekam" else "Ulang",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = HudRed
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (draftTaps.isEmpty()) return@Surface
                                val preview = currentCombo.copy(
                                    name = draftName,
                                    shortLabel = draftShortLabel,
                                    triggerXRatio = triggerLandX,
                                    triggerYRatio = triggerLandY,
                                    triggerPortraitXRatio = triggerPortX,
                                    triggerPortraitYRatio = triggerPortY,
                                    taps = draftTaps
                                )
                                uiScope.launch { onTestRun(preview) }
                            },
                            enabled = draftTaps.isNotEmpty(),
                            shape = CircleShape,
                            color = HudCyan.copy(alpha = if (draftTaps.isNotEmpty()) 0.2f else 0.08f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Uji", tint = if (draftTaps.isNotEmpty()) HudCyan else Color.Gray, modifier = Modifier.size(19.dp))
                            }
                        }

                        Surface(
                            onClick = {
                                val keepPath = snapPath
                                sessionTempSnaps.remove(keepPath)
                                sessionTempSnaps.forEach { MacroComboCodec.deleteScreenshotFile(it) }
                                sessionTempSnaps.clear()
                                onSave(
                                    currentCombo.copy(
                                        name = draftName.trim().take(MacroLimits.MAX_NAME_LEN).ifBlank { currentCombo.name },
                                        shortLabel = draftShortLabel.trim().take(MacroLimits.MAX_SHORT_LABEL_LEN),
                                        triggerXRatio = triggerLandX,
                                        triggerYRatio = triggerLandY,
                                        triggerPortraitXRatio = triggerPortX,
                                        triggerPortraitYRatio = triggerPortY,
                                        screenshotPath = keepPath,
                                        screenshotAtMs = snapAtMs,
                                        screenshotLandscape = snapLand,
                                        taps = draftTaps
                                    )
                                )
                            },
                            shape = CircleShape,
                            color = HudCyan,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Check, contentDescription = "Simpan", tint = Color.Black, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // 5. Smart Quick-Edit Pill (always placed on OPPOSITE side of the draggable control bar!)
        if (!isRecording && !anyModalOpen && selectedTapIndex in draftTaps.indices) {
            val selectedTouch = draftTaps[selectedTapIndex]
            val placeAtTop = barYRatio >= 0.55f
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xF215161B),
                border = BorderStroke(1.2.dp, HudCyan),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(if (placeAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .padding(
                        top = if (placeAtTop) 18.dp else 0.dp,
                        bottom = if (placeAtTop) 0.dp else 24.dp,
                        start = 12.dp,
                        end = 12.dp
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Titik ${selectedTapIndex + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Surface(
                        onClick = {
                            onSetFocusable(true)
                            timingModalIndex = selectedTapIndex
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                            Text(
                                text = "Jeda ${MacroComboCodec.formatSecondsDisplay(selectedTouch.delayBeforeMs)} · Tahan ${MacroComboCodec.formatSecondsDisplay(selectedTouch.holdDurationMs)} ✎",
                                fontSize = 11.5.sp,
                                color = HudCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            draftTaps = draftTaps.filterIndexed { i, _ -> i != selectedTapIndex }
                            selectedTapIndex = -1
                        },
                        shape = CircleShape,
                        color = HudRed.copy(alpha = 0.22f),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Delete, contentDescription = "Hapus titik", tint = HudRed, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }

        // 6. PURE IN-OVERLAY RENAME MODAL (zero Dialog() / zero BadTokenException!)
        if (showRenameModal) {
            var nameInput by remember { mutableStateOf(draftName) }
            var labelInput by remember { mutableStateOf(draftShortLabel) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showRenameModal = false }
                    .imePadding(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xF516181F),
                    border = BorderStroke(1.2.dp, HudCyan.copy(alpha = 0.6f)),
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth(0.90f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { /* absorb inner clicks */ }
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Nama & Label Tombol", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it.take(MacroLimits.MAX_NAME_LEN) },
                            label = { Text("Nama kombo") },
                            singleLine = true,
                            colors = overlayFieldColors(HudCyan),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { st ->
                                    if (st.isFocused) {
                                        onSetFocusable(true)
                                        view.postDelayed({
                                            val imm = context.getSystemService(InputMethodManager::class.java)
                                            val targetView = view.findFocus() ?: view
                                            imm?.showSoftInput(targetView, InputMethodManager.SHOW_IMPLICIT)
                                        }, 140L)
                                    }
                                }
                        )
                        OutlinedTextField(
                            value = labelInput,
                            onValueChange = { labelInput = it.take(MacroLimits.MAX_SHORT_LABEL_LEN) },
                            label = { Text("Label tombol (kosong = ${currentCombo.defaultBadge})") },
                            singleLine = true,
                            colors = overlayFieldColors(HudCyan),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { st ->
                                    if (st.isFocused) {
                                        onSetFocusable(true)
                                        view.postDelayed({
                                            val imm = context.getSystemService(InputMethodManager::class.java)
                                            val targetView = view.findFocus() ?: view
                                            imm?.showSoftInput(targetView, InputMethodManager.SHOW_IMPLICIT)
                                        }, 140L)
                                    }
                                }
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showRenameModal = false }) {
                                Text("Batal", color = Color(0xFFD0D5DD))
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (nameInput.isNotBlank()) draftName = nameInput.trim()
                                    draftShortLabel = labelInput.trim()
                                    showRenameModal = false
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = HudCyan, contentColor = Color.Black)
                            ) {
                                Text("Simpan", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 7. PURE IN-OVERLAY TIMING MODAL (zero Dialog() / zero BadTokenException!)
        if (timingModalIndex in draftTaps.indices) {
            val idx = timingModalIndex
            val target = draftTaps[idx]
            var waitText by remember(idx) { mutableStateOf(MacroComboCodec.formatSecondsInput(target.delayBeforeMs)) }
            var holdText by remember(idx) { mutableStateOf(MacroComboCodec.formatSecondsInput(target.holdDurationMs)) }
            var waitVis by remember(idx) { mutableStateOf(target.waitForVisual) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { timingModalIndex = -1 }
                    .imePadding(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xF516181F),
                    border = BorderStroke(1.2.dp, HudCyan.copy(alpha = 0.6f)),
                    shadowElevation = 18.dp,
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth(0.90f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { /* absorb inner clicks */ }
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Waktu Titik ${idx + 1}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = waitText,
                                onValueChange = { waitText = it },
                                label = { Text("Jeda (dtk)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = overlayFieldColors(HudCyan),
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { st ->
                                        if (st.isFocused) {
                                            onSetFocusable(true)
                                            view.postDelayed({
                                                val imm = context.getSystemService(InputMethodManager::class.java)
                                                val targetView = view.findFocus() ?: view
                                                imm?.showSoftInput(targetView, InputMethodManager.SHOW_IMPLICIT)
                                            }, 140L)
                                        }
                                    }
                            )
                            OutlinedTextField(
                                value = holdText,
                                onValueChange = { holdText = it },
                                label = { Text("Tahan (dtk)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = overlayFieldColors(HudOrange),
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { st ->
                                        if (st.isFocused) {
                                            onSetFocusable(true)
                                            view.postDelayed({
                                                val imm = context.getSystemService(InputMethodManager::class.java)
                                                val targetView = view.findFocus() ?: view
                                                imm?.showSoftInput(targetView, InputMethodManager.SHOW_IMPLICIT)
                                            }, 140L)
                                        }
                                    }
                            )
                        }
                        if (!snapPath.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Tunggu tombol muncul dulu", fontSize = 12.sp, color = Color.White, modifier = Modifier.weight(1f))
                                Switch(
                                    checked = waitVis,
                                    onCheckedChange = { waitVis = it },
                                    colors = SwitchDefaults.colors(checkedTrackColor = HudOrange, checkedThumbColor = Color.Black)
                                )
                            }
                        }
                        Text("Isi Tahan 0 untuk ketuk biasa. Bisa pakai koma atau titik.", fontSize = 11.5.sp, color = Color(0xFFB8C0CC))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { timingModalIndex = -1 }) {
                                Text("Batal", color = Color(0xFFD0D5DD))
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val newWait = MacroComboCodec.parseDecimalSecondsToMs(waitText, MacroLimits.MAX_WAIT_MS / 1000.0)
                                    val newHold = MacroComboCodec.parseDecimalSecondsToMs(holdText, MacroLimits.MAX_HOLD_MS / 1000.0)
                                    val curSnap = snapPath
                                    uiScope.launch {
                                        val sig = if (waitVis && target.signatureHex.isBlank()) {
                                            withContext(Dispatchers.IO) {
                                                ComboSnapshotHelper.computeSignatureFromImage(curSnap, target.xRatio, target.yRatio)
                                            }
                                        } else target.signatureHex
                                        draftTaps = draftTaps.toMutableList().also { list ->
                                            if (idx in list.indices) {
                                                list[idx] = list[idx].copy(
                                                    delayBeforeMs = newWait,
                                                    holdDurationMs = newHold,
                                                    waitForVisual = waitVis,
                                                    signatureHex = sig
                                                )
                                            }
                                        }
                                        timingModalIndex = -1
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = HudCyan, contentColor = Color.Black)
                            ) {
                                Text("Simpan", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun overlayFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedLabelColor = accent,
    unfocusedLabelColor = Color(0xFFC4CCD6),
    focusedBorderColor = accent,
    unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
    cursorColor = accent
)
