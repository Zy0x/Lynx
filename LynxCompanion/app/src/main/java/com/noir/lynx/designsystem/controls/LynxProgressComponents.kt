package com.noir.lynx.designsystem.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import kotlin.math.roundToInt

/**
 * Lightweight, low-end friendly Material 3 animated progress strip that fades in/out
 * smoothly beneath pinned headers or overlay bars whenever background work runs.
 */
@Composable
fun LynxIndeterminateStrip(
    visible: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    height: Dp = 2.5.dp
) {
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(160)) + expandVertically(tween(180)),
        exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
        modifier = modifier
    ) {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
            color = color,
            trackColor = cs.surfaceContainerHighest.copy(alpha = 0.72f),
            strokeCap = StrokeCap.Round
        )
    }
}

/**
 * Smoothly interpolated determinate progress bar (tween 240 ms) matching M3 rounded geometry.
 */
@Composable
fun LynxSmoothProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    height: Dp = 6.dp
) {
    val target = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "lynx_smooth_progress"
    )
    LinearProgressIndicator(
        progress = { animated },
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp)),
        color = color,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round,
        drawStopIndicator = {}
    )
}

/**
 * Subtle pulsing live indicator dot (replaces static dots on active recording/streaming bars).
 */
@Composable
fun LynxLivePulseDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "lynx_pulse_dot")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lynx_pulse_alpha"
    )
    Box(
        modifier = modifier
            .size(size)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color)
    )
}

/**
 * Structured Material 3 loading/progress card with clear status title, optional subtitle,
 * percentage counter, and smooth determinate or indeterminate progress bar.
 */
@Composable
fun LynxProgressCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    progress: Float? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) cs.surfaceContainerLow else cs.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LynxLivePulseDot(color = accentColor, size = 8.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = cs.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = cs.onSurfaceVariant,
                            fontSize = 11.4.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailing != null) {
                    trailing()
                } else if (progress != null) {
                    Text(
                        text = "${(progress.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            if (progress != null) {
                LynxSmoothProgressBar(
                    progress = progress,
                    color = accentColor,
                    height = 5.dp
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = accentColor,
                    trackColor = cs.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * Calm tonal placeholder rows shown while lists load so overlays never look blank or empty.
 */
@Composable
fun LynxSkeletonList(
    rowCount: Int = 5,
    showIcon: Boolean = true,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val transition = rememberInfiniteTransition(label = "lynx_skel_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lynx_skel_alpha"
    )
    val cardBg = if (isDark) cs.surfaceContainerLow else cs.surface
    val bone = cs.surfaceContainerHighest

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(rowCount.coerceIn(1, 10)) { idx ->
            val titleFrac = when (idx % 3) {
                0 -> 0.52f
                1 -> 0.68f
                else -> 0.44f
            }
            val subFrac = when (idx % 3) {
                0 -> 0.78f
                1 -> 0.58f
                else -> 0.66f
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cardBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .alpha(pulse),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showIcon) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bone)
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(titleFrac)
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bone)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(subFrac)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(bone.copy(alpha = 0.75f))
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bone.copy(alpha = 0.75f))
                    )
                }
            }
        }
    }
}
