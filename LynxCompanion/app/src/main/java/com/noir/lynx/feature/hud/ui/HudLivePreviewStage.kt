package com.noir.lynx.feature.hud.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.noir.lynx.designsystem.theme.LynxDisplayScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.data.HudMetric
import com.noir.lynx.feature.hud.data.HudReading
import com.noir.lynx.feature.hud.data.HudSnapshot
import com.noir.lynx.service.LynxFloatingHudService
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal enum class HudSceneBackdrop(
    val key: String,
    val label: String,
    @param:DrawableRes val drawableRes: Int,
    val ringColor: Color,
    val icon: ImageVector
) {
    TWILIGHT(
        key = "twilight",
        label = "Senja",
        drawableRes = R.drawable.hud_scene_twilight,
        ringColor = Color(0xFF9AB8FF),
        icon = Icons.Rounded.Bedtime
    ),
    DAYLIGHT(
        key = "daylight",
        label = "Siang",
        drawableRes = R.drawable.hud_scene_daylight,
        ringColor = Color(0xFF7DD3FC),
        icon = Icons.Rounded.WbSunny
    ),
    COMBAT(
        key = "combat",
        label = "Tempur",
        drawableRes = R.drawable.hud_scene_combat,
        ringColor = Color(0xFFFB9278),
        icon = Icons.Rounded.LocalFireDepartment
    )
}

/**
 * Lightweight 1:1 WYSIWYG Game Preview Stage matching the approved reference design.
 * - Uses the exact same `HudRtssOsdContent` composable as `HudRtssOsdWindow`.
 * - Caches compact ~50KB scene JPEGs and pauses simulation when folded or off-screen.
 * - Never allocates extra draw work inside the live in-game overlay service.
 */
