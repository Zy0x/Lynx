package com.noir.lynx.feature.network.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCapabilityBadge
import com.noir.lynx.designsystem.card.LynxSectionDivider
import com.noir.lynx.designsystem.card.LynxSectionHeader
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.network.model.SPEEDTEST_SERVER_PRESETS
import com.noir.lynx.feature.network.model.SpeedtestPhase
import com.noir.lynx.feature.network.model.SpeedtestSnapshot
import com.noir.lynx.feature.network.model.SpeedtestUiState
import com.noir.lynx.ui.*
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

internal fun launchExternalOoklaSpeedtest(context: Context): Boolean {
    val pm = context.packageManager
    val launchIntent = pm.getLaunchIntentForPackage("org.zwanoo.android.speedtest")
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launchIntent) }.isSuccess
    }
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.speedtest.net/")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(webIntent) }.isSuccess
}

internal fun launchAppNetworkSettings(context: Context): Boolean {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(intent) }.isSuccess
}

@Composable
internal fun NetworkSpeedtestBottomSheet(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onDismiss: () -> Unit
) {
    val st = uiState.speedtestState
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val selectedPreset = remember(st.selectedServerId) {
        SPEEDTEST_SERVER_PRESETS.firstOrNull { it.id == st.selectedServerId }
            ?: SPEEDTEST_SERVER_PRESETS.first()
    }
    var showUpdateBaselineConfirm by remember { mutableStateOf(false) }

    if (showUpdateBaselineConfirm) {
        LynxConfirmDialog(
            title = "Perbarui Patokan Speedtest?",
            message = "Hasil uji saat ini akan menimpa data patokan sebelumnya sebagai acuan pembanding sebelum vs sesudah tuning.",
            confirmLabel = "Perbarui Patokan",
            icon = Icons.Default.BookmarkAdd,
            onConfirm = {
                showUpdateBaselineConfirm = false
                viewModel.saveSpeedtestBaseline()
            },
            onDismiss = { showUpdateBaselineConfirm = false }
        )
    }

    val metaLine = buildString {
        if (st.serverEdgeLabel.isNotBlank()) append(st.serverEdgeLabel)
        if (st.activeIfaceLabel.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append(st.activeIfaceLabel)
        }
        if (st.tcpAlgoSnapshot.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append("TCP ${st.tcpAlgoSnapshot}")
        }
        if (st.qdiscSnapshot.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append(st.qdiscSnapshot)
        }
    }.ifBlank { "Kecepatan Unduh, Unggah & Kestabilan Ping" }

    LynxModalBottomSheet(
        title = "Uji Kecepatan & Kestabilan",
        subtitle = metaLine,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Server / Mode selection
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SPEEDTEST_SERVER_PRESETS.forEach { preset ->
                    val selected = st.selectedServerId == preset.id
                    Surface(
                        onClick = { viewModel.selectSpeedtestServer(preset.id) },
                        enabled = !st.isRunning,
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) primary.copy(alpha = 0.12f) else BgSurfaceLowest,
                        border = BorderStroke(
                            if (selected) 1.dp else 0.8.dp,
                            if (selected) primary.copy(alpha = 0.50f) else BorderSubtle
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = preset.name,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) primary else TextSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Text(
                text = selectedPreset.description,
                fontSize = 11.sp,
                color = TextSecondary,
                lineHeight = 15.sp
            )

            if (st.selectedServerId == "custom") {
                OutlinedTextField(
                    value = st.customBaseUrl,
                    onValueChange = { viewModel.setSpeedtestCustomUrl(it) },
                    enabled = !st.isRunning,
                    singleLine = true,
                    label = { Text("URL Server HTTPS (LibreSpeed / File Uji)", fontSize = 11.5.sp) },
                    placeholder = { Text("https://librespeed.contoh.id", fontSize = 11.5.sp, color = TextTertiary) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primary,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
            }

            // Dual Speed Readout (Download & Upload)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(
                    0.8.dp,
                    when (st.phase) {
                        SpeedtestPhase.DOWNLOAD, SpeedtestPhase.UPLOAD -> primary.copy(alpha = 0.40f)
                        SpeedtestPhase.ERROR -> SemanticDanger.copy(alpha = 0.45f)
                        else -> BorderSubtle
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SpeedReadoutColumn(
                            label = "DOWNLOAD",
                            speedMbps = st.downloadMbps,
                            sub = if (st.downloadPeakMbps > 0f) {
                                "Puncak ${"%.1f".format(Locale.US, st.downloadPeakMbps)} Mbps"
                            } else {
                                "Kecepatan Unduh"
                            },
                            accentColor = primary,
                            active = st.phase == SpeedtestPhase.DOWNLOAD,
                            modifier = Modifier.weight(1f)
                        )
                        SpeedReadoutColumn(
                            label = "UPLOAD",
                            speedMbps = st.uploadMbps,
                            sub = if (st.uploadPeakMbps > 0f) {
                                "Puncak ${"%.1f".format(Locale.US, st.uploadPeakMbps)} Mbps"
                            } else {
                                "Kecepatan Unggah"
                            },
                            accentColor = primary,
                            active = st.phase == SpeedtestPhase.UPLOAD,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (st.speedSamples.size >= 2) {
                        SpeedWaveformStrip(
                            samples = st.speedSamples,
                            lineColor = primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                        )
                    }

                    if (st.isRunning || st.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { st.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp),
                            color = when (st.phase) {
                                SpeedtestPhase.ERROR -> SemanticDanger
                                else -> primary
                            },
                            trackColor = BgElevated
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = st.statusText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (st.phase == SpeedtestPhase.ERROR) SemanticDanger else TextSecondary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (st.totalTransferredMb > 0f) {
                            Text(
                                text = "${"%.1f".format(Locale.US, st.totalTransferredMb)} MB",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (!st.errorMessage.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = st.errorMessage,
                                fontSize = 11.sp,
                                color = SemanticDanger,
                                lineHeight = 15.sp
                            )
                            val looksRestricted = st.errorMessage.contains("izin", ignoreCase = true) ||
                                st.errorMessage.contains("diblokir", ignoreCase = true) ||
                                st.errorMessage.contains("Restricted", ignoreCase = true) ||
                                st.errorMessage.contains("DNS", ignoreCase = true)
                            if (looksRestricted) {
                                OutlinedButton(
                                    onClick = { launchAppNetworkSettings(context) },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = null,
                                        tint = SemanticWarn,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Buka Izin Jaringan Aplikasi (Setelan)",
                                        color = SemanticWarn,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Latency & Bufferbloat 3-Tile Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LatencyDetailTile(
                    label = "PING NORMAL",
                    value = if (st.idleLatencyMs > 0f) "${"%.1f".format(Locale.US, st.idleLatencyMs)} ms" else "—",
                    sub = if (st.idleJitterMs > 0f) "Jitter ${"%.1f".format(Locale.US, st.idleJitterMs)} ms" else "Saat tenang",
                    accent = primary,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LatencyDetailTile(
                    label = "PING UNDUH",
                    value = if (st.downloadLoadedLatencyMs > 0f) "${"%.0f".format(Locale.US, st.downloadLoadedLatencyMs)} ms" else "—",
                    sub = formatLoadedDelta(st.idleLatencyMs, st.downloadLoadedLatencyMs),
                    accent = primary,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                LatencyDetailTile(
                    label = "PING UNGGAH",
                    value = if (st.uploadLoadedLatencyMs > 0f) "${"%.0f".format(Locale.US, st.uploadLoadedLatencyMs)} ms" else "—",
                    sub = formatLoadedDelta(st.idleLatencyMs, st.uploadLoadedLatencyMs),
                    accent = primary,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            // Bufferbloat Grade Banner
            if (st.bufferbloatGrade.isNotBlank()) {
                val gradeColor = when (st.bufferbloatGrade) {
                    "A+", "A" -> SemanticSafe
                    "B" -> primary
                    "C" -> SemanticWarn
                    else -> SemanticDanger
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = gradeColor.copy(alpha = 0.12f),
                    border = BorderStroke(0.8.dp, gradeColor.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LynxCapabilityBadge("KESTABILAN ${st.bufferbloatGrade}", gradeColor)
                        Text(
                            text = st.bufferbloatSummary,
                            fontSize = 11.sp,
                            color = TextPrimary,
                            lineHeight = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Baseline Before vs After Comparison
            if (st.baselineResult != null || (st.hasResult && !st.isRunning)) {
                LynxSectionDivider()
                SpeedtestBaselineSection(
                    st = st,
                    baseline = st.baselineResult,
                    onSaveBaseline = { viewModel.saveSpeedtestBaseline() },
                    onRequestUpdateBaseline = { showUpdateBaselineConfirm = true },
                    onClearBaseline = { viewModel.clearSpeedtestBaseline() }
                )
            }

            // Actions Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (st.isRunning) {
                            viewModel.cancelNetworkSpeedtest()
                        } else {
                            viewModel.startNetworkSpeedtest()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (st.isRunning) SemanticDanger else primary,
                        contentColor = if (st.isRunning) LocalLynxSemanticColors.current.onDanger else MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = if (st.isRunning) Icons.Default.Stop else Icons.Default.Speed,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            st.isRunning -> "Batalkan Uji"
                            st.hasResult -> "Uji Ulang"
                            else -> "Mulai Speedtest"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                OutlinedButton(
                    onClick = { launchExternalOoklaSpeedtest(context) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Buka Ookla",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedReadoutColumn(
    label: String,
    speedMbps: Float,
    sub: String,
    accentColor: Color,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (active) accentColor.copy(alpha = 0.08f) else BgElevated,
        border = BorderStroke(0.6.dp, if (active) accentColor.copy(alpha = 0.4f) else BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (active) accentColor else TextSecondary,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (speedMbps > 0f) "%.1f".format(Locale.US, speedMbps) else "—",
                    fontSize = 22.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (speedMbps > 0f) accentColor else TextTertiary,
                    maxLines = 1
                )
                Text(
                    text = "Mbps",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
            Text(
                text = sub,
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SpeedWaveformStrip(
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val maxVal = max(1f, samples.maxOrNull() ?: 1f)
        val w = size.width
        val h = size.height
        val pad = 3.dp.toPx()
        val usableH = (h - pad * 2f).coerceAtLeast(1f)
        val stepX = w / (samples.size - 1).coerceAtLeast(1)

        val path = Path()
        samples.forEachIndexed { idx, v ->
            val x = idx * stepX
            val norm = (v / maxVal).coerceIn(0f, 1f)
            val y = pad + (1f - norm) * usableH
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // subtle grid baseline
        drawLine(
            color = lineColor.copy(alpha = 0.22f),
            start = Offset(0f, h - pad),
            end = Offset(w, h - pad),
            strokeWidth = 0.8.dp.toPx()
        )
    }
}

@Composable
private fun LatencyDetailTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary, maxLines = 1)
            Text(
                text = value,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (value == "—") TextTertiary else accent,
                maxLines = 1
            )
            Text(sub, fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SpeedtestBaselineSection(
    st: SpeedtestUiState,
    baseline: SpeedtestSnapshot?,
    onSaveBaseline: () -> Unit,
    onRequestUpdateBaseline: () -> Unit,
    onClearBaseline: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LynxSectionHeader(
                title = "Pembanding Tuning (Sebelum vs Sesudah)",
                subtitle = if (baseline == null) {
                    "Simpan hasil saat ini sebagai patokan sebelum mengubah TCP/Qdisc"
                } else {
                    "Patokan: ${baseline.tcpAlgo.ifBlank { "TCP" }} / ${baseline.qdisc.ifBlank { "qdisc" }} (${baseline.serverLabel})"
                },
                accentColor = primary,
                modifier = Modifier.weight(1f)
            )
            if (baseline != null) {
                LynxCapabilityBadge("BASELINE AKTIF", SemanticSafe)
            }
        }

        if (baseline != null && st.hasResult) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, SemanticSafe.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ComparisonDeltaChip(
                            label = "DL Δ",
                            delta = st.downloadMbps - baseline.downloadMbps,
                            unit = "Mbps",
                            higherIsBetter = true,
                            modifier = Modifier.weight(1f)
                        )
                        ComparisonDeltaChip(
                            label = "UL Δ",
                            delta = st.uploadMbps - baseline.uploadMbps,
                            unit = "Mbps",
                            higherIsBetter = true,
                            modifier = Modifier.weight(1f)
                        )
                        ComparisonDeltaChip(
                            label = "Ping Δ",
                            delta = st.idleLatencyMs - baseline.idleLatencyMs,
                            unit = "ms",
                            higherIsBetter = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onRequestUpdateBaseline,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Perbarui Patokan", fontSize = 11.5.sp, color = primary, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(
                            onClick = onClearBaseline,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Hapus Patokan", fontSize = 11.5.sp, color = TextSecondary)
                        }
                    }
                }
            }
        } else if (baseline == null && st.hasResult && !st.isRunning) {
            OutlinedButton(
                onClick = onSaveBaseline,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.BookmarkAdd, contentDescription = null, tint = primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Simpan Hasil Ini Sebagai Baseline Tuning",
                    color = primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ComparisonDeltaChip(
    label: String,
    delta: Float,
    unit: String,
    higherIsBetter: Boolean,
    modifier: Modifier = Modifier
) {
    val positive = delta > 0.05f
    val good = if (higherIsBetter) positive else delta < -0.05f
    val neutral = kotlin.math.abs(delta) <= 0.05f
    val color = when {
        neutral -> TextSecondary
        good -> SemanticSafe
        else -> SemanticWarn
    }
    val prefix = if (delta > 0f) "+" else ""
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(0.6.dp, color.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.Bold)
            Text(
                text = "$prefix${"%.1f".format(Locale.US, delta)} $unit",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
}

private fun formatLoadedDelta(idleMs: Float, loadedMs: Float): String {
    if (idleMs <= 0f || loadedMs <= 0f) return "Selama beban"
    val d = max(0f, loadedMs - idleMs).roundToInt()
    return "+$d ms beban"
}
