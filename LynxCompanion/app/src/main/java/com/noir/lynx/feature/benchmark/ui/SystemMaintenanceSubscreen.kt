package com.noir.lynx.feature.benchmark.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.BenchmarkResourceSummary
import com.noir.lynx.data.LynxBenchmarkRepository
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.refreshKernelSummary
import com.noir.lynx.ui.refreshState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MaintConfirm(
    val action: String,
    val title: String,
    val body: String,
    val confirmLabel: String,
    val isDestructive: Boolean
)

/**
 * SystemMaintenanceSubscreen — Dedicated System Maintenance page separated from Benchmark Lab.
 * Provides live RAM/Swap/Storage overview, independent per-row busy states, confirmation sheets,
 * and last-run timestamps with zero duplicate diagnostic ZIP buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemMaintenanceSubscreen(
    viewModel: LynxViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id

    var summary by remember { mutableStateOf(BenchmarkResourceSummary()) }
    val busyMap = remember { mutableStateMapOf<String, Boolean>() }
    val lastRunMap = remember { mutableStateMapOf<String, String>() }
    var confirmSpec by remember { mutableStateOf<MaintConfirm?>(null) }

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    fun refreshSummary() {
        scope.launch { summary = LynxBenchmarkRepository.readResourceSummary() }
    }

    fun runAction(action: String) {
        if (busyMap[action] == true) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        busyMap[action] = true
        scope.launch {
            val (ok, msg) = LynxRepository.executeQuickMaintenance(action)
            busyMap[action] = false
            if (ok) {
                lastRunMap[action] = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            refreshSummary()
            if (action == "drop_caches" || action == "compact_memory" || action == "reset_to_stock") {
                viewModel.refreshState()
                viewModel.refreshKernelSummary()
            }
        }
    }

    LaunchedEffect(Unit) { refreshSummary() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Pemeliharaan sistem", "System maintenance"),
            subtitle = L("Penyimpanan, RAM, audio & reset", "Storage, RAM, audio & reset"),
            onBack = onBack,
            backContentDescription = L("Kembali ke Alat", "Back to Tools"),
            categoryIcon = Icons.Rounded.Build,
            categoryAccent = cs.primary,
            actions = {
                IconButton(onClick = { refreshSummary() }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.Refresh, L("Segarkan", "Refresh"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        )
        HorizontalDivider(
            color = if (isScrolled) cs.outlineVariant.copy(alpha = 0.42f) else Color.Transparent,
            thickness = 0.6.dp
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            item(key = "res_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = L("Kondisi sumber daya", "Resource status"),
                            color = cs.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val ramText = if (summary.memAvailableMb >= 0L) {
                                String.format(Locale.US, "%.1f GB", summary.memAvailableMb / 1024f)
                            } else "—"
                            val swapText = if (summary.swapUsedPct >= 0) "${summary.swapUsedPct}%" else "—"
                            val dataText = if (summary.dataFreeGb >= 0f) {
                                String.format(Locale.US, "%.0f GB", summary.dataFreeGb)
                            } else "—"
                            val dataTone = if (summary.dataFreeGb in 0f..5f) sem.warn else sem.safe

                            MaintStatTile(
                                label = L("RAM bebas", "Free RAM"),
                                value = ramText,
                                sub = L("Tersedia", "Available"),
                                valueColor = cs.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            MaintStatTile(
                                label = "Swap",
                                value = swapText,
                                sub = L("Terpakai", "Used"),
                                valueColor = cs.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            MaintStatTile(
                                label = "/data",
                                value = dataText,
                                sub = L("Kosong", "Free"),
                                valueColor = dataTone,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item(key = "grp_daily") {
                SettingsGroupLabel(L("Perawatan harian", "Daily care"))
                SettingsGroupCard {
                    MaintActionRow(
                        icon = Icons.Rounded.Storage,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Optimasi penyimpanan", "Optimize storage"),
                        subtitle = L("FSTRIM /data & rapikan database", "FSTRIM /data & tidy databases") +
                            (lastRunMap["fstrim"]?.let { " · ${L("Terakhir", "Last")} $it" } ?: ""),
                        buttonLabel = L("Jalankan", "Run"),
                        isBusy = busyMap["fstrim"] == true,
                        isPrimaryTonal = true,
                        onClick = { runAction("fstrim") }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Bersihkan memori & cache", "Clean memory & cache"),
                        subtitle = L("Kompaksi RAM & drop_caches (blobcache shader aman)", "Compact RAM & drop_caches (shader blobcache kept)") +
                            (lastRunMap["drop_caches"]?.let { " · ${L("Terakhir", "Last")} $it" } ?: ""),
                        buttonLabel = L("Bersihkan", "Clean"),
                        isBusy = busyMap["drop_caches"] == true || busyMap["compact_memory"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "drop_caches",
                                title = L("Bersihkan memori & cache?", "Clean memory & cache?"),
                                body = L(
                                    "Memadatkan RAM sementara dan membersihkan pagecache. Cache shader/EGL blobcache vendor tetap dipertahankan agar game tidak tersendat.",
                                    "Clears temporary pagecache without touching vendor EGL/shader blob caches so games stay smooth."
                                ),
                                confirmLabel = L("Bersihkan", "Clean"),
                                isDestructive = false
                            )
                        }
                    )
                }
            }

            item(key = "grp_services") {
                SettingsGroupLabel(L("Layanan & log", "Services & logs"))
                SettingsGroupCard {
                    MaintActionRow(
                        icon = Icons.Rounded.Refresh,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Mulai ulang audio", "Restart audio server"),
                        subtitle = L("Pulihkan audioserver saat suara macet atau hilang", "Recover audioserver if sound freezes or drops") +
                            (lastRunMap["restart_audioserver"]?.let { " · ${L("Terakhir", "Last")} $it" } ?: ""),
                        buttonLabel = L("Mulai ulang", "Restart"),
                        isBusy = busyMap["restart_audioserver"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "restart_audioserver",
                                title = L("Mulai ulang layanan audio?", "Restart audio server?"),
                                body = L(
                                    "Audio yang sedang diputar akan terputus sebentar lalu menyambung ulang secara otomatis.",
                                    "Playing audio will briefly pause while audioserver restarts automatically."
                                ),
                                confirmLabel = L("Mulai ulang", "Restart"),
                                isDestructive = false
                            )
                        }
                    )
                    SettingsInsetDivider(startPadding = 54.dp)
                    MaintActionRow(
                        icon = Icons.Rounded.Terminal,
                        iconTint = cs.onSurfaceVariant,
                        title = L("Bersihkan buffer log", "Flush log buffers"),
                        subtitle = L("Kosongkan dmesg & logcat sementara", "Clear temporary dmesg & logcat buffers") +
                            (lastRunMap["flush_logs"]?.let { " · ${L("Terakhir", "Last")} $it" } ?: ""),
                        buttonLabel = L("Kosongkan", "Flush"),
                        isBusy = busyMap["flush_logs"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "flush_logs",
                                title = L("Kosongkan buffer log?", "Flush log buffers?"),
                                body = L(
                                    "Riwayat dmesg dan logcat saat ini akan dikosongkan. Pastikan Anda tidak sedang menyelidiki crash atau panas berlebih.",
                                    "Current dmesg and logcat ring buffers will be cleared. Make sure you are not diagnosing an issue."
                                ),
                                confirmLabel = L("Kosongkan", "Flush"),
                                isDestructive = true
                            )
                        }
                    )
                }
            }

            item(key = "grp_recovery") {
                SettingsGroupLabel(L("Pemulihan", "Recovery"))
                SettingsGroupCard {
                    MaintActionRow(
                        icon = Icons.Rounded.RestartAlt,
                        iconTint = sem.warn,
                        title = L("Reset kernel ke bawaan", "Reset kernel to stock"),
                        subtitle = L("Kembalikan CPU, GPU, suhu & I/O tanpa ubah partisi", "Revert CPU, GPU, thermal & I/O without touching partitions") +
                            (lastRunMap["reset_to_stock"]?.let { " · ${L("Terakhir", "Last")} $it" } ?: ""),
                        buttonLabel = L("Reset", "Reset"),
                        isBusy = busyMap["reset_to_stock"] == true,
                        isPrimaryTonal = false,
                        onClick = {
                            confirmSpec = MaintConfirm(
                                action = "reset_to_stock",
                                title = L("Reset kernel ke bawaan?", "Reset kernel to stock?"),
                                body = L(
                                    "Seluruh setelan CPU, GPU, termal, dan I/O dikembalikan ke standar pabrik tanpa memodifikasi partisi boot.",
                                    "All CPU, GPU, thermal, and I/O settings revert to stock without touching boot partitions."
                                ),
                                confirmLabel = L("Reset aman", "Safe reset"),
                                isDestructive = false
                            )
                        }
                    )
                }
                Text(
                    text = L(
                        "Untuk ekspor log sistem lengkap (.zip), gunakan menu Pengaturan → Ekspor paket diagnostik.",
                        "For full system diagnostic archives (.zip), use Settings → Export diagnostic package."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 11.4.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
                )
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(36.dp).navigationBarsPadding())
            }
        }
    }

    confirmSpec?.let { spec ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { confirmSpec = null },
            sheetState = sheetState,
            containerColor = if (isDark) cs.surfaceContainerLow else cs.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(spec.title, color = cs.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = spec.body,
                        color = cs.onSurfaceVariant,
                        fontSize = 12.8.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { confirmSpec = null },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = settingsControlTrackColor(),
                            contentColor = cs.onSurface
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                    ) {
                        Text(L("Batal", "Cancel"), fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            val act = spec.action
                            confirmSpec = null
                            runAction(act)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (spec.isDestructive) cs.error else cs.primary,
                            contentColor = if (spec.isDestructive) cs.onError else cs.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                    ) {
                        Text(spec.confirmLabel, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MaintStatTile(
    label: String,
    value: String,
    sub: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = settingsControlTrackColor(),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                value,
                color = valueColor,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(sub, color = cs.onSurfaceVariant.copy(alpha = 0.78f), fontSize = 10.2.sp, maxLines = 1)
        }
    }
}

@Composable
private fun MaintActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    buttonLabel: String,
    isBusy: Boolean,
    isPrimaryTonal: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(21.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = cs.onSurface, fontSize = 13.7.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.3.sp, lineHeight = 15.sp)
        }
        FilledTonalButton(
            onClick = onClick,
            enabled = !isBusy,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (isPrimaryTonal) cs.primaryContainer else settingsControlTrackColor(),
                contentColor = if (isPrimaryTonal) cs.onPrimaryContainer else cs.onSurface
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
        ) {
            if (isBusy) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp), color = cs.onSurfaceVariant)
            } else {
                Text(buttonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}
