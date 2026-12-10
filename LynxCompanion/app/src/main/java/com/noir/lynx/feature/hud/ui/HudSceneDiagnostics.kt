package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine

@Composable
internal fun HudSceneDiagnostics(
    enabled: Boolean,
    isPaused: Boolean,
    isTappingLive: Boolean,
    onSnapshotScene: (GenshinSkipEngine.SceneCaptureCategory) -> Unit,
    sceneResult: GenshinSkipEngine.SceneSnapshotResult?
) {
    var selectedCategory by rememberSaveable { mutableStateOf(GenshinSkipEngine.SceneCaptureCategory.NON_DIALOG) }

    HudExpandableSection(
        title = hudString(R.string.hud_tool_scene_title),
        detail = hudString(if (isPaused) R.string.hud_skip_paused else if (isTappingLive) R.string.hud_skip_running else R.string.hud_skip_standby),
        initiallyOpen = false,
        info = hudString(R.string.hud_tool_scene_help)
    ) {
        if (enabled) {
            Spacer(modifier = Modifier.height(6.dp))
            val categories = listOf(
                GenshinSkipEngine.SceneCaptureCategory.DIALOG to hudString(R.string.hud_tool_scene_cat_dialog),
                GenshinSkipEngine.SceneCaptureCategory.NON_DIALOG to hudString(R.string.hud_tool_scene_cat_nondialog),
                GenshinSkipEngine.SceneCaptureCategory.PICKUP to hudString(R.string.hud_tool_scene_cat_pickup)
            )
            HudAdaptiveGrid(categories.map { it.second }, maximum = 3) { i ->
                val (cat, label) = categories[i]
                HudChoice(
                    label = label,
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            HudAction(
                label = "${hudString(R.string.hud_tool_scene_capture)} (${categories.first { it.first == selectedCategory }.second})",
                onClick = { onSnapshotScene(selectedCategory) },
                modifier = Modifier.fillMaxWidth()
            )

            if (sceneResult != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = HudBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HudCyan.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val isDialog = sceneResult.telemetry.dialogueDeclared
                        val verdictBg = if (isDialog) Color(0x2A43E5C1) else Color(0x2AFBBF24)
                        val verdictBorder = if (isDialog) HudCyan.copy(alpha = 0.5f) else HudOrange.copy(alpha = 0.5f)
                        val verdictColor = if (isDialog) HudCyan else HudOrange
                        Surface(
                            color = verdictBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.75.dp, verdictBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isDialog) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = verdictColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                val verdictLabel = when (sceneResult.telemetry.sceneType) {
                                    GenshinSkipEngine.SceneType.STANDARD_DIALOGUE.name -> hudString(R.string.hud_autoskip_scene_type_standard)
                                    GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL.name -> hudString(R.string.hud_autoskip_scene_type_black)
                                    GenshinSkipEngine.SceneType.SPECIAL_NARRATION.name -> hudString(R.string.hud_autoskip_scene_type_special)
                                    GenshinSkipEngine.SceneType.NPC_SERVICE_MENU.name -> hudString(R.string.hud_tool_scene_npc)
                                    GenshinSkipEngine.SceneType.WHITE_LOADING.name -> hudString(R.string.hud_autoskip_scene_type_loading)
                                    GenshinSkipEngine.SceneType.OPEN_WORLD.name,
                                    GenshinSkipEngine.SceneType.START_SCREEN.name -> hudString(R.string.hud_autoskip_scene_type_openworld)
                                    else -> if (isDialog) hudString(R.string.hud_autoskip_scene_detected)
                                            else hudString(R.string.hud_autoskip_scene_non_dialog)
                                }
                                Text(
                                    text = verdictLabel,
                                    color = verdictColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Text(
                            text = hudString(
                                R.string.hud_autoskip_scene_pixels,
                                sceneResult.telemetry.matchingPixels,
                                sceneResult.telemetry.thresholdRequired
                            ),
                            color = Color(0xFFE2E8F0),
                            fontSize = 11.sp
                        )
                        Text(
                            text = hudString(
                                R.string.hud_autoskip_scene_zone,
                                sceneResult.telemetry.xMin,
                                sceneResult.telemetry.xMax,
                                sceneResult.telemetry.yRow
                            ),
                            color = HudMuted,
                            fontSize = 10.sp
                        )
                        val folderTag = sceneResult.telemetry.userLabel.takeIf { it.isNotBlank() }?.let { "[$it] " } ?: ""
                        Text(
                            text = "$folderTag${sceneResult.baseName}_full.png",
                            color = HudMuted.copy(alpha = 0.7f),
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

}
