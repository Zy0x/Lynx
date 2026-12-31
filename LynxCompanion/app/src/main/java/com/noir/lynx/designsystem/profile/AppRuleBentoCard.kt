package com.noir.lynx.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors

/**
 * AppRuleBentoCard — Clean M3 card for per-app automation rules.
 * Safe 1-tap cycling never jumps blindly into 'extreme' without warning confirmation.
 */
@Composable
fun AppRuleBentoCard(
    rule: AppProfileRule,
    context: Context,
    viewModel: LynxViewModel,
    onEditRuleClick: (AppProfileRule) -> Unit,
    isMasterServiceOn: Boolean = true,
    isLiveActive: Boolean = false,
    multiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current

    val profKey = rule.targetProfile.lowercase().trim()
    val profDotColor = when (profKey) {
        "extreme" -> sem.danger
        "performance" -> sem.warn
        "powersave" -> sem.safe
        else -> cs.primary
    }

    val profContainerColor = when (profKey) {
        "extreme" -> cs.errorContainer.copy(alpha = 0.45f)
        "performance" -> sem.warn.copy(alpha = 0.14f)
        "powersave" -> sem.safe.copy(alpha = 0.14f)
        else -> cs.primaryContainer.copy(alpha = 0.45f)
    }

    val shortProfName = when (profKey) {
        "extreme" -> "Ekstrem"
        "performance" -> "Performa"
        "powersave" -> "Hemat"
        "balance" -> "Seimbang"
        "dormant" -> "Pasif"
        else -> rule.targetProfile.replaceFirstChar { it.uppercase() }
    }

    val summaryText = remember(rule, isMasterServiceOn) {
        when {
            !rule.enabled -> "Dijeda"
            !isMasterServiceOn -> "Menunggu layanan aktif"
            else -> buildList {
                rule.targetRefreshRate?.takeIf { it > 0 }?.let { add("$it Hz") }
                if (rule.autoFloatingHud) add("HUD")
                rule.gpuBoostLevel?.takeIf { it >= 0 }?.let { add("GPU+$it") }
            }.ifEmpty { listOf("Pengaturan dasar") }.joinToString(" · ")
        }
    }

    val effectiveActive = rule.enabled && isMasterServiceOn
    val targetBg = if (rule.enabled) cs.surfaceContainer else cs.surfaceContainerLow
    val targetBorder = when {
        isLiveActive -> sem.safe.copy(alpha = 0.55f)
        multiSelectMode && isSelected -> cs.primary.copy(alpha = 0.6f)
        rule.enabled -> cs.outlineVariant.copy(alpha = 0.38f)
        else -> cs.outlineVariant.copy(alpha = 0.22f)
    }

    val animatedBg by animateColorAsState(targetBg, animationSpec = tween(150), label = "rule_bg_${rule.packageName}")
    val animatedBorder by animateColorAsState(targetBorder, animationSpec = tween(150), label = "rule_border_${rule.packageName}")

    val onRowClick = remember(rule, multiSelectMode) {
        {
            if (multiSelectMode) onToggleSelect(rule.packageName)
            else onEditRuleClick(rule)
        }
    }
    val onToggle = remember(rule.packageName) {
        { enabled: Boolean ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.toggleAppProfileRule(context, rule.packageName, enabled)
        }
    }

    Surface(
        onClick = onRowClick,
        shape = RoundedCornerShape(16.dp),
        color = animatedBg,
        border = BorderStroke(if (isLiveActive || (multiSelectMode && isSelected)) 1.dp else 0.6.dp, animatedBorder),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (effectiveActive || multiSelectMode) 1f else 0.68f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (multiSelectMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect(rule.packageName) },
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }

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
                            color = cs.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isLiveActive) {
                            Surface(
                                shape = CircleShape,
                                color = sem.safe.copy(alpha = 0.14f),
                                border = BorderStroke(0.6.dp, sem.safe.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "Sedang Aktif",
                                    color = sem.safe,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = summaryText,
                        color = cs.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!multiSelectMode) {
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = rule.enabled,
                        onCheckedChange = onToggle
                    )
                }
            }

            if (!multiSelectMode) {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f), thickness = 0.6.dp)
                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Safe 1-tap profile cycle pill (powersave <-> balance <-> performance; never blind extreme)
                    Surface(
                        onClick = {
                            val nextProfile = when (profKey) {
                                "powersave" -> "balance"
                                "balance" -> "performance"
                                "performance" -> "powersave"
                                else -> "performance"
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.addOrUpdateAppProfileRule(context, rule.copy(targetProfile = nextProfile))
                        },
                        shape = CircleShape,
                        color = if (rule.enabled) profContainerColor else cs.surfaceContainerLowest,
                        border = BorderStroke(0.8.dp, profDotColor.copy(alpha = if (rule.enabled) 0.42f else 0.22f)),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = profDotColor,
                                modifier = Modifier.size(6.5.dp)
                            ) {}
                            Text(
                                text = shortProfName,
                                color = cs.onSurface,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Ganti Profil"),
                                tint = profDotColor,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEditRuleClick(rule)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Transparent,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Ubah",
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Ubah"),
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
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
