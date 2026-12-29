package com.noir.lynx.feature.battery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import com.noir.lynx.data.BatteryDrainPoint
import com.noir.lynx.data.DischargeStepItem
import com.noir.lynx.designsystem.theme.BgElevated
import com.noir.lynx.designsystem.theme.BorderSubtle
import com.noir.lynx.designsystem.theme.TextSecondary
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe

/** Immutable boundary lets the graph skip battery-only updates when its history is unchanged. */
@Immutable
data class BatteryHistorySeries(
    val points: List<BatteryDrainPoint>,
    val steps: List<DischargeStepItem>
)

@Composable
fun DischargeHistoryGraph(
    series: BatteryHistorySeries,
    scrubbedIndex: Int?,
    onScrubbedIndexChange: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val points = series.points
    val primaryAccent = MaterialTheme.colorScheme.primary
    val textSecondaryColor = TextSecondary
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val screenOffColor = textSecondaryColor.copy(alpha = 0.45f)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgElevated,
        border = BorderStroke(0.6.dp, BorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .height(155.dp)
            .clip(RoundedCornerShape(12.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .guardParentPagerSwipe()
                .pointerInput(series) {
                    val edgeGuardPx = 24.dp.toPx()
                    val touchSlop = viewConfiguration.touchSlop
                    fun indexForX(x: Float, width: Int): Int {
                        val n = series.points.size
                        val graphWidth = (width - 36.dp.toPx()).coerceAtLeast(1f)
                        val stepX = graphWidth / (n - 1).coerceAtLeast(1)
                        return ((x - 20.dp.toPx()) / stepX).toInt().coerceIn(0, n - 1)
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (series.points.size < 2 ||
                            down.position.x < edgeGuardPx ||
                            down.position.x > size.width - edgeGuardPx
                        ) {
                            return@awaitEachGesture
                        }

                        var isScrubbing = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val pointer = event.changes.firstOrNull { it.id == down.id }
                                if (pointer == null || !pointer.pressed) {
                                    if (isScrubbing) pointer?.consume()
                                    break
                                }
                                if (!isScrubbing) {
                                    if (pointer.isConsumed || event.changes.any { it.id != down.id && it.pressed }) {
                                        break
                                    }
                                    val dx = abs(pointer.position.x - down.position.x)
                                    val dy = abs(pointer.position.y - down.position.y)
                                    if (dy > touchSlop && dy > dx) {
                                        break
                                    }
                                    if (dx > touchSlop && dx > dy) {
                                        isScrubbing = true
                                        pointer.consume()
                                        onScrubbedIndexChange(indexForX(pointer.position.x, size.width))
                                    }
                                } else {
                                    pointer.consume()
                                    onScrubbedIndexChange(indexForX(pointer.position.x, size.width))
                                }
                            }
                        } finally {
                            if (isScrubbing) {
                                onScrubbedIndexChange(null)
                            }
                        }
                    }
                }
                .pointerInput(series) {
                    detectTapGestures(
                        onTap = { offset ->
                            val n = series.points.size
                            if (n < 2) return@detectTapGestures
                            val graphWidth = (size.width - 36.dp.toPx()).coerceAtLeast(1f)
                            val stepX = graphWidth / (n - 1).coerceAtLeast(1)
                            val index = ((offset.x - 20.dp.toPx()) / stepX).toInt().coerceIn(0, n - 1)
                            onScrubbedIndexChange(index)
                        }
                    )
                }
        ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pointCount = points.size
            if (pointCount < 2) return@Canvas

            val padLeft = 20.dp.toPx()
            val padRight = 16.dp.toPx()
            val padTop = 16.dp.toPx()
            val padBottom = 24.dp.toPx()
            val graphWidth = size.width - padLeft - padRight
            val graphHeight = size.height - padTop - padBottom
            val maxLevel = (points.maxOfOrNull { it.level } ?: 100).coerceAtMost(100)
            val minLevel = ((points.minOfOrNull { it.level } ?: 100) - 2).coerceAtLeast(0)
            val levelSpan = (maxLevel - minLevel).coerceAtLeast(5).toFloat()
            val stepX = graphWidth / (pointCount - 1).coerceAtLeast(1)

            for (gridStep in 0..3) {
                val y = padTop + (gridStep / 3f) * graphHeight
                drawLine(
                    color = gridLineColor,
                    start = Offset(padLeft, y),
                    end = Offset(size.width - padRight, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val coords = points.mapIndexed { index, point ->
                val x = padLeft + index * stepX
                val normalizedY = ((maxLevel - point.level).toFloat() / levelSpan).coerceIn(0f, 1f)
                Offset(x, padTop + normalizedY * graphHeight)
            }

            val stripY = size.height - 10.dp.toPx()
            val stripHeight = 5.dp.toPx()
            for (index in 0 until pointCount - 1) {
                val start = coords[index]
                val end = coords[index + 1]
                drawRect(
                    color = if (points[index + 1].isScreenOn) primaryAccent.copy(alpha = 0.85f) else screenOffColor,
                    topLeft = Offset(start.x, stripY),
                    size = androidx.compose.ui.geometry.Size(end.x - start.x, stripHeight)
                )
            }

            val strokePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (index in 1 until coords.size) lineTo(coords[index].x, coords[index].y)
            }
            val fillPath = Path().apply {
                addPath(strokePath)
                lineTo(coords.last().x, size.height - padBottom)
                lineTo(coords.first().x, size.height - padBottom)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(primaryAccent.copy(alpha = 0.25f), Color.Transparent),
                    startY = padTop,
                    endY = size.height - padBottom
                )
            )
            drawPath(
                path = strokePath,
                color = primaryAccent,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            val activeIndex = (scrubbedIndex ?: pointCount - 1).coerceIn(0, pointCount - 1)
            val activePoint = points[activeIndex]
            val activeCoord = coords[activeIndex]
            val activeColor = if (activePoint.isScreenOn) primaryAccent else textSecondaryColor
            drawLine(
                color = activeColor.copy(alpha = 0.5f),
                start = Offset(activeCoord.x, padTop),
                end = Offset(activeCoord.x, size.height - padBottom),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            )
            drawCircle(activeColor.copy(alpha = 0.25f), 7.dp.toPx(), activeCoord)
            drawCircle(activeColor, 3.5.dp.toPx(), activeCoord)
        }
        }
    }
}
