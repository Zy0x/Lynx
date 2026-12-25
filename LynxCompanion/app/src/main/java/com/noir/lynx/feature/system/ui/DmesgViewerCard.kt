package com.noir.lynx.feature.system.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.theme.*
import kotlinx.coroutines.launch

private data class DmesgFilterPreset(
    val label: String,
    val keyword: String,
    val icon: ImageVector
)

private val DMESG_FILTER_PRESETS = listOf(
    DmesgFilterPreset("Semua", "", Icons.AutoMirrored.Filled.List),
    DmesgFilterPreset("Error & Panic", "error", Icons.Default.ErrorOutline),
    DmesgFilterPreset("CPU & Sched", "cpu", Icons.Default.Speed),
    DmesgFilterPreset("GPU & Driver", "gpu", Icons.Default.SportsEsports),
    DmesgFilterPreset("Suhu & Termal", "thermal", Icons.Default.Thermostat),
    DmesgFilterPreset("Daya & Baterai", "battery", Icons.Default.BatteryChargingFull),
    DmesgFilterPreset("Jaringan (WLAN)", "wlan", Icons.Default.Wifi),
    DmesgFilterPreset("Memori & ZRAM", "zram", Icons.Default.Memory)
)

@Composable
fun DmesgViewerCard(
    dmesgState: DmesgLogState,
    onLoadLogs: (String) -> Unit,
    onExport: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val snackbarHostState = LocalLynxSnackbar.current
    val coroutineScope = rememberCoroutineScope()
    var searchFilter by remember { mutableStateOf(dmesgState.filter) }
    var activeFilterChip by remember {
        mutableStateOf(
            DMESG_FILTER_PRESETS.firstOrNull { it.keyword.equals(dmesgState.filter, ignoreCase = true) }?.label
                ?: if (dmesgState.filter.isBlank()) "Semua" else "Kustom"
        )
    }

    val totalLogs = dmesgState.logs.size
    val errorCount = remember(dmesgState.logs) {
        dmesgState.logs.count { line ->
            line.contains("error", ignoreCase = true) ||
                line.contains("panic", ignoreCase = true) ||
                line.contains("fatal", ignoreCase = true) ||
                line.contains("fail", ignoreCase = true)
        }
    }
    val warnCount = remember(dmesgState.logs) {
        dmesgState.logs.count { line ->
            line.contains("warn", ignoreCase = true)
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val visibleLogs = remember(dmesgState.logs) { dmesgState.logs.takeLast(150) }

    LynxCard(
        title = "Konsol Log Kernel (dmesg)",
        subtitle = "Ring buffer kernel real-time untuk diagnosa stabilitas.",
        icon = Icons.Default.Description,
        accentColor = primary
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Severity Counter Ribbon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "$totalLogs", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Text(text = "Total Log", color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (errorCount > 0) SemanticDanger.copy(alpha = 0.12f) else BgSurfaceLowest,
                    border = BorderStroke(0.6.dp, if (errorCount > 0) SemanticDanger.copy(alpha = 0.35f) else BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "$errorCount",
                            color = if (errorCount > 0) SemanticDanger else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Error / Panic",
                            color = if (errorCount > 0) SemanticDanger else TextTertiary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (warnCount > 0) SemanticWarn.copy(alpha = 0.12f) else BgSurfaceLowest,
                    border = BorderStroke(0.6.dp, if (warnCount > 0) SemanticWarn.copy(alpha = 0.35f) else BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "$warnCount",
                            color = if (warnCount > 0) SemanticWarn else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Peringatan",
                            color = if (warnCount > 0) SemanticWarn else TextTertiary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 2. Quick Filter Chips (Responsive 2-col narrow / 4-col wide, >= 44dp touch height)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                val columns = if (maxWidth < 400.dp) 2 else 4
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DMESG_FILTER_PRESETS.chunked(columns).forEach { chunk ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            chunk.forEach { preset ->
                                val isSelected = activeFilterChip == preset.label
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                                    border = BorderStroke(
                                        if (isSelected) 1.dp else 0.8.dp,
                                        if (isSelected) primary.copy(alpha = 0.50f) else BorderSubtle
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp),
                                    onClick = {
                                        activeFilterChip = preset.label
                                        searchFilter = preset.keyword
                                        onLoadLogs(preset.keyword)
                                    }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 44.dp)
                                            .padding(vertical = 8.dp, horizontal = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = preset.icon,
                                            contentDescription = null,
                                            tint = if (isSelected) primary else TextSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = preset.label,
                                            color = if (isSelected) primary else TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (chunk.size < columns) {
                                repeat(columns - chunk.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // 3. Search & Control Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LynxSearchField(
                    value = searchFilter,
                    onValueChange = {
                        searchFilter = it
                        activeFilterChip = if (it.isBlank()) "Semua" else "Kustom"
                        onLoadLogs(it)
                    },
                    placeholder = "Cari keyword teks di dmesg...",
                    accentColor = primary,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = { onLoadLogs(searchFilter) },
                    modifier = Modifier.size(48.dp)
                ) {
                    if (dmesgState.isLoading) {
                        CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = localizedUiText("Segarkan"),
                            tint = primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        if (dmesgState.logs.isNotEmpty()) {
                            val allText = dmesgState.logs.joinToString("\n")
                            coroutineScope.launch {
                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("dmesg", allText)))
                                snackbarHostState?.showSnackbar(
                                    localizeUiText(context, "${dmesgState.logs.size} baris log disalin ke papan klip")
                                )
                            }
                        } else {
                            coroutineScope.launch {
                                snackbarHostState?.showSnackbar(
                                    localizeUiText(context, "Belum ada log untuk disalin")
                                )
                            }
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = localizedUiText("Salin Log"),
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 4. Virtualized Log Output Terminal Box (Explicit bounded height for System tab embedding)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
            ) {
                if (dmesgState.isLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = primary, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Membaca ring buffer kernel...", color = TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                } else if (visibleLogs.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Tidak ada entri log yang cocok dengan filter '$searchFilter'",
                            color = TextTertiary,
                            fontSize = 11.5.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                    ) {
                        itemsIndexed(visibleLogs) { _, line ->
                            Text(
                                text = line,
                                color = when {
                                    line.contains("error", ignoreCase = true) ||
                                        line.contains("panic", ignoreCase = true) ||
                                        line.contains("fatal", ignoreCase = true) ||
                                        line.contains("fail", ignoreCase = true) -> SemanticDanger
                                    line.contains("warn", ignoreCase = true) -> SemanticWarn
                                    line.contains("lynx", ignoreCase = true) -> primary
                                    line.contains("thermal", ignoreCase = true) -> SemanticWarn
                                    else -> TextSecondary
                                },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 5. Ekspor Log Lengkap
            LynxActionButton(
                text = "Ekspor Log Lengkap ke /sdcard/Debug/",
                icon = Icons.Default.FileDownload,
                onClick = onExport,
                accentColor = primary
            )
        }
    }
}
