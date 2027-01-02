package com.noir.lynx.feature.hud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.noir.lynx.R
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.data.*

/** Fixed navigation and header surround an independently scrolling page. */
@Composable
internal fun HudPanelShell(
    viewport: HudViewport,
    dockRight: Boolean,
    page: HudPage,
    title: String,
    snapshot: HudSnapshot,
    action: HudActionState,
    bypassActive: Boolean,
    canNavigateBack: Boolean,
    panelBgOpacityPct: Int = 94,
    boostActive: Boolean = false,
    toolsActive: Boolean = false,
    batteryStartPct: Int? = null,
    sessionElapsedMs: Long = -1L,
    onBack: () -> Unit,
    onSelect: (HudPage) -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    var info by remember { mutableStateOf<HudInfoData?>(null) }
    val shape = if (dockRight) RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    else RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 24.dp, bottomEnd = 24.dp)
    val width = viewport.panelWidth
    val labels = HudPage.values().map { hudString(it.label) }
    val layout = HudLayoutPolicy.resolve(width, hudLabelWidth(labels))
    val panelAlpha = (panelBgOpacityPct.coerceIn(65, 100) / 100f)
    val drawer: @Composable () -> Unit = {
        CompositionLocalProvider(LocalHudInfo provides { info = it }) {
            Box(Modifier.width(width.dp).height(viewport.panelHeight.dp)) {
                Surface(
                    Modifier.fillMaxSize(),
                    shape = shape,
                    color = Color(0xFF111318).copy(alpha = panelAlpha),
                    border = BorderStroke(1.dp, HudBorder)
                ) {
                    Column {
                        HudPanelHeader(
                            appLabel = title,
                            battery = snapshot[HudMetric.BATTERY_LEVEL],
                            batteryTemp = snapshot[HudMetric.BATTERY_TEMP],
                            charging = snapshot.charging,
                            bypassActive = bypassActive,
                            canNavigateBack = canNavigateBack,
                            ramUsed = snapshot[HudMetric.RAM_USED],
                            ramTotal = snapshot[HudMetric.RAM_TOTAL],
                            batteryStartPct = batteryStartPct,
                            sessionElapsedMs = sessionElapsedMs,
                            onBack = onBack,
                            onClose = onClose
                        )
                        HorizontalDivider(color = HudBorder, modifier = Modifier.padding(horizontal = 12.dp))
                        HudRecordingBar()
                        if (!layout.useRail) {
                            HudTopTabBar(
                                selected = page,
                                onSelect = onSelect,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                boostActive = boostActive,
                                toolsActive = toolsActive
                            )
                        }
                        Row(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (layout.useRail && !dockRight) {
                                HudNavigationRail(
                                    selected = page,
                                    width = layout.railWidth,
                                    onSelect = onSelect,
                                    dockRight = false,
                                    boostActive = boostActive,
                                    toolsActive = toolsActive
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                                if (action.busy || action.message != null || !action.detailMessage.isNullOrBlank()) {
                                    Box(
                                        Modifier
                                            .heightIn(max = (viewport.panelHeight * .3f).dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        HudFeedbackBanner(
                                            if (action.busy) hudString(R.string.hud_pending)
                                            else action.message?.let { hudString(it) } ?: hudString(R.string.hud_done),
                                            action.detailMessage,
                                            action.busy,
                                            action.actionType
                                        )
                                    }
                                }
                            }
                            if (layout.useRail && dockRight) {
                                HudNavigationRail(
                                    selected = page,
                                    width = layout.railWidth,
                                    onSelect = onSelect,
                                    dockRight = true,
                                    boostActive = boostActive,
                                    toolsActive = toolsActive
                                )
                            }
                        }
                    }
                }
                info?.let { HudInfoModal(it, shape) { info = null } }
            }
        }
    }
    drawer()
}
