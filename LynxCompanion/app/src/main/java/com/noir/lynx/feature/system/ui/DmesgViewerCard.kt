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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.DmesgLogState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxSnackbar
import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
import com.noir.lynx.feature.system.model.DmesgEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private data class DmesgFilterPreset(
    val key: String,
    val labelId: String,
    val labelEn: String,
    val pattern: String,
    val isRegex: Boolean,
    val icon: ImageVector
)

private val DMESG_FILTER_PRESETS = listOf(
    DmesgFilterPreset("all", "Semua", "All", "", false, Icons.AutoMirrored.Filled.List),
    DmesgFilterPreset("err", "Error & Panic", "Errors & Panic", "error|panic|fatal|fail|oops", true, Icons.Default.ErrorOutline),
    DmesgFilterPreset("cpu", "CPU & Jadwal", "CPU & Schedule", "cpu|sched", true, Icons.Default.Speed),
    DmesgFilterPreset("gpu", "GPU & Driver", "GPU & Drivers", "kgsl|gpu|mali", true, Icons.Default.SportsEsports),
    DmesgFilterPreset("thermal", "Suhu", "Thermal", "thermal|temp", true, Icons.Default.Thermostat),
    DmesgFilterPreset("battery", "Daya & Baterai", "Power & Battery", "battery|charger", true, Icons.Default.BatteryChargingFull),
    DmesgFilterPreset("wifi", "Wi-Fi", "Wi-Fi", "wlan|wifi|cfg80211", true, Icons.Default.Wifi),
    DmesgFilterPreset("mem", "Memori & ZRAM", "Memory & ZRAM", "zram|oom|lmk", true, Icons.Default.Memory)
)

private fun bi(isEn: Boolean, id: String, en: String): String = if (isEn) en else id

