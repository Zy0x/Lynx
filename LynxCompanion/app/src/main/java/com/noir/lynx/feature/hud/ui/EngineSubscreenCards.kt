package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.ui.LynxViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

// ============================================================
// 1. HERO MASTER CARD (Always Top of Overlay Game)
// ============================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineHeroMasterCard(
    isActive: Boolean,
    hudMode: Int = 0,
    autoTriggerCount: Int = 0,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotifPermission by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    var ignoresBatteryOpt by remember {
        mutableStateOf(
            runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            }.getOrDefault(false)
        )
    }
    var showStatusSheet by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
                hasNotifPermission = NotificationManagerCompat.from(context).areNotificationsEnabled()
                ignoresBatteryOpt = runCatching {
                    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    pm?.isIgnoringBatteryOptimizations(context.packageName) == true
                }.getOrDefault(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val accent = colorScheme.primary

    val dotAlpha = if (isActive) {
        val inf = rememberInfiniteTransition(label = "engine_dot_pulse")
        inf.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "engine_dot_alpha"
        ).value
    } else 0.45f

    val missingPerms = (if (!hasOverlayPermission) 1 else 0) +
        (if (!hasNotifPermission) 1 else 0) +
        (if (!ignoresBatteryOpt) 1 else 0)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            0.9.dp,
            if (isActive) accent.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.06f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(
                                if (isActive) colorScheme.primaryContainer
                                else colorScheme.surfaceContainerHigh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = if (isActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Overlay Game",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isActive) accent else colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) semantic.safe.copy(alpha = dotAlpha)
                                        else colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    )
                            )
                            Text(
                                text = if (isActive) "Aktif di tepi layar" else "Nonaktif",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isActive) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Switch(
                    checked = isActive,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = accent,
                        checkedThumbColor = colorScheme.onPrimary,
                        uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                        uncheckedThumbColor = colorScheme.onSurfaceVariant,
                        uncheckedBorderColor = colorScheme.outline
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }

            // Status layanan & izin clickable row + auto game count
            Surface(
                onClick = { showStatusSheet = true },
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (missingPerms == 0) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (missingPerms == 0) semantic.safe else semantic.warn,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (missingPerms == 0) "Status layanan & izin lengkap" else "Status layanan & izin ($missingPerms perlu cek)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (autoTriggerCount > 0) {
                            Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                            Text(
                                text = "$autoTriggerCount",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                        }
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            // Live Overlay Permission Banner (fast jump)
            AnimatedVisibility(visible = !hasOverlayPermission) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = colorScheme.errorContainer,
                    border = BorderStroke(0.8.dp, colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Izin tampil di atas aplikasi belum aktif",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (showStatusSheet) {
        ModalBottomSheet(
            onDismissRequest = { showStatusSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Status layanan & izin",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "Pastikan izin berikut aktif agar bilah tepi dan Monitor OSD tetap stabil saat bermain.",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 16.5.sp
                )

                PermissionCheckRow(
                    icon = Icons.Rounded.Layers,
                    title = "Tampil di atas aplikasi",
                    ok = hasOverlayPermission,
                    statusOk = "Aktif",
                    statusMissing = "Ketuk untuk izin"
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    }
                }
                PermissionCheckRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifikasi layanan",
                    ok = hasNotifPermission,
                    statusOk = "Aktif",
                    statusMissing = "Ketuk untuk izin"
                ) {
                    runCatching {
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        }
                        context.startActivity(intent)
                    }
                }
                PermissionCheckRow(
                    icon = Icons.Rounded.BatterySaver,
                    title = "Bebas pembatasan baterai",
                    ok = ignoresBatteryOpt,
                    statusOk = "Aktif",
                    statusMissing = "Disarankan aktif"
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Text(
                    text = if (autoTriggerCount > 0) {
                        "Auto Game aktif untuk $autoTriggerCount aplikasi di Aturan App."
                    } else {
                        "Belum ada game disetel otomatis di Aturan App. Anda dapat mengaktifkan Overlay secara manual kapan saja."
                    },
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun PermissionCheckRow(
    icon: ImageVector,
    title: String,
    ok: Boolean,
    statusOk: String,
    statusMissing: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = if (ok) semantic.safe else semantic.warn, modifier = Modifier.size(20.dp))
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (ok) semantic.safe else semantic.warn,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (ok) statusOk else statusMissing,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (ok) semantic.safe else semantic.warn
            )
        }
    }
}

