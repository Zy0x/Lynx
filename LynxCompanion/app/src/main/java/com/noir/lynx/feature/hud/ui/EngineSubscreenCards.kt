package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.setHudMode
import com.noir.lynx.ui.setHudStyle

// ============================================================
// 1. HERO MASTER BENTO CARD (Always Top of Lynx Engine)
// ============================================================
@Composable
fun EngineHeroMasterCard(
    isActive: Boolean,
    hudMode: Int,
    autoTriggerCount: Int = 0,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val accent = colorScheme.primary

    val infiniteTransition = rememberInfiniteTransition(label = "engine_dot_pulse")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "engine_dot_alpha"
    )

    val modeLabel = if (hudMode == 0) "Bilah Samping" else "Jendela Klasik"
    val statusHeadline = when {
        isActive && hudMode == 0 -> "Aktif • Siap di tepi layar"
        isActive -> "Aktif • Mengapung di layar"
        else -> "Siaga • Nonaktif"
    }
    val autoGameLabel = if (autoTriggerCount > 0) {
        "Auto Game: $autoTriggerCount app"
    } else {
        "Auto Game: Manual"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isActive) accent.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isActive) colorScheme.primaryContainer
                                else colorScheme.surfaceContainerHigh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Lynx Engine",
                            tint = if (isActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Lynx Overlay Engine",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isActive) accent else colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) semantic.safe.copy(alpha = dotAlpha)
                                        else colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    )
                            )
                            Text(
                                text = statusHeadline,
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

            // Compact Pill Metadata Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EngineMetaPill(
                    icon = if (hudMode == 0) Icons.Default.ViewSidebar else Icons.Default.PictureInPicture,
                    text = modeLabel,
                    highlighted = isActive,
                    modifier = Modifier.weight(1f)
                )
                EngineMetaPill(
                    icon = Icons.Default.SportsEsports,
                    text = autoGameLabel,
                    highlighted = autoTriggerCount > 0,
                    modifier = Modifier.weight(1f)
                )
            }

            // Live Overlay Permission Banner (auto-refreshes ON_RESUME)
            AnimatedVisibility(visible = !hasOverlayPermission) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.errorContainer,
                    border = BorderStroke(0.8.dp, colorScheme.error.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Peringatan Izin"),
                            tint = colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Izin Tampilkan di Atas Aplikasi Belum Aktif",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Ketuk untuk mengaktifkan izin agar overlay dapat tampil.",
                                fontSize = 11.sp,
                                color = colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineMetaPill(
    icon: ImageVector,
    text: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (highlighted) colorScheme.secondaryContainer else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            0.6.dp,
            if (highlighted) colorScheme.primary.copy(alpha = 0.28f) else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = text,
                fontSize = 11.5.sp,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                color = if (highlighted) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ============================================================
// 2. TAB 0: GAYA & MODE TAMPILAN + OTOMATISASI IN-GAME
// ============================================================
@Composable
fun EngineAppearanceCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasNotifAccess by remember {
        mutableStateOf(NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifAccess = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section A: Bentuk Antarmuka Utama
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Bentuk Antarmuka",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = if (uiState.hudMode == 0) "Bilah Samping" else "Jendela Klasik",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModeSelectTile(
                        title = "Bilah Samping",
                        subtitle = "Laci tepi & dock game",
                        icon = Icons.Default.ViewSidebar,
                        isSelected = uiState.hudMode == 0,
                        onClick = { viewModel.setHudMode(context, 0) },
                        modifier = Modifier.weight(1f)
                    )

                    ModeSelectTile(
                        title = "Jendela Klasik",
                        subtitle = "Panel metrik melayang",
                        icon = Icons.Default.PictureInPicture,
                        isSelected = uiState.hudMode == 1,
                        onClick = { viewModel.setHudMode(context, 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Section B: 6 Gaya Visual (Khusus Mode Jendela Klasik)
        AnimatedVisibility(visible = uiState.hudMode == 1) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Gaya Jendela Klasik",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "6 Preset",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    val styleList = listOf(
                        Triple(1, "RTSS Pillar", "Pilar vertikal kiri"),
                        Triple(2, "Top Ribbon", "Pita tipis atas"),
                        Triple(3, "Dual Esport", "Dua kolom kompak"),
                        Triple(4, "Quad Tiles", "Empat blok simetris"),
                        Triple(5, "Steam Deck", "Bilah gaya konsol"),
                        Triple(6, "Ghost Text", "Teks transparan")
                    )

                    for (i in styleList.indices step 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val first = styleList[i]
                            StyleSelectTile(
                                styleId = first.first,
                                title = first.second,
                                subtitle = first.third,
                                isSelected = uiState.hudStyle == first.first,
                                onClick = { viewModel.setHudStyle(context, first.first) },
                                modifier = Modifier.weight(1f)
                            )
                            if (i + 1 < styleList.size) {
                                val second = styleList[i + 1]
                                StyleSelectTile(
                                    styleId = second.first,
                                    title = second.second,
                                    subtitle = second.third,
                                    isSelected = uiState.hudStyle == second.first,
                                    onClick = { viewModel.setHudStyle(context, second.first) },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Section C: Otomatisasi & Umpan Balik In-Game (Auto-Skip Dialog + Notification Glow Access)
        EngineInGameAutomationCard(
            prefs = prefs,
            store = store,
            hasNotifAccess = hasNotifAccess,
            onOpenNotifSettings = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        )
    }
}

@Composable
private fun ModeSelectTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.55f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (isSelected) 1.2.dp else 0.8.dp,
            if (isSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier.heightIn(min = 84.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Dipilih"),
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StyleSelectTile(
    styleId: Int,
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val tone = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.5f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (isSelected) 1.2.dp else 0.8.dp,
            if (isSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier.heightIn(min = 74.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StyleWireframePreview(styleId = styleId, accent = tone, active = isSelected)

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun StyleWireframePreview(
    styleId: Int,
    accent: Color,
    active: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val barColor = if (active) accent else accent.copy(alpha = 0.55f)
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colorScheme.surface)
            .border(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
            .padding(3.dp)
    ) {
        when (styleId) {
            1 -> {
                // RTSS Pillar: slim vertical column on left
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(12.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(barColor.copy(alpha = 0.22f))
                        .padding(1.5.dp),
                    verticalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    repeat(3) {
                        Box(Modifier.fillMaxWidth().height(4.dp).background(barColor, CircleShape))
                    }
                }
            }
            2 -> {
                // Top Ribbon: thin full-width top strip
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(CircleShape)
                        .background(barColor.copy(alpha = 0.85f))
                )
            }
            3 -> {
                // Dual Esport: 2 side-by-side tiles
                Row(
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    repeat(2) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(barColor.copy(alpha = 0.7f))
                        )
                    }
                }
            }
            4 -> {
                // Quad Tiles: 2x2 grid
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    repeat(2) {
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            repeat(2) {
                                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(barColor.copy(alpha = 0.75f)))
                            }
                        }
                    }
                }
            }
            5 -> {
                // Steam Deck: horizontal segmented console dock strip
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(barColor.copy(alpha = 0.2f))
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    repeat(4) {
                        Box(Modifier.weight(1f).height(4.dp).background(barColor, CircleShape))
                    }
                }
            }
            else -> {
                // Ghost Text: transparent lightweight lines
                Column(
                    modifier = Modifier.align(Alignment.TopStart).padding(1.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(Modifier.width(18.dp).height(2.dp).background(barColor, CircleShape))
                    Box(Modifier.width(12.dp).height(2.dp).background(barColor.copy(alpha = 0.65f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun EngineInGameAutomationCard(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    hasNotifAccess: Boolean,
    onOpenNotifSettings: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Otomatisasi & Kilau Notifikasi",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )

            // 1. Auto-Skip Dialog Game
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FastForward,
                                contentDescription = null,
                                tint = if (prefs.autoSkipEnabled) colorScheme.primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Auto-Skip Dialog Game",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "Lewati percakapan otomatis saat tombol tap aktif",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = prefs.autoSkipEnabled,
                            onCheckedChange = store::setAutoSkipEnabled,
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }

                    AnimatedVisibility(visible = prefs.autoSkipEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    70L to "Cepat\n70 ms",
                                    200L to "Normal\n200 ms",
                                    380L to "Santai\n380 ms"
                                ).forEach { (ms, label) ->
                                    val selected = prefs.autoSkipSpeedMs == ms
                                    Surface(
                                        onClick = { store.setAutoSkipSpeed(ms) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
                                        border = BorderStroke(
                                            if (selected) 1.dp else 0.7.dp,
                                            if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                lineHeight = 14.sp
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    false to "Pilihan Atas",
                                    true to "Pilihan Bawah"
                                ).forEach { (bottom, label) ->
                                    FilterChip(
                                        selected = prefs.autoSkipChoiceBottom == bottom,
                                        onClick = { store.setAutoSkipChoiceBottom(bottom) },
                                        label = {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Notification Glow Listener Access
            Surface(
                onClick = onOpenNotifSettings,
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = if (hasNotifAccess) semantic.safe else semantic.warn,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Kilau Notifikasi (Edge Glow)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = if (hasNotifAccess) "Akses notifikasi terhubung • Siap dipakai in-game"
                                else "Ketuk untuk memberi akses notifikasi sistem",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (hasNotifAccess) semantic.safe.copy(alpha = 0.16f) else colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = if (hasNotifAccess) "Terhubung" else "Atur",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasNotifAccess) semantic.safe else colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// 3. TAB 1: METRIK TELEMETRI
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

// ============================================================
// 4. TAB 2: JENDELA APUNG & PENGATURAN APLIKASI
// ============================================================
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

// ============================================================
// 5. TAB 3: PEREKAM LAYAR MODERN
// ============================================================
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
