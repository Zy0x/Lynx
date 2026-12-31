package com.noir.lynx.feature.scripts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.CpuProcessInfo
import com.noir.lynx.data.CpuSysfsNodeProbe
import com.noir.lynx.data.LynxCpuTelemetryRepository
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.cpu.ui.TopProcessListCard
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.system.ui.CustomScriptManagerCard
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.deleteCustomScript
import com.noir.lynx.ui.executeCustomScript
import com.noir.lynx.ui.saveCustomScript
import kotlinx.coroutines.launch

/**
 * ScriptsAndProcessesSubscreen — Centralized root utilities inside Halaman Alat:
 * Tab 0: Custom root shell scripts & boot hooks
 * Tab 1: Active CPU process inspector (renice, affinity pin, stop)
 * Tab 2: Live sysfs node permission & value probe
 */
@Composable
fun ScriptsAndProcessesSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    initialTab: Int = 0,
    initialTabRequestKey: Int = 0,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id
    val screenBg = if (isDark) cs.background else cs.surfaceContainerHigh
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    LaunchedEffect(initialTab, initialTabRequestKey) {
        if (initialTabRequestKey > 0) selectedTab = initialTab.coerceIn(0, 2)
    }

    var sysfsProbes by remember { mutableStateOf<List<CpuSysfsNodeProbe>>(emptyList()) }
    var sysfsLoading by remember { mutableStateOf(false) }
    var procList by remember { mutableStateOf<List<CpuProcessInfo>>(LynxRepository.getCachedTopProcesses()) }
    var procLoading by remember { mutableStateOf(false) }

    val sched = uiState.schedulerInfo
    val isMtk = sched.isPpmSupported || sched.isMtkCciSupported || sched.isMtkPowerModeSupported ||
        uiState.socPlatformName.contains("MediaTek", ignoreCase = true) ||
        uiState.socPlatformName.contains("Helio", ignoreCase = true) ||
        uiState.socPlatformName.contains("Dimensity", ignoreCase = true)
    val isQcom = !isMtk && (
        sched.isQcomBoostSupported ||
            sched.isQcomDevfreqBusSupported ||
            uiState.socPlatformName.contains("Snapdragon", ignoreCase = true) ||
            uiState.socPlatformName.contains("Qualcomm", ignoreCase = true)
        )

    fun loadProcesses() {
        if (procLoading) return
        procLoading = true
        scope.launch {
            try {
                val fresh = LynxCpuTelemetryRepository.readTopCpuProcesses()
                if (fresh.isNotEmpty()) procList = fresh
            } finally {
                procLoading = false
            }
        }
    }

    fun loadSysfsProbes() {
        if (sysfsLoading) return
        sysfsLoading = true
        scope.launch {
            try {
                sysfsProbes = LynxRepository.probeCpuSysfsNodes(uiState.clusters, isQcom)
            } finally {
                sysfsLoading = false
            }
        }
    }

    LaunchedEffect(selectedTab) {
        when (selectedTab) {
            1 -> if (!procLoading) loadProcesses()
            2 -> if (sysfsProbes.isEmpty()) loadSysfsProbes()
        }
    }

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Skrip & proses", "Scripts & processes"),
            subtitle = L("Skrip root, proses aktif & cek sysfs", "Root scripts, active processes & sysfs check"),
            onBack = onBack,
            backContentDescription = L("Kembali", "Back"),
            categoryIcon = Icons.Rounded.Terminal,
            categoryAccent = cs.primary,
            containerColor = screenBg,
            showDivider = isScrolled,
            actions = {
                if (selectedTab != 0) {
                    IconButton(
                        onClick = {
                            if (selectedTab == 1) loadProcesses()
                            else loadSysfsProbes()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = L("Muat ulang", "Refresh"),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        )

        LynxSegmentedTabRow(
            tabs = listOf(
                LynxTabItem(L("Skrip root", "Scripts"), Icons.Rounded.Code),
                LynxTabItem(L("Proses", "Processes"), Icons.Rounded.Memory),
                LynxTabItem(L("Node sysfs", "Sysfs"), Icons.Rounded.VerifiedUser)
            ),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp + navBottom),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                0 -> item(key = "tab_scripts") {
                    CustomScriptManagerCard(
                        scripts = uiState.customScripts,
                        onExecute = { viewModel.executeCustomScript(it) },
                        onSave = { viewModel.saveCustomScript(it) },
                        onDelete = { viewModel.deleteCustomScript(it) }
                    )
                }

                1 -> item(key = "tab_processes") {
                    if (procLoading && procList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = cs.primary, strokeWidth = 2.5.dp)
                        }
                    } else {
                        TopProcessListCard(
                            procs = procList,
                            clusters = uiState.clusters
                        )
                    }
                }

                else -> {
                    if (sysfsLoading) {
                        item(key = "sysfs_loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = cs.primary, strokeWidth = 2.5.dp)
                            }
                        }
                    } else {
                        val existing = sysfsProbes.filter { it.exists }
                        val grouped = existing.groupBy { probe ->
                            when {
                                probe.path.contains("/cpufreq/policy") -> L("Kluster CPU", "CPU clusters")
                                probe.path.contains("uclamp") || probe.path.contains("stune") -> L("Penjadwal tugas", "Task scheduler")
                                probe.path.contains("ppm") || probe.path.contains("cpufreq_") || probe.path.contains("msm_") || probe.path.contains("cpu_boost") || probe.path.contains("devfreq") -> L("Platform chipset", "Chipset platform")
                                else -> L("Subsistem kernel", "Kernel subsystem")
                            }
                        }
                        item(key = "sysfs_summary") {
                            val writable = existing.count { it.writable }
                            val readonly = existing.count { !it.writable }
                            Text(
                                text = L(
                                    "${existing.size} node ditemukan · $writable dapat ditulis · $readonly hanya baca",
                                    "${existing.size} nodes found · $writable writable · $readonly read-only"
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                        grouped.forEach { (groupName, rows) ->
                            item(key = "sysfs_grp_$groupName") {
                                SettingsGroupLabel(text = groupName)
                                SettingsGroupCard {
                                    rows.forEachIndexed { idx, p ->
                                        if (idx > 0) SettingsInsetDivider(startPadding = 16.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = p.path,
                                                    color = cs.onSurface,
                                                    fontSize = 11.5.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = p.liveValue.ifBlank { "—" },
                                                    color = cs.onSurfaceVariant,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (p.writable) sem.safe.copy(alpha = 0.14f) else cs.surfaceContainerHighest
                                            ) {
                                                Text(
                                                    text = if (p.writable) "RW" else "RO",
                                                    color = if (p.writable) {
                                                        if (isDark) sem.safe else sem.onSafeContainer
                                                    } else cs.onSurfaceVariant,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = FontFamily.Monospace,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
