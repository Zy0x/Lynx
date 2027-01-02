package com.noir.lynx.feature.hud.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.addins.*
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.delay
import java.util.Locale

private fun sessionTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
}

@Composable
internal fun HudRecordingBar() {
    val recorder = HudGamingAddins.current?.recorder ?: return
    val state by recorder.state.collectAsState()
    if (!state.busy) return
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(state.phase) { while (true) { now = SystemClock.elapsedRealtime(); delay(1000) } }
    Surface(
        color = HudRed.copy(alpha = .14f),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, HudRed.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                .size(8.dp)
                .background(HudRed, CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            val label = when(state.phase) {
                HudRecordingPhase.COUNTDOWN -> hudString(R.string.hud_record_countdown, state.countdown)
                HudRecordingPhase.SAVING -> hudString(R.string.hud_record_saving)
                else -> hudString(R.string.hud_record_elapsed, sessionTime(now - state.startedAt))
            }
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = HudRed, modifier = Modifier.weight(1f))
            IconButton(onClick = recorder::stop, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.StopCircle, hudString(R.string.hud_record_stop), tint = HudRed, modifier = Modifier.size(22.dp))
            }
        }
    }
}
