package com.noir.lynx.feature.system.ui

import android.content.ClipData
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.DmesgLogState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxSnackbar
import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
import com.noir.lynx.feature.system.model.DmesgEntry
import kotlinx.coroutines.launch

private data class DmesgFilterPreset(
    val label: String,
    val pattern: String,
    val isRegex: Boolean,
    val icon: ImageVector
)

private val DMESG_FILTER_PRESETS = listOf(
    DmesgFilterPreset("Semua", "", false, Icons.AutoMirrored.Filled.List),
    DmesgFilterPreset("Error & Panic", "error|panic|fatal|fail|oops", true, Icons.Default.ErrorOutline),
    DmesgFilterPreset("CPU & Sched", "cpu|sched", true, Icons.Default.Speed),
    DmesgFilterPreset("GPU & Driver", "kgsl|gpu|mali", true, Icons.Default.SportsEsports),
    DmesgFilterPreset("Suhu & Termal", "thermal|temp", true, Icons.Default.Thermostat),
    DmesgFilterPreset("Daya & Baterai", "battery|charger", true, Icons.Default.BatteryChargingFull),
    DmesgFilterPreset("Jaringan (WLAN)", "wlan|wifi|cfg80211", true, Icons.Default.Wifi),
    DmesgFilterPreset("Memori & ZRAM", "zram|oom|lmk", true, Icons.Default.Memory)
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
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current

    var searchFilter by remember { mutableStateOf(dmesgState.filter) }
    var useRegex by remember { mutableStateOf(dmesgState.filter.contains('|')) }
    var wallClock by remember { mutableStateOf(true) }
    var activeFilterChip by remember {
        mutableStateOf(
            DMESG_FILTER_PRESETS.firstOrNull { it.pattern.equals(dmesgState.filter, ignoreCase = true) }?.label
                ?: if (dmesgState.filter.isBlank()) "Semua" else "Kustom"
        )
    }

    // Use LogDiagnosticsRepository directly so regex presets execute with grep -iE
    // instead of the legacy grep -iF path.
    var localEntries by remember { mutableStateOf<List<DmesgEntry>>(emptyList()) }
    var localLoading by remember { mutableStateOf(false) }

    fun reload(query: String, isRegex: Boolean, useWall: Boolean) {
        coroutineScope.launch {
            localLoading = true
            localEntries = LogDiagnosticsRepository.readDmesgEntries(
                filter = query,
                isRegex = isRegex,
                limit = 200,
                wallClock = useWall
            )
            localLoading = false
        }
    }

    LaunchedEffect(Unit) {
        if (localEntries.isEmpty()) {
            reload(searchFilter, useRegex, wallClock)
        }
    }

    val errorCount = remember(localEntries) { localEntries.count { it.severity == "err" } }
    val warnCount = remember(localEntries) { localEntries.count { it.severity == "warn" } }
    val totalLogs = localEntries.size

    LynxCard(
        title = "Konsol Log Kernel (dmesg)",
        subtitle = "Ring buffer kernel real-time untuk diagnosa stabilitas.",
        icon = Icons.Default.Description,
        accentColor = cs.primary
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
                    color = cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, cs.outlineVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "$totalLogs", color = cs.onSurface, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Text(text = "Total Log", color = cs.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (errorCount > 0) cs.errorContainer.copy(alpha = 0.45f) else cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, if (errorCount > 0) cs.error.copy(alpha = 0.45f) else cs.outlineVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "$errorCount",
                            color = if (errorCount > 0) cs.error else cs.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Error / Panic",
                            color = if (errorCount > 0) cs.error else cs.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (warnCount > 0) sem.warnContainer.copy(alpha = 0.45f) else cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, if (warnCount > 0) sem.warn.copy(alpha = 0.45f) else cs.outlineVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "$warnCount",
                            color = if (warnCount > 0) sem.warn else cs.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Peringatan",
                            color = if (warnCount > 0) sem.warn else cs.onSurfaceVariant,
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
                                    color = if (isSelected) cs.primaryContainer else cs.surfaceContainerLowest,
                                    border = BorderStroke(
                                        if (isSelected) 1.dp else 0.8.dp,
                                        if (isSelected) cs.primary else cs.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp),
                                    onClick = {
                                        activeFilterChip = preset.label
                                        searchFilter = preset.pattern
                                        useRegex = preset.isRegex
                                        reload(preset.pattern, preset.isRegex, wallClock)
                                        onLoadLogs(preset.pattern)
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
                                            tint = if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = preset.label,
                                            color = if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant,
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

            // 3. Search & Control Action Bar + Clock toggle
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
                        useRegex = it.contains('|')
                        activeFilterChip = if (it.isBlank()) "Semua" else "Kustom"
                        reload(it, useRegex, wallClock)
                    },
                    placeholder = "Cari keyword atau regex...",
                    accentColor = cs.primary,
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            wallClock = !wallClock
                            reload(searchFilter, useRegex, wallClock)
                        }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (wallClock) "Jam" else "Boot",
                            color = cs.onPrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                IconButton(
                    onClick = { reload(searchFilter, useRegex, wallClock) },
                    modifier = Modifier.size(48.dp)
                ) {
                    if (localLoading || dmesgState.isLoading) {
                        CircularProgressIndicator(color = cs.primary, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = localizedUiText("Segarkan"),
                            tint = cs.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                IconButton(
                    onClick = {
                        if (localEntries.isNotEmpty()) {
                            val allText = localEntries.joinToString("\n") { it.rawLine }
                            coroutineScope.launch {
                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("dmesg", allText)))
                                snackbarHostState?.showSnackbar(
                                    localizeUiText(context, "${localEntries.size} baris log disalin ke papan klip")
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
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 4. Virtualized Log Output Terminal Box (Horizontal scroll guarded from parent pager)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cs.surfaceContainerLowest,
                border = BorderStroke(0.8.dp, cs.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
            ) {
                if (localLoading && localEntries.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = cs.primary, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Membaca ring buffer kernel...", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                        }
                    }
                } else if (localEntries.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Tidak ada entri log yang cocok dengan filter '$searchFilter'",
                            color = cs.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .guardParentPagerSwipe()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .width(980.dp)
                                .padding(10.dp)
                        ) {
                            itemsIndexed(localEntries, key = { idx, _ -> "card_dm_$idx" }) { _, entry ->
                                val lineColor = when (entry.severity) {
                                    "err" -> cs.error
                                    "warn" -> sem.warn
                                    "ok" -> sem.safe
                                    "pri" -> cs.primary
                                    else -> cs.onSurface
                                }
                                val ts = if (wallClock) entry.wallTime else entry.bootTime
                                Text(
                                    text = "[$ts] ${entry.body}",
                                    color = lineColor,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    softWrap = false,
                                    maxLines = 1
                                )
                            }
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
                accentColor = cs.primary
            )
        }
    }
}