// ============================================================
// 2. TAB 1: BILAH TEPI (Interactive Draggable Edge-Handle Stage)
// ============================================================
@Composable
internal fun EngineSidebarEdgeCard(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    isPortrait: Boolean,
    onToggleOrientation: () -> Unit,
    selectedScene: HudSceneBackdrop,
    onBeforeMutate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val curY = if (isPortrait) prefs.handleYPortraitFraction else prefs.handleYLandscapeFraction
    val defY = if (isPortrait) 0.40f else 0.28f
    val sidebarDirty = prefs.dockRight ||
        abs(prefs.handleYLandscapeFraction - 0.28f) >= 0.01f ||
        abs(prefs.handleYPortraitFraction - 0.40f) >= 0.01f ||
        !prefs.osdBypassCutout ||
        !prefs.osdBypassStatusBar

    val orientAngle by animateFloatAsState(
        targetValue = if (isPortrait) 0f else 90f,
        animationSpec = spring(stiffness = 460f, dampingRatio = 0.78f),
        label = "edgeOrientAngle"
    )
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Real Interactive Edge-Handle Preview Stage
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val stageMod = if (isPortrait) {
                Modifier.width(142.dp).aspectRatio(9f / 17f)
            } else {
                Modifier.fillMaxWidth().aspectRatio(20f / 9f)
            }

            BoxWithConstraints(
                modifier = stageMod
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0D0F13))
                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
                    .onSizeChanged { stageSize = it }
            ) {
                Crossfade(
                    targetState = selectedScene,
                    animationSpec = tween(260),
                    label = "edgeSceneCrossfade"
                ) { scene ->
                    Image(
                        painter = painterResource(scene.drawableRes),
                        contentDescription = "Latar ${scene.label}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Subtle vignette
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.14f))
                )

                // Guard bands when bypass is OFF
                val notchGapDp = if (!prefs.osdBypassCutout && !isPortrait) 18.dp else 0.dp
                if (!prefs.osdBypassCutout) {
                    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
                    if (isPortrait) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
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
                                .width(18.dp)
                                .align(Alignment.CenterStart)
                                .background(Color.Black.copy(alpha = 0.44f))
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawLine(Color(0xA6E9BB6A), Offset(size.width, 0f), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                            }
                        }
                    }
                }
                if (!prefs.osdBypassStatusBar) {
                    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .align(Alignment.TopCenter)
                            .background(Color.Black.copy(alpha = 0.42f))
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawLine(Color(0xA678B9F5), Offset(0f, size.height), Offset(size.width, size.height), 1.5f, pathEffect = dash)
                        }
                    }
                }

                // Physical punch-hole camera dot
                Box(
                    modifier = Modifier
                        .align(if (isPortrait) Alignment.TopCenter else Alignment.CenterStart)
                        .padding(
                            start = if (isPortrait) 0.dp else 6.dp,
                            top = if (isPortrait) 5.dp else 0.dp
                        )
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF050507))
                        .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                )

                // Draggable Edge Handle Pill (stable gesture key — does NOT cancel mid-drag!)
                val handleH = 44.dp
                val hPx = with(androidx.compose.ui.platform.LocalDensity.current) { handleH.roundToPx() }
                val usableH = (stageSize.height - hPx).coerceAtLeast(1)
                val yOffsetPx = (usableH * curY.coerceIn(0.05f, 0.95f)).roundToInt()
                val latestCurY = rememberUpdatedState(curY)
                val latestIsPortrait = rememberUpdatedState(isPortrait)

                Box(
                    modifier = Modifier
                        .align(if (prefs.dockRight) Alignment.TopEnd else Alignment.TopStart)
                        .padding(
                            start = if (!prefs.dockRight) notchGapDp else 0.dp,
                            end = 0.dp
                        )
                        .offset { IntOffset(0, yOffsetPx) }
                        .width(26.dp)
                        .height(handleH)
                        .pointerInput(stageSize, hPx) {
                            var dragY = 0f
                            detectDragGestures(
                                onDragStart = {
                                    dragY = usableH * latestCurY.value.coerceIn(0.05f, 0.95f)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragY = (dragY + dragAmount.y).coerceIn(usableH * 0.05f, usableH * 0.95f)
                                    val next = (dragY / usableH.toFloat()).coerceIn(0.05f, 0.95f)
                                    store.setHandleYFraction(!latestIsPortrait.value, next)
                                }
                            )
                        }
                        .semantics { contentDescription = "Seret pegangan bilah tepi" },
                    contentAlignment = if (prefs.dockRight) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(34.dp)
                            .clip(
                                if (prefs.dockRight) RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp)
                                else RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
                            )
                            .background(colorScheme.primary)
                            .border(
                                0.8.dp,
                                Color.White.copy(alpha = 0.45f),
                                if (prefs.dockRight) RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp)
                                else RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
                            )
                    )
                }

                // Bottom micro caption (compact so Portrait never clips!)
                Surface(
                    shape = CircleShape,
                    color = Color(0xB80E1014),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 7.dp, start = 6.dp, end = 6.dp)
                ) {
                    Text(
                        text = if (isPortrait) "Seret pegangan" else "Seret pegangan ke atas / bawah",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // Toolbar row: Orientation toggle + Smart Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleOrientation()
                },
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    HudPhoneOrientIcon(angleDeg = orientAngle, tint = colorScheme.primary)
                    Text(
                        text = if (isPortrait) "Potret · ${(prefs.handleYPortraitFraction * 100f).roundToInt()}%" else "Lanskap · ${(prefs.handleYLandscapeFraction * 100f).roundToInt()}%",
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                }
            }

            SmartSectionResetChip(
                label = "Reset bilah tepi",
                visible = sidebarDirty,
                onClick = {
                    onBeforeMutate("Bilah tepi dikembalikan ke bawaan")
                    store.resetSidebarEdge()
                }
            )
        }

        // Dock Side (Left / Right) + Handle Y Slider
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Sisi tepi layar",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModeDockTile(
                        title = "Tepi kiri",
                        subtitle = "Menempel di sisi kiri",
                        selected = !prefs.dockRight,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            store.setDockRight(false)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ModeDockTile(
                        title = "Tepi kanan",
                        subtitle = "Menempel di sisi kanan",
                        selected = prefs.dockRight,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            store.setDockRight(true)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.055f))

                SmartResetSliderRow(
                    label = if (isPortrait) "Posisi vertikal (Potret)" else "Posisi vertikal (Lanskap)",
                    valueText = "${(curY * 100f).roundToInt()}%",
                    value = curY,
                    range = 0.05f..0.95f,
                    isDirty = abs(curY - defY) >= 0.01f,
                    defaultLabel = "${(defY * 100f).roundToInt()}%",
                    onValueChange = { store.setHandleYFraction(!isPortrait, it) },
                    onReset = { store.setHandleYFraction(!isPortrait, defY) }
                )
            }
        }

        // Fullscreen Notch & Status Bar Bypass Card
        OsdFullscreenNotchCard(
            bypassCutout = prefs.osdBypassCutout,
            bypassStatusBar = prefs.osdBypassStatusBar,
            store = store
        )

        val deviceIsPortrait = LocalConfiguration.current.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if (isPortrait != deviceIsPortrait) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0x1FE9BB6A),
                border = BorderStroke(0.7.dp, Color(0x55E9BB6A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Mengatur posisi pegangan ${if (isPortrait) "Potret" else "Lanskap"} — layar aktif sekarang ${if (deviceIsPortrait) "Potret" else "Lanskap"}.",
                    fontSize = 11.sp,
                    color = Color(0xFFF6D8A2),
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }

        // Compact honest note
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainer.copy(alpha = 0.72f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ViewSidebar,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Posisi Lanskap (${(prefs.handleYLandscapeFraction * 100f).roundToInt()}%) dan Potret (${(prefs.handleYPortraitFraction * 100f).roundToInt()}%) disimpan terpisah.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

/** Compatibility wrapper delegating to EngineSidebarEdgeCard. */
@Composable
fun EngineAppearanceCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    modifier: Modifier = Modifier
) {
    val store = remember(context) { HudPreferencesStore(context) }
    val prefs by store.changes.collectAsState(initial = store.read())
    var isPortrait by rememberSaveable { mutableStateOf(false) }
    EngineSidebarEdgeCard(
        prefs = prefs,
        store = store,
        isPortrait = isPortrait,
        onToggleOrientation = { isPortrait = !isPortrait },
        selectedScene = HudSceneBackdrop.TWILIGHT,
        onBeforeMutate = {},
        modifier = modifier
    )
}

@Composable
private fun ModeDockTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh,
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colorScheme.onPrimary else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = if (selected) colorScheme.onPrimary.copy(alpha = 0.78f) else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ============================================================
// 3. COMPATIBILITY WRAPPERS
// ============================================================
@Composable
fun EngineMetricsCard(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HudMetricSelection(prefs = prefs, store = store)
    }
}

@Composable
fun EngineFloatingCard(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HudFloatingSettings(prefs = prefs, store = store)
    }
}

@Composable
fun EngineRecorderCard(
    context: Context,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HudRecorderMasterCard(context = context)
    }
}
