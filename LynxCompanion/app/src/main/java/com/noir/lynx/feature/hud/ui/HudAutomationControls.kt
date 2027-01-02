package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaProfileData
import com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
import com.noir.lynx.feature.hud.autoskip.GenshinSkipRunner
import com.noir.lynx.feature.hud.autoskip.VisionPackStore
import com.noir.lynx.feature.hud.data.HudPreferences

/** Controls the existing guarded runner without changing its timing or foreground rules. */
@Composable
internal fun HudAutomationControls(
    showOptions: Boolean,
    prefs: HudPreferences,
    busy: Boolean,
    isSkipping: Boolean,
    isPaused: Boolean,
    isTappingLive: Boolean = false,
    autoSkipMode: GenshinSkipRunner.SkipMode = GenshinSkipRunner.SkipMode.PAUSED,
    onSetAutoSkipMode: (GenshinSkipRunner.SkipMode) -> Unit = {},
    onEnabled: (Boolean) -> Unit,
    onSpeed: (Long) -> Unit,
    onChoice: (Boolean) -> Unit,
    onChoiceRank: (Int) -> Unit = {},
    onAutoPickup: (Boolean) -> Unit = {},
    onAutoPickupCollectAll: (Boolean) -> Unit = {},
    onAutoPickupTouchYield: (Boolean) -> Unit = {},
    onAutoPickupPauseWithOverlay: (Boolean) -> Unit = {},
    foregroundPkg: String = "",
    onStartBetaRecord: () -> Unit = {},
    onClearBetaRecord: () -> Unit = {},
    dryRunResult: String? = null,
    onDryRunVisionPack: () -> Unit = {},
    embedded: Boolean = false
) {
    val context = LocalContext.current
    val isBetaGame = foregroundPkg.isNotBlank() && !GameSkipProfileRegistry.isGenshinVision(foregroundPkg)
    val installedPack = remember(isBetaGame, foregroundPkg, prefs.autoSkipVisionPacksRev) {
        if (isBetaGame) VisionPackStore.findForPackage(context, foregroundPkg) else null
    }
    val betaProfile = remember(isBetaGame, foregroundPkg, prefs.autoSkipBetaProfilesJson) {
        if (isBetaGame) AutoSkipBetaCodec.readProfileForPackage(prefs.autoSkipBetaProfilesJson, foregroundPkg)
        else AutoSkipBetaProfileData()
    }
    val autoSkipInfo = when {
        installedPack != null ->
            "Vision Pack deklaratif (${installedPack.pack.name} v${installedPack.pack.version}): memakai ${installedPack.pack.rules.size} aturan & ${installedPack.pack.excludeWhen.size} guard anti salah ketuk."
        isBetaGame ->
            "Profil BETA: rekam ketukan & potongan gambar tombol langsung di atas layar game, lalu jalankan kembali dengan pencocokan area kecil."
        else -> hudString(R.string.hud_autoskip_desc)
    }
    val body: @Composable ColumnScope.() -> Unit = body@{
        if (isBetaGame && installedPack != null) {
            val pack = installedPack.pack
            if (!showOptions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (pack.draft) Color(0xFF5F4100) else Color(0xFF00522B),
                        border = BorderStroke(
                            0.7.dp,
                            if (pack.draft) Color(0xFFF9BD48).copy(alpha = 0.5f) else Color(0xFF7DDA9B).copy(alpha = 0.5f)
                        )
                    ) {
                        Text(
                            text = if (pack.draft) "VISION PACK · DRAFT" else "VISION PACK",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (pack.draft) Color(0xFFFFDEAA) else Color(0xFF99F7B5),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${pack.rules.size} rule · ${pack.excludeWhen.size} guard",
                        fontSize = 10.5.sp,
                        color = HudMuted,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(hudString(R.string.hud_skip_dialog), fontSize = 12.sp, color = Color.White)
                        Text(
                            hudString(
                                when {
                                    !prefs.autoSkipEnabled -> R.string.hud_skip_off
                                    isPaused -> R.string.hud_autoskip_pill_paused
                                    isTappingLive -> R.string.hud_autoskip_pill_active
                                    else -> R.string.hud_skip_ready
                                }
                            ),
                            fontSize = 11.sp,
                            color = if (isPaused) HudOrange else if (prefs.autoSkipEnabled) HudCyan else HudMuted
                        )
                    }
                    Switch(
                        checked = prefs.autoSkipEnabled,
                        onCheckedChange = onEnabled,
                        enabled = !busy,
                        colors = SwitchDefaults.colors(checkedTrackColor = HudBlueBadge, checkedThumbColor = Color.White)
                    )
                }
                if (prefs.autoSkipEnabled) {
                    val modes = listOf(GenshinSkipRunner.SkipMode.PAUSED, GenshinSkipRunner.SkipMode.AUTO)
                    val modeLabels = listOf(hudString(R.string.hud_autoskip_pill_paused), "Auto")
                    HudAdaptiveGrid(modeLabels, maximum = 2) { i ->
                        HudChoice(
                            label = modeLabels[i],
                            selected = autoSkipMode == modes[i],
                            onClick = { onSetAutoSkipMode(modes[i]) },
                            modifier = Modifier.weight(1f),
                            enabled = !busy
                        )
                    }
                }
                if (!dryRunResult.isNullOrBlank()) {
                    val isMatched = dryRunResult.startsWith("Cocok:")
                    val isBlocked = dryRunResult.startsWith("Diblokir")
                    val accent = when {
                        isMatched -> Color(0xFF7DDA9B)
                        isBlocked -> Color(0xFFF9BD48)
                        else -> HudCyan
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = accent.copy(alpha = 0.12f),
                        border = BorderStroke(0.7.dp, accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = dryRunResult,
                            fontSize = 10.8.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Surface(
                    onClick = onDryRunVisionPack,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF2B2930),
                    border = BorderStroke(0.8.dp, HudCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Text(
                            text = "Uji Dry-Run (Tanpa Tap)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = HudCyan
                        )
                    }
                }
            } else {
                Text(
                    text = "${pack.name} v${pack.version} oleh ${pack.author} (${pack.coordinateMode.wireName}).",
                    fontSize = 11.5.sp,
                    color = HudMuted
                )
                Text(
                    text = "Kelola atau hapus add-on rule ini di aplikasi Lynx → Ekstensi Game → Auto-Skip.",
                    fontSize = 11.sp,
                    color = HudCyan
                )
            }
            return@body
        }
        if (isBetaGame) {
            val stepCount = betaProfile.steps.size
            val statusSub = when {
                stepCount == 0 -> "Belum direkam · tekan Rekam di Game saat dialog tampil"
                betaProfile.matchPatch -> "$stepCount langkah · cocok ${betaProfile.similarityPct}%"
                else -> "$stepCount langkah · posisi & jeda saja"
            }
            if (!showOptions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF5F4100),
                        border = BorderStroke(0.7.dp, Color(0xFFF9BD48).copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "BETA",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFFFDEAA),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = statusSub,
                        fontSize = 10.5.sp,
                        color = HudMuted,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                }
                Surface(
                    onClick = onStartBetaRecord,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFD0BCFF),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF8C1D18))
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = if (stepCount > 0) "Rekam Ulang di Game" else "Rekam di Game",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF381E72)
                        )
                    }
                }
                if (stepCount > 0) {
                    var confirmClear by remember(foregroundPkg, stepCount) { mutableStateOf(false) }
                    if (!confirmClear) {
                        Surface(
                            onClick = { confirmClear = true },
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x338C1D18),
                            border = BorderStroke(0.7.dp, Color(0xFFF2B8B5).copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Hapus Rekaman",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF2B8B5)
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                onClick = { confirmClear = false },
                                enabled = !busy,
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF2B2930),
                                modifier = Modifier.weight(1f).heightIn(min = 42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                    Text("Batal", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFCAC4D0))
                                }
                            }
                            Surface(
                                onClick = {
                                    confirmClear = false
                                    onClearBetaRecord()
                                },
                                enabled = !busy,
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF8C1D18),
                                modifier = Modifier.weight(1f).heightIn(min = 42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                    Text("Ya, Hapus", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF9DEDC))
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(hudString(R.string.hud_skip_dialog), fontSize = 12.sp, color = Color.White)
                            Text(
                                hudString(
                                    when {
                                        !prefs.autoSkipEnabled -> R.string.hud_skip_off
                                        isPaused -> R.string.hud_autoskip_pill_paused
                                        isTappingLive -> R.string.hud_autoskip_pill_active
                                        else -> R.string.hud_skip_ready
                                    }
                                ),
                                fontSize = 11.sp,
                                color = if (isPaused) HudOrange else if (prefs.autoSkipEnabled) HudCyan else HudMuted
                            )
                        }
                        Switch(
                            checked = prefs.autoSkipEnabled,
                            onCheckedChange = onEnabled,
                            enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = HudBlueBadge, checkedThumbColor = Color.White)
                        )
                    }
                    if (prefs.autoSkipEnabled) {
                        val modes = listOf(GenshinSkipRunner.SkipMode.PAUSED, GenshinSkipRunner.SkipMode.MANUAL)
                        val modeLabels = listOf(hudString(R.string.hud_autoskip_pill_paused), "Jalankan")
                        HudAdaptiveGrid(modeLabels, maximum = 2) { i ->
                            HudChoice(
                                label = modeLabels[i],
                                selected = autoSkipMode == modes[i],
                                onClick = { onSetAutoSkipMode(modes[i]) },
                                modifier = Modifier.weight(1f),
                                enabled = !busy
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = if (betaProfile.matchPatch) {
                        "Cocokkan gambar tombol aktif (${betaProfile.similarityPct}%). Hanya memeriksa area kecil di sekitar titik ketuk sehingga tahan animasi latar 3D."
                    } else {
                        "Cocokkan gambar tombol nonaktif (mode posisi & jeda saja)."
                    },
                    fontSize = 11.5.sp,
                    color = HudMuted
                )
                Text(
                    text = "Atur ambang kemiripan, jeda ulang (${betaProfile.loopDelayMs} ms), atau hapus langkah di aplikasi Lynx → Ekstensi Game.",
                    fontSize = 11.sp,
                    color = HudCyan
                )
            }
            return@body
        }

        if (!showOptions) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(hudString(R.string.hud_skip_dialog), fontSize = 12.sp, color = Color.White)
                    Text(hudString(when {
                        !prefs.autoSkipEnabled -> R.string.hud_skip_off
                        isPaused -> R.string.hud_autoskip_pill_paused
                        isTappingLive -> R.string.hud_autoskip_pill_active
                        else -> R.string.hud_skip_ready
                    }), fontSize = 12.sp, color = if (isPaused) HudOrange else if (prefs.autoSkipEnabled) HudCyan else HudMuted)
                }
                Switch(prefs.autoSkipEnabled, onEnabled, enabled = !busy,
                    colors = SwitchDefaults.colors(checkedTrackColor = HudBlueBadge, checkedThumbColor = Color.White))
            }
            if (prefs.autoSkipEnabled) {
                val modes = listOf(
                    GenshinSkipRunner.SkipMode.PAUSED,
                    GenshinSkipRunner.SkipMode.AUTO,
                    GenshinSkipRunner.SkipMode.MANUAL
                )
                val modeLabels = listOf(
                    hudString(R.string.hud_autoskip_pill_paused),
                    "Auto",
                    "Manual"
                )
                HudAdaptiveGrid(modeLabels, maximum = 3) { i ->
                    HudChoice(
                        label = modeLabels[i],
                        selected = autoSkipMode == modes[i],
                        onClick = { onSetAutoSkipMode(modes[i]) },
                        modifier = Modifier.weight(1f),
                        enabled = !busy
                    )
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(hudString(R.string.hud_autoskip_pickup_title), fontSize = 12.sp, color = Color.White)
                        Text(hudString(R.string.hud_autoskip_pickup_safe_hint), fontSize = 10.sp, color = HudMuted)
                    }
                    Switch(prefs.autoPickupEnabled, onAutoPickup, enabled = !busy,
                        colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                }
                if (prefs.autoPickupEnabled) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(hudString(R.string.hud_autoskip_pickup_collect_all), fontSize = 11.sp, color = Color(0xFFE2E8F0), modifier = Modifier.weight(1f))
                        Switch(prefs.autoPickupCollectAll, onAutoPickupCollectAll, enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(hudString(R.string.hud_autoskip_pickup_touch_yield), fontSize = 11.sp, color = Color(0xFFE2E8F0))
                            Text(hudString(R.string.hud_autoskip_pickup_touch_yield_hint), fontSize = 10.sp, color = HudMuted)
                        }
                        Switch(prefs.autoPickupTouchYield, onAutoPickupTouchYield, enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(hudString(R.string.hud_autoskip_pickup_pause_sync), fontSize = 11.sp, color = Color(0xFFE2E8F0))
                            Text(hudString(R.string.hud_autoskip_pickup_pause_sync_hint), fontSize = 10.sp, color = HudMuted)
                        }
                        Switch(prefs.autoPickupPauseWithOverlay, onAutoPickupPauseWithOverlay, enabled = !busy,
                            colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.White))
                    }
                }
            }
        }
        if (showOptions) {
            val speeds = listOf(70L, 200L, 380L)
            val labels = listOf(hudString(R.string.hud_autoskip_speed_fast), hudString(R.string.hud_autoskip_speed_normal), hudString(R.string.hud_autoskip_speed_slow))
            HudAdaptiveGrid(labels, maximum = 3) { i -> HudChoice(labels[i], prefs.autoSkipSpeedMs == speeds[i], { onSpeed(speeds[i]) }, Modifier.weight(1f), enabled = !busy) }
            Text(hudString(R.string.hud_autoskip_choice_rank_label), fontSize = 11.sp, color = Color(0xFFE2E8F0))
            val ranks = listOf(1, 2, 3, 4, 5, 0)
            val rankLabels = listOf("#1", "#2", "#3", "#4", "#5", hudString(R.string.hud_autoskip_choice_last))
            HudAdaptiveGrid(rankLabels, maximum = 3) { i ->
                val rk = ranks[i]
                HudChoice(
                    label = rankLabels[i],
                    selected = prefs.autoSkipChoiceRank == rk,
                    onClick = {
                        onChoiceRank(rk)
                        onChoice(rk == 0)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !busy
                )
            }
            Text(hudString(R.string.hud_autoskip_desc), fontSize = 12.sp, color = HudMuted)
            Text(hudString(R.string.hud_autoskip_supported_games), fontSize = 12.sp, color = HudCyan)
        }
    }
    if (embedded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
    } else {
        HudSection(hudString(R.string.hud_autoskip_short), info = autoSkipInfo, content = body)
    }
}
