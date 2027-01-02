package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.data.*
import org.json.JSONArray
import java.util.Locale
import kotlin.math.roundToInt

private val UNLOCKER_PRESET_SHORT_LABELS: Map<String, String> = mapOf(
    "rog8" to "ROG 8 Pro",
    "rog9" to "ROG 9 Pro",
    "redmagic9" to "RedMagic 9",
    "redmagic10" to "RedMagic 10",
    "s24u" to "S24 Ultra",
    "s25u" to "S25 Ultra",
    "xiaomi14" to "Xiaomi 14",
    "xiaomi15" to "Xiaomi 15",
    "iqoo12" to "iQOO 12",
    "iqoo13" to "iQOO 13",
    "oneplus12" to "OnePlus 12",
    "k70ultra" to "K70 Ultra",
    "x100pro" to "X100 Pro",
    "x200pro" to "X200 Pro"
)

/**
 * Pure parser for `per_app_graphics.json` returning a concise Game Unlocker badge for [pkg],
 * e.g. `"Spoof · S24 Ultra"`, `"FPS Overlay 120"`, `"Render 0.85×"`, or `null` if untouched/disabled/malformed.
 */
internal fun parseGameUnlockerSummaryForPackage(
    perAppJson: String?,
    pkg: String,
    masterEnabled: Boolean = true
): String? {
    if (!masterEnabled || perAppJson.isNullOrBlank() || pkg.isBlank()) return null
    return runCatching {
        val array = JSONArray(perAppJson)
        var target: org.json.JSONObject? = null
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optString("packageName").equals(pkg, ignoreCase = true)) {
                target = obj
                break
            }
        }
        val obj = target ?: return@runCatching null
        val preset = if (obj.isNull("fpsUnlockPreset")) "none"
        else obj.optString("fpsUnlockPreset", "none").trim().lowercase(Locale.ROOT)
        val customModel = if (obj.isNull("customModel")) ""
        else obj.optString("customModel", "").trim()
        val overlayFps = obj.optInt("unlockOverlayFps", 0)
        val downscale = if (obj.isNull("unlockDownscaleFactor")) "off"
        else obj.optString("unlockDownscaleFactor", "off").trim()

        val parts = ArrayList<String>(3)
        if (preset == "custom") {
            parts.add("Spoof · ${customModel.ifBlank { "Custom" }}")
        } else if (preset.isNotEmpty() && preset != "none" && preset != "null") {
            val shortLabel = UNLOCKER_PRESET_SHORT_LABELS[preset] ?: preset.uppercase(Locale.ROOT)
            parts.add("Spoof · $shortLabel")
        }
        if (overlayFps > 0) {
            parts.add("FPS Overlay $overlayFps")
        }
        val scaleVal = downscale.toDoubleOrNull()
        if (scaleVal != null && scaleVal.isFinite() && scaleVal > 0.0 && scaleVal < 1.0) {
            parts.add("Render ${downscale}×")
        }
        if (parts.isEmpty()) null else parts.joinToString(" · ")
    }.getOrNull()
}

/** Keep the launch page short; detailed readings and configuration have their own destinations. */
@Composable
internal fun HudSummaryContent(
    snapshot: HudSnapshot,
    action: HudActionState,
    onProfile: (String) -> Unit,
    onDetails: () -> Unit,
    unlockerSummary: String? = null,
    quickAccess: @Composable () -> Unit
) {
    HudGameReadings(snapshot, unlockerSummary, onDetails)
    Spacer(Modifier.height(2.dp))
    HudSummaryProfileCards(snapshot.profile, action.busy, onProfile)
    Text(hudString(R.string.hud_quick_actions), fontSize = 11.sp, fontWeight = FontWeight.Medium, color = HudMuted)
    quickAccess()
}

internal fun normalizeProfile(profile: String?): String = when (profile?.lowercase()?.trim()) {
    "powersave", "power_save", "battery", "hemat" -> "powersave"
    "performance", "perf", "game", "kinerja" -> "performance"
    "extreme", "ekstrem" -> "extreme"
    "auto", "smart_ai", "smart-ai", "otomatis" -> "auto"
    "balance", "balanced", "seimbang", "normal", "dormant", null, "" -> "balance"
    else -> "balance"
}

/** Distinct, vivid color identity for each profile mode to ensure interactive visual clarity. */
internal fun hudProfileColor(profile: String?): Color = when (normalizeProfile(profile)) {
    "powersave" -> Color(0xFF00E676)   // Vibrant Emerald Green (Battery saving & efficiency)
    "balance" -> Color(0xFF38BDF8)     // Electric Azure Blue (Smooth daily balance)
    "performance" -> Color(0xFFFB923C) // Gaming Sunset Orange (High responsiveness & gaming)
    "extreme" -> Color(0xFFFF4D4D)     // Neon Crimson Red (Uncapped maximum hardware boost)
    "auto" -> Color(0xFF00F5A0)        // Luminous Cyber Mint (Adaptive Smart AI)
    else -> Color(0xFF38BDF8)
}

