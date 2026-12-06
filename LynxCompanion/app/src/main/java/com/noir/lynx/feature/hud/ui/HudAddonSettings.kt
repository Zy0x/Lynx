package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.data.HudAppCatalog
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import kotlin.math.roundToInt

/**
 * Dedicated Tab 5 (Add-on) inside Lynx Engine:
 * Exclusive customizable hub for Genshin & Hoyo RPG Auto-Skip, custom game allowlist,
 * floating pill positioning, and Notification Edge Glow add-on.
 */
@Composable
fun EngineAddonCard(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasNotifAccess by remember {
        mutableStateOf(NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName))
    }
    var hasCustomPillPos by remember { mutableStateOf(store.hasCustomAutoSkipPillPosition()) }
    var showAddGameDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifAccess = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
                hasCustomPillPos = store.hasCustomAutoSkipPillPosition()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero Auto-Skip Card
        AutoSkipHeroCard(
            prefs = prefs,
            onToggle = store::setAutoSkipEnabled
        )

        // 2. Kecepatan, Presisi & Perilaku Ketukan
        AutoSkipTuningCard(
            prefs = prefs,
            store = store
        )

        // 3. Game Target Bawaan & Paket Kustom
        AutoSkipGamesCard(
            customPackages = prefs.autoSkipCustomPackages,
            context = context,
            onOpenPicker = { showAddGameDialog = true },
            onRemovePackage = { pkg ->
                store.setAutoSkipCustomPackages(prefs.autoSkipCustomPackages - pkg)
            }
        )

        // 4. Pil Pemicu Mengambang In-Game
        AutoSkipPillLayoutCard(
            hasCustomPosition = hasCustomPillPos,
            onResetPosition = {
                store.resetAutoSkipPillPosition()
                hasCustomPillPos = false
            }
        )

        // 5. Add-on Sistem Lainnya (Kilau Notifikasi / Edge Glow)
        OtherAddonsCard(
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

    if (showAddGameDialog) {
        AddCustomAutoSkipGameDialog(
            context = context,
            existingCustom = prefs.autoSkipCustomPackages,
            onAdd = { pkg ->
                store.setAutoSkipCustomPackages(prefs.autoSkipCustomPackages + pkg)
                showAddGameDialog = false
            },
            onDismiss = { showAddGameDialog = false }
        )
    }
}