@Composable
fun DmesgViewerCard(
    dmesgState: DmesgLogState,
    onLoadLogs: (String) -> Unit,
    onExport: () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isEn = remember(context, configuration) { AppLocale.isEnglish(context) }
    val clipboard = LocalClipboard.current
    val snackbarHostState = LocalLynxSnackbar.current
    val coroutineScope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current

    var searchFilter by remember { mutableStateOf(dmesgState.filter) }
    var useRegex by remember { mutableStateOf(dmesgState.filter.contains('|')) }
    var wallClock by remember { mutableStateOf(true) }
    var activeFilterKey by remember {
        mutableStateOf(
            DMESG_FILTER_PRESETS.firstOrNull { it.pattern.equals(dmesgState.filter, ignoreCase = true) }?.key
                ?: if (dmesgState.filter.isBlank()) "all" else "custom"
        )
    }

    // Use LogDiagnosticsRepository directly so regex presets execute with grep -iE
    // instead of the legacy grep -iF path.
    var localEntries by remember { mutableStateOf<List<DmesgEntry>>(emptyList()) }
    var localLoading by remember { mutableStateOf(false) }
    var hasLoadedOnce by remember { mutableStateOf(false) }
    var fetchJob by remember { mutableStateOf<Job?>(null) }
    var debounceJob by remember { mutableStateOf<Job?>(null) }

    fun reloadImmediate(query: String, isRegex: Boolean, useWall: Boolean) {
        debounceJob?.cancel()
        debounceJob = null
        fetchJob?.cancel()
        localLoading = true
        fetchJob = coroutineScope.launch {
            val loaded = LogDiagnosticsRepository.readDmesgEntries(
                filter = query,
                isRegex = isRegex,
                limit = 200,
                wallClock = useWall
            )
            if (!isActive) return@launch
            localEntries = loaded
            hasLoadedOnce = true
            localLoading = false
        }
    }

    fun scheduleReloadDebounced(query: String, isRegex: Boolean, useWall: Boolean) {
        debounceJob?.cancel()
        fetchJob?.cancel()
        localLoading = true
        debounceJob = coroutineScope.launch {
            delay(250L)
            if (!isActive) return@launch
            val loaded = LogDiagnosticsRepository.readDmesgEntries(
                filter = query,
                isRegex = isRegex,
                limit = 200,
                wallClock = useWall
            )
            if (!isActive) return@launch
            localEntries = loaded
            hasLoadedOnce = true
            localLoading = false
        }
    }

    LaunchedEffect(Unit) {
        if (!hasLoadedOnce) {
            reloadImmediate(searchFilter, useRegex, wallClock)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            debounceJob?.cancel()
            fetchJob?.cancel()
        }
    }

    val errorCount = remember(localEntries) { localEntries.count { it.severity == "err" } }
    val warnCount = remember(localEntries) { localEntries.count { it.severity == "warn" } }
    val totalLogs = localEntries.size
    val isBusy = localLoading || dmesgState.isLoading

    LynxCard(
        title = bi(isEn, "Log Kernel (dmesg)", "Kernel Log (dmesg)"),
        subtitle = bi(
            isEn,
            "Catatan langsung dari kernel untuk cek kestabilan sistem.",
            "Live kernel records for checking system stability."
        ),
        icon = Icons.Default.Description,
        accentColor = cs.primary
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Severity Counter Ribbon (neutral "—" until first load completes)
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
                        Text(
                            text = if (hasLoadedOnce) "$totalLogs" else "—",
                            color = if (hasLoadedOnce) cs.onSurface else cs.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = bi(isEn, "Total", "Total"),
                            color = cs.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val showErr = hasLoadedOnce && errorCount > 0
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (showErr) cs.errorContainer.copy(alpha = 0.45f) else cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, if (showErr) cs.error.copy(alpha = 0.45f) else cs.outlineVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (hasLoadedOnce) "$errorCount" else "—",
                            color = if (showErr) cs.error else cs.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = bi(isEn, "Error & Panic", "Errors & Panic"),
                            color = if (showErr) cs.error else cs.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val showWarn = hasLoadedOnce && warnCount > 0
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (showWarn) sem.warnContainer.copy(alpha = 0.45f) else cs.surfaceContainerLowest,
                    border = BorderStroke(0.6.dp, if (showWarn) sem.warn.copy(alpha = 0.45f) else cs.outlineVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (hasLoadedOnce) "$warnCount" else "—",
                            color = if (showWarn) sem.warn else cs.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = bi(isEn, "Peringatan", "Warnings"),
                            color = if (showWarn) sem.warn else cs.onSurfaceVariant,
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
                                val isSelected = activeFilterKey == preset.key
                                val label = if (isEn) preset.labelEn else preset.labelId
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
                                        activeFilterKey = preset.key
                                        searchFilter = preset.pattern
                                        useRegex = preset.isRegex
                                        reloadImmediate(preset.pattern, preset.isRegex, wallClock)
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
                                            text = label,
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
                        activeFilterKey = if (it.isBlank()) "all" else "custom"
                        scheduleReloadDebounced(it, useRegex, wallClock)
                    },
                    placeholder = bi(
                        isEn,
                        "Cari kata kunci atau pola (a|b)...",
                        "Search keyword or pattern (a|b)..."
                    ),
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
                            reloadImmediate(searchFilter, useRegex, wallClock)
                        }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (wallClock) bi(isEn, "Jam nyata", "Clock") else bi(isEn, "Waktu boot", "Boot time"),
                            color = cs.onPrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                IconButton(
                    onClick = { reloadImmediate(searchFilter, useRegex, wallClock) },
                    modifier = Modifier.size(48.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(color = cs.primary, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = bi(isEn, "Segarkan", "Refresh"),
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
                                    bi(isEn, "${localEntries.size} baris disalin", "${localEntries.size} lines copied")
                                )
                            }
                        } else {
                            coroutineScope.launch {
                                snackbarHostState?.showSnackbar(
                                    bi(isEn, "Belum ada log untuk disalin", "No logs to copy yet")
                                )
                            }
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = bi(isEn, "Salin log", "Copy log"),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 4. Virtualized Log Output Terminal Box with smooth loading strip (keeps previous lines visible)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cs.surfaceContainerLowest,
                border = BorderStroke(0.8.dp, cs.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    LynxIndeterminateStrip(visible = isBusy && hasLoadedOnce)
                    when {
                        !hasLoadedOnce || (isBusy && localEntries.isEmpty()) -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LynxProgressCard(
                                    title = bi(isEn, "Memuat log kernel…", "Loading kernel log…"),
                                    subtitle = bi(
                                        isEn,
                                        "Membaca catatan terbaru dari sistem.",
                                        "Reading latest entries from the system."
                                    )
                                )
                                LynxSkeletonList(rowCount = 3, showIcon = false)
                            }
                        }
                        localEntries.isEmpty() -> {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = bi(
                                        isEn,
                                        "Tidak ada log yang cocok dengan filter ini.",
                                        "No logs match this filter."
                                    ),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.8.sp
                                )
                            }
                        }
                        else -> {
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
                }
            }

            Spacer(Modifier.height(10.dp))

            // 5. Export Diagnostic Bundle (.zip)
            LynxActionButton(
                text = bi(isEn, "Ekspor paket diagnostik (.zip)", "Export diagnostic bundle (.zip)"),
                icon = Icons.Default.FileDownload,
                onClick = onExport,
                accentColor = cs.primary
            )
        }
    }
}
