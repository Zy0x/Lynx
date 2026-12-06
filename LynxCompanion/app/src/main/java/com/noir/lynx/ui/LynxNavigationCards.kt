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
fun SubsystemCategoryCard(
    category: TuningCategory,
    badgeText: String,
    detailText1: String,
    detailText2: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(BorderStroke(0.8.dp, BorderSubtle), cardShape)
            .clickable {
                android.util.Log.i("LynxNavigation", "SubsystemCategoryCard clicked: ${category.id}")
                onClick()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val activePrimary = MaterialTheme.colorScheme.primary
            val activeSecondary = MaterialTheme.colorScheme.secondary
            val activeTertiary = MaterialTheme.colorScheme.tertiary
            val roleAccent = when (category) {
                TuningCategory.PROFILES, TuningCategory.ADDONS, TuningCategory.CPU, TuningCategory.CHARGING -> activePrimary
                TuningCategory.GPU, TuningCategory.HUD, TuningCategory.NETWORK -> activeSecondary
                TuningCategory.THERMAL, TuningCategory.MEMORY, TuningCategory.AUDIO, TuningCategory.SYSTEM -> activeTertiary
            }
            val isPanicBadge = badgeText.contains("PANIC", ignoreCase = true)
            val iconTint = if (isPanicBadge) SemanticDanger else roleAccent
            val badgeTextColor = if (isPanicBadge) SemanticDanger else TextSecondary

            // Left Icon Tile
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(BorderStroke(0.8.dp, iconTint.copy(alpha = 0.24f)), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = com.noir.lynx.core.locale.localizedUiText(category.title),
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Middle Info Column
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                // Title + Subtle Badge Row (weighted so title & badge never collide on narrow 360dp screens)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = category.title,
                        color = TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (badgeText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(7.dp))
                        ) {
                            Text(
                                text = badgeText,
                                color = badgeTextColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                Text(
                    text = category.subtitle,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Clean status row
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

            // Right Chevron (Indicating navigable into sub-screen)
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = com.noir.lynx.core.locale.localizedUiText(category.title),
                tint = TextTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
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
    val cardShape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(BorderStroke(0.8.dp, BorderSubtle), cardShape)
            .clickable {
                android.util.Log.i("LynxNavigation", "ToolCategoryCard clicked: ${category.id}")
                onClick()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val activePrimary = MaterialTheme.colorScheme.primary
            val activeSecondary = MaterialTheme.colorScheme.secondary
            val activeTertiary = MaterialTheme.colorScheme.tertiary
            val roleAccent = when (category) {
                ToolsCategory.BATTERY_LAB, ToolsCategory.FLASHER -> activePrimary
                ToolsCategory.LOG_CENTER -> activeSecondary
                ToolsCategory.BENCHMARK, ToolsCategory.MEDIA_CODEC -> activeTertiary
            }
            val isPanicBadge = badgeText.contains("PANIC", ignoreCase = true)
            val iconTint = if (isPanicBadge) SemanticDanger else roleAccent
            val badgeTextColor = if (isPanicBadge) SemanticDanger else TextSecondary

            // Left Icon Tile
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(BorderStroke(0.8.dp, iconTint.copy(alpha = 0.24f)), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = com.noir.lynx.core.locale.localizedUiText(category.title),
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Middle Info Column
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                // Title + Subtle Badge Row (weighted so title & badge never collide on narrow 360dp screens)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = category.title,
                        color = TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (badgeText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(7.dp))
                        ) {
                            Text(
                                text = badgeText,
                                color = badgeTextColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                Text(
                    text = category.subtitle,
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

            // Right Chevron
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = com.noir.lynx.core.locale.localizedUiText(category.title),
                tint = TextTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ============================================================
//  CORE PARKING & CPU IDLE (C-STATES) CARD
// ============================================================

