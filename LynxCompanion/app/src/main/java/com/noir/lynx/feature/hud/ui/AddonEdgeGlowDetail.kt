package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.AppInfo
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.BgModalSheet
import com.noir.lynx.designsystem.theme.BgSurfaceLowest
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.addins.GLOW_PRESET_COLORS
import com.noir.lynx.feature.hud.addins.HudGlowConfig
import com.noir.lynx.feature.hud.addins.HudNotificationGlow
import com.noir.lynx.feature.hud.addins.HudNotificationGlowService
import com.noir.lynx.feature.hud.addins.glowDurationMs
import com.noir.lynx.feature.hud.addins.glowPatternAlpha
import com.noir.lynx.feature.hud.addins.isValidGlowHex
import com.noir.lynx.feature.hud.addins.resolveGlowArgb
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import com.noir.lynx.service.LynxFloatingHudService

private fun egTr(isEn: Boolean, id: String, en: String): String = if (isEn) en else id

private val GLOW_COLOR_NAMES = listOf(
    "Cyan Neon",
    "Electric Blue",
    "Warm Amber",
    "Emerald",
    "Violet",
    "Crimson"
)

private val QUICK_FILTER_APPS = listOf(
    "com.whatsapp" to "WhatsApp",
    "org.telegram.messenger" to "Telegram",
    "com.discord" to "Discord",
    "com.instagram.android" to "Instagram",
    "jp.naver.line.android" to "LINE",
    "com.facebook.orca" to "Messenger"
)

