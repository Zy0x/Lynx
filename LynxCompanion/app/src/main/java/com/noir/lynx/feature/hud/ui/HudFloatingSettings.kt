package com.noir.lynx.feature.hud.ui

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.data.*
import kotlin.math.roundToInt

/**
 * Floating Windows (Jendela Apung) & Dock App Manager settings.
 * Uses pure MD3 tonal containers, Title Case headings, and zero nested scroll locks.
 */
@Composable
internal fun HudFloatingSettings(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Master Switch Card
        FloatingMasterSwitchCard(
            isEnabled = prefs.floatingEnabled,
            onToggle = store::setFloatingEnabled
        )

        if (!prefs.floatingEnabled) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPicture,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Jendela Apung Nonaktif",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "Aktifkan sakelar di atas untuk membuka aplikasi dock sebagai jendela mini di atas game.",
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp
                    )
                }
            }
            return@Column
        }

        // 2. Backend Engine Selection
        FloatingEngineSection(prefs = prefs, store = store)

        // 3. Size Configurator with Material Preview
        FloatingSizeSection(prefs = prefs, store = store)

        // 4. Dock App Manager (flat paginated list, zero nested LazyColumn)
        HudAppManager(
            prefs = prefs,
            store = store,
            modifier = Modifier.fillMaxWidth()
        )

        // 5. Compact Collapsible Gestures & Tips
        FloatingGuideSection()
    }
}

@Composable
private fun FloatingMasterSwitchCard(
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val accent = colorScheme.primary

    val infiniteTransition = rememberInfiniteTransition(label = "floating_dot_pulse")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floating_dot_alpha"
    )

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
                        contentDescription = "Jendela Apung",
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
                            text = if (isEnabled) "Aktif • Siap diluncurkan dari dock" else "Nonaktif",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariant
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
private fun FloatingEngineSection(
    prefs: HudPreferences,
    store: HudPreferencesStore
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Mesin Window",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Surface(
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = if (prefs.floatingEngine == "standalone") "Lynx Virtual" else "Freeform ROM",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            EngineSelectBentoCard(
                title = "Lynx Virtual (Root Engine)",
                badge = "Rekomendasi",
                desc = "Display virtual root mandiri. Stabil di semua ROM tanpa perlu fitur freeform OEM.",
                icon = Icons.Default.Terminal,
                isSelected = prefs.floatingEngine == "standalone",
                onClick = { store.setFloatingEngine("standalone") }
            )

            EngineSelectBentoCard(
                title = "Freeform ROM Bawaan",
                badge = "Sistem Android",
                desc = "Memakai multi-window bawaan ROM (AOSP, MIUI, HyperOS, atau ColorOS).",
                icon = Icons.Default.PhoneAndroid,
                isSelected = prefs.floatingEngine == "system_freeform",
                onClick = { store.setFloatingEngine("system_freeform") }
            )
        }
    }
}

@Composable
private fun EngineSelectBentoCard(
    title: String,
    badge: String,
    desc: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.48f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (isSelected) 1.2.dp else 0.7.dp,
            if (isSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainer
                        ) {
                            Text(
                                text = badge,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Dipilih"),
                        tint = colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Text(
                text = desc,
                fontSize = 11.5.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.5.sp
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
                        text = "Ukuran Jendela",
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
                                text = "Freeform ROM memakai ukuran bawaan sistem. Slider ukuran aktif khusus untuk Lynx Virtual.",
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
                        .height(132.dp)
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
                            // Material Top Drag Pill Bar (replaces macOS dots)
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
                                    imageVector = Icons.Default.Launch,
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

                // 4 Preset Chips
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
                        val isSelected = prefs.floatingSizePreset == id
                        Surface(
                            onClick = {
                                if (id == "custom") {
                                    store.setFloatingCustomSize(prefs.floatingWidthPct, prefs.floatingHeightPct)
                                } else {
                                    store.setFloatingSizePreset(id)
                                }
                            },
                            enabled = !isSystemFreeform,
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected && !isSystemFreeform) colorScheme.primaryContainer.copy(alpha = 0.65f) else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (isSelected && !isSystemFreeform) 1.dp else 0.7.dp,
                                if (isSelected && !isSystemFreeform) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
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
                                    color = if (isSystemFreeform) colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    else if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = sub,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isSystemFreeform) colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    else if (isSelected) accent else colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (prefs.floatingSizePreset == "custom") {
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
                            "Penyesuaian Manual Ukuran"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSystemFreeform) colorScheme.onSurfaceVariant else colorScheme.onSurface
                    )

                    LynxSlider(
                        label = "Lebar Jendela",
                        value = prefs.floatingWidthPct.toFloat(),
                        onValueChange = { store.setFloatingCustomSize(it.roundToInt(), prefs.floatingHeightPct) },
                        valueRange = 35f..95f,
                        steps = 11,
                        displayValue = "${prefs.floatingWidthPct}%",
                        formatDisplay = { "${it.roundToInt()}%" },
                        accentColor = accent,
                        enabled = !isSystemFreeform
                    )

                    LynxSlider(
                        label = "Tinggi Jendela",
                        value = prefs.floatingHeightPct.toFloat(),
                        onValueChange = { store.setFloatingCustomSize(prefs.floatingWidthPct, it.roundToInt()) },
                        valueRange = 35f..90f,
                        steps = 10,
                        displayValue = "${prefs.floatingHeightPct}%",
                        formatDisplay = { "${it.roundToInt()}%" },
                        accentColor = accent,
                        enabled = !isSystemFreeform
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
                        imageVector = Icons.Default.HelpOutline,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Gestur & Tips Penggunaan",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Tutup" else "Buka",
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
                    GuideCompactRow(Icons.Default.OpenWith, "Pindah Jendela", "Geser bilah judul atas ke posisi yang diinginkan.")
                    GuideCompactRow(Icons.Default.AspectRatio, "Ubah Ukuran", "Tarik sudut kanan bawah untuk menyesuaikan proporsi.")
                    GuideCompactRow(Icons.Default.Minimize, "Perkecil ke Dock", "Ketuk '-' agar aplikasi tetap berjalan di latar tanpa menutupnya.")
                    GuideCompactRow(Icons.Default.Memory, "Penggunaan RAM", "Tiap jendela memakai ±150–250 MB; tutup jika memainkan game berat.")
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
                lineHeight = 14.5.sp
            )
        }
    }
}
