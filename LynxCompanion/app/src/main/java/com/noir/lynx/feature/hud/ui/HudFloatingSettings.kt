package com.noir.lynx.feature.hud.ui

import android.content.Intent
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.data.*
import com.noir.lynx.service.LynxFloatingHudService
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Floating Windows (Jendela Apung) & Dock App Manager settings.
 * Exposes LazyListScope items for smooth 120Hz Tab Jendela scrolling alongside compact Column fallback.
 */
@Composable
internal fun HudFloatingSettings(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier
) {
    val dockState = rememberHudAppManagerState(prefs)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FloatingMasterSwitchCard(
            prefs = prefs,
            selectedCount = dockState.selected.size,
            onToggle = store::setFloatingEnabled
        )
        FloatingDisabledNoticeBanner(visible = !prefs.floatingEnabled)
        FloatingEngineAndBehaviorCard(prefs = prefs, store = store)
        FloatingSizeSection(prefs = prefs, store = store)
        HudAppManager(prefs = prefs, store = store, modifier = Modifier.fillMaxWidth())
        FloatingGuideSection()
    }
}

/** LazyListScope items emitted directly inside Tab `Jendela` of Lynx Engine. */
internal fun LazyListScope.hudFloatingSettingsItems(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    dockState: HudAppManagerState
) {
    item(key = "jendela_master") {
        FloatingMasterSwitchCard(
            prefs = prefs,
            selectedCount = dockState.selected.size,
            onToggle = store::setFloatingEnabled
        )
    }

    if (!prefs.floatingEnabled) {
        item(key = "jendela_disabled_notice") {
            FloatingDisabledNoticeBanner(visible = true)
        }
    }

    item(key = "jendela_engine_behavior") {
        FloatingEngineAndBehaviorCard(prefs = prefs, store = store)
    }

    item(key = "jendela_size") {
        FloatingSizeSection(prefs = prefs, store = store)
    }

    hudAppManagerItems(
        state = dockState,
        prefs = prefs,
        store = store
    )

    item(key = "jendela_guide") {
        FloatingGuideSection()
    }
}

