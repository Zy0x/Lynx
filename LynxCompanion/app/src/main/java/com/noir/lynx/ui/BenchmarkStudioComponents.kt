package com.noir.lynx.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import kotlinx.coroutines.launch

@Composable
fun BenchmarkStudioDialog(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val primary = MaterialTheme.colorScheme.primary
    val result = uiState.benchmarkResult
    val isRunning = uiState.isBenchmarking
    val context = LocalContext.current
    val snackbarHostState = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()
    var selectedDuration by remember { mutableStateOf(60) }
    var showCancelConfirm by remember { mutableStateOf(false) }

    fun handleRequestClose() {
        if (isRunning) {
            showCancelConfirm = true
        } else {
            viewModel.closeBenchmarkDialog()
        }
    }

    AlertDialog(
        onDismissRequest = { handleRequestClose() },
        properties = DialogProperties(dismissOnClickOutside = !isRunning),
        containerColor = BgModalSheet,
        tonalElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = primary, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("LIVE BENCHMARK STUDIO", color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        Text("Frame Pacing (SurfaceFlinger)", color = TextSecondary, fontSize = 11.sp)
                    }
                }
                IconButton(
                    onClick = { handleRequestClose() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = localizedUiText("Tutup"), tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Target Game Banner
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconImage(
                            packageName = uiState.benchmarkTargetPackage,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                text = uiState.benchmarkTargetAppName.ifBlank { "Game Target" },
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = uiState.benchmarkTargetPackage,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.8.dp, BorderSubtle)
                        ) {
                            Text(
                                text = com.noir.lynx.core.locale.AppLocale.profileBadgeLabel(
                                    androidx.compose.ui.platform.LocalContext.current,
                                    uiState.state.activeProfile
                                ),
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (isRunning) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    progress = {
                                        val total = uiState.benchmarkTotalSeconds.coerceAtLeast(1).toFloat()
                                        val cur = uiState.benchmarkProgressSeconds.toFloat()
                                        (1f - (cur / total)).coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier.size(72.dp),
                                    color = SemanticWarn,
                                    trackColor = BgDeepOled,
                                    strokeWidth = 5.dp
                                )
                                Text(
                                    text = "${uiState.benchmarkProgressSeconds}s",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp
                                )
                            }
                            Text(
                                text = "Merekam Presentation Timestamps...",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Beralihlah ke game dan gerakkan kamera 3D atau gameplay untuk merekam kestabilan frame pacing.",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                textAlign = TextAlign.Center,
                                lineHeight = 16.sp
                            )
                            OutlinedButton(
                                onClick = { viewModel.cancelBenchmark() },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = SemanticDanger),
                                border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Batalkan", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else if (result != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("AVERAGE RENDER FPS", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${result.averageFps} FPS",
                                        color = when {
                                            result.averageFps >= 50f -> SemanticSafe
                                            result.averageFps >= 35f -> primary
                                            else -> SemanticWarn
                                        },
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("MEDIAN FRAMETIME", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${result.medianFrametimeMs} ms",
                                        color = TextPrimary,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = BorderSubtle, thickness = 0.8.dp)
                            Spacer(Modifier.height(8.dp))

                            val (verdictText, verdictColor) = when {
                                result.jankyFramesPercent <= 5f -> "Ultra Smooth — Frame Pacing Sangat Stabil" to SemanticSafe
                                result.jankyFramesPercent <= 15f -> "Sangat Baik — Stabilitas Tinggi" to primary
                                else -> "Variasi Frametime Terdeteksi" to SemanticWarn
                            }
                            Text(
                                text = verdictText,
                                color = verdictColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BenchmarkMetricTile("1% LOW FPS", "${result.fps1PercentLow} FPS", primary, Modifier.weight(1f))
                            BenchmarkMetricTile("0.1% LOW FPS", "${result.fps01PercentLow} FPS", TextPrimary, Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BenchmarkMetricTile("FRAMETIME JITTER", "±${result.frametimeJitterMs} ms", TextPrimary, Modifier.weight(1f))
                            BenchmarkMetricTile("JANKY FRAMES", "${result.jankyFramesCount} (${result.jankyFramesPercent}%)", if (result.jankyFramesPercent > 10f) SemanticDanger else SemanticSafe, Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BenchmarkMetricTile("MIN LATENCY", "${result.minFrametimeMs} ms", SemanticSafe, Modifier.weight(1f))
                            BenchmarkMetricTile("MAX SPIKE", "${result.maxFrametimeMs} ms", SemanticWarn, Modifier.weight(1f))
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("TELEMETRI HARDWARE SAAT PENGUJIAN", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            val stats = listOf(
                                "CPU Avg" to if (result.avgCpuClockMhz > 0) "${result.avgCpuClockMhz} MHz" else "--",
                                "GPU Avg" to if (result.avgGpuClockMhz > 0) "${result.avgGpuClockMhz} MHz (${result.avgGpuLoadPct}%)" else "--",
                                "Suhu" to if (result.avgBatteryTempC > 0f) "${result.avgBatteryTempC}°C" else "--",
                                "Daya" to if (result.avgBatteryWatt > 0f) "${result.avgBatteryWatt} W" else "--"
                            )
                            stats.chunked(2).forEach { pair ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { (lbl, value) ->
                                        TelemetryMiniStat(lbl, value, Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    if (result.frametimes.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgElevated,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text("DISTRIBUSI FRAMETIME (${result.sampledFrames} FRAMES)", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("16.6ms (60 FPS)", color = SemanticSafe, fontSize = 11.sp)
                                    Text("33.3ms (30 FPS)", color = SemanticWarn, fontSize = 11.sp)
                                }
                                Spacer(Modifier.height(8.dp))
                                FrametimeCanvasChart(frametimes = result.frametimes, modifier = Modifier.fillMaxWidth().height(100.dp))
                            }
                        }
                    }
                } else {
                    Text("PILIH DURASI PENGUJIAN", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(10 to "10s", 30 to "30s", 60 to "1 Min", 120 to "2 Min").forEach { (sec, label) ->
                            val isSel = selectedDuration == sec
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) primary.copy(alpha = 0.12f) else BgElevated,
                                border = BorderStroke(0.8.dp, if (isSel) primary else BorderSubtle),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedDuration = sec }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isSel) primary else TextSecondary,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = primary.copy(alpha = 0.10f),
                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Info, null, tint = primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Setelah menekan Mulai, beralihlah ke game untuk menguji kestabilan frame pacing.",
                                color = TextPrimary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!isRunning) {
                if (result != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val reportText = """
                                    LYNX LIVE BENCHMARK REPORT
                                    Aplikasi: ${result.appName} (${result.appPackage})
                                    Profil Kernel: ${result.activeProfile.uppercase()}
                                    Rata-rata FPS: ${result.averageFps} FPS
                                    Median Frametime: ${result.medianFrametimeMs} ms
                                    1% Low FPS: ${result.fps1PercentLow} FPS
                                    Frametime Jitter: ±${result.frametimeJitterMs} ms
                                    Janky Frames (>33ms): ${result.jankyFramesCount} (${result.jankyFramesPercent}%)
                                    CPU Avg: ${result.avgCpuClockMhz} MHz | GPU Avg: ${result.avgGpuClockMhz} MHz (${result.avgGpuLoadPct}%)
                                    Suhu: ${result.avgBatteryTempC}°C | Daya: ${result.avgBatteryWatt} W
                                """.trimIndent()
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Lynx Benchmark", reportText)
                                clipboard.setPrimaryClip(clip)
                                scope.launch {
                                    snackbarHostState?.showSnackbar(localizeUiText(context, "Laporan benchmark disalin ke papan klip"))
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Salin", fontSize = 12.sp)
                        }

                        Button(
                            onClick = { viewModel.startBenchmark(selectedDuration, uiState.benchmarkTargetPackage) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Uji Ulang", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                } else {
                    Button(
                        onClick = { viewModel.startBenchmark(selectedDuration, uiState.benchmarkTargetPackage) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Mulai Live Benchmark", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        },
        dismissButton = {
            if (!isRunning) {
                TextButton(
                    onClick = { viewModel.closeBenchmarkDialog() },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup", color = TextSecondary, fontSize = 13.sp)
                }
            }
        }
    )

    if (showCancelConfirm) {
        LynxConfirmDialog(
            title = "Batalkan Benchmark Berjalan?",
            message = "Pengujian frame pacing masih berjalan (${uiState.benchmarkProgressSeconds}s tersisa). Menutup studio akan menghentikan sesi tanpa menyimpan hasil.",
            confirmLabel = "Batalkan & Tutup",
            isDestructive = true,
            icon = Icons.Default.Warning,
            onConfirm = {
                showCancelConfirm = false
                viewModel.closeBenchmarkDialog()
            },
            onDismiss = { showCancelConfirm = false }
        )
    }
}

@Composable
fun FrametimeCanvasChart(
    frametimes: List<Float>,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val safeColor = SemanticSafe
    val warnColor = SemanticWarn
    val dangerColor = SemanticDanger
    Canvas(modifier = modifier) {
        if (frametimes.isEmpty()) return@Canvas

        val w = size.width
        val h = size.height

        val maxVal = 50f
        val y60fps = h - ((16.66f / maxVal) * h).coerceIn(0f, h)
        val y30fps = h - ((33.33f / maxVal) * h).coerceIn(0f, h)

        drawLine(
            color = safeColor.copy(alpha = 0.45f),
            start = Offset(0f, y60fps),
            end = Offset(w, y60fps),
            strokeWidth = 1.5f
        )

        drawLine(
            color = warnColor.copy(alpha = 0.45f),
            start = Offset(0f, y30fps),
            end = Offset(w, y30fps),
            strokeWidth = 1.5f
        )

        val count = frametimes.size
        val stepX = w / count.coerceAtLeast(1)
        val path = Path()

        for (i in frametimes.indices) {
            val ft = frametimes[i]
            val x = i * stepX
            val y = h - ((ft / maxVal) * h).coerceIn(0f, h)

            if (i == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }

            if (ft > 33.33f) {
                drawCircle(
                    color = dangerColor,
                    radius = 3f,
                    center = Offset(x, y)
                )
            }
        }

        drawPath(
            path = path,
            color = primary,
            style = Stroke(width = 2f)
        )
    }
}

@Composable
private fun BenchmarkMetricTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(value, color = accentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TelemetryMiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, color = TextSecondary, fontSize = 11.sp)
        Text(value, color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
