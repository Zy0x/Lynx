package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.data.HudTouchSample
import com.noir.lynx.feature.hud.data.computeTouchSampleMetrics

/**
 * Hardware-accelerated unbuffered MotionEvent test pad.
 *
 * Uses Android's real `MotionEvent` stream directly (instead of Compose pointer event wrappers):
 * - Calls `requestUnbufferedDispatch(event)` on `ACTION_DOWN` (API 21+) and
 *   `requestUnbufferedDispatch(InputDevice.SOURCE_TOUCHSCREEN)` on attach (API 29+)
 *   so events are never batched to VSYNC.
 * - Reads real hardware timestamps (`getHistoricalEventTimeNanos` / `eventTimeNanos` on API 34+,
 *   `getHistoricalEventTime` / `eventTime` ms on API 21-33) without fabricating fake intervals.
 * - Draws trails, crosshairs, and rings directly in `View.onDraw` at native display refresh rate,
 *   throttling Compose metric callbacks (~15 Hz) so high-rate 240/360 Hz swipes stay silky smooth.
 */
@Composable
internal fun TouchResponseMotionPad(
    sample: HudTouchSample,
    resetToken: Int = 0,
    scrollLocked: Boolean = true,
    accentColorArgb: Int? = null,
    ringColorArgb: Int? = null,
    backgroundColorArgb: Int? = null,
    hintText: String = "Sentuh & geser 1–5 jari bebas di area ini (halaman tidak ikut tergulir)",
    onMetricsUpdate: (HudTouchSample) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val resolvedAccent = accentColorArgb ?: colorScheme.primary.toArgb()
    val resolvedRing = ringColorArgb ?: semantic.safe.toArgb()
    val resolvedBg = backgroundColorArgb ?: colorScheme.surfaceContainerLowest.toArgb()
    val currentOnUpdate by rememberUpdatedState(onMetricsUpdate)

    val hasActiveBorder = sample.activeFingers > 0

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(
                BorderStroke(
                    width = if (hasActiveBorder) 1.6.dp else 1.dp,
                    color = if (hasActiveBorder) androidx.compose.ui.graphics.Color(resolvedAccent)
                    else androidx.compose.ui.graphics.Color(resolvedAccent).copy(alpha = 0.45f)
                ),
                RoundedCornerShape(14.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                UnbufferedTouchPadView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    configureColors(resolvedBg, resolvedAccent, resolvedRing)
                    setScrollLocked(scrollLocked)
                    lastResetToken = resetToken
                    onSample = { next -> currentOnUpdate(next) }
                }
            },
            update = { view ->
                view.configureColors(resolvedBg, resolvedAccent, resolvedRing)
                view.setScrollLocked(scrollLocked)
                view.onSample = { next -> currentOnUpdate(next) }
                if (view.lastResetToken != resetToken) {
                    view.lastResetToken = resetToken
                    view.resetMetrics()
                }
            }
        )

        if (sample.activeFingers == 0 && hintText.isNotBlank()) {
            Text(
                text = hintText,
                fontSize = 11.5.sp,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}

private class UnbufferedTouchPadView(context: Context) : View(context) {
    var lastResetToken: Int = 0
    var onSample: ((HudTouchSample) -> Unit)? = null

    private var scrollLocked: Boolean = true
    private var bgColor: Int = Color.BLACK
    private var accentColor: Int = 0xFF00E5FF.toInt()
    private var ringColor: Int = 0xFF22C55E.toInt()

    private class ActivePointer(var x: Float, var y: Float) {
        val trailX = FloatArray(TRAIL_CAPACITY)
        val trailY = FloatArray(TRAIL_CAPACITY)
        var head = 0
        var size = 0

        fun addPoint(px: Float, py: Float) {
            trailX[head] = px
            trailY[head] = py
            head = (head + 1) % TRAIL_CAPACITY
            if (size < TRAIL_CAPACITY) size++
            x = px
            y = py
        }
    }

    private val pointers = HashMap<Int, ActivePointer>(10)
    private val timestampsNs = LongArray(DELTA_BUFFER_SIZE)
    private var tsCount = 0
    private var tsWriteIdx = 0
    private var peakFingers = 0
    private var peakHz = 0
    private var totalSamples = 0
    private var lastSample = HudTouchSample()
    private var lastEmitMs = 0L

    private val trailPath = Path()
    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val density = resources.displayMetrics.density

    init {
        isClickable = true
        isFocusable = false
        crosshairPaint.strokeWidth = 1f * density
        trailPaint.strokeWidth = 3.2f * density
        ringPaint.strokeWidth = 1.8f * density
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            requestUnbufferedDispatch(InputDevice.SOURCE_TOUCHSCREEN)
        }
    }

    fun configureColors(bg: Int, accent: Int, ring: Int) {
        if (bgColor != bg || accentColor != accent || ringColor != ring) {
            bgColor = bg
            accentColor = accent
            ringColor = ring
            crosshairPaint.color = withAlpha(accent, 36)
            trailPaint.color = withAlpha(accent, 185)
            ringPaint.color = withAlpha(ring, 215)
            fillPaint.color = withAlpha(accent, 90)
            invalidate()
        }
    }

    fun setScrollLocked(locked: Boolean) {
        scrollLocked = locked
    }

    fun resetMetrics() {
        pointers.clear()
        tsCount = 0
        tsWriteIdx = 0
        peakFingers = 0
        peakHz = 0
        totalSamples = 0
        lastSample = HudTouchSample()
        lastEmitMs = 0L
        invalidate()
        onSample?.invoke(lastSample)
    }

    private fun pushTimestampNs(ns: Long) {
        if (ns <= 0L) return
        if (tsCount > 0) {
            val prevIdx = (tsWriteIdx - 1 + DELTA_BUFFER_SIZE) % DELTA_BUFFER_SIZE
            if (ns <= timestampsNs[prevIdx]) return
        }
        timestampsNs[tsWriteIdx] = ns
        tsWriteIdx = (tsWriteIdx + 1) % DELTA_BUFFER_SIZE
        if (tsCount < DELTA_BUFFER_SIZE) tsCount++
    }

    private fun computeRecentDeltasMs(): List<Double> {
        if (tsCount < 2) return emptyList()
        val deltas = ArrayList<Double>(tsCount - 1)
        val start = if (tsCount == DELTA_BUFFER_SIZE) tsWriteIdx else 0
        var prev = timestampsNs[start]
        for (i in 1 until tsCount) {
            val cur = timestampsNs[(start + i) % DELTA_BUFFER_SIZE]
            val dtMs = (cur - prev) / 1_000_000.0
            if (dtMs in 0.8..120.0) {
                deltas.add(dtMs)
            }
            prev = cur
        }
        return deltas
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            // Request unbuffered stream immediately (works on API 21+, zero VSYNC batching)
            requestUnbufferedDispatch(event)
            parent?.requestDisallowInterceptTouchEvent(scrollLocked)
        } else if (action == MotionEvent.ACTION_MOVE && scrollLocked) {
            parent?.requestDisallowInterceptTouchEvent(true)
        }

        when (action) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_MOVE -> {
                val histSize = event.historySize
                val pointerCount = event.pointerCount
                if (pointerCount > peakFingers) peakFingers = pointerCount

                // Track active IDs cleanly without allocating a boxed Set on every move
                val seenIds = IntArray(pointerCount)
                for (p in 0 until pointerCount) {
                    val id = event.getPointerId(p)
                    seenIds[p] = id
                    val ptr = pointers.getOrPut(id) { ActivePointer(event.getX(p), event.getY(p)) }
                    for (h in 0 until histSize) {
                        ptr.addPoint(event.getHistoricalX(p, h), event.getHistoricalY(p, h))
                    }
                    ptr.addPoint(event.getX(p), event.getY(p))
                }
                if (pointers.size > pointerCount) {
                    val it = pointers.keys.iterator()
                    while (it.hasNext()) {
                        val existing = it.next()
                        var found = false
                        for (id in seenIds) {
                            if (id == existing) {
                                found = true
                                break
                            }
                        }
                        if (!found) it.remove()
                    }
                }

                // First finger down resets delta window before pushing so idle gaps never pollute Hz
                if (action == MotionEvent.ACTION_DOWN) {
                    tsCount = 0
                    tsWriteIdx = 0
                }

                // Feed true hardware MotionEvent timestamps (nanosecond precision on API 34+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    for (h in 0 until histSize) {
                        pushTimestampNs(event.getHistoricalEventTimeNanos(h))
                    }
                    pushTimestampNs(event.eventTimeNanos)
                } else {
                    for (h in 0 until histSize) {
                        pushTimestampNs(event.getHistoricalEventTime(h) * 1_000_000L)
                    }
                    pushTimestampNs(event.eventTime * 1_000_000L)
                }

                if (action == MotionEvent.ACTION_MOVE) {
                    totalSamples += histSize + 1
                }

                val now = SystemClock.uptimeMillis()
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN || now - lastEmitMs >= EMIT_INTERVAL_MS) {
                    lastEmitMs = now
                    emitMetrics(pointerCount)
                }
                postInvalidateOnAnimation()
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val liftedId = event.getPointerId(event.actionIndex)
                pointers.remove(liftedId)
                val remaining = (event.pointerCount - 1).coerceAtLeast(0)
                emitMetrics(remaining)
                postInvalidateOnAnimation()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pointers.clear()
                tsCount = 0
                tsWriteIdx = 0
                parent?.requestDisallowInterceptTouchEvent(false)
                // Preserve measured Hz / peak / jitter / interval when finger lifts
                lastSample = lastSample.copy(activeFingers = 0, maxFingers = peakFingers)
                onSample?.invoke(lastSample)
                invalidate()
            }
        }
        return true
    }

    private fun emitMetrics(activeFingers: Int) {
        val deltas = computeRecentDeltasMs()
        val computed = computeTouchSampleMetrics(deltas, activeFingers, peakFingers)
        val curPeakHz = maxOf(peakHz, computed.peakHz ?: 0)
        peakHz = curPeakHz
        lastSample = if (computed.rateHz == null && lastSample.rateHz != null) {
            lastSample.copy(
                activeFingers = activeFingers,
                maxFingers = maxOf(peakFingers, lastSample.maxFingers),
                peakHz = curPeakHz.takeIf { it > 0 },
                sampleCount = totalSamples
            )
        } else {
            computed.copy(
                peakHz = curPeakHz.takeIf { it > 0 },
                sampleCount = totalSamples
            )
        }
        onSample?.invoke(lastSample)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(bgColor)
        if (pointers.isEmpty()) return

        val w = width.toFloat()
        val h = height.toFloat()
        val outerR = 22f * density
        val innerR = 12f * density
        val dotR = 3f * density

        for (ptr in pointers.values) {
            canvas.drawLine(0f, ptr.y, w, ptr.y, crosshairPaint)
            canvas.drawLine(ptr.x, 0f, ptr.x, h, crosshairPaint)

            if (ptr.size >= 2) {
                trailPath.reset()
                val start = if (ptr.size == TRAIL_CAPACITY) ptr.head else 0
                trailPath.moveTo(ptr.trailX[start], ptr.trailY[start])
                for (i in 1 until ptr.size) {
                    val idx = (start + i) % TRAIL_CAPACITY
                    trailPath.lineTo(ptr.trailX[idx], ptr.trailY[idx])
                }
                canvas.drawPath(trailPath, trailPaint)
            }

            canvas.drawCircle(ptr.x, ptr.y, outerR, ringPaint)
            canvas.drawCircle(ptr.x, ptr.y, innerR, fillPaint)
            canvas.drawCircle(ptr.x, ptr.y, dotR, dotPaint)
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    companion object {
        private const val TRAIL_CAPACITY = 36
        private const val DELTA_BUFFER_SIZE = 48
        private const val EMIT_INTERVAL_MS = 65L
    }
}
