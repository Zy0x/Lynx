package com.noir.lynx.feature.hud.ui

import android.content.res.Configuration
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.theme.LynxDisplayScale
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
 * Lightweight 1:1 WYSIWYG Game Preview Stage (Paket C):
 * - Side-by-Side Portrait layout (104dp phone left + Zoom bar + 2×3 labeled 44dp grid right).
 * - Inline Zoom In/Out (`100%–300%`) with auto-focus onto OSD, pan, 2-finger pinch & double-tap.
 * - Smart Slim Strip (~44–46 dp) when auto-slimmed or manually folded.
 * - Shared `HudPreviewGameViewport` powers both inline stage and fullscreen `HudPreviewZoomModal`.
 */
@Composable
internal fun HudLivePreviewStage(
    config: HudOsdConfig,
    onToggleClickThrough: () -> Unit,
    modifier: Modifier = Modifier,
    compactControls: Boolean = false,
    pinned: Boolean = true,
    isHudActive: Boolean = true,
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
    highlightEdgeHandle: Boolean = false,
    slim: Boolean = false,
    autoSlimSuppressed: Boolean = false,
    onUnfoldFromSlim: (() -> Unit)? = null,
    onFoldPreview: (() -> Unit)? = null,
    onReenableAutoSlim: (() -> Unit)? = null,
    onExpandModal: (() -> Unit)? = null,
    onEnterLiveMode: (() -> Unit)? = null,
    zoom: Float = 1f,
    onZoomChanged: ((Float) -> Unit)? = null,
    isIdleExternal: Boolean? = null,
    onIdleChanged: ((Boolean) -> Unit)? = null,
    spikeSignal: Int = 0,
    onTriggerSpike: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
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
    var localIdle by remember { mutableStateOf(false) }
    val isIdle = isIdleExternal ?: localIdle
    val toggleIdle = {
        val next = !isIdle
        if (onIdleChanged != null) onIdleChanged(next) else localIdle = next
    }
    var localFolded by remember { mutableStateOf(false) }
    val isCollapsed = if (onUnfoldFromSlim != null || onFoldPreview != null) slim else (slim || localFolded)

    var localZoom by remember { mutableFloatStateOf(1f) }
    val effZoom = if (onZoomChanged != null) zoom else localZoom
    val setZoom: (Float) -> Unit = { z ->
        val clamped = HudPreviewZoomMath.snapZoom(z)
        if (onZoomChanged != null) onZoomChanged(clamped) else localZoom = clamped
    }

    var spikeTicks by remember { mutableIntStateOf(0) }
    var spikePulseToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(spikeSignal) {
        if (spikeSignal > 0) {
            spikeTicks = 10
            spikePulseToken += 1
        }
    }

    val spikePulse = remember { Animatable(0f) }
    LaunchedEffect(spikePulseToken) {
        if (spikePulseToken > 0) {
            spikePulse.snapTo(1f)
            spikePulse.animateTo(0f, tween(520, easing = FastOutSlowInEasing))
        }
    }

    val activeSnapshot = rememberPreviewSnapshot(
        isResumed = isResumed && !isCollapsed,
        hasLiveDeviceData = hasLiveDeviceData,
        liveSnapshot = liveSnapshot,
        isIdle = isIdle,
        spikeTicks = spikeTicks,
        onConsumeSpike = { if (spikeTicks > 0) spikeTicks -= 1 }
    )

    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var osdSize by remember { mutableStateOf(IntSize.Zero) }
    var localFracX by remember { mutableFloatStateOf(0.02f) }
    var localFracY by remember { mutableFloatStateOf(0.02f) }
    val effFracX = posXFrac ?: localFracX
    val effFracY = posYFrac ?: localFracY

    val screenSpec = rememberPreviewScreenSpec(activePortrait)
    val caretAngle by animateFloatAsState(
        targetValue = if (sceneMenuOpen) 180f else 0f,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
        label = "sceneCaret"
    )
    val orientAngle by animateFloatAsState(
        targetValue = if (activePortrait) 0f else 90f,
        animationSpec = spring(stiffness = 460f, dampingRatio = 0.78f),
        label = "orientAngle"
    )

    val sizeLabel = remember(pinned, isCollapsed, osdSize, stageSize, screenSpec.targetScreenW) {
        formatPreviewSizeLabel(pinned, isCollapsed, osdSize, stageSize, screenSpec.targetScreenW, compact = false)
    }
    val sizeShort = remember(pinned, isCollapsed, osdSize, stageSize, screenSpec.targetScreenW) {
        formatPreviewSizeLabel(pinned, isCollapsed, osdSize, stageSize, screenSpec.targetScreenW, compact = true)
    }
    val orientShort = if (activePortrait) "Potret" else "Lanskap"
    val modeShort = when {
        isIdle -> "Jeda"
        config.clickThrough -> "Tembus"
        else -> "Geser"
    }
    val statusSummary = "${activeScene.label} · $orientShort · $modeShort"

    val triggerSceneMenu: () -> Unit = { sceneMenuOpen = !sceneMenuOpen }
    val triggerOrient: () -> Unit = {
        sceneMenuOpen = false
        if (onToggleOrientation != null) onToggleOrientation() else localPortrait = !localPortrait
    }
    val triggerSpike: () -> Unit = {
        if (onTriggerSpike != null) onTriggerSpike()
        else {
            spikeTicks = 10
            localIdle = false
            spikePulseToken += 1
        }
    }
    val triggerFold: () -> Unit = {
        sceneMenuOpen = false
        if (onFoldPreview != null) onFoldPreview() else localFolded = true
    }
    val triggerUnfold: () -> Unit = {
        sceneMenuOpen = false
        if (onUnfoldFromSlim != null) onUnfoldFromSlim() else localFolded = false
    }

    // Smart Slim Strip (~44–46 dp) when auto-slimmed or manually folded
    if (isCollapsed) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = when {
                        !isHudActive -> "HUD Mati"
                        pinned -> sizeShort.substringBefore(" · ")
                        else -> "OSD Mati"
                    },
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = statusSummary,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onExpandModal != null) {
                Surface(
                    onClick = onExpandModal,
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.09f)),
                    modifier = Modifier
                        .size(44.dp)
                        .semantics { contentDescription = "Perbesar pratinjau penuh" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.OpenInFull, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    triggerUnfold()
                },
                shape = RoundedCornerShape(11.dp),
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.8.dp, colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .height(44.dp)
                    .semantics { contentDescription = "Buka pratinjau game" }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("Buka", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary, maxLines = 1)
                }
            }
        }
        return
    }

    val sceneDropdown: @Composable () -> Unit = {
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
                            if (onSceneSelected != null) onSceneSelected(scene) else localScene = scene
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
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = colorScheme.onPrimary, modifier = Modifier.size(11.dp))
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

    val viewportBlock: @Composable (Modifier) -> Unit = { vpMod ->
        HudPreviewGameViewport(
            activeScene = activeScene,
            activePortrait = activePortrait,
            screenSpec = screenSpec,
            config = config,
            snapshot = activeSnapshot,
            pinned = pinned,
            isHudActive = isHudActive,
            isResumed = isResumed,
            isIdle = isIdle,
            posXFrac = effFracX,
            posYFrac = effFracY,
            onPositionChanged = { x, y ->
                if (onPositionChanged != null) onPositionChanged(x, y)
                else {
                    localFracX = x
                    localFracY = y
                }
            },
            highlightColumnIndex = highlightColumnIndex,
            dockRight = dockRight,
            handleYFrac = handleYFrac,
            handleFreeXFrac = handleFreeXFrac,
            onHandleYChanged = onHandleYChanged,
            highlightEdgeHandle = highlightEdgeHandle,
            zoom = effZoom,
            onZoomChanged = setZoom,
            onStageSize = { stageSize = it },
            onOsdSize = { osdSize = it },
            isModal = false,
            modifier = vpMod
        )
    }

    // SIDE-BY-SIDE PORTRAIT LAYOUT — Opsi 1 (128dp phone + balanced right column, dH ≈ 0!)
    if (activePortrait && !compactControls) {
        val pvWidthDp = 128.dp
        val pvHeightDp = (128f / screenSpec.targetAspect).dp
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            viewportBlock(
                Modifier
                    .width(pvWidthDp)
                    .height(pvHeightDp)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(pvHeightDp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Readout + primary Live CTA in one crisp 44dp row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.06f)),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                                Text(
                                    text = sizeShort,
                                    fontSize = 10.4.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (autoSlimSuppressed && onReenableAutoSlim != null) "Terkunci" else "Rasio 1:1",
                                    fontSize = 9.4.sp,
                                    color = if (autoSlimSuppressed) colorScheme.primary else colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (autoSlimSuppressed && onReenableAutoSlim != null) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colorScheme.primary.copy(alpha = 0.14f))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onReenableAutoSlim()
                                        }
                                        .semantics { contentDescription = "Aktifkan kembali auto-lipat saat scroll" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.PushPin, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                    if (onEnterLiveMode != null) {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onEnterLiveMode()
                            },
                            shape = RoundedCornerShape(11.dp),
                            color = colorScheme.primaryContainer,
                            border = BorderStroke(0.9.dp, colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .height(44.dp)
                                .semantics { contentDescription = "Buka uji langsung sementara (tutup otomatis saat keluar)" }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                                Text("Live", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer, maxLines = 1)
                            }
                        }
                    }
                }

                // Zoom Bar (>=44dp touch targets)
                HudPreviewZoomBar(
                    zoom = effZoom,
                    onZoomOut = { setZoom(HudPreviewZoomMath.stepZoom(effZoom, -HudPreviewZoomMath.ZOOM_STEP)) },
                    onZoomReset = { setZoom(1f) },
                    onZoomIn = { setZoom(HudPreviewZoomMath.stepZoom(effZoom, HudPreviewZoomMath.ZOOM_STEP)) },
                    onExpand = onExpandModal,
                    fillWidth = true
                )

                // 2×3 Labeled Control Grid stretched flush to bottom of phone preview (dH = 0, >=44dp!)
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            PreviewLabeledBtn(
                                label = activeScene.label,
                                icon = activeScene.icon,
                                active = false,
                                onClick = triggerSceneMenu,
                                modifier = Modifier.fillMaxSize().heightIn(min = 44.dp)
                            )
                            sceneDropdown()
                        }
                        PreviewLabeledBtn(
                            label = "Putar",
                            icon = null,
                            customIcon = { HudPhoneOrientIcon(orientAngle, if (activePortrait) colorScheme.primary else colorScheme.onSurfaceVariant) },
                            active = false,
                            onClick = triggerOrient,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                        )
                    }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        val isDragMode = !config.clickThrough
                        PreviewLabeledBtn(
                            label = if (config.clickThrough) "Tembus" else "Geser",
                            icon = if (config.clickThrough) Icons.Rounded.TouchApp else Icons.Rounded.OpenWith,
                            active = isDragMode,
                            activeBg = Color(0x2EE9BB6A),
                            activeFg = Color(0xFFF6D8A2),
                            onClick = onToggleClickThrough,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                        )
                        PreviewLabeledBtn(
                            label = if (hasLiveDeviceData) "Live" else "Drop",
                            icon = Icons.Rounded.TrendingDown,
                            active = spikePulse.value > 0.05f,
                            enabled = !hasLiveDeviceData,
                            onClick = triggerSpike,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                        )
                    }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        PreviewLabeledBtn(
                            label = "Jeda",
                            icon = Icons.Rounded.Pause,
                            active = isIdle,
                            activeBg = Color(0x2978A5F5),
                            activeFg = Color(0xFFB8CDF7),
                            onClick = toggleIdle,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                        )
                        PreviewLabeledBtn(
                            label = "Lipat",
                            icon = Icons.Rounded.ExpandLess,
                            active = false,
                            onClick = triggerFold,
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp)
                        )
                    }
                }
            }
        }
        return
    }

    // LANDSCAPE (OR COMPACT) LAYOUT — Opsi 1: Full-width viewport + 2 zero-gap equal rows!
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            viewportBlock(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(screenSpec.targetAspect)
            )
            if (!compactControls && pinned && sizeShort.isNotEmpty() && sizeShort != "—") {
                Surface(
                    shape = CircleShape,
                    color = Color(0xD10C0B10),
                    border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp)
                ) {
                    Text(
                        text = if (autoSlimSuppressed && onReenableAutoSlim != null) "$sizeShort · Terkunci" else sizeShort,
                        fontSize = 9.2.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE6E1E5),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Row 1: Zoom- | 100% | Zoom+ | ⤢ | Live (full-width zero middle gap!)
        if (!compactControls) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudPreviewZoomBar(
                    zoom = effZoom,
                    onZoomOut = { setZoom(HudPreviewZoomMath.stepZoom(effZoom, -HudPreviewZoomMath.ZOOM_STEP)) },
                    onZoomReset = { setZoom(1f) },
                    onZoomIn = { setZoom(HudPreviewZoomMath.stepZoom(effZoom, HudPreviewZoomMath.ZOOM_STEP)) },
                    onExpand = onExpandModal,
                    fillWidth = true,
                    modifier = Modifier.weight(1f)
                )
                if (onEnterLiveMode != null) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEnterLiveMode()
                        },
                        shape = RoundedCornerShape(11.dp),
                        color = colorScheme.primaryContainer,
                        border = BorderStroke(0.9.dp, colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .widthIn(min = 82.dp)
                            .height(44.dp)
                            .semantics { contentDescription = "Buka uji langsung sementara (tutup otomatis saat keluar)" }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                            Text("Live", fontSize = 11.2.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Row 2: 6 equal-width icon+label tiles (zero wrap, zero dead gap on 360dp & 412dp!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                PreviewLandTile(
                    label = activeScene.label,
                    icon = activeScene.icon,
                    active = false,
                    onClick = triggerSceneMenu,
                    modifier = Modifier.fillMaxWidth()
                )
                sceneDropdown()
            }
            PreviewLandTile(
                label = if (activePortrait) "Lanskap" else "Potret",
                icon = null,
                customIcon = { HudPhoneOrientIcon(orientAngle, colorScheme.primary, Modifier.size(15.dp)) },
                active = false,
                onClick = triggerOrient,
                modifier = Modifier.weight(1f)
            )
            PreviewLandTile(
                label = if (config.clickThrough) "Tembus" else "Geser",
                icon = if (config.clickThrough) Icons.Rounded.TouchApp else Icons.Rounded.OpenWith,
                active = !config.clickThrough,
                activeBg = Color(0x2EE9BB6A),
                activeFg = Color(0xFFF6D8A2),
                onClick = onToggleClickThrough,
                modifier = Modifier.weight(1f)
            )
            PreviewLandTile(
                label = if (hasLiveDeviceData) "Live" else "Drop",
                icon = Icons.Rounded.TrendingDown,
                active = spikePulse.value > 0.05f,
                enabled = !hasLiveDeviceData,
                onClick = triggerSpike,
                modifier = Modifier.weight(1f)
            )
            PreviewLandTile(
                label = "Jeda",
                icon = Icons.Rounded.Pause,
                active = isIdle,
                activeBg = Color(0x2978A5F5),
                activeFg = Color(0xFFB8CDF7),
                onClick = toggleIdle,
                modifier = Modifier.weight(1f)
            )
            PreviewLandTile(
                label = "Lipat",
                icon = Icons.Rounded.ExpandLess,
                active = false,
                onClick = triggerFold,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Fullscreen Preview Inspect Modal (`⤢` button) so users can inspect tiny Portrait OSD details
 * at full clarity (~2.6× larger), zoom 100%–300%, pan/pinch, and drag the OSD live.
 */
@Composable
internal fun HudPreviewZoomModal(
    config: HudOsdConfig,
    pinned: Boolean,
    isHudActive: Boolean = true,
    isPortrait: Boolean,
    selectedScene: HudSceneBackdrop,
    posXFrac: Float,
    posYFrac: Float,
    dockRight: Boolean,
    handleYFrac: Float,
    handleFreeXFrac: Float,
    highlightColumnIndex: Int,
    highlightEdgeHandle: Boolean,
    onPositionChanged: (Float, Float) -> Unit,
    onHandleYChanged: (Float) -> Unit,
    onToggleOrientation: () -> Unit,
    onSelectScene: (HudSceneBackdrop) -> Unit,
    onToggleClickThrough: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val liveSnapshot by LynxFloatingHudService.snapshotFlow.collectAsState()
    val hasLiveDeviceData = liveSnapshot[HudMetric.FPS].status == "valid"

    var modalZoom by remember { mutableFloatStateOf(1f) }
    var isIdle by remember { mutableStateOf(false) }
    var spikeTicks by remember { mutableIntStateOf(0) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var osdSize by remember { mutableStateOf(IntSize.Zero) }

    val activeSnapshot = rememberPreviewSnapshot(
        isResumed = true,
        hasLiveDeviceData = hasLiveDeviceData,
        liveSnapshot = liveSnapshot,
        isIdle = isIdle,
        spikeTicks = spikeTicks,
        onConsumeSpike = { if (spikeTicks > 0) spikeTicks -= 1 }
    )
    val screenSpec = rememberPreviewScreenSpec(isPortrait)
    val sizeText = remember(pinned, osdSize, stageSize, screenSpec.targetScreenW) {
        formatPreviewSizeLabel(pinned, false, osdSize, stageSize, screenSpec.targetScreenW, compact = true)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFC0B0A0F))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { /* absorb touches */ }
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Inspeksi Preview Besar", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    Text(
                        text = "$sizeText · ${selectedScene.label} · ${if (isPortrait) "Potret" else "Lanskap"}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.height(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text("Tutup", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val vpMod = if (isPortrait) {
                    Modifier
                        .fillMaxHeight()
                        .widthIn(max = 280.dp)
                        .aspectRatio(screenSpec.targetAspect, matchHeightConstraintsFirst = true)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(screenSpec.targetAspect)
                }
                HudPreviewGameViewport(
                    activeScene = selectedScene,
                    activePortrait = isPortrait,
                    screenSpec = screenSpec,
                    config = config,
                    snapshot = activeSnapshot,
                    pinned = pinned,
                    isHudActive = isHudActive,
                    isResumed = true,
                    isIdle = isIdle,
                    posXFrac = posXFrac,
                    posYFrac = posYFrac,
                    onPositionChanged = onPositionChanged,
                    highlightColumnIndex = highlightColumnIndex,
                    dockRight = dockRight,
                    handleYFrac = handleYFrac,
                    handleFreeXFrac = handleFreeXFrac,
                    onHandleYChanged = onHandleYChanged,
                    highlightEdgeHandle = highlightEdgeHandle,
                    zoom = modalZoom,
                    onZoomChanged = { modalZoom = it },
                    onStageSize = { stageSize = it },
                    onOsdSize = { osdSize = it },
                    isModal = true,
                    modifier = vpMod
                )
            }

            Text(
                text = "Cubit 2 jari untuk zoom · Seret area kosong untuk geser · Ketuk 2× zoom cepat",
                fontSize = 10.5.sp,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudPreviewZoomBar(
                            zoom = modalZoom,
                            onZoomOut = { modalZoom = HudPreviewZoomMath.stepZoom(modalZoom, -HudPreviewZoomMath.ZOOM_STEP) },
                            onZoomReset = { modalZoom = 1f },
                            onZoomIn = { modalZoom = HudPreviewZoomMath.stepZoom(modalZoom, HudPreviewZoomMath.ZOOM_STEP) },
                            onExpand = null,
                            fillWidth = true,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = onToggleOrientation,
                            shape = RoundedCornerShape(11.dp),
                            color = colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier
                                .size(44.dp)
                                .semantics { contentDescription = "Ganti orientasi preview" }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                HudPhoneOrientIcon(if (isPortrait) 0f else 90f, colorScheme.primary)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PreviewLabeledBtn(
                            label = selectedScene.label,
                            icon = selectedScene.icon,
                            active = false,
                            onClick = {
                                val nextIdx = (HudSceneBackdrop.entries.indexOf(selectedScene) + 1) % HudSceneBackdrop.entries.size
                                onSelectScene(HudSceneBackdrop.entries[nextIdx])
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PreviewLabeledBtn(
                            label = if (config.clickThrough) "Tembus" else "Geser",
                            icon = if (config.clickThrough) Icons.Rounded.TouchApp else Icons.Rounded.OpenWith,
                            active = !config.clickThrough,
                            activeBg = Color(0x2EE9BB6A),
                            activeFg = Color(0xFFF6D8A2),
                            onClick = onToggleClickThrough,
                            modifier = Modifier.weight(1f)
                        )
                        PreviewLabeledBtn(
                            label = if (hasLiveDeviceData) "Live" else "Drop",
                            icon = Icons.Rounded.TrendingDown,
                            active = false,
                            enabled = !hasLiveDeviceData,
                            onClick = { spikeTicks = 10; isIdle = false },
                            modifier = Modifier.weight(1f)
                        )
                        PreviewLabeledBtn(
                            label = "Jeda",
                            icon = Icons.Rounded.Pause,
                            active = isIdle,
                            activeBg = Color(0x2978A5F5),
                            activeFg = Color(0xFFB8CDF7),
                            onClick = { isIdle = !isIdle },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HudPreviewGameViewport(
    activeScene: HudSceneBackdrop,
    activePortrait: Boolean,
    screenSpec: PreviewScreenSpec,
    config: HudOsdConfig,
    snapshot: HudSnapshot,
    pinned: Boolean,
    isHudActive: Boolean = true,
    isResumed: Boolean,
    isIdle: Boolean,
    posXFrac: Float,
    posYFrac: Float,
    onPositionChanged: (Float, Float) -> Unit,
    highlightColumnIndex: Int,
    dockRight: Boolean,
    handleYFrac: Float,
    handleFreeXFrac: Float,
    onHandleYChanged: ((Float) -> Unit)?,
    highlightEdgeHandle: Boolean,
    zoom: Float,
    onZoomChanged: (Float) -> Unit,
    onStageSize: (IntSize) -> Unit,
    onOsdSize: (IntSize) -> Unit,
    isModal: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var osdSize by remember { mutableStateOf(IntSize.Zero) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var prevZoom by remember { mutableFloatStateOf(zoom) }

    var lastAction by remember { mutableStateOf("") }
    var litSkill by remember { mutableStateOf<String?>(null) }
    var rippleToken by remember { mutableIntStateOf(0) }
    var ripplePos by remember { mutableStateOf(Offset.Zero) }
    var showToast by remember { mutableStateOf(false) }

    LaunchedEffect(litSkill) { if (litSkill != null) { delay(170L); litSkill = null } }
    LaunchedEffect(rippleToken) { if (rippleToken > 0) { showToast = true; delay(1300L); showToast = false } }
    val rippleProgress = remember { Animatable(1f) }
    LaunchedEffect(rippleToken) {
        if (rippleToken > 0) {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
    }

    // Smart auto-focus when zooming IN from 100%, reset pan on 100%, clamp otherwise
    LaunchedEffect(zoom, stageSize.width, stageSize.height, activePortrait) {
        if (zoom <= 1.001f) {
            panX = 0f; panY = 0f
        } else if (prevZoom <= 1.001f && stageSize.width > 0 && stageSize.height > 0) {
            val (fx, fy) = HudPreviewZoomMath.autoFocusPan(
                posXFrac, posYFrac, activePortrait, zoom,
                stageSize.width.toFloat(), stageSize.height.toFloat()
            )
            panX = fx; panY = fy
        } else {
            val (cx, cy) = HudPreviewZoomMath.clampPan(panX, panY, zoom, stageSize.width.toFloat(), stageSize.height.toFloat())
            panX = cx; panY = cy
        }
        prevZoom = zoom
    }

    val latestZoom by rememberUpdatedState(zoom)
    val latestOnZoom by rememberUpdatedState(onZoomChanged)
    val latestPosX by rememberUpdatedState(posXFrac)
    val latestPosY by rememberUpdatedState(posYFrac)
    val latestPortrait by rememberUpdatedState(activePortrait)

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(if (isModal) 22.dp else 16.dp))
            .background(Color(0xFF0D0F13))
            .border(
                1.dp,
                if (zoom > 1.01f) colorScheme.primary.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(if (isModal) 22.dp else 16.dp)
            )
            .onSizeChanged {
                stageSize = it
                onStageSize(it)
            }
            .pointerInput(stageSize) {
                var lastTapAt = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val now = System.currentTimeMillis()
                    var moved = false
                    if (now - lastTapAt < 280L) {
                        val nextZ = if (latestZoom > 1.05f) 1f else 1.75f
                        latestOnZoom(nextZ)
                        lastTapAt = 0L
                    } else {
                        lastTapAt = now
                    }
                    do {
                        val ev = awaitPointerEvent()
                        val pressedCount = ev.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            moved = true
                            val zDelta = ev.calculateZoom()
                            val pDelta = ev.calculatePan()
                            val nextZ = HudPreviewZoomMath.snapZoom(latestZoom * zDelta)
                            latestOnZoom(nextZ)
                            val (cx, cy) = HudPreviewZoomMath.clampPan(
                                panX + pDelta.x, panY + pDelta.y, nextZ,
                                stageSize.width.toFloat(), stageSize.height.toFloat()
                            )
                            panX = cx; panY = cy
                            ev.changes.forEach { it.consume() }
                        } else if (pressedCount == 1 && latestZoom > 1.01f) {
                            val ch = ev.changes.firstOrNull { !it.isConsumed }
                            if (ch != null) {
                                val pDelta = ev.calculatePan()
                                if (pDelta.getDistance() > 2f || moved) {
                                    moved = true
                                    val (cx, cy) = HudPreviewZoomMath.clampPan(
                                        panX + pDelta.x, panY + pDelta.y, latestZoom,
                                        stageSize.width.toFloat(), stageSize.height.toFloat()
                                    )
                                    panX = cx; panY = cy
                                    ch.consume()
                                }
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                    if (moved) {
                        lastTapAt = 0L
                    }
                }
            }
    ) {
        val stageWidthDp = maxWidth.value
        val previewScale = (stageWidthDp / screenSpec.targetScreenWidthInOverlayDp.coerceAtLeast(1f)).coerceIn(0.18f, 1.15f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = panX
                    translationY = panY
                    scaleX = zoom
                    scaleY = zoom
                }
        ) {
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

            val notchGuardDp = if (!config.bypassCutout) (if (activePortrait) (if (isModal) 26.dp else 15.dp) else (if (isModal) 24.dp else 16.dp)) else 0.dp
            val sbarGuardDp = if (!config.bypassStatusBar) (if (isModal) 20.dp else 13.dp) else 0.dp
            val insetStartPx = if (!config.bypassCutout && !activePortrait) with(density) { notchGuardDp.roundToPx() } else 0
            val insetTopPx = maxOf(
                if (!config.bypassCutout && activePortrait) with(density) { notchGuardDp.roundToPx() } else 0,
                if (!config.bypassStatusBar) with(density) { sbarGuardDp.roundToPx() } else 0
            )

            if (!config.bypassCutout) {
                val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
                if (activePortrait) {
                    Box(Modifier.fillMaxWidth().height(notchGuardDp).align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.44f))) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawLine(Color(0xA6E9BB6A), Offset(0f, size.height), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                        }
                    }
                } else {
                    Box(Modifier.fillMaxHeight().width(notchGuardDp).align(Alignment.CenterStart).background(Color.Black.copy(alpha = 0.44f))) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawLine(Color(0xA6E9BB6A), Offset(size.width, 0f), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                        }
                    }
                }
            }
            if (!config.bypassStatusBar) {
                val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
                Box(Modifier.fillMaxWidth().height(sbarGuardDp).align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.42f))) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawLine(Color(0xA678B9F5), Offset(0f, size.height), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(if (activePortrait) Alignment.TopCenter else Alignment.CenterStart)
                    .padding(start = if (activePortrait) 0.dp else 6.dp, top = if (activePortrait) 5.dp else 0.dp)
                    .size(if (isModal && activePortrait) 10.dp else 7.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF050507))
                    .border(0.8.dp, Color.White.copy(alpha = 0.20f), CircleShape)
            )

            val radarSize = when {
                isModal && activePortrait -> 42.dp
                activePortrait -> 24.dp
                else -> 34.dp
            }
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
                    .padding(top = if (activePortrait) (if (isModal) 26.dp else 16.dp) else 8.dp, end = 8.dp)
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
                        drawArc(Color.White.copy(alpha = 0.20f), -90f, 55f, true, Offset(c.x - r, c.y - r), Size(r * 2f, r * 2f))
                    }
                    drawCircle(Color(0xFFF3F4F6), 2.dp.toPx(), c)
                    drawCircle(Color(0xFFE97B87), 1.6.dp.toPx(), Offset(c.x - r * 0.45f, c.y - r * 0.35f))
                    drawCircle(Color(0xFFE9BB6A), 1.5.dp.toPx(), Offset(c.x + r * 0.50f, c.y + r * 0.32f))
                }
            }

            val joySize = when {
                isModal && activePortrait -> 52.dp
                activePortrait -> 28.dp
                else -> 38.dp
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = if (activePortrait) (if (isModal) 16.dp else 7.dp) else 14.dp, bottom = if (isModal && activePortrait) 18.dp else 10.dp)
                    .size(joySize)
                    .clip(CircleShape)
                    .background(if (litSkill == "JOY") Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f))
                    .border(0.9.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                    .clickable {
                        litSkill = "JOY"
                        lastAction = if (config.clickThrough) "Tembus ke Joystick" else "Joystick"
                        ripplePos = Offset(0.12f, 0.80f)
                        rippleToken += 1
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(joySize * 0.40f).clip(CircleShape).background(Color.White.copy(alpha = 0.48f)))
            }

            val atkSize = when {
                isModal && activePortrait -> 44.dp
                activePortrait -> 24.dp
                else -> 32.dp
            }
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
                    .padding(end = if (activePortrait) (if (isModal) 14.dp else 6.dp) else 12.dp, bottom = if (isModal && activePortrait) 16.dp else 9.dp)
                    .size(atkSize * 2.35f, atkSize * 1.95f)
            ) {
                PreviewSkillButton("ULT", litSkill == "ULT", Modifier.align(Alignment.TopEnd).size(subSize)) { onSkillTap("Ulti", Offset(0.88f, 0.58f)) }
                PreviewSkillButton("S2", litSkill == "S2", Modifier.align(Alignment.CenterStart).padding(start = atkSize * 0.22f).size(subSize * 0.92f)) { onSkillTap("Skill 2", Offset(0.80f, 0.72f)) }
                PreviewSkillButton("S1", litSkill == "S1", Modifier.align(Alignment.BottomStart).size(subSize * 0.92f)) { onSkillTap("Skill 1", Offset(0.79f, 0.85f)) }
                PreviewSkillButton("ATK", litSkill == "ATK", Modifier.align(Alignment.BottomEnd).size(atkSize)) { onSkillTap("Serang", Offset(0.90f, 0.80f)) }
            }

            if (rippleProgress.value < 1f) {
                Canvas(Modifier.fillMaxSize()) {
                    val p = rippleProgress.value
                    drawCircle(
                        color = Color.White.copy(alpha = (1f - p) * 0.75f),
                        radius = (6f + p * 26f).dp.toPx(),
                        center = Offset(size.width * ripplePos.x, size.height * ripplePos.y),
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }

            // Always render the OSD so it is live and immediately draggable in the preview,
            // even before pinning the real overlay onto the phone screen.
            val cornerSafePx = with(density) { (if (isModal) 8.dp else 6.dp).roundToPx() }
            val effInsetStartPx = maxOf(insetStartPx, cornerSafePx)
            val effInsetEndPx = cornerSafePx
            val effInsetTopPx = maxOf(insetTopPx, cornerSafePx)
            val effInsetBottomPx = cornerSafePx
            val usableW = (stageSize.width - effInsetStartPx - effInsetEndPx - osdSize.width).coerceAtLeast(0)
            val usableH = (stageSize.height - effInsetTopPx - effInsetBottomPx - osdSize.height).coerceAtLeast(0)
            val posX = effInsetStartPx + (usableW * posXFrac.coerceIn(0f, 1f)).roundToInt()
            val posY = effInsetTopPx + (usableH * posYFrac.coerceIn(0f, 1f)).roundToInt()

            val latestOnPos = rememberUpdatedState(onPositionChanged)
            val latestUsableW = rememberUpdatedState(usableW)
            val latestUsableH = rememberUpdatedState(usableH)
            // Always allow dragging the OSD inside the studio preview even when Tembus (clickThrough) is ON;
            // tapping empty skill buttons still tests clickThrough pass-through.
            val dragMod = Modifier.pointerInput(stageSize) {
                var dragCurX = 0f
                var dragCurY = 0f
                detectDragGestures(
                    onDragStart = {
                        dragCurX = latestUsableW.value * latestPosX.coerceIn(0f, 1f)
                        dragCurY = latestUsableH.value * latestPosY.coerceIn(0f, 1f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val uw = latestUsableW.value
                        val uh = latestUsableH.value
                        val invZ = 1f / latestZoom.coerceAtLeast(1f)
                        dragCurX = (dragCurX + dragAmount.x * invZ).coerceIn(0f, uw.toFloat())
                        dragCurY = (dragCurY + dragAmount.y * invZ).coerceIn(0f, uh.toFloat())
                        val nx = if (uw > 0) (dragCurX / uw.toFloat()).coerceIn(0f, 1f) else 0f
                        val ny = if (uh > 0) (dragCurY / uh.toFloat()).coerceIn(0f, 1f) else 0f
                        latestOnPos.value(nx, ny)
                    }
                )
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(posX, posY) }
                    .graphicsLayer {
                        alpha = when {
                            !isHudActive -> 0.72f
                            pinned -> 1f
                            else -> 0.78f
                        }
                    }
                    .onSizeChanged {
                        osdSize = it
                        onOsdSize(it)
                    }
                    .then(dragMod)
            ) {
                HudRtssOsdContent(
                    snapshot = snapshot,
                    config = config,
                    previewScaleMultiplier = previewScale,
                    highlightColumnIndex = highlightColumnIndex
                )
            }

            if (!isHudActive || !pinned) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xD9121419),
                    border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (isModal) 10.dp else 6.dp)
                ) {
                    Text(
                        text = if (!isHudActive) {
                            "Layanan HUD mati · aktifkan agar tampil di game"
                        } else {
                            "Pratinjau · Monitor FPS belum tampil (tetap bisa digeser)"
                        },
                        fontSize = if (isModal) 10.5.sp else 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE6E1E5),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            // Live Edge Handle representation synced with Sidebar tab
            run {
                val hColor = remember(config.handleColorHex) {
                    Color(HudOsdPolicy.parseHexColorArgb(config.handleColorHex, 0xFFFFFFFFL))
                }
                val hW = (config.handleWidthDp.toFloat() * if (isModal) 0.92f else 0.72f).coerceAtLeast(3f).dp
                val hLen = (config.handleLengthDp.toFloat() * if (isModal) 0.72f else 0.48f).coerceIn(18f, 88f).dp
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
                                dragY = (dragY + amount.y / latestZoom.coerceAtLeast(1f)).coerceIn(usableHandleH * 0.05f, usableHandleH * 0.95f)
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
                            .graphicsLayer { alpha = if (isHudActive) hAlpha else (hAlpha * 0.28f) }
                            .clip(pillShape)
                            .background(hColor)
                            .then(if (highlightEdgeHandle) Modifier.border(1.2.dp, colorScheme.primary, pillShape) else Modifier)
                    )
                }
            }

            if (showToast && lastAction.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC0D0E11),
                    border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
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

        // Fixed zoom badge outside scaled canvas
        if (zoom > 1.01f) {
            Surface(
                shape = CircleShape,
                color = Color(0xD90D0C11),
                border = BorderStroke(0.8.dp, colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
            ) {
                Text(
                    text = "${(zoom * 100f).roundToInt()}%",
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun HudPreviewZoomBar(
    zoom: Float,
    onZoomOut: () -> Unit,
    onZoomReset: () -> Unit,
    onZoomIn: () -> Unit,
    onExpand: (() -> Unit)?,
    fillWidth: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isZoomed = zoom > 1.01f
    Row(
        modifier = if (fillWidth) modifier.fillMaxWidth() else modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onZoomOut,
            enabled = zoom > HudPreviewZoomMath.MIN_ZOOM + 0.01f,
            shape = RoundedCornerShape(11.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.7.dp, Color.White.copy(alpha = if (zoom > 1.01f) 0.09f else 0.04f)),
            modifier = Modifier.size(44.dp).semantics { contentDescription = "Perkecil preview" }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.ZoomOut,
                    contentDescription = null,
                    tint = if (zoom > 1.01f) colorScheme.onSurface else colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Surface(
            onClick = onZoomReset,
            shape = RoundedCornerShape(11.dp),
            color = if (isZoomed) colorScheme.primaryContainer.copy(alpha = 0.55f) else colorScheme.surfaceContainerLow,
            border = BorderStroke(0.7.dp, if (isZoomed) colorScheme.primary.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.07f)),
            modifier = (if (fillWidth) Modifier.weight(1f) else Modifier.widthIn(min = 54.dp))
                .height(44.dp)
                .semantics { contentDescription = "Reset zoom ke 100%" }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "${(zoom * 100f).roundToInt()}%",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1
                )
                if (isZoomed) {
                    Text("Reset", fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.primary, maxLines = 1)
                }
            }
        }

        Surface(
            onClick = onZoomIn,
            enabled = zoom < HudPreviewZoomMath.MAX_ZOOM - 0.01f,
            shape = RoundedCornerShape(11.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.7.dp, Color.White.copy(alpha = if (zoom < HudPreviewZoomMath.MAX_ZOOM - 0.01f) 0.09f else 0.04f)),
            modifier = Modifier.size(44.dp).semantics { contentDescription = "Perbesar preview" }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.ZoomIn,
                    contentDescription = null,
                    tint = if (zoom < HudPreviewZoomMath.MAX_ZOOM - 0.01f) colorScheme.onSurface else colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (onExpand != null) {
            Surface(
                onClick = onExpand,
                shape = RoundedCornerShape(11.dp),
                color = colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, colorScheme.primary.copy(alpha = 0.38f)),
                modifier = Modifier.size(44.dp).semantics { contentDescription = "Buka inspeksi preview besar" }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.OpenInFull, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun PreviewLabeledBtn(
    label: String,
    icon: ImageVector?,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeBg: Color? = null,
    activeFg: Color? = null,
    customIcon: (@Composable () -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val bg = if (active) activeBg ?: colorScheme.primaryContainer else colorScheme.surfaceContainer
    val fg = when {
        !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
        active -> activeFg ?: colorScheme.onPrimaryContainer
        else -> colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(0.8.dp, if (active) fg.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.07f)),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
        ) {
            if (customIcon != null) {
                customIcon()
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PreviewLandTile(
    label: String,
    icon: ImageVector?,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeBg: Color? = null,
    activeFg: Color? = null,
    customIcon: (@Composable () -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val bg = if (active) activeBg ?: colorScheme.primaryContainer else colorScheme.surfaceContainer
    val fg = when {
        !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
        active -> activeFg ?: colorScheme.onPrimaryContainer
        else -> colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(11.dp),
        color = bg,
        border = BorderStroke(0.7.dp, if (active) fg.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.07f)),
        modifier = modifier.height(44.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (customIcon != null) {
                customIcon()
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.height(1.dp))
            Text(
                text = label,
                fontSize = 9.4.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class PreviewScreenSpec(
    val targetScreenW: Int,
    val targetScreenH: Int,
    val targetAspect: Float,
    val targetScreenWidthInOverlayDp: Float
)

@Composable
private fun rememberPreviewScreenSpec(activePortrait: Boolean): PreviewScreenSpec {
    val density = LocalDensity.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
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
    return PreviewScreenSpec(targetScreenW, targetScreenH, targetAspect, targetScreenW.toFloat() / realEffDensity)
}

@Composable
private fun rememberPreviewSnapshot(
    isResumed: Boolean,
    hasLiveDeviceData: Boolean,
    liveSnapshot: HudSnapshot,
    isIdle: Boolean,
    spikeTicks: Int,
    onConsumeSpike: () -> Unit
): HudSnapshot {
    val latestSpike by rememberUpdatedState(spikeTicks)
    val latestConsume by rememberUpdatedState(onConsumeSpike)
    var simSnapshot by remember {
        mutableStateOf(buildPreviewSnapshot(118f, 95f, 8.4f, 42f, 68f, 892f, 42.2f, 42.8f, 5.2f, 4.7f, initialHistory()))
    }
    val shouldTick = isResumed && !hasLiveDeviceData && !isIdle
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
            val spiking = latestSpike > 0
            if (spiking) latestConsume()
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
    return remember(hasLiveDeviceData, liveSnapshot, simSnapshot, isIdle) {
        val base = if (hasLiveDeviceData) liveSnapshot else simSnapshot
        if (isIdle) idlePreviewSnapshot(base) else base
    }
}

private fun formatPreviewSizeLabel(
    pinned: Boolean,
    collapsed: Boolean,
    osdSize: IntSize,
    stageSize: IntSize,
    targetScreenW: Int,
    compact: Boolean
): String {
    if (!pinned) return if (compact) "OSD Mati" else "Disembunyikan"
    if (collapsed) return "Pratinjau dilipat"
    if (osdSize.width <= 0 || stageSize.width <= 0 || stageSize.height <= 0) return "—"
    val ratio = targetScreenW.toFloat() / stageSize.width.toFloat()
    val realW = (osdSize.width * ratio).roundToInt()
    val realH = (osdSize.height * ratio).roundToInt()
    val pct = (osdSize.width.toFloat() * osdSize.height.toFloat()) /
        (stageSize.width.toFloat() * stageSize.height.toFloat()) * 100f
    val pctStr = String.format(java.util.Locale.US, "%.1f", pct).replace('.', ',')
    return if (compact) "${realW}×${realH} · $pctStr%" else "${realW}×${realH} px · $pctStr% layar"
}

@Composable
private fun ToolbarHairline() {
    Box(modifier = Modifier.width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.08f)))
}

@Composable
internal fun HudPhoneOrientIcon(
    angleDeg: Float,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(18.dp).graphicsLayer { rotationZ = angleDeg }) {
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
            cap = StrokeCap.Round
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
