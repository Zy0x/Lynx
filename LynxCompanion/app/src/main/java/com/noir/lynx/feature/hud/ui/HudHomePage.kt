package com.noir.lynx.feature.hud.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.HudActionState
import com.noir.lynx.feature.hud.HudApp
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.addins.HudRecordingPhase
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.delay
import java.util.Locale

/** Frequent game actions stay together; configuration and application management live in Tools. */
@Composable
internal fun HudHomePage(
    landscape: Boolean,
    snapshot: HudSnapshot,
    action: HudActionState,
    prefs: HudPreferences,
    store: HudPreferencesStore,
    focusActive: Boolean,
    onProfile: (String) -> Unit,
    onDetails: () -> Unit,
    onCapture: () -> Unit,
    onBoostRam: () -> Unit,
    onToggleFocus: () -> Unit,
    onClose: () -> Unit,
    osdClickThrough: Boolean = prefs.osdClickThrough,
    onToggleOsdClickThrough: (() -> Unit)? = null,
    hiddenTileKeys: Set<String> = HudOsdPolicy.parseHiddenTiles(prefs.drawerHiddenTilesCsv),
    timerRemainingSec: Int = 0,
    onResetTimer: () -> Unit = {},
    unlockerSummary: String? = null,
    apps: List<HudApp> = emptyList(),
    onManageApps: () -> Unit = {},
    onApp: (HudApp) -> Unit = {},
    onCloseFloatingWindows: (() -> Unit)? = null
) {
    val recorder = HudGamingAddins.current?.recorder
    val recording by (recorder?.state?.collectAsState() ?: remember { mutableStateOf(null) })
    val isRecording = recording?.busy == true
    val isSavingRecord = recording?.phase == HudRecordingPhase.SAVING
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(isRecording) {
        while (isRecording) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val duration = recording?.takeIf { isRecording }?.let {
        if (it.phase == HudRecordingPhase.COUNTDOWN) "${it.countdown}s"
        else {
            val seconds = ((now - it.startedAt).coerceAtLeast(0) / 1000)
            String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
        }
    }

    HudSummaryContent(
        snapshot = snapshot,
        action = action,
        onProfile = onProfile,
        onDetails = onDetails,
        unlockerSummary = unlockerSummary
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Contextual Active Cooldown Timer Banner
            AnimatedVisibility(visible = timerRemainingSec > 0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = HudCyan.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, HudCyan.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = null,
                                tint = HudCyan,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Timer Aktif · %02d:%02d",
                                    timerRemainingSec / 60,
                                    timerRemainingSec % 60
                                ),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = HudCyan,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            onClick = onResetTimer,
                            shape = RoundedCornerShape(8.dp),
                            color = HudElevated,
                            border = BorderStroke(0.8.dp, HudBorder),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Reset",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Contextual Tembus ↔ Geser OSD Quick Bar (when OSD is pinned)
            AnimatedVisibility(visible = prefs.pinned) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (!osdClickThrough) Color(0x2ED0BCFF) else HudElevated,
                    border = BorderStroke(1.dp, if (!osdClickThrough) Color(0xFFD0BCFF) else HudBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (osdClickThrough) Icons.Default.Lock else Icons.Default.OpenWith,
                                contentDescription = null,
                                tint = if (osdClickThrough) HudCyan else Color(0xFFD0BCFF),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (osdClickThrough) "OSD: Tembus sentuhan" else "OSD: Mode geser aktif",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            onClick = {
                                if (onToggleOsdClickThrough != null) {
                                    onToggleOsdClickThrough()
                                } else {
                                    val nextClickThrough = !osdClickThrough
                                    store.setOsdClickThrough(nextClickThrough)
                                    if (!nextClickThrough) onClose()
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (osdClickThrough) Color(0xFFD0BCFF) else Color(0xFF00E676),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (osdClickThrough) "Geser OSD" else "Kunci Tembus",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF141218),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Labeled 3×2 Bento Quick Actions Grid
            HudQuickTileRow(
                landscape = landscape,
                pinned = prefs.pinned,
                focusActive = focusActive,
                busy = action.busy,
                isRecording = isRecording,
                isSavingRecord = isSavingRecord,
                recordDuration = duration,
                onCapture = onCapture,
                onToggleRecord = {
                    if (isSavingRecord) return@HudQuickTileRow
                    if (isRecording) recorder?.stop()
                    else { onClose(); recorder?.start() }
                },
                onBoostRam = onBoostRam,
                onTogglePin = { store.pin(!prefs.pinned) },
                onToggleFocus = onToggleFocus,
                autoSkipEnabled = prefs.autoSkipEnabled,
                onToggleAutoSkip = { store.setAutoSkipEnabled(!prefs.autoSkipEnabled) },
                hiddenTileKeys = hiddenTileKeys
            )

            // Compact Floating App Dock (moved here from global top chrome to free ~56dp on Monitor/Boost/Alat)
            HudAppDock(
                apps = apps,
                managing = false,
                onManage = onManageApps,
                onApp = onApp,
                floatingEngine = prefs.floatingEngine,
                floatingEnabled = prefs.floatingEnabled,
                onCloseFloatingWindows = onCloseFloatingWindows,
                showHeader = true
            )
        }
    }
}