@Composable
internal fun HudLivePreviewStage(
    config: HudOsdConfig,
    onToggleClickThrough: () -> Unit,
    modifier: Modifier = Modifier,
    compactControls: Boolean = false,
    pinned: Boolean = true,
    isPortrait: Boolean = false,
    onToggleOrientation: (() -> Unit)? = null,
    selectedScene: HudSceneBackdrop = HudSceneBackdrop.TWILIGHT,
    onSceneSelected: ((HudSceneBackdrop) -> Unit)? = null,
    posXFrac: Float? = null,
    posYFrac: Float? = null,
    onPositionChanged: ((Float, Float) -> Unit)? = null,
    highlightColumnIndex: Int = -1,
    dockRight: Boolean = false,
    handleYFrac: Float = 0.28f,
    handleFreeXFrac: Float = 0.02f,
    onHandleYChanged: ((Float) -> Unit)? = null,
    highlightEdgeHandle: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = event == Lifecycle.Event.ON_RESUME ||
                event == Lifecycle.Event.ON_START ||
                event == Lifecycle.Event.ON_CREATE
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                isResumed = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val liveSnapshot by LynxFloatingHudService.snapshotFlow.collectAsState()
    val hasLiveDeviceData = liveSnapshot[HudMetric.FPS].status == "valid"

    var localScene by remember { mutableStateOf(selectedScene) }
    val activeScene = if (onSceneSelected != null) selectedScene else localScene
    var localPortrait by remember { mutableStateOf(isPortrait) }
    val activePortrait = if (onToggleOrientation != null) isPortrait else localPortrait
    var sceneMenuOpen by remember { mutableStateOf(false) }
    var isIdle by remember { mutableStateOf(false) }
    var folded by remember { mutableStateOf(false) }
    var spikeTicks by remember { mutableIntStateOf(0) }
    var spikePulseToken by remember { mutableIntStateOf(0) }

    val spikePulse = remember { Animatable(0f) }
    LaunchedEffect(spikePulseToken) {
        if (spikePulseToken > 0) {
            spikePulse.snapTo(1f)
            spikePulse.animateTo(0f, tween(520, easing = FastOutSlowInEasing))
        }
    }

    var simSnapshot by remember {
        mutableStateOf(
            buildPreviewSnapshot(118f, 95f, 8.4f, 42f, 68f, 892f, 42.2f, 42.8f, 5.2f, 4.7f, initialHistory())
        )
    }

    // Zero CPU/battery churn when folded, paused, or idle!
    val shouldTick = isResumed && !folded && !hasLiveDeviceData && !isIdle
    LaunchedEffect(shouldTick) {
        if (!shouldTick) return@LaunchedEffect
        var phase = 0f
        var fps = 118f
        var low1 = 95f
        var cpu = 42f
        var gpu = 66f
        var soc = 42.0f
        var ram = 5.2f
        val history = ArrayDeque(initialHistory())
        while (true) {
            phase += 0.28f
            val spiking = spikeTicks > 0
            if (spiking) spikeTicks -= 1
            val noise = (Random.nextFloat() - 0.5f) * 3.4f
            val drop = if (spiking) 34f + Random.nextFloat() * 20f else if (Random.nextFloat() < 0.04f) 8f else 0f
            val targetFps = (120f - drop + noise).coerceIn(32f, 120f)
            fps = fps * 0.45f + targetFps * 0.55f
            val ft = (1000f / fps.coerceAtLeast(24f) + if (spiking) 5.8f else 0f).coerceIn(7.8f, 36f)
            low1 = (low1 * 0.72f + (fps * if (spiking) 0.62f else 0.81f) * 0.28f).coerceIn(24f, fps - 2f)
            cpu = (40f + sin(phase * 0.7f) * 11f + if (spiking) 24f else 0f).coerceIn(18f, 94f)
            gpu = (62f + cos(phase * 0.6f) * 12f + if (spiking) 18f else 0f).coerceIn(26f, 98f)
            val gpuMhz = 520f + (gpu / 100f) * 510f
            val targetTemp = 38.5f + (gpu / 100f) * 7.2f + if (spiking) 2.2f else 0f
            soc = soc * 0.88f + targetTemp * 0.12f
            val batW = 3.9f + (gpu / 100f) * 1.4f + if (spiking) 0.6f else 0f
            ram = (ram + (Random.nextFloat() - 0.49f) * 0.04f).coerceIn(3.8f, 7.2f)
            history.addLast(ft)
            while (history.size > 48) history.removeFirst()
            simSnapshot = buildPreviewSnapshot(fps, low1, ft, cpu, gpu, gpuMhz, soc, soc + 0.6f, ram, batW, history.toList())
            delay(240L)
        }
    }

    val activeSnapshot = remember(hasLiveDeviceData, liveSnapshot, simSnapshot, isIdle) {
        val base = if (hasLiveDeviceData) liveSnapshot else simSnapshot
        if (isIdle) idlePreviewSnapshot(base) else base
    }

    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var osdSize by remember { mutableStateOf(IntSize.Zero) }
    var localFracX by remember { mutableFloatStateOf(0.02f) }
    var localFracY by remember { mutableFloatStateOf(0.02f) }
    val effFracX = posXFrac ?: localFracX
    val effFracY = posYFrac ?: localFracY

    var lastAction by remember { mutableStateOf("") }
    var litSkill by remember { mutableStateOf<String?>(null) }
    var rippleToken by remember { mutableIntStateOf(0) }
    var ripplePos by remember { mutableStateOf(Offset.Zero) }
    var showToast by remember { mutableStateOf(false) }

    LaunchedEffect(litSkill) {
        if (litSkill != null) {
            delay(170L)
            litSkill = null
        }
    }
    LaunchedEffect(rippleToken) {
        if (rippleToken > 0) {
            showToast = true
            delay(1300L)
            showToast = false
        }
    }

    val rippleProgress = remember { Animatable(1f) }
    LaunchedEffect(rippleToken) {
        if (rippleToken > 0) {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
    }

    val density = LocalDensity.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val deviceIsPortrait = configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
    val (realShortPx, realLongPx, realEffDensity) = remember(context, density.density, density.fontScale, configuration.densityDpi) {
        val wm = context.getSystemService(WindowManager::class.java)
        val dm = context.resources.displayMetrics
        val (wPx, hPx) = if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            val b = wm.currentWindowMetrics.bounds
            b.width().coerceAtLeast(1) to b.height().coerceAtLeast(1)
        } else {
            val real = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(real)
            val rw = if (real.widthPixels > 0) real.widthPixels else dm.widthPixels.coerceAtLeast(1)
            val rh = if (real.heightPixels > 0) real.heightPixels else dm.heightPixels.coerceAtLeast(1)
            rw to rh
        }
        val effD = LynxDisplayScale.computeDensity(
            context = context,
            systemDensity = Density(dm.density, configuration.fontScale),
            mode = LynxDisplayScale.MODE_STABILIZED
        ).density.coerceAtLeast(1f)
        Triple(minOf(wPx, hPx), maxOf(wPx, hPx), effD)
    }
    val targetScreenW = if (activePortrait) realShortPx else realLongPx
    val targetScreenH = if (activePortrait) realLongPx else realShortPx
    val targetAspect = (targetScreenW.toFloat() / targetScreenH.toFloat()).let { raw ->
        if (activePortrait) raw.coerceIn(0.42f, 0.58f) else raw.coerceIn(1.75f, 2.30f)
    }
    val targetScreenWidthInOverlayDp = targetScreenW.toFloat() / realEffDensity

    val caretAngle by animateFloatAsState(
        targetValue = if (sceneMenuOpen) 180f else 0f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
        label = "sceneCaret"
    )
    val foldAngle by animateFloatAsState(
        targetValue = if (folded) 180f else 0f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
        label = "foldAngle"
    )
    val orientAngle by animateFloatAsState(
        targetValue = if (activePortrait) 0f else 90f,
        animationSpec = spring(stiffness = 460f, dampingRatio = 0.78f),
        label = "orientAngle"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Real Game Viewport Stage (Landscape 20:9 / Portrait 9:17)
        if (!folded) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val stageMod = if (activePortrait) {
                    Modifier
                        .width(108.dp)
                        .aspectRatio(targetAspect)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(targetAspect)
                }

                BoxWithConstraints(
                    modifier = stageMod
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0D0F13))
                        .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
                        .onSizeChanged { stageSize = it }
                        .pointerInput(config.clickThrough) {
                            // Background tap proof
                        }
                ) {
                    val stageWidthDp = maxWidth.value
                    val previewScale = (stageWidthDp / targetScreenWidthInOverlayDp.coerceAtLeast(1f)).coerceIn(0.32f, 1.15f)

                    // Smooth crossfade scene backdrop (cached lightweight drawables)
                    Crossfade(
                        targetState = activeScene,
                        animationSpec = tween(260),
                        label = "hudSceneCrossfade"
                    ) { scene ->
                        Image(
                            painter = painterResource(scene.drawableRes),
                            contentDescription = "Pratinjau latar ${scene.label}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Subtle top/bottom vignette for bright sky contrast parity
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.16f),
                                    0.35f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.28f)
                                )
                            )
                    )

                    // Optional dashed guard bands when notch / status-bar bypass is turned OFF
                    val notchGuardDp = if (!config.bypassCutout) (if (activePortrait) 16.dp else 18.dp) else 0.dp
                    val sbarGuardDp = if (!config.bypassStatusBar) 14.dp else 0.dp
                    val insetStartPx = if (!config.bypassCutout && !activePortrait) with(density) { 18.dp.roundToPx() } else 0
                    val insetTopPx = maxOf(
                        if (!config.bypassCutout && activePortrait) with(density) { 16.dp.roundToPx() } else 0,
                        if (!config.bypassStatusBar) with(density) { 14.dp.roundToPx() } else 0
                    )

                    if (!config.bypassCutout) {
                        val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
                        if (activePortrait) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(notchGuardDp)
                                    .align(Alignment.TopCenter)
                                    .background(Color.Black.copy(alpha = 0.44f))
                            ) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawLine(Color(0xA6E9BB6A), Offset(0f, size.height), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(notchGuardDp)
                                    .align(Alignment.CenterStart)
                                    .background(Color.Black.copy(alpha = 0.44f))
                            ) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawLine(Color(0xA6E9BB6A), Offset(size.width, 0f), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                                }
                            }
                        }
                    }
                    if (!config.bypassStatusBar) {
                        val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(sbarGuardDp)
                                .align(Alignment.TopCenter)
                                .background(Color.Black.copy(alpha = 0.42f))
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawLine(Color(0xA678B9F5), Offset(0f, size.height), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                            }
                        }
                    }

                    // Physical camera punch-hole dot
                    Box(
                        modifier = Modifier
                            .align(if (activePortrait) Alignment.TopCenter else Alignment.CenterStart)
                            .padding(
                                start = if (activePortrait) 0.dp else 6.dp,
                                top = if (activePortrait) 5.dp else 0.dp
                            )
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF050507))
                            .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    )

                    // Mini-Radar (top-right, pauses sweep when idle/paused)
                    val radarSize = if (activePortrait) 28.dp else 38.dp
                    val radarAngle = if (isResumed && !isIdle) {
                        val inf = rememberInfiniteTransition(label = "previewRadar")
                        inf.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing)),
                            label = "previewRadarAngle"
                        ).value
                    } else 0f

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = if (activePortrait) 18.dp else 8.dp, end = 8.dp)
                            .size(radarSize)
                            .clip(CircleShape)
                            .background(Color(0x6B0C0F14))
                            .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val r = size.minDimension * 0.36f
                            drawCircle(Color.White.copy(alpha = 0.16f), r, c, style = Stroke(1f))
                            rotate(radarAngle, pivot = c) {
                                drawArc(
                                    color = Color.White.copy(alpha = 0.20f),
                                    startAngle = -90f,
                                    sweepAngle = 55f,
                                    useCenter = true,
                                    topLeft = Offset(c.x - r, c.y - r),
                                    size = Size(r * 2f, r * 2f)
                                )
                            }
                            drawCircle(Color(0xFFF3F4F6), 2.dp.toPx(), c)
                            drawCircle(Color(0xFFE97B87), 1.6.dp.toPx(), Offset(c.x - r * 0.45f, c.y - r * 0.35f))
                            drawCircle(Color(0xFFE9BB6A), 1.5.dp.toPx(), Offset(c.x + r * 0.50f, c.y + r * 0.32f))
                        }
                    }

                    // Virtual Joystick (bottom-left)
                    val joySize = if (activePortrait) 32.dp else 42.dp
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = if (activePortrait) 8.dp else 14.dp, bottom = 10.dp)
                            .size(joySize)
                            .clip(CircleShape)
                            .background(if (litSkill == "JOY") Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f))
                            .border(0.9.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                            .clickable {
                                litSkill = "JOY"
                                lastAction = if (config.clickThrough) "Tembus ke Joystick" else "Joystick"
                                ripplePos = Offset(0.10f, 0.80f)
                                rippleToken += 1
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(joySize * 0.40f)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.48f))
                        )
                    }

                    // Translucent skill buttons (bottom-right)
                    val atkSize = if (activePortrait) 26.dp else 34.dp
                    val subSize = atkSize * 0.72f
                    val onSkillTap: (String, Offset) -> Unit = { name, pos ->
                        litSkill = name
                        lastAction = if (config.clickThrough) "Tembus ke $name" else name
                        ripplePos = pos
                        rippleToken += 1
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = if (activePortrait) 7.dp else 12.dp, bottom = 9.dp)
                            .size(atkSize * 2.35f, atkSize * 1.95f)
                    ) {
                        PreviewSkillButton("ULT", litSkill == "ULT", Modifier.align(Alignment.TopEnd).size(subSize)) {
                            onSkillTap("Ulti", Offset(0.88f, 0.58f))
                        }
                        PreviewSkillButton("S2", litSkill == "S2", Modifier.align(Alignment.CenterStart).padding(start = atkSize * 0.22f).size(subSize * 0.92f)) {
                            onSkillTap("Skill 2", Offset(0.80f, 0.72f))
                        }
                        PreviewSkillButton("S1", litSkill == "S1", Modifier.align(Alignment.BottomStart).size(subSize * 0.92f)) {
                            onSkillTap("Skill 1", Offset(0.79f, 0.85f))
                        }
                        PreviewSkillButton("ATK", litSkill == "ATK", Modifier.align(Alignment.BottomEnd).size(atkSize)) {
                            onSkillTap("Serang", Offset(0.90f, 0.80f))
                        }
                    }

                    // Click-through ripple ring
                    if (rippleProgress.value < 1f) {
                        Canvas(Modifier.fillMaxSize()) {
                            val p = rippleProgress.value
                            val center = Offset(size.width * ripplePos.x, size.height * ripplePos.y)
                            drawCircle(
                                color = Color.White.copy(alpha = (1f - p) * 0.75f),
                                radius = (6f + p * 26f).dp.toPx(),
                                center = center,
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }
                    }

                    // Hidden badge when Pin Monitor OSD is OFF
                    if (!pinned) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0x7308090B)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xE6121419),
                                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.12f))
                            ) {
                                Text(
                                    text = "Monitor disembunyikan",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFC5CAD3),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    } else {
                        // Real 1:1 RTSS OSD Composable
                        val usableW = (stageSize.width - insetStartPx - osdSize.width).coerceAtLeast(0)
                        val usableH = (stageSize.height - insetTopPx - osdSize.height).coerceAtLeast(0)
                        val posX = insetStartPx + (usableW * effFracX.coerceIn(0f, 1f)).roundToInt()
                        val posY = insetTopPx + (usableH * effFracY.coerceIn(0f, 1f)).roundToInt()

                        val latestOnPos = rememberUpdatedState(onPositionChanged)
                        val latestFracX = rememberUpdatedState(effFracX)
                        val latestFracY = rememberUpdatedState(effFracY)
                        val latestUsableW = rememberUpdatedState(usableW)
                        val latestUsableH = rememberUpdatedState(usableH)
                        val dragMod = if (config.clickThrough) {
                            Modifier
                        } else {
                            // Do NOT key on osdSize: live FPS digit width jitter would cancel active drag!
                            Modifier.pointerInput(stageSize) {
                                var dragCurX = 0f
                                var dragCurY = 0f
                                detectDragGestures(
                                    onDragStart = {
                                        dragCurX = latestUsableW.value * latestFracX.value.coerceIn(0f, 1f)
                                        dragCurY = latestUsableH.value * latestFracY.value.coerceIn(0f, 1f)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val uw = latestUsableW.value
                                        val uh = latestUsableH.value
                                        dragCurX = (dragCurX + dragAmount.x).coerceIn(0f, uw.toFloat())
                                        dragCurY = (dragCurY + dragAmount.y).coerceIn(0f, uh.toFloat())
                                        val nextX = if (uw > 0) (dragCurX / uw.toFloat()).coerceIn(0f, 1f) else 0f
                                        val nextY = if (uh > 0) (dragCurY / uh.toFloat()).coerceIn(0f, 1f) else 0f
                                        val cb = latestOnPos.value
                                        if (cb != null) cb(nextX, nextY)
                                        else {
                                            localFracX = nextX
                                            localFracY = nextY
                                        }
                                    }
                                )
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
                                previewScaleMultiplier = previewScale,
                                highlightColumnIndex = highlightColumnIndex
                            )
                        }
                    }

                    // Live Edge Handle representation synced with Tepi tab (draggable when highlightEdgeHandle is active)
                    run {
                        val hColor = remember(config.handleColorHex) {
                            Color(HudOsdPolicy.parseHexColorArgb(config.handleColorHex, 0xFFFFFFFFL))
                        }
                        val hW = (config.handleWidthDp.toFloat() * 0.72f).coerceAtLeast(3f).dp
                        val hLen = (config.handleLengthDp.toFloat() * 0.48f).coerceIn(18f, 68f).dp
                        val hAlpha = (config.handleOpacityPct / 100f).coerceIn(0.20f, 1f)
                        val hLenPx = with(density) { hLen.roundToPx() }
                        val hWPx = with(density) { (hW + 4.dp).roundToPx() }
                        val usableHandleH = (stageSize.height - insetTopPx - hLenPx).coerceAtLeast(1)
                        val usableHandleW = (stageSize.width - insetStartPx - hWPx).coerceAtLeast(1)
                        val handleTopPx = insetTopPx + (usableHandleH * handleYFrac.coerceIn(0.05f, 0.95f)).roundToInt()
                        val handleLeftPx = if (config.handleFreeFloat) {
                            insetStartPx + (usableHandleW * handleFreeXFrac.coerceIn(0f, 1f)).roundToInt()
                        } else 0
                        val latestHandleY = rememberUpdatedState(handleYFrac)
                        val latestOnHandleY = rememberUpdatedState(onHandleYChanged)
                        val handleMod = if (highlightEdgeHandle && latestOnHandleY.value != null) {
                            Modifier.pointerInput(stageSize, insetTopPx, hLenPx) {
                                var dragY = 0f
                                detectDragGestures(
                                    onDragStart = { dragY = usableHandleH * latestHandleY.value.coerceIn(0.05f, 0.95f) },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragY = (dragY + amount.y).coerceIn(usableHandleH * 0.05f, usableHandleH * 0.95f)
                                        latestOnHandleY.value?.invoke((dragY / usableHandleH.toFloat()).coerceIn(0.05f, 0.95f))
                                    }
                                )
                            }
                        } else Modifier
                        val pillShape = when {
                            config.handleFreeFloat -> RoundedCornerShape(6.dp)
                            dockRight -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp)
                            else -> RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
                        }
                        Box(
                            modifier = Modifier
                                .align(if (config.handleFreeFloat || !dockRight) Alignment.TopStart else Alignment.TopEnd)
                                .padding(start = if (!config.handleFreeFloat && !dockRight && !config.bypassCutout && !activePortrait) notchGuardDp else 0.dp)
                                .offset { IntOffset(handleLeftPx, handleTopPx) }
                                .size(width = if (highlightEdgeHandle) 28.dp else hW + 4.dp, height = hLen)
                                .then(handleMod)
                                .semantics { contentDescription = "Pegangan bilah tepi" },
                            contentAlignment = when {
                                config.handleFreeFloat -> Alignment.Center
                                dockRight -> Alignment.CenterEnd
                                else -> Alignment.CenterStart
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = hW, height = hLen)
                                    .graphicsLayer { alpha = hAlpha }
                                    .clip(pillShape)
                                    .background(hColor)
                                    .then(
                                        if (highlightEdgeHandle) Modifier.border(1.2.dp, colorScheme.primary, pillShape)
                                        else Modifier
                                    )
                            )
                        }
                    }

                    // Transient click-through proof toast
                    if (showToast && lastAction.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xCC0D0E11),
                            border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = lastAction,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Line 1: Live proportional OSD size estimate using REAL device resolution & DPI
        val sizeLabel = if (pinned && !folded && osdSize.width > 0 && stageSize.width > 0 && stageSize.height > 0) {
            val ratio = targetScreenW.toFloat() / stageSize.width.toFloat()
            val realW = (osdSize.width * ratio).roundToInt()
            val realH = (osdSize.height * ratio).roundToInt()
            val pct = (osdSize.width.toFloat() * osdSize.height.toFloat()) /
                (stageSize.width.toFloat() * stageSize.height.toFloat()) * 100f
            "${realW}×${realH} px · ${String.format(java.util.Locale.US, "%.1f", pct).replace('.', ',')}% layar"
        } else if (!pinned) {
            "Disembunyikan"
        } else if (folded) {
            "Pratinjau dilipat"
        } else {
            "—"
        }

        val orientNote = if (activePortrait != deviceIsPortrait) {
            if (activePortrait) "Potret (layar Lanskap)" else "Lanskap (layar Potret)"
        } else {
            if (activePortrait) "Potret" else "Lanskap"
        }
        val statusSummary = buildString {
            append(activeScene.label)
            append(" · ")
            append(orientNote)
            append(" · ")
            append(
                when {
                    isIdle -> "Jeda"
                    config.clickThrough -> "Tembus"
                    else -> "Geser"
                }
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = sizeLabel,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = statusSummary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Line 2: Modern Material 3 Connected Icon Toolbar (>=44dp touch targets, fits 360dp!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Cluster A: Scene Thumbnail Picker + Orientation Morph
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.06f))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        Row(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .clickable { sceneMenuOpen = !sceneMenuOpen }
                                .padding(start = 8.dp, end = 6.dp)
                                .semantics { contentDescription = "Skena latar ${activeScene.label}. Ketuk untuk memilih skena" },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Image(
                                painter = painterResource(activeScene.drawableRes),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .border(1.4.dp, activeScene.ringColor, RoundedCornerShape(7.dp))
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(15.dp)
                                    .graphicsLayer { rotationZ = caretAngle }
                            )
                        }

                        DropdownMenu(
                            expanded = sceneMenuOpen,
                            onDismissRequest = { sceneMenuOpen = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                HudSceneBackdrop.entries.forEach { scene ->
                                    val isSel = scene == activeScene
                                    Surface(
                                        onClick = {
                                            sceneMenuOpen = false
                                            if (onSceneSelected != null) onSceneSelected(scene)
                                            else localScene = scene
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSel) colorScheme.surfaceContainerHighest else colorScheme.surfaceContainer,
                                        border = BorderStroke(
                                            if (isSel) 1.4.dp else 0.7.dp,
                                            if (isSel) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        ),
                                        modifier = Modifier.width(88.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(16f / 9f)
                                                    .clip(RoundedCornerShape(8.dp))
                                            ) {
                                                Image(
                                                    painter = painterResource(scene.drawableRes),
                                                    contentDescription = "Latar ${scene.label}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                if (isSel) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(3.dp)
                                                            .size(16.dp)
                                                            .clip(CircleShape)
                                                            .background(colorScheme.primary),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = colorScheme.onPrimary,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    scene.icon,
                                                    contentDescription = null,
                                                    tint = if (isSel) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = scene.label,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSel) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ToolbarHairline()

                    // Orientation rotating phone icon
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (activePortrait) colorScheme.surfaceContainerHighest else Color.Transparent)
                            .clickable {
                                sceneMenuOpen = false
                                if (onToggleOrientation != null) onToggleOrientation()
                                else localPortrait = !localPortrait
                            }
                            .semantics {
                                contentDescription = if (activePortrait) "Orientasi Potret. Ketuk untuk Lanskap" else "Orientasi Lanskap. Ketuk untuk Potret"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        HudPhoneOrientIcon(
                            angleDeg = orientAngle,
                            tint = if (activePortrait) colorScheme.primary else colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Cluster B: Touch-Pass / Drag + Drop FPS Impulse + Idle/Pause
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.06f))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isDragMode = !config.clickThrough
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(
                                if (isDragMode) Color(0x2EE9BB6A)
                                else Color.White.copy(alpha = 0.07f)
                            )
                            .clickable(onClick = onToggleClickThrough)
                            .semantics {
                                contentDescription = if (config.clickThrough) "Mode tembus sentuhan aktif" else "Mode geser aktif"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (config.clickThrough) Icons.Rounded.TouchApp else Icons.Rounded.OpenWith,
                            contentDescription = null,
                            tint = if (isDragMode) Color(0xFFF6D8A2) else colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (!compactControls && !hasLiveDeviceData) {
                        ToolbarHairline()
                        val pulseVal = spikePulse.value
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(Color(0x4DE9BB6A).copy(alpha = pulseVal * 0.42f))
                                .clickable {
                                    spikeTicks = 10
                                    isIdle = false
                                    spikePulseToken += 1
                                }
                                .semantics { contentDescription = "Picu simulasi drop FPS" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TrendingDown,
                                contentDescription = null,
                                tint = if (pulseVal > 0.05f) Color(0xFFFFD089) else colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer {
                                        val sc = 1f + pulseVal * 0.14f
                                        scaleX = sc
                                        scaleY = sc
                                    }
                            )
                        }
                    }

                    ToolbarHairline()
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (isIdle) Color(0x2978A5F5) else Color.Transparent)
                            .clickable { isIdle = !isIdle }
                            .semantics { contentDescription = "Simulasikan jeda di luar game" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = null,
                            tint = if (isIdle) Color(0xFFB8CDF7) else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            // Far-Right Anchor: Fold / Expand Preview
            Surface(
                onClick = {
                    sceneMenuOpen = false
                    folded = !folded
                },
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.06f)),
                modifier = Modifier
                    .size(44.dp)
                    .semantics { contentDescription = if (folded) "Buka pratinjau game" else "Lipat pratinjau game" }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandLess,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = foldAngle }
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolbarHairline() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(18.dp)
            .background(Color.White.copy(alpha = 0.08f))
    )
}

@Composable
internal fun HudPhoneOrientIcon(
    angleDeg: Float,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .size(18.dp)
            .graphicsLayer { rotationZ = angleDeg }
    ) {
        val w = size.width
        val h = size.height
        val padX = w * 0.24f
        val padY = h * 0.09f
        drawRoundRect(
            color = tint,
            topLeft = Offset(padX, padY),
            size = Size(w - padX * 2f, h - padY * 2f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.6.dp.toPx(), 2.6.dp.toPx()),
            style = Stroke(width = 1.6.dp.toPx())
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.41f, h * 0.78f),
            end = Offset(w * 0.59f, h * 0.78f),
            strokeWidth = 1.5.dp.toPx(),
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
    }
}

