package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudReading
import com.noir.lynx.feature.hud.data.HudSnapshot
import com.noir.lynx.service.LynxFloatingHudService
import kotlinx.coroutines.delay
import kotlin.math.*
import kotlin.random.Random

/**
 * Interactive 1:1 WYSIWYG Live Game Preview for the Lynx Pin Monitor OSD.
 * Uses the exact same `HudRtssOsdContent` composable as `HudRtssOsdWindow` so users see
 * the true appearance, scale, opacity, frametime sparkline, and real click-through behavior
 * before launching a game.
 */
@Composable
internal fun HudLivePreviewStage(
    config: HudOsdConfig,
    onToggleClickThrough: () -> Unit,
    modifier: Modifier = Modifier,
    compactControls: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val liveSnapshot by LynxFloatingHudService.snapshotFlow.collectAsState()
    val hasLiveDeviceData = liveSnapshot[HudMetric.FPS].status == "valid"

    var spikeTicks by remember { mutableIntStateOf(0) }
    var simSnapshot by remember { mutableStateOf(buildPreviewSnapshot(118f, 95f, 8.4f, 42f, 68f, 912f, 41.8f, 42.4f, 5.2f, 4.7f, initialHistory())) }

    LaunchedEffect(hasLiveDeviceData) {
        if (hasLiveDeviceData) return@LaunchedEffect
        var phase = 0f
        var fps = 118f
        var low1 = 95f
        var cpu = 42f
        var gpu = 68f
        var soc = 42.0f
        var ram = 5.2f
        val history = ArrayDeque(initialHistory())
        while (true) {
            phase += 0.28f
            val spiking = spikeTicks > 0
            if (spiking) spikeTicks -= 1
            val noise = (Random.nextFloat() - 0.5f) * 3.6f
            val drop = if (spiking) 34f + Random.nextFloat() * 20f else if (Random.nextFloat() < 0.04f) 8f else 0f
            val targetFps = (120f - drop + noise).coerceIn(32f, 120f)
            fps = fps * 0.45f + targetFps * 0.55f
            val ft = (1000f / fps.coerceAtLeast(24f) + if (spiking) 6.2f else 0f).coerceIn(7.8f, 36f)
            low1 = (low1 * 0.72f + (fps * if (spiking) 0.62f else 0.81f) * 0.28f).coerceIn(24f, fps - 2f)
            cpu = (40f + sin(phase * 0.7f) * 11f + if (spiking) 25f else 0f).coerceIn(18f, 94f)
            gpu = (64f + cos(phase * 0.6f) * 12f + if (spiking) 18f else 0f).coerceIn(26f, 98f)
            val gpuMhz = 520f + (gpu / 100f) * 520f
            val targetTemp = 38.5f + (gpu / 100f) * 7.5f + if (spiking) 2.2f else 0f
            soc = soc * 0.88f + targetTemp * 0.12f
            val batW = 3.9f + (gpu / 100f) * 1.4f + if (spiking) 0.6f else 0f
            ram = (ram + (Random.nextFloat() - 0.49f) * 0.04f).coerceIn(3.8f, 7.2f)
            history.addLast(ft)
            while (history.size > 60) history.removeFirst()
            simSnapshot = buildPreviewSnapshot(fps, low1, ft, cpu, gpu, gpuMhz, soc, soc + 0.6f, ram, batW, history.toList())
            delay(150L)
        }
    }

    val activeSnapshot = if (hasLiveDeviceData) liveSnapshot else simSnapshot
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var osdSize by remember { mutableStateOf(IntSize.Zero) }
    var osdFracX by remember { mutableFloatStateOf(0.03f) }
    var osdFracY by remember { mutableFloatStateOf(0.07f) }
    var lastSkill by remember { mutableStateOf("—") }
    var gameClicks by remember { mutableIntStateOf(0) }
    var litSkill by remember { mutableStateOf<String?>(null) }
    var rippleToken by remember { mutableIntStateOf(0) }
    var ripplePos by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(litSkill) {
        if (litSkill != null) {
            delay(200L)
            litSkill = null
        }
    }

    val rippleProgress = remember { Animatable(1f) }
    LaunchedEffect(rippleToken) {
        if (rippleToken > 0) {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val radarAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "radarAngle"
    )

    val density = LocalDensity.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Header strip: live status & mode pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(if (hasLiveDeviceData) HudOsdPolicy.COLOR_MINT else HudOsdPolicy.COLOR_SKY))
                    )
                    Text(
                        text = if (hasLiveDeviceData) "Live Preview (Perangkat)" else "Live Preview (Simulasi)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (config.clickThrough) Color(0x2200F5A0) else Color(0x2238BDF8),
                    border = BorderStroke(
                        0.7.dp,
                        if (config.clickThrough) Color(0x6600F5A0) else Color(0x6638BDF8)
                    )
                ) {
                    Text(
                        text = if (config.clickThrough) "Click-Through" else "Mode Seret",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(if (config.clickThrough) HudOsdPolicy.COLOR_MINT else HudOsdPolicy.COLOR_SKY),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // 20:9 Authentic Game Viewport Stage
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(20f / 9f)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.2.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .background(Color(0xFF0A1019))
                    .onSizeChanged { stageSize = it }
            ) {
                val stageWidthDp = maxWidth.value
                // Scale proportionally so a 320dp-wide phone card mirrors a real ~760dp-wide landscape game screen
                val previewScale = (stageWidthDp / 520f).coerceIn(0.62f, 1.0f)

                // 1. Game background (bright top-left sky corner + horizon + perspective tactical grid + radar)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    // Deep sky base
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF1B2D42), Color(0xFF0E1722), Color(0xFF091018))
                        )
                    )
                    // Bright sky test patch top-left (verifies Ghost 0% legibility)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x88E2F2FF), Color(0x407DBEE8), Color.Transparent),
                            center = Offset(w * 0.15f, h * 0.10f),
                            radius = w * 0.40f
                        ),
                        center = Offset(w * 0.15f, h * 0.10f),
                        radius = w * 0.40f
                    )
                    // Mountain silhouette 1
                    val m1 = Path().apply {
                        moveTo(0f, h * 0.62f)
                        lineTo(w * 0.12f, h * 0.44f)
                        lineTo(w * 0.25f, h * 0.55f)
                        lineTo(w * 0.40f, h * 0.37f)
                        lineTo(w * 0.54f, h * 0.52f)
                        lineTo(w * 0.67f, h * 0.35f)
                        lineTo(w * 0.80f, h * 0.49f)
                        lineTo(w * 0.92f, h * 0.39f)
                        lineTo(w, h * 0.50f)
                        lineTo(w, h * 0.68f)
                        lineTo(0f, h * 0.68f)
                        close()
                    }
                    drawPath(m1, Color(0xBF0D1824))
                    // Horizon line
                    drawLine(
                        color = Color(0x2838BDF8),
                        start = Offset(0f, h * 0.60f),
                        end = Offset(w, h * 0.60f),
                        strokeWidth = 1f
                    )
                    // Perspective tactical arena floor grid
                    val gridTop = h * 0.60f
                    for (i in 0..5) {
                        val t = i / 5f
                        val y = gridTop + (h - gridTop) * (t * t)
                        drawLine(Color(0x1638BDF8), Offset(0f, y), Offset(w, y), strokeWidth = 0.8f)
                    }
                    for (i in -5..5) {
                        val xTop = w * 0.5f + i * (w * 0.06f)
                        val xBot = w * 0.5f + i * (w * 0.16f)
                        drawLine(Color(0x1638BDF8), Offset(xTop, gridTop), Offset(xBot, h), strokeWidth = 0.8f)
                    }
                    // Subtle center crosshair
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    drawCircle(Color(0x1600F5A0), radius = h * 0.16f, center = Offset(cx, cy), style = Stroke(1f))
                    val chGap = 3.dp.toPx()
                    val chLen = 7.dp.toPx()
                    drawLine(Color(0x70F1F5F9), Offset(cx, cy - chGap - chLen), Offset(cx, cy - chGap), strokeWidth = 1.2f)
                    drawLine(Color(0x70F1F5F9), Offset(cx, cy + chGap), Offset(cx, cy + chGap + chLen), strokeWidth = 1.2f)
                    drawLine(Color(0x70F1F5F9), Offset(cx - chGap - chLen, cy), Offset(cx - chGap, cy), strokeWidth = 1.2f)
                    drawLine(Color(0x70F1F5F9), Offset(cx + chGap, cy), Offset(cx + chGap + chLen, cy), strokeWidth = 1.2f)
                    drawCircle(Color(HudOsdPolicy.COLOR_MINT), radius = 1.5.dp.toPx(), center = Offset(cx, cy))
                }

                // Notch indicator (left edge in landscape)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 5.dp)
                        .width(4.dp)
                        .height(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.7f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.1f), CircleShape)
                )

                // Spinning Mini-Radar (top-right)
                val radarSize = (stageWidthDp * 0.115f).coerceIn(36f, 68f).dp
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 7.dp)
                        .size(radarSize)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xB8090E15))
                        .border(0.8.dp, Color(0x5238BDF8), RoundedCornerShape(8.dp))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = size.minDimension * 0.42f
                        drawCircle(Color(0x3838BDF8), r, c, style = Stroke(0.8f))
                        drawCircle(Color(0x2838BDF8), r * 0.6f, c, style = Stroke(0.8f))
                        drawLine(Color(0x2438BDF8), Offset(c.x, 2f), Offset(c.x, size.height - 2f), 0.7f)
                        drawLine(Color(0x2438BDF8), Offset(2f, c.y), Offset(size.width - 2f, c.y), 0.7f)
                        rotate(radarAngle, pivot = c) {
                            drawArc(
                                color = Color(0x3000F5A0),
                                startAngle = -90f,
                                sweepAngle = 60f,
                                useCenter = true,
                                topLeft = Offset(c.x - r, c.y - r),
                                size = Size(r * 2f, r * 2f)
                            )
                        }
                        drawCircle(Color(HudOsdPolicy.COLOR_MINT), 2.dp.toPx(), c)
                        drawCircle(Color(HudOsdPolicy.COLOR_DANGER), 1.6.dp.toPx(), Offset(c.x - r * 0.45f, c.y - r * 0.35f))
                        drawCircle(Color(HudOsdPolicy.COLOR_WARN), 1.6.dp.toPx(), Offset(c.x + r * 0.5f, c.y + r * 0.32f))
                    }
                }

                // Virtual Joystick (bottom-left)
                val joySize = (stageWidthDp * 0.125f).coerceIn(38f, 66f).dp
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 10.dp)
                        .size(joySize)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.04f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(joySize * 0.42f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.32f), CircleShape)
                    )
                }

                // Interactive Skill Buttons (bottom-right — prove click-through directly!)
                val atkSize = (stageWidthDp * 0.095f).coerceIn(30f, 52f).dp
                val subSize = atkSize * 0.70f
                val skillClusterW = atkSize * 2.35f
                val skillClusterH = atkSize * 1.95f
                val onSkillTap: (String, Offset) -> Unit = { name, pos ->
                    gameClicks += 1
                    litSkill = name
                    lastSkill = if (config.clickThrough) "$name (Tembus)" else name
                    ripplePos = pos
                    rippleToken += 1
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 8.dp)
                        .size(skillClusterW, skillClusterH)
                ) {
                    PreviewSkillButton(
                        label = "ULT",
                        isLit = litSkill == "ULT",
                        accent = Color(HudOsdPolicy.COLOR_WARN),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = atkSize * 0.15f)
                            .size(subSize * 1.06f),
                        onClick = { onSkillTap("ULT", Offset(0.87f, 0.56f)) }
                    )
                    PreviewSkillButton(
                        label = "E",
                        isLit = litSkill == "E",
                        accent = Color(HudOsdPolicy.COLOR_SKY),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = atkSize * 0.25f, bottom = atkSize * 0.22f)
                            .size(subSize),
                        onClick = { onSkillTap("E", Offset(0.80f, 0.70f)) }
                    )
                    PreviewSkillButton(
                        label = "Q",
                        isLit = litSkill == "Q",
                        accent = Color(HudOsdPolicy.COLOR_SKY),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = atkSize * 0.10f, bottom = 2.dp)
                            .size(subSize),
                        onClick = { onSkillTap("Q", Offset(0.79f, 0.85f)) }
                    )
                    PreviewSkillButton(
                        label = "ATK",
                        isLit = litSkill == "ATK",
                        accent = Color(HudOsdPolicy.COLOR_MINT),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(atkSize),
                        onClick = { onSkillTap("ATK", Offset(0.91f, 0.80f)) }
                    )
                }

                // Expanding ripple proof when skill tapped through OSD
                if (rippleProgress.value < 1f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val p = rippleProgress.value
                        val center = Offset(size.width * ripplePos.x, size.height * ripplePos.y)
                        drawCircle(
                            color = Color(HudOsdPolicy.COLOR_MINT).copy(alpha = (1f - p) * 0.85f),
                            radius = (8f + p * 36f).dp.toPx(),
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                // Bottom micro hit-counter pill
                if (gameClicks > 0) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xBD0A0E14),
                        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = "Aksi: $lastSkill · #$gameClicks",
                            fontSize = 8.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(HudOsdPolicy.COLOR_MINT),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                }

                // Optional safe-area hint when notch or status-bar bypass is turned OFF
                val insetStartPx = if (config.bypassCutout) 0 else with(density) { 14.dp.roundToPx() }
                val insetTopPx = if (config.bypassStatusBar) 0 else with(density) { 14.dp.roundToPx() }
                if (!config.bypassStatusBar) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .align(Alignment.TopCenter)
                            .background(Color.Black.copy(alpha = 0.42f))
                    )
                }
                if (!config.bypassCutout) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(14.dp)
                            .align(Alignment.CenterStart)
                            .background(Color.Black.copy(alpha = 0.36f))
                    )
                }

                // THE REAL 1:1 RTSS OSD COMPOSABLE!
                val usableW = (stageSize.width - insetStartPx - osdSize.width).coerceAtLeast(0)
                val usableH = (stageSize.height - insetTopPx - osdSize.height).coerceAtLeast(0)
                val posX = insetStartPx + (usableW * osdFracX.coerceIn(0f, 1f)).roundToInt()
                val posY = insetTopPx + (usableH * osdFracY.coerceIn(0f, 1f)).roundToInt()

                val dragMod = if (config.clickThrough) {
                    Modifier
                } else {
                    Modifier.pointerInput(stageSize, osdSize, insetStartPx, insetTopPx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            if (usableW > 0) osdFracX = ((posX - insetStartPx + dragAmount.x) / usableW.toFloat()).coerceIn(0f, 1f)
                            if (usableH > 0) osdFracY = ((posY - insetTopPx + dragAmount.y) / usableH.toFloat()).coerceIn(0f, 1f)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(posX, posY) }
                        .onSizeChanged { osdSize = it }
                        .then(dragMod)
                ) {
                    HudRtssOsdContent(
                        snapshot = activeSnapshot,
                        config = config,
                        previewScaleMultiplier = previewScale
                    )
                }
            }

            // Compact live metrics & interactive action row
            val sizeLabel = if (osdSize.width > 0 && osdSize.height > 0 && stageSize.width > 0 && stageSize.height > 0) {
                val wDp = with(density) { osdSize.width.toDp().value }.roundToInt()
                val hDp = with(density) { osdSize.height.toDp().value }.roundToInt()
                val pct = (osdSize.width.toFloat() * osdSize.height.toFloat()) /
                    (stageSize.width.toFloat() * stageSize.height.toFloat()) * 100f
                "${wDp}×${hDp}dp (${String.format(java.util.Locale.US, "%.1f", pct)}%)"
            } else {
                "—"
            }

            Text(
                text = if (config.clickThrough) {
                    "Ukuran: $sizeLabel • Ketuk ATK / Q / E / ULT di balik OSD untuk uji tembus sentuhan."
                } else {
                    "Ukuran: $sizeLabel • Seret OSD bebas untuk memindahkan posisi."
                },
                fontSize = 10.5.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 14.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PreviewActionChip(
                    label = if (config.clickThrough) "Buka Seret" else "Kunci Tembus",
                    icon = if (config.clickThrough) Icons.Default.LockOpen else Icons.Default.Lock,
                    onClick = onToggleClickThrough,
                    modifier = Modifier.weight(1f)
                )
                PreviewActionChip(
                    label = if (osdFracX > 0.65f && osdFracY > 0.55f) "Ke Pojok" else "Atas Skill",
                    icon = Icons.Default.MyLocation,
                    onClick = {
                        if (osdFracX > 0.65f && osdFracY > 0.55f) {
                            osdFracX = 0.015f
                            osdFracY = 0.015f
                        } else {
                            osdFracX = 0.94f
                            osdFracY = 0.90f
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                if (!compactControls && !hasLiveDeviceData) {
                    PreviewActionChip(
                        label = "Picu Spike",
                        icon = Icons.Default.ShowChart,
                        onClick = { spikeTicks = 12 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewSkillButton(
    label: String,
    isLit: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (isLit) accent.copy(alpha = 0.28f) else Color(0xB80F1723))
            .border(
                width = 1.dp,
                color = if (isLit) accent else accent.copy(alpha = 0.45f),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = if (isLit) accent else Color(0xFFE2E8F0),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun PreviewActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun initialHistory(): List<Float> = List(60) { i ->
    8.2f + sin(i * 0.27f) * 0.45f + if (i % 19 == 0) 2.2f else 0f
}

private fun buildPreviewSnapshot(
    fps: Float,
    low1: Float,
    ft: Float,
    cpu: Float,
    gpu: Float,
    gpuMhz: Float,
    socTemp: Float,
    cpuTemp: Float,
    ramGiB: Float,
    batW: Float,
    history: List<Float>
): HudSnapshot {
    fun valid(v: Double, unit: String) = HudReading(v, unit, "preview", 1L, "valid")
    return HudSnapshot(
        atMs = 1L,
        metrics = mapOf(
            HudMetric.FPS.key to valid(fps.toDouble(), "FPS"),
            HudMetric.FPS_LOW.key to valid(low1.toDouble(), "FPS"),
            HudMetric.FRAME_TIME.key to valid(ft.toDouble(), "ms"),
            HudMetric.FRAME_AVERAGE.key to valid((1000f / fps.coerceAtLeast(1f)).toDouble(), "ms"),
            HudMetric.DISPLAY_HZ.key to valid(120.0, "Hz"),
            HudMetric.CPU_LOAD.key to valid(cpu.toDouble(), "%"),
            HudMetric.CPU_CLOCK.key to valid((1200f + cpu * 10f).toDouble(), "MHz"),
            HudMetric.CPU_TEMP.key to valid(cpuTemp.toDouble(), "°C"),
            HudMetric.GPU_LOAD.key to valid(gpu.toDouble(), "%"),
            HudMetric.GPU_CLOCK.key to valid(gpuMhz.toDouble(), "MHz"),
            HudMetric.GPU_TEMP.key to valid((socTemp + 1.2f).toDouble(), "°C"),
            HudMetric.SOC_TEMP.key to valid(socTemp.toDouble(), "°C"),
            HudMetric.RAM_USED.key to valid(ramGiB.toDouble(), "GiB"),
            HudMetric.BATTERY_TEMP.key to valid(36.4, "°C"),
            HudMetric.BATTERY_CURRENT.key to valid(-(batW * 255f).toDouble(), "mA"),
            HudMetric.BATTERY_POWER.key to valid(batW.toDouble(), "W")
        ),
        history = history
    )
}
