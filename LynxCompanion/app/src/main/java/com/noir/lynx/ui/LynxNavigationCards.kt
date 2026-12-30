package com.noir.lynx.ui

import com.noir.lynx.R
import androidx.compose.ui.res.stringResource

import java.util.Locale
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.SafeSlider as Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.navigation.model.TuningCategory
import com.noir.lynx.feature.navigation.model.ToolsCategory

// ============================================================
//  Live Hardware Telemetry Card — Luxury Bento-Box Layout
// ============================================================


@Composable
private fun resolveHubBadgeColors(
    badgeText: String,
    roleAccent: Color
): Pair<Color, Color> {
    val norm = badgeText.trim().lowercase()
    return when {
        norm.contains("panic") || norm.contains("throttl") || norm.contains("crash") ->
            SemanticDanger.copy(alpha = 0.14f) to SemanticDanger
        norm.contains("bypass") || norm.contains("extreme") || norm.contains("ekstrem") ->
            SemanticWarn.copy(alpha = 0.14f) to SemanticWarn
        (norm.contains("aktif") && !norm.contains("nonaktif")) || norm == "mmap dma" ->
            SemanticSafe.copy(alpha = 0.14f) to SemanticSafe
        norm in setOf("balance", "seimbang", "performance", "performa", "powersave", "battery", "hemat", "auto", "custom", "kustom") ->
            roleAccent.copy(alpha = 0.14f) to roleAccent
        else ->
            MaterialTheme.colorScheme.surfaceContainerHigh to TextSecondary
    }
}

@Composable
private fun HubCategoryCard(
    id: String,
    logTag: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    roleAccent: Color,
    badgeText: String,
    detailText1: String,
    detailText2: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(18.dp)
    val normBadge = badgeText.trim().lowercase()
    val iconTint = when {
        normBadge.contains("panic") || normBadge.contains("throttl") -> SemanticDanger
        normBadge.contains("bypass") || normBadge.contains("extreme") || normBadge.contains("ekstrem") -> SemanticWarn
        else -> roleAccent
    }
    val (badgeBgColor, badgeTextColor) = resolveHubBadgeColors(badgeText, roleAccent)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant), cardShape)
            .clickable {
                android.util.Log.i("LynxNavigation", "$logTag clicked: $id")
                onClick()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Borderless tinted tonal icon tile
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = com.noir.lynx.core.locale.localizedUiText(title),
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Middle Info Column
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (badgeText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(badgeBgColor)
                        ) {
                            Text(
                                text = badgeText,
                                color = badgeTextColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                Text(
                    text = subtitle,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val localizedDetail1 = detailText1.takeIf { it.isNotBlank() }?.let { com.noir.lynx.core.locale.localizedUiText(it) }
                val localizedDetail2 = detailText2.takeIf { it.isNotBlank() }?.let { com.noir.lynx.core.locale.localizedUiText(it) }
                val statusItems = listOfNotNull(localizedDetail1, localizedDetail2)
                if (statusItems.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = statusItems.joinToString("  •  "),
                        color = TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = com.noir.lynx.core.locale.localizedUiText(title),
                tint = TextTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun SubsystemCategoryCard(
    category: TuningCategory,
    badgeText: String,
    detailText1: String,
    detailText2: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePrimary = MaterialTheme.colorScheme.primary
    val activeSecondary = MaterialTheme.colorScheme.secondary
    val activeTertiary = MaterialTheme.colorScheme.tertiary
    // Section-coherent role colors across Pusat Tuning hub groups
    val roleAccent = when (category) {
        TuningCategory.PROFILES, TuningCategory.HUD, TuningCategory.ADDONS -> activePrimary
        TuningCategory.CPU, TuningCategory.GPU -> activeSecondary
        TuningCategory.THERMAL, TuningCategory.CHARGING -> activeTertiary
        TuningCategory.MEMORY, TuningCategory.NETWORK, TuningCategory.AUDIO, TuningCategory.SYSTEM -> activePrimary
    }
    HubCategoryCard(
        id = category.id,
        logTag = "SubsystemCategoryCard",
        title = category.title,
        subtitle = category.subtitle,
        icon = category.icon,
        roleAccent = roleAccent,
        badgeText = badgeText,
        detailText1 = detailText1,
        detailText2 = detailText2,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun TuningBentoCard(
    category: TuningCategory,
    badgeText: String,
    detailText1: String,
    detailText2: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SubsystemCategoryCard(
        category = category,
        badgeText = badgeText,
        detailText1 = detailText1,
        detailText2 = detailText2,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun ToolCategoryCard(
    category: ToolsCategory,
    badgeText: String,
    detailText1: String,
    detailText2: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePrimary = MaterialTheme.colorScheme.primary
    val activeSecondary = MaterialTheme.colorScheme.secondary
    val activeTertiary = MaterialTheme.colorScheme.tertiary
    val roleAccent = when (category) {
        ToolsCategory.BATTERY_LAB, ToolsCategory.FLASHER, ToolsCategory.HOSTS_MANAGER -> activePrimary
        ToolsCategory.LOG_CENTER, ToolsCategory.MAINTENANCE, ToolsCategory.APP_MANAGER, ToolsCategory.SYSTEM_PROPS, ToolsCategory.ROOT_MODULES -> activeSecondary
        ToolsCategory.BENCHMARK, ToolsCategory.MEDIA_CODEC -> activeTertiary
    }
    HubCategoryCard(
        id = category.id,
        logTag = "ToolCategoryCard",
        title = category.title,
        subtitle = category.subtitle,
        icon = category.icon,
        roleAccent = roleAccent,
        badgeText = badgeText,
        detailText1 = detailText1,
        detailText2 = detailText2,
        onClick = onClick,
        modifier = modifier
    )
}

// ============================================================
//  CORE PARKING & CPU IDLE (C-STATES) CARD
// ============================================================

