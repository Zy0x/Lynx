package com.noir.lynx.feature.hud.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaProfileData
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaStep
import com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.autoskip.RootFrameProbeClient
import com.noir.lynx.feature.hud.autoskip.RootTapPipeClient
import com.noir.lynx.feature.hud.data.HudPerGameConfig
import com.noir.lynx.feature.hud.data.HudPerGameConfigStore
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.roundToInt

/**
 * In-game Auto-Skip BETA recorder overlay launched strictly from Sidebar Lynx while a game is open.
 *
 * Each tap on the real game screen:
 * 1. Briefly hides the recorder overlay so the raw game frame is unobstructed.
 * 2. Captures ONLY the narrow patch band around the tapped button (`64×48..96×64` scaled),
 *    saves a thumbnail PNG in `filesDir/autoskip_patches/`, and computes a compact `16×12×3` RGB signature.
 * 3. Forwards the real touch to the game so menus/dialogs advance naturally (e.g. Skip -> Confirm).
 * 4. Re-shows the overlay with numbered markers (`1..8`).
 */
internal class HudAutoSkipBetaRecorderWindow(
    private val context: Context,
    private val scope: CoroutineScope,
    private val lifecycle: LifecycleOwner,
    private val savedState: SavedStateRegistryOwner,
    private val preferencesStore: HudPreferencesStore,
    private val onFinished: (reopenSidebar: Boolean) -> Unit
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val frameProbe = RootFrameProbeClient(scope)
    private val tapPipe = RootTapPipeClient(scope)
    private val perGameStore = HudPerGameConfigStore(context)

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
        title = "LynxAutoSkipBetaRecorder"
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private var host: FrameLayout? = null
    private var compose: ComposeView? = null
    private var attached = false
    private var activePackage: String = ""
    private var activeLabel: String = ""
    private var lastTapUptimeMs: Long = 0L
    private var capturing by mutableStateOf(false)
    private var screenW = 1080
    private var screenH = 2400
    private var stageW by mutableIntStateOf(1080)
    private var stageH by mutableIntStateOf(2400)
    private val draftSteps = mutableStateListOf<AutoSkipBetaStep>()
    private val sessionTempFiles = mutableListOf<String>()

    fun start(packageName: String, displayLabel: String) {
        if (packageName.isBlank()) return
        if (attached) cancel()
        activePackage = packageName
        activeLabel = displayLabel.ifBlank { packageName.substringAfterLast('.') }
        lastTapUptimeMs = 0L
        capturing = false
        draftSteps.clear()
        sessionTempFiles.clear()
        val dm = context.resources.displayMetrics
        screenW = dm.widthPixels.coerceAtLeast(320)
        screenH = dm.heightPixels.coerceAtLeast(320)
        stageW = screenW
        stageH = screenH

        val newHost = object : FrameLayout(context) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_UP && !capturing) {
                    val rx = event.rawX
                    val ry = event.rawY
                    if (draftSteps.size >= AutoSkipBetaCodec.MAX_STEPS) {
                        Toast.makeText(
                            context,
                            "Maksimal ${AutoSkipBetaCodec.MAX_STEPS} langkah tercapai — tekan Selesai",
                            Toast.LENGTH_SHORT
                        ).show()
                        return true
                    }
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    captureAndForwardTap(rx, ry)
                    return true
                }
                return true
            }
        }.apply {
            setViewTreeLifecycleOwner(lifecycle)
            setViewTreeSavedStateRegistryOwner(savedState)
            isClickable = true
        }

        val newCompose = ComposeView(AppLocale.wrap(context)).apply {
            setContent {
                val w = stageW.coerceAtLeast(1)
                val h = stageH.coerceAtLeast(1)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { sz ->
                            if (sz.width > 0 && sz.height > 0) {
                                stageW = sz.width
                                stageH = sz.height
                            }
                        }
                ) {
                    // Numbered markers over tapped locations
                    draftSteps.forEachIndexed { idx, step ->
                        val density = context.resources.displayMetrics.density
                        val markerPx = (28f * density)
                        val px = (step.xRatio * w - markerPx / 2f).roundToInt()
                        val py = (step.yRatio * h - markerPx / 2f).roundToInt()
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(px, py) }
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(0xE6D0BCFF))
                                .border(2.dp, Color(0xFF381E72), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF381E72)
                            )
                        }
                    }

                    // Compact floating top control bar
                    RecorderFloatingBar(
                        gameName = activeLabel,
                        stepCount = draftSteps.size,
                        maxSteps = AutoSkipBetaCodec.MAX_STEPS,
                        capturing = capturing,
                        onUndo = { undoLastStep() },
                        onCancel = { cancel() },
                        onDone = { finishAndSave() },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 18.dp, start = 20.dp, end = 20.dp)
                    )
                }
            }
        }

        newHost.addView(newCompose)
        runCatching {
            windows.addView(newHost, params)
            host = newHost
            compose = newCompose
            attached = true
        }.onFailure {
            newCompose.disposeComposition()
            onFinished(true)
        }
    }

    private fun captureAndForwardTap(rawX: Float, rawY: Float) {
        val currentHost = host ?: return
        val w = currentHost.width.takeIf { it > 0 } ?: screenW
        val h = currentHost.height.takeIf { it > 0 } ?: screenH
        val xRatio = (rawX / w.toFloat()).coerceIn(0.01f, 0.99f)
        val yRatio = (rawY / h.toFloat()).coerceIn(0.01f, 0.99f)
        val now = SystemClock.uptimeMillis()
        val delayMs = if (lastTapUptimeMs == 0L) 0L else (now - lastTapUptimeMs).coerceIn(0L, 5_000L)
        lastTapUptimeMs = now
        val stepIndex = draftSteps.size + 1
        val slug = GameSkipProfileRegistry.sanitizeSceneSlug(activePackage)
        val tapBin = if (Build.VERSION.SDK_INT >= 29) "cmd input tap" else "input tap"

        capturing = true
        currentHost.visibility = View.INVISIBLE

        scope.launch {
            delay(90L)
            val captured = withContext(Dispatchers.IO) {
                val patchInfo = capturePatchAndSignature(xRatio, yRatio, slug, stepIndex)
                tapPipe.executeSingleTapSync(tapBin, rawX.roundToInt(), rawY.roundToInt())
                patchInfo
            }
            if (!attached) return@launch
            patchInfoCleanupSafe(captured?.first)
            val step = AutoSkipBetaStep(
                label = "Langkah $stepIndex",
                xRatio = xRatio,
                yRatio = yRatio,
                delayBeforeMs = delayMs,
                patchPath = captured?.first,
                signatureHex = captured?.second.orEmpty()
            )
            draftSteps.add(step)
            currentHost.visibility = View.VISIBLE
            capturing = false
            if (draftSteps.size >= AutoSkipBetaCodec.MAX_STEPS) {
                Toast.makeText(
                    context,
                    "Maksimal ${AutoSkipBetaCodec.MAX_STEPS} langkah tercapai — tekan Selesai",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun patchInfoCleanupSafe(path: String?) {
        if (!path.isNullOrBlank()) sessionTempFiles.add(path)
    }

    private fun capturePatchAndSignature(
        xRatio: Float,
        yRatio: Float,
        slug: String,
        stepIndex: Int
    ): Pair<String?, String>? = runCatching {
        frameProbe.captureFrame { stream ->
            val hdr = ByteArray(16)
            if (readExact(stream, hdr, 0, 16) < 16) return@captureFrame null
            val parsed = GenshinSkipEngine.parseScreencapHeader(hdr) ?: return@captureFrame null
            val spec = AutoSkipBetaCodec.calculatePatchBandSpec(parsed.width, parsed.height, xRatio, yRatio)
            val skipBytes = (spec.bandStartByte - 16L).coerceAtLeast(0L)
            if (!skipExact(stream, skipBytes)) return@captureFrame null
            val band = ByteArray(spec.bandBytes)
            if (readExact(stream, band, 0, band.size) < band.size) return@captureFrame null

            val sig = AutoSkipBetaCodec.samplePatchSignatureFromBand(band, spec, parsed.isBgra)
            val sigHex = AutoSkipBetaCodec.encodeSignatureHex(sig)
            val patchPath = writePatchThumbnailPng(band, spec, parsed.isBgra, slug, stepIndex)
            patchPath to sigHex
        }
    }.getOrNull()

    private fun writePatchThumbnailPng(
        band: ByteArray,
        spec: com.noir.lynx.feature.hud.autoskip.PatchScanBandSpec,
        isBgra: Boolean,
        slug: String,
        stepIndex: Int
    ): String? = runCatching {
        val dir = File(context.filesDir, "autoskip_patches").apply { if (!exists()) mkdirs() }
        val file = File(dir, "${slug}_s${stepIndex}_${System.currentTimeMillis()}.png")
        val x0 = (spec.centerX - spec.patchW / 2).coerceIn(0, spec.frameWidth - 1)
        val w = spec.patchW.coerceAtLeast(1).coerceAtMost(spec.frameWidth - x0)
        val h = ((spec.yMax - spec.yMin) + 1).coerceAtLeast(1)
        val pixels = IntArray(w * h)
        val rOff = if (isBgra) 2 else 0
        val bOff = if (isBgra) 0 else 2
        var dst = 0
        for (row in 0 until h) {
            val rowBase = row * spec.strideBytes
            for (col in 0 until w) {
                val p = rowBase + (x0 + col) * 4
                if (p >= 0 && p + 3 < band.size) {
                    val r = band[p + rOff].toInt() and 0xFF
                    val g = band[p + 1].toInt() and 0xFF
                    val b = band[p + bOff].toInt() and 0xFF
                    pixels[dst++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    pixels[dst++] = 0xFF141218.toInt()
                }
            }
        }
        val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
        bmp.recycle()
        file.absolutePath
    }.getOrNull()

    private fun readExact(stream: InputStream, dst: ByteArray, offset: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val n = stream.read(dst, offset + total, len - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun skipExact(stream: InputStream, count: Long): Boolean {
        if (count <= 0L) return true
        val buf = ByteArray(65536)
        var left = count
        while (left > 0L) {
            val r = stream.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r <= 0) return false
            left -= r
        }
        return true
    }

    private fun undoLastStep() {
        if (draftSteps.isEmpty() || capturing) return
        val removed = draftSteps.removeAt(draftSteps.lastIndex)
        removed.patchPath?.let { runCatching { File(it).delete() } }
        sessionTempFiles.remove(removed.patchPath)
    }

    private fun finishAndSave() {
        if (capturing) return
        val pkg = activePackage
        val savedSteps = draftSteps.toList()
        if (savedSteps.isNotEmpty() && pkg.isNotBlank()) {
            val existing = AutoSkipBetaCodec.readProfileForPackage(
                preferencesStore.read().autoSkipBetaProfilesJson,
                pkg
            )
            // Delete obsolete patch files from previous recording
            existing.steps.forEach { old ->
                old.patchPath?.let { path ->
                    if (savedSteps.none { it.patchPath == path }) {
                        runCatching { File(path).delete() }
                    }
                }
            }
            val updated = existing.copy(steps = savedSteps)
            preferencesStore.setAutoSkipBetaProfile(pkg, updated)
            val perGame = perGameStore.update(pkg) { it.copy(autoSkipEnabled = true) }
                ?: HudPerGameConfig(packageName = pkg, autoSkipEnabled = true)
            preferencesStore.setAutoSkipProfileSync(pkg, perGame.toAutoSkipSyncJson())
            if (!preferencesStore.read().autoSkipEnabled) {
                preferencesStore.setAutoSkipEnabled(true)
            }
            Toast.makeText(
                context,
                "${savedSteps.size} langkah & potongan tombol tersimpan untuk $activeLabel",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(context, "Tidak ada ketukan baru yang direkam", Toast.LENGTH_SHORT).show()
        }
        sessionTempFiles.clear()
        detach()
        onFinished(true)
    }

    fun cancel(reopenSidebar: Boolean = true) {
        sessionTempFiles.forEach { path -> runCatching { File(path).delete() } }
        sessionTempFiles.clear()
        draftSteps.clear()
        capturing = false
        detach()
        onFinished(reopenSidebar)
    }

    private fun detach() {
        if (!attached && host == null) return
        val h = host
        val c = compose
        host = null
        compose = null
        attached = false
        if (h != null) runCatching { windows.removeView(h) }
        c?.disposeComposition()
        frameProbe.closeAsync()
        tapPipe.closeAsync()
    }

    fun close() {
        cancel(reopenSidebar = false)
    }
}

@Composable
private fun RecorderFloatingBar(
    gameName: String,
    stepCount: Int,
    maxSteps: Int,
    capturing: Boolean,
    onUndo: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = Color(0xEC141218),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
        shadowElevation = 10.dp,
        modifier = modifier
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (capturing) Color(0xFFF9BD48) else Color(0xFFF2B8B5))
                )
                Text(
                    text = if (capturing) "Menangkap..." else "$stepCount/$maxSteps · $gameName",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE6E0E9),
                    maxLines = 1
                )
                if (stepCount > 0) {
                    Surface(
                        onClick = onUndo,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.1f),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                            Text("Hapus", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFCAC4D0))
                        }
                    }
                }
                Surface(
                    onClick = onCancel,
                    shape = CircleShape,
                    color = Color(0x408C1D18),
                    modifier = Modifier.height(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text("Batal", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF2B8B5))
                    }
                }
                Surface(
                    onClick = onDone,
                    shape = CircleShape,
                    color = Color(0xFFD0BCFF),
                    modifier = Modifier.height(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text("Selesai", fontSize = 10.8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF381E72))
                    }
                }
            }
        }
    }
}
