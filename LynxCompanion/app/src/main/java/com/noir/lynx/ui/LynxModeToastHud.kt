package com.noir.lynx.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.ModeToastData
import com.noir.lynx.data.ToastType
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.TextPrimary

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.noir.lynx.designsystem.theme.TextSecondary

@Composable
internal fun resolveToastAccent(toastData: ModeToastData): Color {
    val semantic = LocalLynxSemanticColors.current
    return when (toastData.type) {
        ToastType.ERROR -> semantic.danger
        ToastType.WARNING -> semantic.warn
        ToastType.SUCCESS -> semantic.safe
        ToastType.PRESET -> MaterialTheme.colorScheme.secondary
        ToastType.MODE -> when (toastData.modeId.lowercase().trim()) {
            "extreme" -> semantic.danger
            "performance" -> semantic.warn
            "powersave" -> semantic.safe
            "auto" -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.primary
        }
        ToastType.INFO -> MaterialTheme.colorScheme.primary
    }
}

@Composable
fun LynxModeToastHud(
    toastData: ModeToastData?,
    feedbackStyle: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isModeToast = toastData?.type == ToastType.MODE

    // ── Dispatch System Toast reliably when feedbackStyle is "system_toast" ──
    LaunchedEffect(toastData?.timestamp) {
        if (toastData != null && feedbackStyle == "system_toast") {
            val cleanText = com.noir.lynx.data.ModeFeedbackCatalog.formatSystemToastText(toastData) {
                com.noir.lynx.core.locale.localizeUiText(context, it)
            }
            android.widget.Toast.makeText(context, cleanText, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ── Determine visual Compose HUD visibility ──
    // If feedbackStyle == "system_toast", visual Compose HUD is suppressed (OS Toast handles it).
    // Non-mode toasts (ACTION, ERROR, SUCCESS, INFO) are ALWAYS visible in HUD unless system_toast is active.
    val isVisible = toastData != null && when {
        feedbackStyle == "system_toast" -> false
        !isModeToast -> true
        feedbackStyle == "jewel_top" || feedbackStyle == "jewel_bottom" || feedbackStyle == "header_morph" -> true
        else -> false // status_bar, disabled
    }

    val isBottom = feedbackStyle == "jewel_bottom"

    Box(
        modifier = modifier
            .fillMaxSize()
            .displayCutoutPadding()
            .then(
                if (isBottom) {
                    Modifier
                        .navigationBarsPadding()
                        .padding(bottom = 96.dp)
                } else {
                    Modifier
                        .statusBarsPadding()
                        .padding(top = 4.dp)
                }
            ),
        contentAlignment = if (isBottom) Alignment.BottomCenter else Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = if (isBottom) {
                slideInVertically(
                    initialOffsetY = { it / 2 },
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 400f)
                ) + fadeIn(animationSpec = tween(150))
            } else {
                slideInVertically(
                    initialOffsetY = { -it },
                    animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f)
                ) + fadeIn(animationSpec = tween(140))
            },
            exit = if (isBottom) {
                slideOutVertically(
                    targetOffsetY = { it / 2 },
                    animationSpec = tween(150)
                ) + fadeOut(animationSpec = tween(120))
            } else {
                slideOutVertically(
                    targetOffsetY = { -it },
                    animationSpec = tween(160)
                ) + fadeOut(animationSpec = tween(120))
            }
        ) {
            if (toastData != null) {
                JewelToastPill(toastData = toastData, onDismiss = onDismiss, isCompactMini = isBottom)
            }
        }
    }
}

/**
 * JewelToastPill — Adaptive Cyberpunk Jewel Island (Auto-morphing Compact Capsule & Expanded Glass Card).
 */