/** Ultra-compact control surface tailored for the narrow in-game Sidebar overlay (`HudTools`). */
@Composable
internal fun HudFloatingQuickControls(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    onManageDock: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val isStandalone = prefs.floatingEngine == "standalone"

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Jendela Apung", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                Text(
                    text = if (prefs.floatingEnabled) "Aktif dari dock sidebar" else "Nonaktif (buka layar penuh)",
                    fontSize = 10.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = prefs.floatingEnabled,
                onCheckedChange = store::setFloatingEnabled,
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }

        // Compact 2-pill Engine Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactEngineChip(
                label = "Lynx Virtual",
                selected = isStandalone,
                onClick = { store.setFloatingEngine("standalone") },
                modifier = Modifier.weight(1f)
            )
            CompactEngineChip(
                label = "Freeform ROM",
                selected = !isStandalone,
                onClick = { store.setFloatingEngine("system_freeform") },
                modifier = Modifier.weight(1f)
            )
        }

        // Compact 4-preset Size Row
        FloatingPresetRow(
            selectedPreset = prefs.floatingSizePreset,
            enabled = isStandalone,
            onSelectPreset = { id ->
                if (id == "custom") store.setFloatingCustomSize(prefs.floatingWidthPct, prefs.floatingHeightPct)
                else store.setFloatingSizePreset(id)
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (onManageDock != null) {
                FilledTonalButton(
                    onClick = onManageDock,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Kelola Dock", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (isStandalone) {
                OutlinedButton(
                    onClick = {
                        context.sendBroadcast(
                            Intent(LynxFloatingHudService.ACTION_CLOSE_FLOATING_WINDOWS)
                                .setPackage(context.packageName)
                        )
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.CloseFullscreen, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tutup Semua", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun FloatingMasterSwitchCard(
    prefs: HudPreferences,
    selectedCount: Int,
    onToggle: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val accent = colorScheme.primary
    val isEnabled = prefs.floatingEnabled
    val engineShort = if (prefs.floatingEngine == "standalone") "Lynx Virtual" else "Freeform ROM"

    val context = LocalContext.current
    val hudAlive = remember(context, isEnabled) {
        isEnabled && LynxFloatingHudService.isHudProcessAlive(context)
    }
    val dotAlpha = if (hudAlive) {
        val infiniteTransition = rememberInfiniteTransition(label = "floating_dot_pulse")
        infiniteTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "floating_dot_alpha"
        ).value
    } else 1.0f

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            0.8.dp,
            if (isEnabled) accent.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (isEnabled) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPicture,
                        contentDescription = localizedUiText("Jendela Apung"),
                        tint = if (isEnabled) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Jendela Apung",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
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
                                    if (isEnabled) semantic.safe.copy(alpha = dotAlpha)
                                    else colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                        )
                        Text(
                            text = if (isEnabled) "Aktif • $engineShort • $selectedCount app" else "Nonaktif • Mode layar penuh",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Switch(
                checked = isEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colorScheme.onPrimary,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = colorScheme.outline
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
}

@Composable
private fun FloatingDisabledNoticeBanner(visible: Boolean) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    AnimatedVisibility(visible = visible) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = semantic.warn.copy(alpha = 0.12f),
            border = BorderStroke(0.8.dp, semantic.warn.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = semantic.warn,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Jendela Apung sedang nonaktif. Ukuran & daftar Dock tetap bisa disiapkan di bawah.",
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurface,
                    lineHeight = 15.5.sp
                )
            }
        }
    }
}

@Composable
private fun FloatingEngineAndBehaviorCard(
    prefs: HudPreferences,
    store: HudPreferencesStore
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val isStandalone = prefs.floatingEngine == "standalone"
    val hasLmoFreeform = remember(context) {
        runCatching { context.packageManager.getApplicationInfo("com.libremobileos.freeform", 0) }.isSuccess
    }
    val supportsVirtualDisplay = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    var closeStatusMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(closeStatusMsg) {
        if (closeStatusMsg != null) {
            delay(2000)
            closeStatusMsg = null
        }
    }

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
                    text = "Mesin & Perilaku Jendela",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                val floatingDirty = prefs.floatingEngine != "standalone" ||
                    prefs.floatingMaxWindows != 4 ||
                    prefs.floatingSizePreset != "standard" ||
                    prefs.floatingWidthPct != 70 ||
                    prefs.floatingHeightPct != 65 ||
                    prefs.floatingShowToolbar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmartSectionResetChip(
                        label = "Reset",
                        visible = floatingDirty,
                        onClick = { store.resetFloatingSettings() }
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = when {
                                isStandalone && supportsVirtualDisplay -> "Virtual Siap"
                                isStandalone -> "Perlu Android 10+"
                                hasLmoFreeform -> "LMO Terdeteksi"
                                else -> "AOSP Freeform"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Compact 2-Column Engine Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EngineCompactTile(
                    title = "Lynx Virtual",
                    subtitle = "Rekomendasi • Root",
                    icon = Icons.Default.Terminal,
                    isSelected = isStandalone,
                    onClick = { store.setFloatingEngine("standalone") },
                    modifier = Modifier.weight(1f)
                )
                EngineCompactTile(
                    title = "Freeform ROM",
                    subtitle = "Sistem Android",
                    icon = Icons.Default.PhoneAndroid,
                    isSelected = !isStandalone,
                    onClick = { store.setFloatingEngine("system_freeform") },
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = if (isStandalone) {
                    "Display virtual root mandiri — stabil di semua ROM dengan Bubble Dock tepi layar."
                } else {
                    if (hasLmoFreeform) "Menggunakan LMO Freeform bawaan ROM untuk jendela multi-window."
                    else "Memakai multi-window bawaan ROM (AOSP/HyperOS/ColorOS). Ukuran mengikuti sistem."
                },
                fontSize = 11.5.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.5.sp
            )

            if (isStandalone) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.55f), thickness = 0.7.dp)

                // Max simultaneous windows (FreeformConfig.maxWindows: 1..4)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Batas Jendela Aktif",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Maksimal aplikasi virtual bersamaan",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        (1..4).forEach { count ->
                            val selected = prefs.floatingMaxWindows == count
                            Surface(
                                onClick = { store.setFloatingMaxWindows(count) },
                                shape = CircleShape,
                                color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (selected) 1.dp else 0.7.dp,
                                    if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$count",
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Persistent quick toolbar toggle (FreeformAppearance.showToolbar)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bilah Alat Navigasi Bawah",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Tampilkan tombol Kembali, Putar & Maksimalkan secara permanen",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.floatingShowToolbar,
                        onCheckedChange = store::setFloatingShowToolbar,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary,
                            uncheckedThumbColor = colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                            uncheckedBorderColor = colorScheme.outline
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                // Close all active virtual windows via :hud broadcast (honest when :hud is stopped)
                FilledTonalButton(
                    onClick = {
                        if (LynxFloatingHudService.isHudProcessAlive(context)) {
                            context.sendBroadcast(
                                Intent(LynxFloatingHudService.ACTION_CLOSE_FLOATING_WINDOWS)
                                    .setPackage(context.packageName)
                            )
                            closeStatusMsg = "Perintah tutup semua jendela dikirim"
                        } else {
                            closeStatusMsg = "Layanan HUD tidak sedang berjalan"
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    Icon(
                        imageVector = when {
                            closeStatusMsg?.startsWith("Layanan") == true -> Icons.Default.Info
                            closeStatusMsg != null -> Icons.Default.Check
                            else -> Icons.Default.CloseFullscreen
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = closeStatusMsg ?: "Tutup Semua Jendela Virtual Aktif",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineCompactTile(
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
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.55f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (isSelected) 1.2.dp else 0.7.dp,
            if (isSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CompactEngineChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (selected) 1.dp else 0.7.dp,
            if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FloatingSizeSection(
    prefs: HudPreferences,
    store: HudPreferencesStore
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val accent = colorScheme.primary
    val isSystemFreeform = prefs.floatingEngine == "system_freeform"

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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
                        text = "Ukuran Bawaan Jendela",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "${prefs.floatingWidthPct}% × ${prefs.floatingHeightPct}%",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (isSystemFreeform) colorScheme.onSurfaceVariant else accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (isSystemFreeform) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.warn.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, semantic.warn.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = semantic.warn,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Freeform ROM memakai ukuran bawaan sistem. Preset & slider di bawah aktif pada Lynx Virtual.",
                                fontSize = 11.sp,
                                color = colorScheme.onSurface,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }

                // Material Screen Window Proportion Mockup
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colorScheme.surfaceContainerLowest)
                        .border(BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val widthFraction = (prefs.floatingWidthPct / 100f).coerceIn(0.35f, 0.95f)
                    val heightFraction = (prefs.floatingHeightPct / 100f).coerceIn(0.35f, 0.90f)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(widthFraction)
                            .fillMaxHeight(heightFraction)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colorScheme.surfaceContainerHigh)
                            .border(
                                BorderStroke(
                                    1.2.dp,
                                    if (isSystemFreeform) colorScheme.onSurfaceVariant.copy(alpha = 0.45f) else accent
                                ),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(28.dp)
                                    .height(3.5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSystemFreeform) colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        else accent.copy(alpha = 0.85f)
                                    )
                            )

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Launch,
                                    contentDescription = null,
                                    tint = if (isSystemFreeform) colorScheme.onSurfaceVariant else accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${prefs.floatingWidthPct}% × ${prefs.floatingHeightPct}%",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSystemFreeform) colorScheme.onSurfaceVariant else colorScheme.onSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInFull,
                                    contentDescription = null,
                                    tint = accent.copy(alpha = 0.6f),
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    }
                }

                FloatingPresetRow(
                    selectedPreset = prefs.floatingSizePreset,
                    enabled = !isSystemFreeform,
                    onSelectPreset = { id ->
                        if (id == "custom") {
                            store.setFloatingCustomSize(prefs.floatingWidthPct, prefs.floatingHeightPct)
                        } else {
                            store.setFloatingSizePreset(id)
                        }
                    }
                )
            }
        }

        AnimatedVisibility(visible = prefs.floatingSizePreset == "custom") {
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isSystemFreeform) {
                            "Ukuran Kustom (Khusus Lynx Virtual)"
                        } else {
                            "Penyesuaian Presisi Ukuran (1%)"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSystemFreeform) colorScheme.onSurfaceVariant else colorScheme.onSurface
                    )

                    SmartResetSliderRow(
                        label = "Lebar Jendela",
                        valueText = "${prefs.floatingWidthPct}%",
                        value = prefs.floatingWidthPct.toFloat(),
                        range = 35f..95f,
                        isDirty = prefs.floatingWidthPct != 70,
                        defaultLabel = "70%",
                        onValueChange = { store.setFloatingCustomSize(it.roundToInt(), prefs.floatingHeightPct) },
                        onReset = { store.setFloatingCustomSize(70, prefs.floatingHeightPct) },
                        enabled = !isSystemFreeform
                    )

                    SmartResetSliderRow(
                        label = "Tinggi Jendela",
                        valueText = "${prefs.floatingHeightPct}%",
                        value = prefs.floatingHeightPct.toFloat(),
                        range = 35f..90f,
                        isDirty = prefs.floatingHeightPct != 65,
                        defaultLabel = "65%",
                        onValueChange = { store.setFloatingCustomSize(prefs.floatingWidthPct, it.roundToInt()) },
                        onReset = { store.setFloatingCustomSize(prefs.floatingWidthPct, 65) },
                        enabled = !isSystemFreeform
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingPresetRow(
    selectedPreset: String,
    enabled: Boolean,
    onSelectPreset: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = colorScheme.primary
    val presetList = listOf(
        Triple("compact", "Kompak", "55×50%"),
        Triple("standard", "Standar", "70×65%"),
        Triple("large", "Besar", "85×80%"),
        Triple("custom", "Kustom", "Atur")
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presetList.forEach { (id, label, sub) ->
            val isSelected = selectedPreset == id
            Surface(
                onClick = { onSelectPreset(id) },
                enabled = enabled,
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected && enabled) colorScheme.primaryContainer.copy(alpha = 0.65f) else colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    if (isSelected && enabled) 1.dp else 0.7.dp,
                    if (isSelected && enabled) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (!enabled) colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        else if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = sub,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (!enabled) colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        else if (isSelected) accent else colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingGuideSection() {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Gestur & Kemampuan Jendela",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = localizedUiText(if (expanded) "Tutup" else "Buka"),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f), thickness = 0.8.dp)
                    GuideCompactRow(Icons.Default.OpenWith, "Pindah & Ubah Ukuran", "Geser bilah judul atau tarik sudut kanan bawah untuk mengatur ukuran.")
                    GuideCompactRow(Icons.Default.BubbleChart, "Bubble Dock Tepi Layar", "Ketuk ikon app atau '-' untuk mengecilkan; 2–4 jendela otomatis menyatu menjadi tray.")
                    GuideCompactRow(Icons.Default.DashboardCustomize, "Kontrol Jendela Virtual", "Dilengkapi tombol Kembali, Putar, Maksimalkan, hingga 4 jendela aktif bersamaan.")
                    GuideCompactRow(Icons.Default.Memory, "Penggunaan Memori", "Tiap jendela memakai ±150–250 MB RAM; tutup jika memainkan game berat.")
                }
            }
        }
    }
}

@Composable
private fun GuideCompactRow(
    icon: ImageVector,
    title: String,
    desc: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(18.dp).padding(top = 2.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )
            Text(
                text = desc,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )
        }
    }
}
