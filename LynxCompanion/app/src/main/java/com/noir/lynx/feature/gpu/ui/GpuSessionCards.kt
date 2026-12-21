package com.noir.lynx.feature.gpu.ui

import com.noir.lynx.core.locale.AppLocale

import com.noir.lynx.R

import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*

import java.util.Locale
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.SafeSlider as Slider
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.display.DisplayPipelineInfo
import com.noir.lynx.hardware.DisplayModeInfo
import com.noir.lynx.hardware.GpuBackend
import com.noir.lynx.hardware.GraphicsCapabilities
import com.noir.lynx.hardware.NodeStatus
import com.noir.lynx.lab.DropCorrelator
import com.noir.lynx.lab.DropEvent
import com.noir.lynx.lab.FrameSessionReport
import java.text.SimpleDateFormat
import java.util.*
import com.noir.lynx.ui.*

// ============================================================
//  PERFORMANCE LAB — RECORDER CARD
// ============================================================

@Composable
fun LabRecordCard(
    isRecording: Boolean,
    onStartRecording: (String?) -> Unit,
    onStopRecording: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val cardAccent = if (isRecording) SemanticDanger else primaryAccent
    val context = LocalContext.current
    val snackbarHostState = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()

    // Pulsing animation strictly gated to active recording to prevent idle VSync wakeups
    val pulseAlpha = if (isRecording) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
        infiniteTransition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        ).value
    } else {
        1.0f
    }

    LynxCard(
        title = "Performance Lab — Frame Recorder",
        subtitle = "Perekam frame-pacing real-time untuk game & aplikasi aktif",
        icon = Icons.Default.Analytics,
        accentColor = cardAccent,
        modifier = modifier
    ) {
        // Status Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isRecording) cardAccent.copy(alpha = pulseAlpha) else AccentGreen)
                )
                Text(
                    text = if (isRecording) "SEDANG MEREKAM SESI AKTIF" else "Status: Standby (Siap Merekam)",
                    color = if (isRecording) cardAccent else TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, BorderSubtle)
            ) {
                Text(
                    text = "SurfaceFlinger BLAST",
                    color = TextTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Text(
            text = "Mengukur frame timestamps langsung dari SurfaceFlinger untuk mendeteksi micro-stutter, jank, dan korelasi thermal throttling GPU.",
            color = TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            modifier = Modifier.padding(bottom = 14.dp)
        )

        // Action Button
        val actionContentColor = if (isRecording) LocalLynxSemanticColors.current.onDanger else MaterialTheme.colorScheme.onPrimary
        Button(
            onClick = {
                if (isRecording) {
                    onStopRecording()
                    val msg = AppLocale.getString(context, R.string.toast_session_analyzing)
                    if (snackbarHostState != null) {
                        scope.launch { snackbarHostState.showSnackbar(com.noir.lynx.core.locale.localizeUiText(context, msg)) }
                    } else {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                } else {
                    onStartRecording(null)
                    val msg = AppLocale.getString(context, R.string.toast_recording_started)
                    if (snackbarHostState != null) {
                        scope.launch { snackbarHostState.showSnackbar(com.noir.lynx.core.locale.localizeUiText(context, msg)) }
                    } else {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) AccentRed else primaryAccent,
                contentColor = actionContentColor
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp) // Touch target >= 48dp
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = actionContentColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isRecording) "Hentikan Sesi & Analisis Frame" else "Mulai Perekaman Sesi Baru",
                color = actionContentColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// ============================================================
//  4. PERFORMANCE LAB — SESSION SUMMARY CARD
// ============================================================
