package com.noir.lynx.feature.hud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.TrafficStats
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import com.noir.lynx.R
import com.noir.lynx.feature.hud.addins.*
import com.noir.lynx.feature.hud.combo.ExecutionMode
import com.noir.lynx.feature.hud.combo.MacroCombo
import com.noir.lynx.feature.hud.combo.TouchShareParser
import com.noir.lynx.core.locale.LynxText as Text
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun HudGlowControls() {
    val runtime = HudGamingAddins.current ?: return
    val enabled by runtime.glow.collectAsState()
    val color by runtime.color.collectAsState()
    val customHex by runtime.glowCustomHex.collectAsState()
    val connected by runtime.listenerConnected.collectAsState()
    val style by runtime.glowStyle.collectAsState()
    val hasCustomHex = remember(customHex) { isValidGlowHex(customHex) }
    val glowInfo = buildString {
        append(hudString(R.string.hud_glow_description))
        append("\n\n")
        append(hudString(R.string.hud_glow_info_bullets))
    }

    AddinToggle(
        label = hudString(R.string.hud_glow_toggle),
        checked = enabled,
        info = glowInfo,
        onChange = runtime::setGlow
    )
    if (!connected) {
        HudAction(hudString(R.string.hud_glow_grant), onClick = runtime::openNotificationAccess, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("sidebar" to "Sidebar", "dual" to "Dual", "full" to "Full", "notch" to "Notch").forEach { (id, label) ->
            FilterChip(
                selected = style == id,
                onClick = { runtime.setGlowStyle(id) },
                label = { Text(label, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = HudElevated,
                    labelColor = HudMuted,
                    selectedContainerColor = HudBlueBadge.copy(alpha = .3f),
                    selectedLabelColor = Color.White
                ),
                border = BorderStroke(1.dp, if (style == id) HudBlue else HudBorder),
                modifier = Modifier.heightIn(min = 44.dp)
            )
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (hasCustomHex) {
            val normalized = "#${customHex.trim().removePrefix("#").uppercase()}"
            FilterChip(
                selected = true,
                onClick = {},
                label = { Text(normalized, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = HudElevated,
                    labelColor = HudMuted,
                    selectedContainerColor = HudBlueBadge.copy(alpha = .3f),
                    selectedLabelColor = Color.White
                ),
                border = BorderStroke(1.dp, HudBlue),
                modifier = Modifier.heightIn(min = 44.dp)
            )
        }
        listOf(
            "Cyan", "Blue", "Amber", "Emerald", "Violet", "Crimson"
        ).forEachIndexed { index, label ->
            val selected = !hasCustomHex && color == index
            FilterChip(
                selected = selected,
                onClick = { runtime.setColor(index) },
                label = { Text(label, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = HudElevated,
                    labelColor = HudMuted,
                    selectedContainerColor = HudBlueBadge.copy(alpha = .3f),
                    selectedLabelColor = Color.White
                ),
                border = BorderStroke(1.dp, if (selected) HudBlue else HudBorder),
                modifier = Modifier.heightIn(min = 44.dp)
            )
        }
    }
    HudAction(hudString(R.string.hud_glow_preview), onClick = { runtime.previewGlow() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
}