@Composable
internal fun AddonEdgeGlowDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    hasNotifAccess: Boolean,
    onOpenNotifSettings: () -> Unit,
    installedApps: List<AppInfo> = emptyList(),
    onLoadInstalledApps: (() -> Unit)? = null
) {
    val config = LocalConfiguration.current
    val isEn = remember(context, config) { AppLocale.isEnglish(context) }
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    var previewNonce by remember { mutableIntStateOf(0) }
    var previewLandscape by remember { mutableStateOf(true) }
    var previewHudOn by remember { mutableStateOf(true) }
    var smartOpen by remember { mutableStateOf(false) }
    var showCustomHexDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }

    val activeArgb = remember(prefs.glowColorIndex, prefs.glowCustomHex) {
        resolveGlowArgb(prefs.glowColorIndex, prefs.glowCustomHex)
    }
    val activeColor = Color(activeArgb)
    val activeColorLabel = if (prefs.glowCustomHex.isNotBlank() && isValidGlowHex(prefs.glowCustomHex)) {
        "#${prefs.glowCustomHex.removePrefix("#").uppercase()}"
    } else {
        GLOW_COLOR_NAMES.getOrElse(prefs.glowColorIndex.coerceIn(0, 5)) { "Cyan Neon" }
    }

    LaunchedEffect(onLoadInstalledApps, installedApps.isEmpty()) {
        if (installedApps.isEmpty()) onLoadInstalledApps?.invoke()
    }

    val currentGlowConfig = remember(
        prefs.glowStyle, prefs.glowPattern, prefs.glowColorIndex,
        prefs.glowCustomHex, prefs.glowThickness, prefs.glowIntensity,
        prefs.glowDuration, prefs.dockRight
    ) {
        HudGlowConfig(
            style = prefs.glowStyle,
            pattern = prefs.glowPattern,
            colorIndex = prefs.glowColorIndex,
            customHex = prefs.glowCustomHex,
            thickness = prefs.glowThickness,
            intensity = prefs.glowIntensity,
            duration = prefs.glowDuration,
            dockRight = prefs.dockRight
        )
    }

    val localPreviewGlow = remember(context) { HudNotificationGlow(context) }
    DisposableEffect(localPreviewGlow) {
        onDispose { localPreviewGlow.close() }
    }

    val triggerRealGlow: () -> Unit = {
        previewNonce++
        if (LynxFloatingHudService.isHudProcessAlive(context)) {
            runCatching {
                context.sendBroadcast(
                    Intent(HudNotificationGlowService.ACTION_HUD_NOTIFICATION_GLOW_PREVIEW)
                        .setPackage(context.packageName)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_STYLE, currentGlowConfig.style)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_PATTERN, currentGlowConfig.pattern)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_COLOR_INDEX, currentGlowConfig.colorIndex)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_CUSTOM_HEX, currentGlowConfig.customHex)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_THICKNESS, currentGlowConfig.thickness)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_INTENSITY, currentGlowConfig.intensity)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_DURATION, currentGlowConfig.duration)
                        .putExtra(HudNotificationGlowService.EXTRA_GLOW_DOCK_RIGHT, currentGlowConfig.dockRight)
                )
            }
        } else if (Settings.canDrawOverlays(context)) {
            localPreviewGlow.pulse(currentGlowConfig)
        } else {
            Toast.makeText(
                context,
                egTr(
                    isEn,
                    "Pratinjau dipicu · Aktifkan izin overlay untuk tes di layar nyata",
                    "Preview triggered · Enable overlay permission for real screen glow"
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val statusDotColor = when {
        !prefs.glowEnabled -> colorScheme.onSurfaceVariant
        !hasNotifAccess -> semantic.warn
        else -> semantic.safe
    }
    val statusTitle = when {
        !prefs.glowEnabled -> egTr(isEn, "Nonaktif", "Paused")
        !hasNotifAccess -> egTr(isEn, "Butuh izin notifikasi", "Permission needed")
        else -> egTr(isEn, "Siap dipakai", "Ready")
    }
    val statusSubtitle = when {
        !prefs.glowEnabled -> egTr(
            isEn,
            "Kilau notifikasi dijeda sementara. Pengaturan tetap tersimpan.",
            "Notification glow is paused. Your preferences are preserved."
        )
        !hasNotifAccess -> egTr(
            isEn,
            "Aktifkan Akses Notifikasi agar kilau menyala saat pesan masuk.",
            "Enable Notification Access so glow triggers on incoming notifications."
        )
        else -> egTr(
            isEn,
            "Hanya memicu animasi. Teks & pengirim pesan tidak pernah dibaca.",
            "Animation only. Message text & sender are never read."
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Calm Status + Master Switch
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = statusTitle,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                    }
                    Text(
                        text = statusSubtitle,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = prefs.glowEnabled,
                    onCheckedChange = store::setGlowEnabled,
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        // Inline permission banner only when missing
        if (!hasNotifAccess) {
            Surface(
                onClick = onOpenNotifSettings,
                shape = RoundedCornerShape(14.dp),
                color = semantic.warn.copy(alpha = 0.10f),
                border = BorderStroke(0.8.dp, semantic.warn.copy(alpha = 0.50f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = semantic.warn, modifier = Modifier.size(20.dp))
                    Text(
                        text = egTr(isEn, "Buka Setelan Akses Notifikasi", "Open Notification Access Settings"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = colorScheme.onSurfaceVariant)
                }
            }
        }

        // 2. Real Interactive Live Preview Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = egTr(isEn, "Pratinjau Live", "Live Preview"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            onClick = {
                                previewHudOn = !previewHudOn
                                previewNonce++
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = if (previewHudOn) "HUD: ON" else "HUD: OFF",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (previewHudOn) semantic.safe else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                previewLandscape = !previewLandscape
                                previewNonce++
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = if (previewLandscape) "Landscape" else "Portrait",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Live Game Screen Simulator
                GlowLiveGamePreview(
                    config = currentGlowConfig,
                    glowColor = activeColor,
                    isLandscape = previewLandscape,
                    hudActive = previewHudOn,
                    previewNonce = previewNonce,
                    onTapTrigger = { previewNonce++ }
                )

                val styleCode = when (prefs.glowStyle) {
                    "dual" -> "dual"
                    "full" -> "full"
                    "notch" -> "notch"
                    else -> "sidebar"
                }
                val durText = java.lang.String.format(java.util.Locale.US, "%.1fs", glowDurationMs(prefs.glowDuration) / 1000f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$styleCode · ${prefs.glowPattern} · $activeColorLabel · $durText",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariant
                    )
                    if (prefs.glowStyle == "sidebar" && !previewHudOn) {
                        Text(
                            text = egTr(isEn, "Fallback kapsul", "Pill fallback"),
                            fontSize = 10.5.sp,
                            color = semantic.warn
                        )
                    }
                }

                Button(
                    onClick = triggerRealGlow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = egTr(isEn, "Tes Kilau di Layar Nyata", "Test Real Screen Glow"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Controls dimmed softly when disabled
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (prefs.glowEnabled) 1f else 0.55f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 3. Glow Style Selector (2x2 clean grid)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = egTr(isEn, "Gaya Kilau", "Glow style"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )

                    val styles = listOf(
                        Triple("sidebar", "Sidebar Glow", egTr(isEn, "Ikon kapsul HUD saja", "HUD tab pill only")),
                        Triple("dual", egTr(isEn, "Sisi Samping", "Dual Side"), egTr(isEn, "Kiri & kanan layar", "Left & right edges")),
                        Triple("full", egTr(isEn, "Bingkai Penuh", "Full Edge"), egTr(isEn, "Keempat sisi layar", "All four edges")),
                        Triple("notch", egTr(isEn, "Kapsul Atas", "Top Notch"), egTr(isEn, "Lengkung area kamera", "Top camera arc"))
                    )
                    styles.chunked(2).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { (id, title, sub) ->
                                val selected = prefs.glowStyle == id
                                Surface(
                                    onClick = {
                                        store.setGlowStyle(id)
                                        previewNonce++
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) colorScheme.primaryContainer.copy(alpha = 0.7f) else BgSurfaceLowest,
                                    border = BorderStroke(
                                        if (selected) 1.2.dp else 0.7.dp,
                                        if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 66.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = title,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (id == "sidebar") {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = colorScheme.primary.copy(alpha = 0.16f)
                                                ) {
                                                    Text(
                                                        text = "HUD",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = sub,
                                            fontSize = 10.5.sp,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = prefs.glowStyle == "sidebar") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = egTr(isEn, "Posisi tab sidebar", "Sidebar tab side"),
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .width(156.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BgSurfaceLowest)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                listOf(false to egTr(isEn, "Kiri", "Left"), true to egTr(isEn, "Kanan", "Right")).forEach { (isRight, lbl) ->
                                    val sel = prefs.dockRight == isRight
                                    Surface(
                                        onClick = {
                                            store.setDockRight(isRight)
                                            previewNonce++
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sel) colorScheme.primaryContainer else Color.Transparent,
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = lbl,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                color = if (sel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Animation Pattern + Color Palette + Quick Tuning
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = egTr(isEn, "Pola Animasi", "Animation pattern"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        UnlockerSegmentedBar(
                            options = listOf(
                                "pulse" to egTr(isEn, "Napas", "Pulse"),
                                "double" to egTr(isEn, "Kedip 2×", "Double"),
                                "sweep" to egTr(isEn, "Sapuan", "Sweep")
                            ),
                            selected = prefs.glowPattern,
                            onSelect = {
                                store.setGlowPattern(it)
                                previewNonce++
                            },
                            minHeight = 46.dp
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = egTr(isEn, "Warna Pendaran", "Glow color"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = activeColorLabel,
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GLOW_PRESET_COLORS.forEachIndexed { idx, argb ->
                                val swatch = Color(argb)
                                val selected = prefs.glowCustomHex.isBlank() && prefs.glowColorIndex == idx
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            store.setGlowCustomHex("")
                                            store.setGlowColorIndex(idx)
                                            previewNonce++
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(swatch.copy(alpha = 0.16f))
                                            .border(
                                                width = if (selected) 2.dp else 0.8.dp,
                                                color = if (selected) colorScheme.onSurface else Color.Transparent,
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                        )
                                    }
                                }
                            }
                            val customSelected = prefs.glowCustomHex.isNotBlank() && isValidGlowHex(prefs.glowCustomHex)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .clickable { showCustomHexDialog = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(if (customSelected) activeColor.copy(alpha = 0.22f) else BgSurfaceLowest)
                                        .border(
                                            width = if (customSelected) 2.dp else 0.8.dp,
                                            color = if (customSelected) colorScheme.onSurface else colorScheme.outlineVariant.copy(alpha = 0.7f),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = egTr(isEn, "Warna kustom", "Custom color"),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlowStepRow(
                            label = egTr(isEn, "Ketebalan", "Thickness"),
                            options = listOf(
                                0 to egTr(isEn, "Tipis", "Thin"),
                                1 to egTr(isEn, "Sedang", "Med"),
                                2 to egTr(isEn, "Tebal", "Bold")
                            ),
                            selected = prefs.glowThickness,
                            onSelect = {
                                store.setGlowThickness(it)
                                previewNonce++
                            }
                        )
                        GlowStepRow(
                            label = egTr(isEn, "Intensitas", "Intensity"),
                            options = listOf(
                                0 to egTr(isEn, "Halus", "Soft"),
                                1 to egTr(isEn, "Sedang", "Med"),
                                2 to egTr(isEn, "Terang", "Bright")
                            ),
                            selected = prefs.glowIntensity,
                            onSelect = {
                                store.setGlowIntensity(it)
                                previewNonce++
                            }
                        )
                        GlowStepRow(
                            label = egTr(isEn, "Durasi", "Duration"),
                            options = listOf(
                                0 to "0.8s",
                                1 to "1.5s",
                                2 to "2.5s"
                            ),
                            selected = prefs.glowDuration,
                            onSelect = {
                                store.setGlowDuration(it)
                                previewNonce++
                            }
                        )
                    }
                }
            }

            // 5. Collapsible Smart Options & Filter
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val modeSummary = if (prefs.glowGameOnly) egTr(isEn, "Saat game", "Gaming only")
                    else egTr(isEn, "Selalu", "Always on")
                    val cdSummary = if (prefs.glowCooldownSec == 0) "Off" else "${prefs.glowCooldownSec}s"
                    val filterSummary = if (prefs.glowFilterMode == "selected") {
                        egTr(isEn, "${prefs.glowAllowedPackages.size} app", "${prefs.glowAllowedPackages.size} apps")
                    } else {
                        egTr(isEn, "Semua app", "All apps")
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clickable { smartOpen = !smartOpen }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = egTr(isEn, "Opsi Pintar & Filter", "Smart options & filter"),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "$modeSummary · $cdSummary · $filterSummary",
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (smartOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = smartOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))

                            LynxSwitch(
                                label = egTr(isEn, "Hanya saat bermain game", "Only while gaming"),
                                subLabel = egTr(
                                    isEn,
                                    "Tidak menyala saat browsing atau di beranda.",
                                    "Stays silent while browsing or on the home screen."
                                ),
                                checked = prefs.glowGameOnly,
                                onCheckedChange = store::setGlowGameOnly
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = egTr(isEn, "Jeda anti-spam", "Anti-spam cooldown"),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                UnlockerSegmentedBar(
                                    options = listOf(0 to "Off", 2 to "2s", 3 to "3s", 5 to "5s"),
                                    selected = prefs.glowCooldownSec,
                                    onSelect = store::setGlowCooldownSec,
                                    minHeight = 44.dp
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = egTr(isEn, "Filter sumber notifikasi", "Notification source filter"),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                UnlockerSegmentedBar(
                                    options = listOf(
                                        "all" to egTr(isEn, "Semua app", "All apps"),
                                        "selected" to egTr(isEn, "Pilihan", "Selected")
                                    ),
                                    selected = prefs.glowFilterMode,
                                    onSelect = store::setGlowFilterMode,
                                    minHeight = 44.dp
                                )

                                AnimatedVisibility(visible = prefs.glowFilterMode == "selected") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val knownPkgs = remember { QUICK_FILTER_APPS.map { it.first }.toSet() }
                                        val extraSelected = prefs.glowAllowedPackages.filterNot { it in knownPkgs }.sorted()
                                        val allChips = QUICK_FILTER_APPS + extraSelected.map { pkg ->
                                            val lbl = installedApps.firstOrNull { it.packageName == pkg }?.label
                                                ?.takeIf { it.isNotBlank() } ?: pkg.substringAfterLast('.')
                                            pkg to lbl
                                        }
                                        allChips.chunked(3).forEach { rowChips ->
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                rowChips.forEach { (pkg, lbl) ->
                                                    val isOn = pkg in prefs.glowAllowedPackages
                                                    Surface(
                                                        onClick = {
                                                            val next = prefs.glowAllowedPackages.toMutableSet()
                                                            if (isOn) next.remove(pkg) else next.add(pkg)
                                                            store.setGlowAllowedPackages(next)
                                                        },
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = if (isOn) colorScheme.primaryContainer else BgSurfaceLowest,
                                                        border = BorderStroke(
                                                            if (isOn) 1.dp else 0.7.dp,
                                                            if (isOn) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                                        ),
                                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                                    ) {
                                                        Box(
                                                            contentAlignment = Alignment.Center,
                                                            modifier = Modifier.padding(horizontal = 6.dp)
                                                        ) {
                                                            Text(
                                                                text = lbl,
                                                                fontSize = 11.sp,
                                                                fontWeight = if (isOn) FontWeight.Bold else FontWeight.Medium,
                                                                color = if (isOn) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                                repeat(3 - rowChips.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                        if (prefs.glowAllowedPackages.isEmpty()) {
                                            Text(
                                                text = egTr(
                                                    isEn,
                                                    "Belum ada aplikasi dipilih — kilau tidak akan menyala sampai minimal 1 aplikasi dicentang.",
                                                    "No apps selected — glow will stay silent until at least 1 app is checked."
                                                ),
                                                fontSize = 11.sp,
                                                lineHeight = 14.5.sp,
                                                color = semantic.warn
                                            )
                                        }
                                        if (installedApps.isNotEmpty() || onLoadInstalledApps != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (installedApps.isEmpty()) onLoadInstalledApps?.invoke()
                                                    showAppPicker = true
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    egTr(isEn, "Pilih aplikasi lain", "Pick another app"),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                            // Listener access row inside Smart panel
                            Surface(
                                onClick = onOpenNotifSettings,
                                shape = RoundedCornerShape(12.dp),
                                color = BgSurfaceLowest,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (hasNotifAccess) Icons.Default.CheckCircle else Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = if (hasNotifAccess) semantic.safe else semantic.warn,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (hasNotifAccess) egTr(isEn, "Akses Notifikasi Terhubung", "Notification Access Connected")
                                        else egTr(isEn, "Aktifkan Akses Notifikasi", "Enable Notification Access"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                            }

                            Text(
                                text = egTr(
                                    isEn,
                                    "Aman sentuh (FLAG_NOT_TOUCHABLE) & mematuhi batas opasitas Android 12+. Privasi aman: hanya nama paket & waktu notifikasi yang diperiksa.",
                                    "Touch-safe (FLAG_NOT_TOUCHABLE) & respects Android 12+ opacity limits. Privacy-safe: only package name & timestamp are checked."
                                ),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomHexDialog) {
        GlowCustomHexDialog(
            initialHex = prefs.glowCustomHex.ifBlank {
                "#%06X".format(activeArgb and 0xFFFFFF)
            },
            isEn = isEn,
            onDismiss = { showCustomHexDialog = false },
            onSave = { hex ->
                store.setGlowCustomHex(hex)
                showCustomHexDialog = false
                previewNonce++
            }
        )
    }

    if (showAppPicker) {
        LynxPerAppPickerDialog(
            installedApps = installedApps,
            gamesOnlyDefault = false,
            onDismiss = { showAppPicker = false },
            onSelectApp = { app ->
                val next = prefs.glowAllowedPackages.toMutableSet()
                next.add(app.packageName)
                store.setGlowAllowedPackages(next)
                showAppPicker = false
            }
        )
    }
}

@Composable
private fun GlowStepRow(
    label: String,
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(74.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            UnlockerSegmentedBar(
                options = options,
                selected = selected,
                onSelect = onSelect,
                minHeight = 44.dp
            )
        }
    }
}

@Composable
private fun GlowLiveGamePreview(
    config: HudGlowConfig,
    glowColor: Color,
    isLandscape: Boolean,
    hudActive: Boolean,
    previewNonce: Int,
    onTapTrigger: () -> Unit
) {
    var glowAlpha by remember { mutableFloatStateOf(0f) }
    var sweepProgress by remember { mutableFloatStateOf(-1f) }

    LaunchedEffect(previewNonce, config.style, config.pattern, config.duration) {
        val durNs = glowDurationMs(config.duration) * 1_000_000L
        val peak = when (config.intensity) {
            0 -> 0.50f
            2 -> 0.96f
            else -> 0.78f
        }
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val p = ((nowNs - startNs).toFloat() / durNs.toFloat()).coerceIn(0f, 1f)
            glowAlpha = glowPatternAlpha(config.pattern, p) * peak
            sweepProgress = if (config.pattern == "sweep") -1f + 2f * p else -1f
            if (p >= 1f) break
        }
        glowAlpha = 0f
        sweepProgress = -1f
    }

    val g = glowAlpha
    val isGlowing = g > 0.01f
    val stripDp = when (config.thickness) {
        0 -> 5.dp
        2 -> 14.dp
        else -> 9.dp
    }
    val frameAspect = if (isLandscape) 19.5f / 9f else 9f / 14.5f
    val frameWidthFraction = if (isLandscape) 1f else 0.56f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BgSurfaceLowest)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(frameWidthFraction)
                .aspectRatio(frameAspect)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF182132), Color(0xFF0B0F17), Color(0xFF06080C))
                    )
                )
                .border(2.5.dp, Color(0xFF2B2D36), RoundedCornerShape(20.dp))
                .clickable(onClick = onTapTrigger)
        ) {
            // Subtle simulated minimap
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .size(if (isLandscape) 34.dp else 28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(Color(0xFF34D399)))
            }

            // Camera punch-hole
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 7.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color.Black)
                    .border(0.6.dp, Color.White.copy(alpha = 0.15f), CircleShape)
            )

            // FPS pill
            Text(
                text = "120 FPS",
                fontSize = 8.5.sp,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFF6EE7B7).copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )

            // Subtle joystick & skill indicators
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .size(if (isLandscape) 34.dp else 26.dp)
                    .clip(CircleShape)
                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.size(11.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)))
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .size(if (isLandscape) 30.dp else 24.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            )

            // Center crosshair hint
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(14.dp)
                    .clip(CircleShape)
                    .border(0.7.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.size(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f)))
            }

            // Screen-edge styles (Dual / Full / Notch)
            val isSweep = config.pattern == "sweep"
            val sweepNorm = ((sweepProgress + 1f) / 2f).coerceIn(0f, 1f)
            val baseStripColor = if (isSweep) glowColor.copy(alpha = 0.48f) else glowColor

            if (config.style == "dual" || config.style == "full") {
                listOf(true, false).forEach { isStart ->
                    BoxWithConstraints(
                        modifier = Modifier
                            .align(if (isStart) Alignment.CenterStart else Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(stripDp)
                            .clipToBounds()
                            .graphicsLayer { alpha = g }
                            .background(
                                if (isStart) Brush.horizontalGradient(listOf(baseStripColor, Color.Transparent))
                                else Brush.horizontalGradient(listOf(Color.Transparent, baseStripColor))
                            )
                    ) {
                        if (isSweep) {
                            val beamH = maxHeight * 0.36f
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(beamH)
                                    .graphicsLayer {
                                        val hPx = constraints.maxHeight.toFloat()
                                        val beamPx = hPx * 0.36f
                                        translationY = -beamPx + sweepNorm * (hPx + beamPx)
                                    }
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, glowColor, Color.Transparent)))
                            )
                        }
                    }
                }
            }
            if (config.style == "full") {
                listOf(true, false).forEach { isTop ->
                    BoxWithConstraints(
                        modifier = Modifier
                            .align(if (isTop) Alignment.TopCenter else Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(stripDp)
                            .clipToBounds()
                            .graphicsLayer { alpha = g }
                            .background(
                                if (isTop) Brush.verticalGradient(listOf(baseStripColor, Color.Transparent))
                                else Brush.verticalGradient(listOf(Color.Transparent, baseStripColor))
                            )
                    ) {
                        if (isSweep) {
                            val beamW = maxWidth * 0.34f
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(beamW)
                                    .graphicsLayer {
                                        val wPx = constraints.maxWidth.toFloat()
                                        val beamPx = wPx * 0.34f
                                        translationX = -beamPx + sweepNorm * (wPx + beamPx)
                                    }
                                    .background(Brush.horizontalGradient(listOf(Color.Transparent, glowColor, Color.Transparent)))
                            )
                        }
                    }
                }
            }
            if (config.style == "notch") {
                val nw = (86 + config.thickness * 18).dp
                val nh = (14 + config.thickness * 4).dp
                BoxWithConstraints(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(nw)
                        .height(nh)
                        .graphicsLayer { alpha = g }
                        .clip(RoundedCornerShape(bottomStart = nh, bottomEnd = nh))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    if (isSweep) glowColor.copy(alpha = 0.56f) else glowColor,
                                    if (isSweep) glowColor.copy(alpha = 0.22f) else glowColor.copy(alpha = 0.35f),
                                    Color.Transparent
                                )
                            )
                        )
                ) {
                    if (isSweep) {
                        val beamW = maxWidth * 0.42f
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(beamW)
                                .graphicsLayer {
                                    val wPx = constraints.maxWidth.toFloat()
                                    val beamPx = wPx * 0.42f
                                    translationX = -beamPx + sweepNorm * (wPx + beamPx)
                                }
                                .background(Brush.horizontalGradient(listOf(Color.Transparent, glowColor, Color.Transparent)))
                        )
                    }
                }
            }

            // Real Lynx HUD Sidebar Icon Pill — glows STRICTLY on the pill itself!
            val showPill = hudActive || (config.style == "sidebar" && isGlowing)
            if (showPill) {
                val pillGlowing = config.style == "sidebar" && isGlowing
                val pillW = (13 + if (pillGlowing) config.thickness * 2 else 0).dp
                val pillH = 44.dp
                val pillAlign = if (config.dockRight) Alignment.CenterEnd else Alignment.CenterStart
                val coreSweepY = if (pillGlowing && config.pattern == "sweep") (sweepProgress * 11f).dp else 0.dp
                val pillShape = when {
                    config.dockRight -> RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
                    else -> RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
                }

                Box(
                    modifier = Modifier
                        .align(pillAlign)
                        .graphicsLayer { alpha = if (hudActive) 1f else g },
                    contentAlignment = pillAlign
                ) {
                    if (pillGlowing) {
                        val haloW = pillW + (10 + config.thickness * 3).dp
                        val haloH = pillH + (12 + config.thickness * 4).dp
                        Box(
                            modifier = Modifier
                                .width(haloW)
                                .height(haloH)
                                .clip(pillShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            glowColor.copy(alpha = (0.50f * g).coerceIn(0f, 0.58f)),
                                            glowColor.copy(alpha = (0.18f * g).coerceIn(0f, 0.25f)),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val s = if (pillGlowing) 1f + 0.12f * g else 1f
                                scaleX = s
                                scaleY = s
                            }
                            .width(pillW)
                            .height(pillH)
                            .clip(pillShape)
                            .background(
                                if (pillGlowing) glowColor.copy(alpha = (0.34f * g).coerceIn(0f, 0.45f))
                                else Color(0xCC0F121A)
                            )
                            .border(
                                width = if (pillGlowing) (1.6f + config.thickness * 0.5f).dp else 1.2.dp,
                                color = if (pillGlowing) glowColor.copy(alpha = (0.4f + 0.6f * g).coerceIn(0f, 1f))
                                else Color.White.copy(alpha = 0.28f),
                                shape = pillShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .offset(y = coreSweepY)
                                .width(if (pillGlowing) 5.dp else 4.dp)
                                .height(20.dp)
                                .clip(CircleShape)
                                .background(
                                    if (pillGlowing) glowColor
                                    else Color.White.copy(alpha = 0.72f)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlowCustomHexDialog(
    initialHex: String,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var hexText by remember { mutableStateOf(initialHex.uppercase()) }
    val valid = isValidGlowHex(hexText)
    val previewColor = remember(hexText, valid) {
        if (valid) Color(resolveGlowArgb(0, hexText)) else Color.Gray
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = BgModalSheet,
        title = {
            Text(
                text = egTr(isEn, "Warna Kustom (Hex)", "Custom Color (Hex)"),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(previewColor)
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                )
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { hexText = it.take(7).uppercase() },
                    label = { Text("#RRGGBB", fontSize = 11.5.sp) },
                    isError = hexText.isNotBlank() && !valid,
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.weight(1f)
                )
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val normalized = "#${hexText.trim().removePrefix("#").uppercase()}"
                    onSave(normalized)
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(egTr(isEn, "Pakai", "Apply"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(egTr(isEn, "Batal", "Cancel"))
            }
        }
    )
}