@Composable
private fun PreviewSkillButton(
    label: String,
    isLit: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (isLit) Color.White.copy(alpha = 0.28f) else Color(0x610F1218))
            .border(0.9.dp, Color.White.copy(alpha = if (isLit) 0.72f else 0.28f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun initialHistory(): List<Float> = List(48) { i ->
    8.2f + sin(i * 0.30f) * 0.45f + if (i % 15 == 0) 2.1f else 0f
}

private fun idlePreviewSnapshot(base: HudSnapshot): HudSnapshot {
    fun stale(unit: String) = HudReading(null, unit, "idle", 1L, "stale")
    return base.copy(
        metrics = base.metrics.toMutableMap().apply {
            put(HudMetric.FPS.key, stale("FPS"))
            put(HudMetric.FPS_LOW.key, stale("FPS"))
            put(HudMetric.FRAME_TIME.key, stale("ms"))
            put(HudMetric.FRAME_AVERAGE.key, stale("ms"))
        }
    )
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
            HudMetric.GPU_TEMP.key to valid((socTemp + 1.1f).toDouble(), "°C"),
            HudMetric.SOC_TEMP.key to valid(socTemp.toDouble(), "°C"),
            HudMetric.RAM_USED.key to valid(ramGiB.toDouble(), "GiB"),
            HudMetric.BATTERY_TEMP.key to valid(36.4, "°C"),
            HudMetric.BATTERY_CURRENT.key to valid(-(batW * 255f).toDouble(), "mA"),
            HudMetric.BATTERY_POWER.key to valid(batW.toDouble(), "W")
        ),
        history = history
    )
}
