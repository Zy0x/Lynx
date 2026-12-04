package com.noir.lynx.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.designsystem.theme.*

/**
 * AppRuleBentoCard — Clean Bento Card for App Automation Rules.
 * Enforces >= 44dp touch targets, standard MD3 Switch, and >= 11sp typography.
 */
@Composable
fun AppRuleBentoCard(
    rule: AppProfileRule,
    context: Context,
    viewModel: LynxViewModel,
    onEditRuleClick: (AppProfileRule) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    val profDotColor = when (rule.targetProfile.lowercase().trim()) {
        "extreme" -> AccentRed
        "performance" -> AccentOrange
        "powersave" -> AccentGreen
        else -> MaterialTheme.colorScheme.primary
    }

    val shortProfName = when (rule.targetProfile.lowercase().trim()) {
        "extreme" -> "Ekstrem"
        "performance" -> "Performa"
        "powersave" -> "Hemat"
        else -> "Seimbang"
    }

    val targetBg = if (rule.enabled) BgHeroSurface else BgCard.copy(alpha = 0.65f)
    val targetBorder = if (rule.enabled) profDotColor.copy(alpha = 0.28f) else BorderSubtle

    val animatedBg by animateColorAsState(targetBg, animationSpec = tween(150), label = "rule_bg_${rule.packageName}")
    val animatedBorder by animateColorAsState(targetBorder, animationSpec = tween(150), label = "rule_border_${rule.packageName}")

    val onRowClick = remember(rule) { { onEditRuleClick(rule) } }
    val onToggle = remember(rule.packageName) {
        { enabled: Boolean ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.toggleAppProfileRule(context, rule.packageName, enabled)
        }
    }

    Surface(
        onClick = onRowClick,
        shape = RoundedCornerShape(14.dp),
        color = animatedBg,
        border = BorderStroke(if (rule.enabled) 0.8.dp else 0.5.dp, animatedBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Upper Row: App Icon + Name & Package + Master Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconImage(
                    packageName = rule.packageName,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )

                Spacer(Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = rule.appName,
                            color = if (rule.enabled) TextPrimary else TextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (rule.isGame) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = AccentOrangeDim,
                                border = BorderStroke(0.5.dp, AccentOrange.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "GAME",
                                    color = AccentOrange,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = rule.packageName,
                        color = TextTertiary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(8.dp))

                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BgDeepOled,
                        checkedTrackColor = profDotColor,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = BgElevated,
                        uncheckedBorderColor = BorderGlass
                    )
                )
            }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = BorderSubtle, thickness = 0.6.dp)
            Spacer(Modifier.height(6.dp))

            // Lower Row: 1-Tap Quick Profile Cycle Pill + Details + Separated Edit Action (>= 44dp targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = {
                        val nextProfile = when (rule.targetProfile.lowercase().trim()) {
                            "powersave" -> "balance"
                            "balance" -> "performance"
                            "performance" -> "extreme"
                            "extreme" -> "powersave"
                            else -> "performance"
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val updated = rule.copy(targetProfile = nextProfile)
                        viewModel.addOrUpdateAppProfileRule(context, updated)
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, profDotColor.copy(alpha = if (rule.enabled) 0.45f else 0.25f)),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = profDotColor,
                            modifier = Modifier.size(6.dp)
                        ) {}
                        Text(
                            text = shortProfName,
                            color = if (rule.enabled) TextPrimary else TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Ganti Profil"),
                            tint = profDotColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (rule.targetRefreshRate != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.5.dp, BorderSubtle)
                        ) {
                            Text(
                                text = "${rule.targetRefreshRate}Hz",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (rule.autoFloatingHud) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AccentCyanDim,
                            border = BorderStroke(0.5.dp, AccentCyan.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "ENGINE",
                                color = AccentCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEditRuleClick(rule)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Ubah",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Ubah"),
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * AppRuleEmbeddedRow — Backward-compatible row adapter delegating to AppRuleBentoCard.
 */
@Composable
fun AppRuleEmbeddedRow(
    rule: AppProfileRule,
    context: Context,
    viewModel: LynxViewModel,
    onEditRuleClick: (AppProfileRule) -> Unit
) {
    AppRuleBentoCard(
        rule = rule,
        context = context,
        viewModel = viewModel,
        onEditRuleClick = onEditRuleClick
    )
}
