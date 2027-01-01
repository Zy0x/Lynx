package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.combo.MacroLimits

/**
 * Infinix Game Booster-style Sidebar Kombo control panel:
 * - Strictly isolated to the active foreground game (shows friendly prompt on home/launcher).
 * - One master ON/OFF switch for this game + Move Mode toggle + Record / Adjust per combo.
 */
@Composable
internal fun HudComboControls() {
    val runtime = HudGamingAddins.current ?: return
    val manager = runtime.comboManager
    val activePkg by manager.activeGamePackage.collectAsState()
    val gameCfg by manager.gameConfig.collectAsState()
    val moveMode by manager.moveMode.collectAsState()
    val root by runtime.rootAvailable.collectAsState()
    val context = LocalContext.current

    if (activePkg.isBlank()) {
        HudSection("Kombo Sentuh") {
            Text(
                text = "Buka game dulu untuk mengatur atau menyalakan kombo.",
                fontSize = 12.sp,
                color = HudMuted
            )
            Text(
                text = "Setiap game punya kombo sendiri agar tidak salah ketuk di layar utama.",
                fontSize = 11.sp,
                color = HudMuted
            )
        }
        return
    }

    val foregroundRaw by manager.foreground.collectAsState()
    val realPkg = if (foregroundRaw.equals(activePkg, ignoreCase = true) && foregroundRaw.isNotBlank()) foregroundRaw else activePkg
    val appLabel = runCatching {
        context.packageManager.getApplicationLabel(
            context.packageManager.getApplicationInfo(realPkg, 0)
        ).toString()
    }.getOrElse {
        runCatching {
            val pm = context.packageManager
            pm.getInstalledApplications(0)
                .firstOrNull { it.packageName.equals(activePkg, ignoreCase = true) }
                ?.let { pm.getApplicationLabel(it).toString() }
                ?: activePkg.substringAfterLast('.')
        }.getOrDefault(activePkg.substringAfterLast('.'))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Master Switch for this game
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.White.copy(alpha = 0.06f),
            border = BorderStroke(0.8.dp, if (gameCfg.masterEnabled) HudCyan.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(appLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (gameCfg.masterEnabled) "Kombo game ini aktif" else "Semua kombo game ini OFF",
                        fontSize = 11.sp,
                        color = if (gameCfg.masterEnabled) HudCyan else HudMuted
                    )
                }
                Switch(
                    checked = gameCfg.masterEnabled,
                    onCheckedChange = { manager.setMasterEnabled(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.Black)
                )
            }
        }

        // Toggle separate Move Mode so press-and-hold stays conflict-free
        Surface(
            onClick = { manager.setMoveMode(!moveMode) },
            enabled = gameCfg.masterEnabled && gameCfg.combos.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            color = if (moveMode) HudOrange.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
            border = BorderStroke(0.8.dp, if (moveMode) HudOrange else Color.White.copy(alpha = 0.16f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Geser Posisi Tombol", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (moveMode) HudOrange else Color.White)
                Text(if (moveMode) "Selesai" else "Atur", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (moveMode) HudOrange else HudCyan)
            }
        }

        // Per-combo cards
        gameCfg.combos.forEach { combo ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.05f),
                border = BorderStroke(0.8.dp, if (combo.enabled && gameCfg.masterEnabled) HudCyan.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.12f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.1f))
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                        ) {
                            Text(combo.displayBadge, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = HudCyan)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(combo.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${combo.taps.size} titik · ${combo.modeShortLabel()}", fontSize = 10.5.sp, color = HudMuted)
                        }
                        Switch(
                            checked = combo.enabled,
                            onCheckedChange = { manager.updateCombo(combo.copy(enabled = it)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = HudCyan, checkedThumbColor = Color.Black)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            onClick = { manager.setEditing(combo.id, startRecording = true) },
                            enabled = root,
                            shape = RoundedCornerShape(10.dp),
                            color = HudRed.copy(alpha = 0.18f),
                            border = BorderStroke(0.8.dp, HudRed.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("Rekam", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = HudRed)
                            }
                        }
                        Surface(
                            onClick = { manager.setEditing(combo.id, startRecording = false) },
                            enabled = root,
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White.copy(alpha = 0.1f),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("Atur Titik", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        if (gameCfg.combos.size < MacroLimits.MAX_SLOTS) {
            Surface(
                onClick = {
                    val created = manager.addCombo()
                    if (created != null) {
                        manager.setEditing(created.id, startRecording = true)
                    }
                },
                enabled = root,
                shape = CircleShape,
                color = HudCyan,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("+ Rekam Kombo Baru", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        }

        if (!root) {
            Text("Butuh akses root untuk merekam & menjalankan kombo.", fontSize = 11.sp, color = HudOrange)
        }
    }
}