@Composable
private fun AutoSkipHeroCard(
    prefs: HudPreferences,
    onToggle: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val accent = colorScheme.primary
    val enabled = prefs.autoSkipEnabled

    val infiniteTransition = rememberInfiniteTransition(label = "autoskip_dot")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "autoskip_dot_alpha"
    )

    val totalTargets = GenshinSkipEngine.SUPPORTED_PACKAGES.size + prefs.autoSkipCustomPackages.size
    val choiceLabel = if (prefs.autoSkipChoiceBottom) "Opsi Bawah" else "Opsi Atas"

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (enabled) accent.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (enabled) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = "Auto-Skip Dialog",
                            tint = if (enabled) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Auto-Skip Genshin & Dialog",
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
                                        if (enabled) semantic.safe.copy(alpha = dotAlpha)
                                        else colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    )
                            )
                            Text(
                                text = if (enabled) "Aktif • Pil siap di game target" else "Nonaktif • Tap sakelar untuk aktifkan",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Switch(
                    checked = enabled,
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

            // Summary Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AddonMetaChip(Icons.Default.Speed, "${prefs.autoSkipSpeedMs} ms", Modifier.weight(1f))
                AddonMetaChip(Icons.Default.TouchApp, choiceLabel, Modifier.weight(1.1f))
                AddonMetaChip(Icons.Default.SportsEsports, "$totalTargets Game", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AddonMetaChip(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AutoSkipTuningCard(
    prefs: HudPreferences,
    store: HudPreferencesStore
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = colorScheme.primary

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
                    text = "Kecepatan & Presisi Ketukan",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                    Text(
                        text = "${prefs.autoSkipSpeedMs} ms",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            // Quick Speed Presets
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
                        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            if (selected) 1.dp else 0.7.dp,
                            if (selected) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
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
                                textAlign = TextAlign.Center,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }

            // Granular Custom Interval Slider (45 - 600 ms)
            LynxSlider(
                label = "Interval Ketukan Kustom",
                value = prefs.autoSkipSpeedMs.toFloat(),
                onValueChange = { store.setAutoSkipSpeed((it / 5f).roundToInt() * 5L) },
                valueRange = 45f..600f,
                displayValue = "${prefs.autoSkipSpeedMs} ms",
                formatDisplay = { "${it.roundToInt()} ms" },
                accentColor = accent
            )

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

            // Target Pilihan Dialog
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Prioritas Pilihan Dialog",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(false to "Pilihan Atas", true to "Pilihan Bawah").forEach { (bottom, label) ->
                        val selected = prefs.autoSkipChoiceBottom == bottom
                        Surface(
                            onClick = { store.setAutoSkipChoiceBottom(bottom) },
                            shape = CircleShape,
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (selected) 1.dp else 0.7.dp,
                                if (selected) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Timeout Pengaman Mode Manual Nonstop
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Batas Waktu Mode Manual Nonstop",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(30 to "30 dtk", 60 to "60 dtk", 120 to "120 dtk").forEach { (sec, label) ->
                        val selected = prefs.autoSkipManualTimeoutSec == sec
                        Surface(
                            onClick = { store.setAutoSkipManualTimeoutSec(sec) },
                            shape = CircleShape,
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (selected) 1.dp else 0.7.dp,
                                if (selected) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Granular Toggles
            AddonSwitchRow(
                title = "Skip Narasi Layar Hitam",
                subtitle = "Lewati layar cerita latar hitam & \"Ketuk untuk lanjutkan\"",
                checked = prefs.autoSkipNarration,
                onCheckedChange = store::setAutoSkipNarration
            )
            AddonSwitchRow(
                title = "Umpan Balik Getar Pil",
                subtitle = "Berikan getaran halus saat mengganti mode di pil mengambang",
                checked = prefs.autoSkipHaptic,
                onCheckedChange = store::setAutoSkipHaptic
            )
        }
    }
}

@Composable
private fun AddonSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 14.5.sp
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
}

@Composable
private fun AutoSkipGamesCard(
    customPackages: Set<String>,
    context: Context,
    onOpenPicker: () -> Unit,
    onRemovePackage: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val builtInList = remember { GenshinSkipEngine.SUPPORTED_PACKAGE_LABELS.entries.toList() }
    val installedLabels = remember(context, customPackages) {
        val pm = context.packageManager
        customPackages.associateWith { pkg ->
            runCatching {
                pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
            }.getOrDefault(pkg)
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Daftar Game Target",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "Pil Auto-Skip hanya muncul saat game di bawah dibuka",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onOpenPicker,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // 2-Column grid for built-in supported games
            for (i in builtInList.indices step 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val first = builtInList[i]
                    BuiltInGameChip(name = first.value, modifier = Modifier.weight(1f))
                    if (i + 1 < builtInList.size) {
                        BuiltInGameChip(name = builtInList[i + 1].value, modifier = Modifier.weight(1f))
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (customPackages.isNotEmpty()) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                Text(
                    text = "Game Kustom (${customPackages.size})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary
                )
                customPackages.sorted().forEach { pkg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = installedLabels[pkg] ?: pkg,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pkg,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemovePackage(pkg) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Hapus game",
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuiltInGameChip(
    name: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = name,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AutoSkipPillLayoutCard(
    hasCustomPosition: Boolean,
    onResetPosition: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Pil Pemicu In-Game",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Text(
                text = "Ketuk pil mengambang di game untuk berganti siklus: AUTO (Deteksi Dialog 2D) → SIAGA → MANUAL (Ketukan Nonstop). Geser pil untuk memindahkan posisinya.",
                fontSize = 11.5.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (hasCustomPosition) "Posisi kustom tersimpan" else "Memakai posisi bawaan tepi kanan",
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = onResetPosition,
                    enabled = hasCustomPosition,
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset Posisi", fontSize = 11.5.sp)
                }
            }
        }
    }
}

@Composable
private fun OtherAddonsCard(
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Add-on Ekosistem Lainnya",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )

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

            Text(
                text = "Alat in-game tambahan seperti Smart Combo & Zone Touch dapat diakses langsung dari bilah samping saat game berjalan.",
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun AddCustomAutoSkipGameDialog(
    context: Context,
    existingCustom: Set<String>,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val catalog = remember(context) { HudAppCatalog(context) }
    val apps by catalog.apps.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }

    val availableApps = remember(apps, existingCustom, query) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            !GenshinSkipEngine.isGameSupported(app.packageName, existingCustom) &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Tambah Game Auto-Skip",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LynxSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Cari game atau nama package...",
                    accentColor = colorScheme.primary
                )

                if (apps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    }
                } else if (availableApps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Tidak ada aplikasi yang cocok",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(availableApps, key = { it.packageName }) { app ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAdd(app.packageName) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Image(
                                        bitmap = app.icon.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.packageName,
                                            fontSize = 10.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.AddCircleOutline,
                                        contentDescription = "Pilih",
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}