@Composable
internal fun HudSummaryProfileCards(
    current: String?,
    busy: Boolean,
    onProfile: (String) -> Unit
) {
    var confirmExtreme by rememberSaveable { mutableStateOf(false) }
    var selectedPending by remember { mutableStateOf<String?>(null) }

    data class ProfileCardItem(
        val key: String,
        val labelRes: Int,
        val icon: ImageVector,
        val accentColor: Color
    )

    val items = listOf(
        ProfileCardItem("powersave", R.string.hud_save, Icons.Default.BatteryChargingFull, hudProfileColor("powersave")),
        ProfileCardItem("balance", R.string.hud_balanced, Icons.Default.Tune, hudProfileColor("balance")),
        ProfileCardItem("performance", R.string.hud_performance, Icons.Default.Speed, hudProfileColor("performance")),
        ProfileCardItem("extreme", R.string.hud_extreme, Icons.Default.LocalFireDepartment, hudProfileColor("extreme"))
    )

    val activeKey = selectedPending ?: normalizeProfile(current)
    LaunchedEffect(current) {
        selectedPending = null
    }

    val isAutoActive = activeKey == "auto"
    val activeItem = items.find { it.key == activeKey }
    val activeAccent = hudProfileColor(activeKey)
    val activeLabelRes = activeItem?.labelRes ?: hudProfileLabel(activeKey)
    val animatedPillColor by animateColorAsState(
        targetValue = activeAccent,
        animationSpec = tween(durationMillis = 200),
        label = "hud_profile_pill_color"
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = hudString(R.string.hud_profile),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = HudMuted
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = animatedPillColor.copy(alpha = 0.16f),
                    border = BorderStroke(0.8.dp, animatedPillColor.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = hudString(activeLabelRes),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = animatedPillColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                    )
                }
            }
            if (busy) {
                Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = hudString(R.string.hud_applying),
                        fontSize = 11.sp,
                        color = animatedPillColor
                    )
                }
            } else {
                val autoAccent = hudProfileColor("auto")
                Surface(
                    onClick = {
                        selectedPending = "auto"
                        onProfile("auto")
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Transparent,
                    modifier = Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isAutoActive) autoAccent.copy(alpha = 0.20f) else HudCard,
                            border = BorderStroke(
                                width = if (isAutoActive) 1.dp else 0.8.dp,
                                color = if (isAutoActive) autoAccent.copy(alpha = 0.72f) else HudBorder
                            )
                        ) {
                            Text(
                                text = "Auto",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isAutoActive) autoAccent else HudMuted,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp)
                            )
                        }
                    }
                }
            }
        }

        // Direct 2x2 Grid of tactile profile cards (Hemat, Seimbang, Kinerja, Ekstrem)
        items.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEach { item ->
                    val isSelected = activeKey == item.key
                    val targetBorderColor = if (isSelected) item.accentColor.copy(alpha = 0.78f) else HudBorder
                    val targetBgColor = if (isSelected) item.accentColor.copy(alpha = 0.18f) else HudCard
                    val targetIconTint = if (isSelected) item.accentColor else HudMuted
                    val animatedBorderColor by animateColorAsState(targetBorderColor, tween(180), label = "card_border_${item.key}")
                    val animatedBgColor by animateColorAsState(targetBgColor, tween(180), label = "card_bg_${item.key}")
                    val animatedIconTint by animateColorAsState(targetIconTint, tween(180), label = "card_icon_${item.key}")

                    Surface(
                        onClick = {
                            if (!busy) {
                                if (item.key == "extreme" && activeKey != "extreme") {
                                    confirmExtreme = true
                                } else {
                                    selectedPending = item.key
                                    onProfile(item.key)
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = animatedBgColor,
                        border = BorderStroke(if (isSelected) 1.2.dp else 1.dp, animatedBorderColor)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = animatedIconTint,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = hudString(item.labelRes),
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) Color.White else HudMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (confirmExtreme) {
            val extremeColor = hudProfileColor("extreme")
            Surface(
                color = HudElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, extremeColor.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = hudString(R.string.hud_extreme_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = extremeColor
                    )
                    Text(
                        text = hudString(R.string.hud_extreme_warning),
                        fontSize = 11.5.sp,
                        color = HudMuted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudAction(
                            label = hudString(R.string.hud_cancel),
                            enabled = !busy,
                            onClick = { confirmExtreme = false },
                            modifier = Modifier.weight(1f)
                        )
                        HudAction(
                            label = hudString(R.string.hud_confirm),
                            enabled = !busy,
                            onClick = {
                                confirmExtreme = false
                                selectedPending = "extreme"
                                onProfile("extreme")
                            },
                            modifier = Modifier.weight(1f),
                            isDanger = true
                        )
                    }
                }
            }
        }
    }
}

internal fun formatAvgFps(reading: HudReading): String {
    val ms = reading.value
    if (reading.status != "valid" || ms == null || ms <= 0.0) return "Avg —"
    val fps = 1000.0 / ms
    if (fps < 1.0 || fps > 360.0) return "Avg —"
    return if (fps >= 100.0) "Avg ${fps.roundToInt()}" else String.format(Locale.US, "Avg %.1f", fps)
}

internal fun formatCpuFreqClusters(snapshot: HudSnapshot): String {
    val validClocks = snapshot.policies.mapNotNull { (_, clock) ->
        if (clock.status == "valid" && clock.value != null && clock.value > 0.0) {
            clock.value / 1000.0 // MHz -> GHz
        } else null
    }
    return when {
        validClocks.size >= 3 -> {
            validClocks.joinToString("/") { String.format(Locale.US, "%.1f", it) } + "G"
        }
        validClocks.size == 2 -> {
            validClocks.joinToString(" · ") { String.format(Locale.US, "%.1f", it) } + " GHz"
        }
        validClocks.size == 1 -> {
            String.format(Locale.US, "%.1f GHz", validClocks[0])
        }
        else -> {
            val peak = snapshot[HudMetric.CPU_CLOCK]
            if (peak.status == "valid" && peak.value != null && peak.value > 0.0) {
                String.format(Locale.US, "%.1f GHz", peak.value / 1000.0)
            } else "Freq —"
        }
    }
}

internal fun formatGpuFreq(reading: HudReading): String {
    if (reading.status != "valid" || reading.value == null || reading.value <= 0.0) {
        return "Clock —"
    }
    return "${reading.value.roundToInt()} MHz"
}

@Composable
private fun HudGameReadings(
    snapshot: HudSnapshot,
    unlockerSummary: String? = null,
    onDetails: () -> Unit
) {
    Surface(
        onClick = onDetails,
        color = HudElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, HudBorder),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        val metrics = listOf(HudMetric.FPS, HudMetric.CPU_LOAD, HudMetric.GPU_LOAD)
        val labels = listOf(hudString(R.string.hud_fps_unit), hudString(R.string.hud_cpu), hudString(R.string.hud_gpu))
        val values = metrics.map { metric ->
            snapshot[metric].let {
                if (it.status == "valid") it.text() + if (metric == HudMetric.FPS) "" else " %" else "—"
            }
        }
        val hzReading = snapshot[HudMetric.DISPLAY_HZ]
        val avgFpsText = remember(snapshot[HudMetric.FRAME_AVERAGE]) {
            formatAvgFps(snapshot[HudMetric.FRAME_AVERAGE])
        }
        val cpuFreqText = remember(snapshot.policies, snapshot[HudMetric.CPU_CLOCK]) {
            formatCpuFreqClusters(snapshot)
        }
        val gpuFreqText = remember(snapshot[HudMetric.GPU_CLOCK]) {
            formatGpuFreq(snapshot[HudMetric.GPU_CLOCK])
        }
        val sublines = listOf(avgFpsText, cpuFreqText, gpuFreqText)
        val widths = values.map { hudLabelWidth(listOf(it), 20, numeric = true) + 8f }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top context strip: live Hz pill + optional Game Unlocker badge + Detail hint
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (hzReading.status == "valid") {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = HudCyan.copy(alpha = 0.14f),
                            border = BorderStroke(0.7.dp, HudCyan.copy(alpha = 0.42f))
                        ) {
                            Text(
                                text = "${hzReading.text()} Hz",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = HudCyan,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                maxLines = 1
                            )
                        }
                    }
                    if (!unlockerSummary.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = HudPurple.copy(alpha = 0.16f),
                            border = BorderStroke(0.7.dp, HudPurple.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = unlockerSummary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = HudPurple,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Detail ➔",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = HudMuted,
                    maxLines = 1
                )
            }

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cell: @Composable (Int, Modifier) -> Unit = { index, modifier ->
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = labels[index],
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = HudMuted,
                            maxLines = 1
                        )
                        Text(
                            text = values[index],
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = if (index == 0) HudCyan else Color.White,
                            maxLines = 1
                        )
                        Text(
                            text = sublines[index],
                            fontSize = 9.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = when (index) {
                                0 -> HudCyan.copy(alpha = 0.85f)
                                1 -> Color(0xFF90CAF9)
                                else -> Color(0xFF80DEEA)
                            },
                            maxLines = 1
                        )
                    }
                }
                if (widths.all { it <= (maxWidth.value - 16f) / 3f }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        metrics.indices.forEach { cell(it, Modifier.weight(1f)) }
                    }
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    metrics.indices.forEach { cell(it, Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}

internal fun hudProfileLabel(profile: String?): Int = when (normalizeProfile(profile)) {
    "powersave" -> R.string.hud_save
    "balance" -> R.string.hud_balanced
    "performance" -> R.string.hud_performance
    "extreme" -> R.string.hud_extreme
    "auto" -> R.string.profile_auto
    else -> R.string.hud_balanced
}
