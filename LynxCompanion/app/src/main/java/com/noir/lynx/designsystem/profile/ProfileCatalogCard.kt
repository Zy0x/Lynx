package com.noir.lynx.designsystem.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.profiles.KernelPerformanceProfile
import com.noir.lynx.profiles.KernelProfileCatalog
import com.noir.lynx.profiles.ProfileDomain

@Composable
internal fun ProfileCatalogCard(
    profile: KernelPerformanceProfile,
    isSelected: Boolean,
    hasOverrides: Boolean,
    isMtk: Boolean,
    dynamicScalingTag: String,
    perfBoostTag: String,
    peakClockTag: String,
    minPanelHz: Int,
    onProfileSelected: (Boolean) -> Unit,
    onExtremeConfirmRequired: () -> Unit,
    onPendingExtreme: () -> Unit,
    onPendingSelection: () -> Unit,
    onEditClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onRestoreClick: () -> Unit,
) {
            val item = profileItem(profile)
            val targetBg = if (isSelected) item.containerColor else MaterialTheme.colorScheme.surfaceContainer
            val targetBorder = if (isSelected) item.color.copy(alpha = 0.55f) else BorderSubtle
            val animatedBg by animateColorAsState(targetBg, animationSpec = tween(180), label = "profile_grid_bg_${profile.id}")
            val animatedBorder by animateColorAsState(targetBorder, animationSpec = tween(180), label = "profile_grid_border_${profile.id}")
            var cardMenuExpanded by remember { mutableStateOf(false) }

            val isModified = profile.isModifiedFromBuiltIn()

            val shortDesc = when (profile.id.lowercase()) {
                "auto" -> "Adaptif otomatis • Seimbang di app biasa, boost saat gaming"
                "powersave" -> "Hemat daya baterai • Clock rendah & efisiensi daya maksimal"
                "balance" -> "Ideal harian • Responsif, dingin & efisiensi daya seimbang"
                "performance" -> if (isMtk) {
                    "Fokus gaming • Clock tinggi, GED boost cepat & respons instan"
                } else {
                    "Fokus gaming • Clock tinggi, devfreq cepat & respons instan"
                }
                "extreme" -> "Performa tanpa batas • Bypass termal penuh (wajib pendingin)"
                else -> profile.description.ifBlank { "Profil kustom berbasis ${profile.baseProfile}" }
            }

            val tags = when (profile.id.lowercase()) {
                "auto" -> listOf("Adaptif", "Otomatis", "Responsif")
                "powersave" -> listOf("Hemat Daya", "Idle Clock", "${minPanelHz} Hz Target")
                "balance" -> listOf("Schedutil", dynamicScalingTag, "Sejuk & Stabil")
                "performance" -> listOf(perfBoostTag, "Clock Tinggi", "Gaming")
                "extreme" -> listOf("Bypass Termal", peakClockTag, "Batas Terbuka")
                else -> listOf(
                    "CPU: ${profile.domainProfiles[ProfileDomain.CPU] ?: profile.baseProfile}",
                    "GPU: ${profile.domainProfiles[ProfileDomain.GPU] ?: "balanced"}"
                )
            }

            Surface(
                onClick = {
                    if (profile.id == "extreme" && !isSelected) onExtremeConfirmRequired()
                    else if (profile.baseProfile == "extreme" && !isSelected) onPendingExtreme()
                    else if (!isSelected) {
                        if (hasOverrides) onPendingSelection() else onProfileSelected(true)
                    }
                },
                shape = RoundedCornerShape(16.dp),
                color = animatedBg,
                border = BorderStroke(if (isSelected) 1.dp else 0.8.dp, animatedBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 13.dp)
                ) {
                    // === TIER 1: Header Row (Icon + Title & Badges + Active Pill + 48dp Menu Button) ===
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Squircle Icon Badge
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) item.color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.6.dp, if (isSelected) item.color.copy(alpha = 0.35f) else BorderSubtle),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = if (isSelected) item.color else TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(12.dp))

                        // 2. Middle Content (Name & Custom Badges)
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.name,
                                color = if (isSelected) item.color else TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (isModified) {
                                Surface(
                                    shape = CircleShape,
                                    color = SemanticWarn.copy(alpha = 0.12f),
                                    border = BorderStroke(0.6.dp, SemanticWarn.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "Tersuai",
                                        color = SemanticWarn,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            if (!profile.builtIn) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(0.6.dp, BorderSubtle)
                                ) {
                                    Text(
                                        text = "Kustom",
                                        color = TextSecondary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        // 3. Right Status & Actions (Active Pill + 48dp Menu Button)
                        if (isSelected) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                border = BorderStroke(0.7.dp, item.color.copy(alpha = 0.40f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .background(item.color, CircleShape)
                                    )
                                    Text(
                                        text = "Aktif",
                                        color = item.color,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(2.dp))
                        }

                        Box {
                            IconButton(
                                onClick = { cardMenuExpanded = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(if (cardMenuExpanded) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = com.noir.lynx.core.locale.localizedUiText("Opsi"),
                                    tint = if (cardMenuExpanded) MaterialTheme.colorScheme.primary else TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = cardMenuExpanded,
                                onDismissRequest = { cardMenuExpanded = false },
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(0.8.dp, BorderGlass.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                    .widthIn(min = 220.dp)
                            ) {
                                if (!profile.builtIn) {
                                    DropdownMenuItem(
                                        onClick = {
                                            cardMenuExpanded = false
                                            onEditClick()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        text = {
                                            Column {
                                                Text(
                                                    "Edit Profil",
                                                    color = TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    "Ubah nama & parameter",
                                                    color = TextSecondary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        onClick = {
                                            cardMenuExpanded = false
                                            onDuplicateClick()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.ContentCopy,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        text = {
                                            Column {
                                                Text(
                                                    "Salin Profil",
                                                    color = TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    "Duplikasi sebagai profil baru",
                                                    color = TextSecondary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    )
                                    HorizontalDivider(
                                        color = BorderGlass.copy(alpha = 0.4f),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                    DropdownMenuItem(
                                        onClick = {
                                            cardMenuExpanded = false
                                            onDeleteClick()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                tint = AccentRed,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        text = {
                                            Column {
                                                Text(
                                                    "Hapus Profil",
                                                    color = AccentRed,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    "Hapus permanen dari katalog",
                                                    color = TextSecondary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    )
                                } else {
                                    DropdownMenuItem(
                                        onClick = {
                                            cardMenuExpanded = false
                                            onEditClick()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Tune,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        text = {
                                            Column {
                                                Text(
                                                    "Kustomisasi",
                                                    color = TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    "Sesuaikan parameter profil",
                                                    color = TextSecondary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    )
                                    if (isModified) {
                                        HorizontalDivider(
                                            color = BorderGlass.copy(alpha = 0.4f),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                        DropdownMenuItem(
                                            onClick = {
                                                cardMenuExpanded = false
                                                onRestoreClick()
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.RestartAlt,
                                                    contentDescription = null,
                                                    tint = AccentOrange,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            text = {
                                                Column {
                                                    Text(
                                                        "Pulihkan Bawaan",
                                                        color = AccentOrange,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        "Reset ke nilai pabrik Lynx",
                                                        color = TextSecondary,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // === TIER 2: Description & Subsystem Tags ===
                    Text(
                        text = shortDesc,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth().guardParentPagerSwipe().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.5.dp, BorderSubtle)
                            ) {
                                Text(
                                    text = tag,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

}

internal data class ProfileVisualItem(
    val name: String,
    val color: Color,
    val containerColor: Color,
    val icon: ImageVector
)

internal fun displayProfileName(profile: KernelPerformanceProfile): String =
    if (profile.id == "extreme" && profile.name == "Extreme") "Ekstrem" else profile.name

@Composable
internal fun profileItem(profile: KernelPerformanceProfile): ProfileVisualItem {
    val displayName = displayProfileName(profile)
    return when (profile.id) {
        "auto" -> ProfileVisualItem(
            name = displayName,
            color = MaterialTheme.colorScheme.primary,
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            icon = Icons.Default.Bolt
        )
        "performance" -> ProfileVisualItem(
            name = displayName,
            color = MaterialTheme.colorScheme.secondary,
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
            icon = Icons.Default.Speed
        )
        "extreme" -> ProfileVisualItem(
            name = displayName,
            color = SemanticDanger,
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
            icon = Icons.Default.LocalFireDepartment
        )
        "powersave" -> ProfileVisualItem(
            name = displayName,
            color = MaterialTheme.colorScheme.tertiary,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
            icon = Icons.Default.BatteryChargingFull
        )
        else -> ProfileVisualItem(
            name = displayName,
            color = MaterialTheme.colorScheme.primary,
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            icon = Icons.Default.Tune
        )
    }
}