@Composable
internal fun JewelToastPill(
    toastData: ModeToastData,
    onDismiss: () -> Unit,
    isCompactMini: Boolean
) {
    val targetAccent = resolveToastAccent(toastData)
    val accentColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(220),
        label = "ToastAccentColor"
    )

    // Reserve 2-row expanded layout strictly for multi-line or genuinely long alerts
    val isExpandedAlert = toastData.modeLabel.contains("\n") || toastData.modeLabel.length > 72
    val pillShape = if (isExpandedAlert) RoundedCornerShape(18.dp) else RoundedCornerShape(22.dp)

    Surface(
        shape = pillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.9.dp, accentColor.copy(alpha = 0.48f)),
        shadowElevation = 6.dp,
        modifier = Modifier
            .animateContentSize(animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f))
            .defaultMinSize(minHeight = if (isCompactMini) 34.dp else 38.dp)
            .widthIn(min = if (isExpandedAlert) 240.dp else 140.dp, max = 336.dp)
            .clip(pillShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        AnimatedContent(
            targetState = toastData,
            transitionSpec = {
                (fadeIn(animationSpec = tween(160)) + scaleIn(initialScale = 0.94f, animationSpec = tween(160)))
                    .togetherWith(fadeOut(animationSpec = tween(120)) + scaleOut(targetScale = 0.94f, animationSpec = tween(120)))
            },
            label = "JewelToastContentTransition"
        ) { currentToast ->
            val currentContext = LocalContext.current
            val currentAccent = resolveToastAccent(currentToast)
            val currentIcon = resolveToastIcon(currentToast)
            val rawTag = when {
                currentToast.statusTag.isNotBlank() -> currentToast.statusTag
                currentToast.type == ToastType.ERROR -> "Gagal"
                currentToast.type == ToastType.WARNING -> "Peringatan"
                currentToast.type == ToastType.SUCCESS -> "Sukses"
                currentToast.type == ToastType.PRESET -> "Preset"
                else -> "Aktif"
            }
            val currentTag = com.noir.lynx.core.locale.localizeUiText(
                currentContext,
                com.noir.lynx.data.ModeFeedbackCatalog.formatTagLabel(rawTag)
            )
            val isModeToast = currentToast.type == ToastType.MODE
            val itemIsExpanded = currentToast.modeLabel.contains("\n") || currentToast.modeLabel.length > 72
            val showInlineClose = !isModeToast && currentToast.modeLabel.length > 44

            if (itemIsExpanded) {
                // === EXPANDED ALERT (MULTI-LINE / > 72 CHARS) ===
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = currentAccent.copy(alpha = 0.16f),
                            modifier = Modifier.size(22.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = currentIcon,
                                    contentDescription = null,
                                    tint = currentAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = currentAccent.copy(alpha = 0.14f),
                            border = BorderStroke(0.6.dp, currentAccent.copy(alpha = 0.38f))
                        ) {
                            Text(
                                text = currentTag,
                                color = currentAccent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Tutup"),
                                tint = TextSecondary.copy(alpha = 0.72f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = currentToast.modeLabel,
                        color = TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.5.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                // === BALANCED WRAP-CONTENT PILL (1–2 LINES) ===
                Row(
                    modifier = Modifier.padding(
                        start = 7.dp,
                        end = when {
                            isModeToast -> 7.dp
                            showInlineClose -> 8.dp
                            else -> 12.dp
                        },
                        top = if (isCompactMini) 5.dp else 6.dp,
                        bottom = if (isCompactMini) 5.dp else 6.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = currentAccent.copy(alpha = 0.16f),
                        border = BorderStroke(0.6.dp, currentAccent.copy(alpha = 0.34f)),
                        modifier = Modifier.size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = currentIcon,
                                contentDescription = null,
                                tint = currentAccent,
                                modifier = Modifier.size(13.5.dp)
                            )
                        }
                    }

                    if (isModeToast) {
                        Text(
                            text = currentToast.modeLabel,
                            color = TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Surface(
                            shape = CircleShape,
                            color = currentAccent.copy(alpha = 0.15f),
                            border = BorderStroke(0.6.dp, currentAccent.copy(alpha = 0.36f))
                        ) {
                            Text(
                                text = currentTag,
                                color = currentAccent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Text(
                            text = currentToast.modeLabel,
                            color = TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 16.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        if (showInlineClose) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onDismiss),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = com.noir.lynx.core.locale.localizedUiText("Tutup"),
                                    tint = TextSecondary.copy(alpha = 0.72f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Formats toast content via shared ModeFeedbackCatalog cleanly without emoji clutter. */
internal fun formatCleanSystemToast(toast: ModeToastData): String =
    com.noir.lynx.data.ModeFeedbackCatalog.formatSystemToastText(toast)

internal fun resolveToastIcon(toast: ModeToastData): ImageVector = when {
    toast.iconType.isNotBlank() -> when (toast.iconType.lowercase()) {
        "check", "success" -> Icons.Default.CheckCircle
        "error", "gagal" -> Icons.Default.ErrorOutline
        "warning", "alert" -> Icons.Default.Warning
        "info" -> Icons.Default.Info
        "cpu" -> Icons.Default.Speed
        "gpu" -> Icons.Default.SportsEsports
        "ram", "memory" -> Icons.Default.DeleteSweep
        "battery", "charging" -> Icons.Default.BatteryChargingFull
        "network", "wifi" -> Icons.Default.Wifi
        "thermal" -> Icons.Default.Thermostat
        else -> Icons.Default.CheckCircle
    }
    toast.type == ToastType.ERROR -> Icons.Default.ErrorOutline
    toast.type == ToastType.WARNING -> Icons.Default.Warning
    toast.type == ToastType.SUCCESS -> Icons.Default.CheckCircle
    toast.modeId.equals("powersave", ignoreCase = true) -> Icons.Default.BatteryChargingFull
    toast.modeId.equals("balance", ignoreCase = true) -> Icons.Default.Tune
    toast.modeId.equals("performance", ignoreCase = true) -> Icons.Default.Speed
    toast.modeId.equals("extreme", ignoreCase = true) -> Icons.Default.LocalFireDepartment
    else -> Icons.Default.CheckCircle
}
