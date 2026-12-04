package com.noir.lynx.designsystem.controls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.designsystem.theme.AccentCyan
import com.noir.lynx.designsystem.theme.BgDeepOled
import com.noir.lynx.designsystem.theme.BgElevated
import com.noir.lynx.designsystem.theme.BorderSubtle
import com.noir.lynx.designsystem.theme.TextPrimary
import com.noir.lynx.designsystem.theme.TextSecondary
import com.noir.lynx.designsystem.theme.TextTertiary

/**
 * LynxSwitch — Luxury Toggle Row with debounced interaction guard and optional education info sheet trigger.
 */
@Composable
fun LynxSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subLabel: String? = null,
    enabled: Boolean = true,
    onInfoClick: (() -> Unit)? = null,
    optimistic: Boolean = true,
) {
    var localChecked by remember(checked) { mutableStateOf(checked) }
    var lastInteractionTime by remember { mutableLongStateOf(0L) }
    var lastClickTime by remember { mutableLongStateOf(0L) }

    // Synchronize incoming external changes once caller state updates
    LaunchedEffect(checked) {
        val now = System.currentTimeMillis()
        if (checked == localChecked) {
            lastInteractionTime = 0L
        } else if (!optimistic || (now - lastInteractionTime > 300L)) {
            localChecked = checked
        }
    }

    // Safety fallback: if optimistic toggle hasn't been confirmed by caller within 2s, resync with caller
    if (optimistic) {
        LaunchedEffect(localChecked) {
            if (localChecked != checked) {
                delay(2000L)
                localChecked = checked
            }
        }
    }

    val displayChecked = if (optimistic) localChecked else checked

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) {
                val now = System.currentTimeMillis()
                if (now - lastClickTime >= 150L) {
                    lastClickTime = now
                    lastInteractionTime = now
                    val next = !displayChecked
                    if (optimistic) {
                        localChecked = next
                    }
                    onCheckedChange(next)
                }
            }
            .padding(vertical = 8.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) TextPrimary else TextTertiary,
            )
            if (subLabel != null) {
                Text(
                    text = subLabel,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (onInfoClick != null) {
            IconButton(
                onClick = onInfoClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.full_info_guide),
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Switch(
            checked = displayChecked,
            onCheckedChange = { newChecked ->
                val now = System.currentTimeMillis()
                if (now - lastClickTime >= 150L) {
                    lastClickTime = now
                    lastInteractionTime = now
                    if (optimistic) {
                        localChecked = newChecked
                    }
                    onCheckedChange(newChecked)
                }
            },
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = BgElevated,
                uncheckedBorderColor = BorderSubtle,
            ),
        )
    }
}
