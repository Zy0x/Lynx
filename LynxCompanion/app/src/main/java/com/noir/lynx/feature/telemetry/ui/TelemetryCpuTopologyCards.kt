package com.noir.lynx.feature.telemetry.ui

import java.util.Locale
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.SafeSlider as Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.navigation.model.TuningCategory

// ============================================================
//  Live Hardware Telemetry Card — Luxury Bento-Box Layout
// ============================================================

import com.noir.lynx.ui.*

@Composable
fun TelemetryCpuTopologyCard(
    telemetry: TelemetryData?,
    clusters: List<CpuClusterInfo> = emptyList()
) {
    val tel = telemetry ?: TelemetryData()
    val primaryAccent = MaterialTheme.colorScheme.primary
    val cores = tel.cpu
    val totalCores = cores.size

    LynxCard(
        title = if (totalCores > 0) "Topologi Arsitektur ${totalCores}-Core" else "Topologi Arsitektur CPU",
        icon = Icons.Default.Memory,
        accentColor = primaryAccent
    ) {
        if (cores.isEmpty()) {
            Text(
                text = "Memindai frekuensi inti CPU…",
                fontSize = 12.sp,
                color = TextSecondary
            )
            return@LynxCard
        }

        val resolvedClusters = if (clusters.isNotEmpty()) {
            clusters.mapIndexed { idx, cluster ->
                val indices = (0 until totalCores).filter { cluster.containsCore(it) }
                val roleLabel = cluster.role.ifBlank { "Kluster $idx" }
                val maxKhz = maxOf(cluster.curMax, cluster.availFreqs.maxOrNull() ?: 0L, 1_000_000L)
                Triple(roleLabel, indices, Pair(maxKhz, idx > 0))
            }.filter { it.second.isNotEmpty() }
        } else {
            listOf(Triple("Semua Inti ($totalCores)", (0 until totalCores).toList(), Pair(2_400_000L, false)))
        }

        resolvedClusters.forEachIndexed { clusterIdx, (title, memberIndices, scaleInfo) ->
            if (clusterIdx > 0) {
                Spacer(modifier = Modifier.height(6.dp))
            }
            Text(
                text = "$title (${memberIndices.size}x Inti)",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            memberIndices.chunked(4).forEach { rowIndices ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowIndices.forEach { coreIdx ->
                        CpuCoreBentoTile(
                            coreIdx = coreIdx,
                            freqKhz = cores.getOrElse(coreIdx) { 0L },
                            maxScaleKhz = scaleInfo.first,
                            isPerfCluster = scaleInfo.second,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat((4 - rowIndices.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
fun LiveTelemetryCard(telemetry: TelemetryData?) {
    TelemetryGaugesCard(telemetry)
    Spacer(Modifier.height(4.dp))
    TelemetryMemoryCard(telemetry)
    Spacer(Modifier.height(4.dp))
    TelemetryCpuTopologyCard(telemetry)
}

@Composable
private fun CpuCoreBentoTile(
    coreIdx: Int,
    freqKhz: Long,
    maxScaleKhz: Long,
    isPerfCluster: Boolean,
    modifier: Modifier = Modifier
) {
    val isOnline = freqKhz > 0L
    val ghzText = if (isOnline) String.format(Locale.US, "%.2f", freqKhz / 1_000_000.0) else "OFF"
    val mhz = (freqKhz / 1000L).toInt()
    val progress = if (isOnline && maxScaleKhz > 0L) (freqKhz.toFloat() / maxScaleKhz.toFloat()).coerceIn(0.1f, 1f) else 0f
    val accent = if (isPerfCluster) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "C$coreIdx",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextSecondary
                )
                if (isPerfCluster) {
                    Surface(
                        shape = CircleShape,
                        color = accent,
                        modifier = Modifier.size(4.dp)
                    ) {}
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = if (isOnline) "${ghzText}G" else "OFF",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isOnline) TextPrimary else TextTertiary,
                maxLines = 1,
                softWrap = false
            )

            Text(
                text = if (isOnline) "$mhz MHz" else "Parkir",
                fontSize = 9.5.sp,
                color = TextTertiary,
                maxLines = 1,
                softWrap = false
            )

            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(accent.copy(alpha = 0.85f))
                )
            }
        }
    }
}

// ============================================================
//  CpuClusterTunerCard — Luxury Cluster & Governor Tuner (Delegated)
// ============================================================

