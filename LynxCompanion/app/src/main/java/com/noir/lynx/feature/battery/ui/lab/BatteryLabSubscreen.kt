package com.noir.lynx.feature.battery.ui.lab

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.noir.lynx.R
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.BatteryDetails
import com.noir.lynx.data.BatteryFastSample
import com.noir.lynx.data.ChargingConfig
import com.noir.lynx.data.LynxBatteryTelemetryRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.WakelockItem
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxLivePulseDot
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSmoothProgressBar
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.battery.lab.BatteryLabEvent
import com.noir.lynx.feature.battery.lab.BatteryLabPhase
import com.noir.lynx.feature.battery.lab.BatteryLabSessionManager
import com.noir.lynx.feature.battery.lab.BatteryMinuteBucket
import com.noir.lynx.feature.battery.lab.SavedBatteryLabSession
import com.noir.lynx.feature.battery.ui.ChargingSparklineWaveform
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.SettingsNavRow
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.service.LynxBatteryLabService
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.calibrateBatteryStats
import com.noir.lynx.ui.refreshBatteryDetails
import com.noir.lynx.ui.refreshBatteryHealth
import com.noir.lynx.ui.refreshWakelocks
import com.noir.lynx.ui.restoreDozeTimer
import com.noir.lynx.ui.toggleAggressiveDoze
import com.noir.lynx.ui.toggleWakelockBlocked
import com.noir.lynx.ui.triggerDozeDeepSleep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

private data class WlHumanInfo(
    val title: String,
    val role: String,
    val impact: String,
    val risky: Boolean
)

private fun describeWakelock(name: String, en: Boolean): WlHumanInfo {
    val low = name.lowercase(Locale.ROOT)
    return when {
        low.contains("qcom_rx") || (low.contains("rx") && low.contains("wake")) -> WlHumanInfo(
            if (en) "Mobile & network data" else "Penerimaan data / jaringan",
            if (en) "Briefly wakes the phone for incoming data packets (chat, email, alerts)." else "Membangunkan ponsel sebentar saat ada paket data masuk (chat, email, notifikasi).",
            if (en) "Incoming messages may arrive delayed while the screen stays off." else "Notifikasi pesan bisa masuk terlambat saat layar lama mati.",
            true
        )
        low.contains("alarmtimer") || low.contains("alarm") -> WlHumanInfo(
            if (en) "System alarms & timers" else "Alarm & pengingat sistem",
            if (en) "Keeps morning alarms, calendar reminders, and scheduled tasks on time." else "Menjaga jadwal alarm pagi, pengingat kalender, dan tugas berkala.",
            if (en) "Alarms or reminders may ring late or be skipped." else "Alarm atau pengingat bisa berbunyi terlambat atau terlewat.",
            true
        )
        low.contains("powermanagerservice") -> WlHumanInfo(
            if (en) "Android power manager" else "Manajemen daya Android",
            if (en) "Core Android power manager coordinating active apps and services." else "Pengatur daya inti Android yang mengoordinasikan banyak aplikasi sekaligus.",
            if (en) "Best left normal so core services remain stable." else "Sebaiknya dibiarkan normal agar layanan inti tetap stabil.",
            true
        )
        low.contains("wlan") || low.contains("wifi") -> WlHumanInfo(
            if (en) "Wi-Fi wake-on-packet" else "Bangun lewat Wi-Fi",
            if (en) "Listens for incoming Wi-Fi events (calls, chat, sync) during sleep." else "Menerima sinyal Wi-Fi (panggilan, chat, sinkronisasi) saat ponsel tidur.",
            if (en) "Wi-Fi alerts or calls may be delayed while the screen is off." else "Notifikasi atau panggilan Wi-Fi bisa tertunda saat layar mati.",
            true
        )
        low.contains("bluetooth") || low.contains("hal_bt") -> WlHumanInfo(
            if (en) "Bluetooth service" else "Layanan Bluetooth",
            if (en) "Maintains links to watches, earbuds, or other Bluetooth devices." else "Menjaga koneksi smartwatch, TWS, atau perangkat Bluetooth lain.",
            if (en) "Usually safe if you don't use Bluetooth accessories while sleeping." else "Relatif aman bila tidak memakai aksesori Bluetooth saat tidur.",
            false
        )
        low.contains("netlink") -> WlHumanInfo(
            if (en) "Internal network link" else "Koneksi jaringan internal",
            if (en) "Brief status messages between Android's internal network modules." else "Komunikasi singkat antar modul jaringan di dalam sistem Android.",
            if (en) "Generally safe to test unless using network monitoring apps." else "Umumnya aman dicoba bila tidak dipakai aplikasi pemantau jaringan.",
            false
        )
        else -> WlHumanInfo(
            name,
            if (en) "Briefly keeps the phone awake in the background." else "Menahan perangkat tetap terjaga sejenak di latar belakang.",
            if (en) "If notifications or sync act up, switch back to Normal." else "Bila muncul kendala notifikasi atau koneksi, kembalikan ke Normal.",
            low.contains("rx") || low.contains("timer") || low.contains("modem") || low.contains("ril")
        )
    }
}

private fun fmtMsHuman(ms: Long, en: Boolean): String {
    if (ms < 1000L) return if (en) "< 1s" else "< 1 dtk"
    val sec = (ms / 1000L).coerceAtLeast(1L)
    if (sec < 60L) return if (en) "${sec}s" else "$sec dtk"
    val m = sec / 60L
    val s = sec % 60L
    return if (en) "${m}m${if (s > 0) " ${s}s" else ""}" else "$m mnt${if (s > 0) " $s dtk" else ""}"
}

private fun fmtMah(v: Int, en: Boolean): String =
    NumberFormat.getIntegerInstance(if (en) Locale.US else Locale.forLanguageTag("id-ID")).format(v)

private sealed interface BatSheet {
    data object Guide : BatSheet
    data class Metric(val key: String) : BatSheet
    data object Stages : BatSheet
    data object Milestones : BatSheet
    data object TuningInfo : BatSheet
    data class Events(val list: List<BatteryLabEvent>, val subtitle: String) : BatSheet
    data class Wakelock(val item: WakelockItem) : BatSheet
    data class SessionDetail(val session: SavedBatteryLabSession) : BatSheet
    data class SessionReport(val session: SavedBatteryLabSession) : BatSheet
}

/**
 * BatteryLabSubscreen — Human-first 2-tab Battery & Power Lab matching Settings v3.4.249.
 * Zero checkmark slop, zero hardcoded IC names, zero fake 1000 mAh fallbacks.
 * Recording runs independently inside LynxBatteryLabService so screen-off & app-close never drop data.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryLabSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onBack: () -> Unit,
    onNavigateToTuningBattery: () -> Unit = {}
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val en = AppLocale.isEnglish(context)
    fun L(id: String, enTxt: String) = if (en) enTxt else id

    val sessionState by BatteryLabSessionManager.sessionState.collectAsState()
    val savedSessions by BatteryLabSessionManager.savedSessions.collectAsState()
    val sessionsLoaded by BatteryLabSessionManager.sessionsLoaded.collectAsState()
    val details = uiState.batteryDetails
    val health = uiState.batteryHealthStats
    val chgCfg: ChargingConfig = uiState.state.charging

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var chartMode by rememberSaveable { mutableStateOf("live") } // live | watt | temp
    var chartView by rememberSaveable { mutableStateOf("summary") } // summary | scroll
    var selMinIdx by remember { mutableStateOf<Int?>(null) }
    var wlExpanded by rememberSaveable { mutableStateOf(false) }
    var pipeTech by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf<BatSheet?>(null) }
    var sessionToDelete by remember { mutableStateOf<SavedBatteryLabSession?>(null) }
    var showClearAll by remember { mutableStateOf(false) }
    var isExportingZip by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var displayElapsedSec by remember { mutableStateOf(sessionState.elapsedSeconds) }
    var previewFast by remember { mutableStateOf<BatteryFastSample?>(null) }
    var previewSamples by remember {
        mutableStateOf(details?.currentHistorySamples.orEmpty().takeLast(48))
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun refreshHealthTab() {
        if (isRefreshing || sessionState.isRunning || sessionState.phase != BatteryLabPhase.IDLE) return
        isRefreshing = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    viewModel.refreshWakelocks(silent = true)
                    viewModel.refreshBatteryHealth()
                    withContext(Dispatchers.IO) {
                        BatteryLabSessionManager.loadSessions(context)
                    }
                    delay(450L)
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            BatteryLabSessionManager.loadSessions(context)
        }
    }

    // Genuine 1 Hz live preview while idle & RESUMED (pauses automatically when screen off / backgrounded).
    // When RECORDING, LynxBatteryLabService owns the 1 Hz stream so we don't duplicate root shell reads.
    LaunchedEffect(lifecycleOwner, sessionState.phase) {
        if (sessionState.phase != BatteryLabPhase.IDLE) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var tick = 0
            while (isActive) {
                if (tick == 0 || tick % 12 == 0) {
                    viewModel.refreshBatteryDetails(forceDeepStats = false)
                }
                val snap = withTimeoutOrNull(1200L) {
                    LynxBatteryTelemetryRepository.readBatteryFastSnapshot(context)
                }
                if (snap != null) {
                    previewFast = snap
                    previewSamples = (previewSamples + snap.currentMa.toFloat()).takeLast(48)
                }
                tick++
                delay(1000L)
            }
        }
    }

    // Keep preview waveform continuous right after a recording finishes.
    LaunchedEffect(sessionState.phase) {
        if (sessionState.phase == BatteryLabPhase.IDLE && sessionState.liveCurrentSamples.isNotEmpty()) {
            previewSamples = sessionState.liveCurrentSamples.takeLast(48)
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 1 && !uiState.wakelocksLoaded && !uiState.isLoadingWakelocks) {
            viewModel.refreshWakelocks()
        }
    }

    LaunchedEffect(lifecycleOwner, sessionState.isRunning, sessionState.startTimestampMs, sessionState.elapsedSeconds) {
        if (!sessionState.isRunning || sessionState.startTimestampMs <= 0L) {
            displayElapsedSec = sessionState.elapsedSeconds
        } else {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    displayElapsedSec = ((System.currentTimeMillis() - sessionState.startTimestampMs) / 1000L).coerceAtLeast(0L)
                    kotlinx.coroutines.delay(1000L)
                }
            }
        }
    }

    val isRecordingPhase = sessionState.phase == BatteryLabPhase.RECORDING || sessionState.isRunning
    val isStartingPhase = sessionState.phase == BatteryLabPhase.STARTING
    val isStoppingPhase = sessionState.phase == BatteryLabPhase.STOPPING
    val useSessionLive = sessionState.phase != BatteryLabPhase.IDLE &&
        (sessionState.currentVoltageMv > 0 || sessionState.currentLevel > 0 || sessionState.liveCurrentMa != 0)
    val fastSnap = previewFast

    val isPlugged = when {
        useSessionLive -> sessionState.liveIsPlugged
        fastSnap != null -> fastSnap.isPlugged
        else -> details?.isPlugged == true
    }
    val curLevel = when {
        useSessionLive && sessionState.currentLevel > 0 -> sessionState.currentLevel
        fastSnap != null -> fastSnap.level
        else -> details?.level ?: 0
    }
    val curVolt = when {
        useSessionLive && sessionState.currentVoltageMv > 0 -> sessionState.currentVoltageMv
        fastSnap != null && fastSnap.voltageMv > 0 -> fastSnap.voltageMv
        else -> details?.voltageMv ?: 0
    }
    val curMa = when {
        useSessionLive -> sessionState.liveCurrentMa
        fastSnap != null -> fastSnap.currentMa
        else -> details?.currentMa ?: 0
    }
    val curTemp = when {
        useSessionLive && sessionState.liveTempC > 0f -> sessionState.liveTempC
        fastSnap != null && fastSnap.tempC > 0f -> fastSnap.tempC
        else -> details?.tempC ?: 0f
    }
    val isCharging = when {
        useSessionLive -> sessionState.liveIsCharging || curMa > 50
        fastSnap != null -> fastSnap.isCharging
        else -> details?.isCharging == true || curMa > 50
    }
    val liveWatt = when {
        useSessionLive -> if (sessionState.liveWatt > 0f) sessionState.liveWatt else BatteryLabSessionManager.computeWatt(null, curVolt, curMa)
        fastSnap != null -> fastSnap.watt
        else -> BatteryLabSessionManager.computeWatt(details, curVolt, curMa)
    }
    val tempHigh = curTemp >= 43f
    val tempWarm = curTemp in 39f..42.99f
    val isLoading = details == null && previewFast == null && !useSessionLive

    val statusLine = when {
        isLoading -> L("Membaca sensor baterai...", "Reading battery sensors...")
        tempHigh -> L("Suhu cukup tinggi — jeda bermain game atau lepas casing tebal.", "Temp is high — pause gaming or remove thick cases.")
        isCharging -> L("Pengisian normal, suhu sejuk.", "Charging normally, temp is safe.")
        else -> L("Baterai sedang dipakai. Sambungkan pengisi daya untuk menguji kecepatan.", "On battery power. Connect a charger to test speed.")
    }

    val activeStageTitle = BatteryLabSessionManager.resolveStageName(curLevel, curMa, isPlugged, en)
    val limitSummary = run {
        val mode = when {
            chgCfg.bypassEnabled -> L("Mode bypass", "Bypass mode")
            chgCfg.extremeChargingEnabled -> L("Mode ekstrem", "Extreme mode")
            else -> L("Mode otomatis", "Auto mode")
        }
        L("Aktif: Batas ${chgCfg.maxBatteryPercent}% · $mode", "Active: ${chgCfg.maxBatteryPercent}% limit · $mode")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Lab baterai & daya", "Battery & power lab"),
            subtitle = L("Uji pengisian & kesehatan baterai", "Charging tests & battery health"),
            onBack = onBack,
            backContentDescription = L("Kembali ke Alat", "Back to Tools"),
            categoryIcon = Icons.Rounded.BatteryChargingFull,
            categoryAccent = cs.primary,
            actions = {
                IconButton(
                    onClick = { activeSheet = BatSheet.Guide },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = stringResource(R.string.bat_lab_guide_cd),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        )

        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshHealthTab() },
            enabled = activeTab == 1 && !sessionState.isRunning && activeSheet == null && sessionToDelete == null && !showClearAll,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            // Segmented 2-Tab Bar
            item(key = "seg_tabs") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = settingsControlTrackColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        listOf(
                            0 to stringResource(R.string.bat_lab_tab_charging),
                            1 to stringResource(R.string.bat_lab_tab_health)
                        ).forEach { (idx, label) ->
                            val selected = activeTab == idx
                            val bg by animateColorAsState(
                                if (selected) (if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest) else Color.Transparent,
                                tween(160),
                                label = "bat_tab_bg"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(bg)
                                    .clickable(role = Role.Tab) { activeTab = idx },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) cs.onSurface else cs.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (idx == 1 && savedSessions.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(cs.primary.copy(alpha = 0.2f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${savedSessions.size}",
                                                color = cs.primary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (activeTab == 0) {
                // ── TAB 0: PENGISIAN ────────────────────────────────────────
                item(key = "charging_hero") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest,
                        border = when {
                            sessionState.isRunning -> BorderStroke(1.dp, sem.safe.copy(alpha = 0.48f))
                            !isDark -> BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f))
                            else -> null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = L("Uji pengisian daya", "Charging test"),
                                        color = cs.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isRecordingPhase || isStartingPhase || isStoppingPhase) {
                                            LynxLivePulseDot(
                                                color = if (isStoppingPhase) sem.warn else sem.safe,
                                                size = 7.dp
                                            )
                                        } else {
                                            Box(
                                                Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(cs.onSurfaceVariant.copy(alpha = 0.45f))
                                            )
                                        }
                                        Text(
                                            text = when {
                                                isStartingPhase -> L("Memulai perekam...", "Starting recorder...")
                                                isStoppingPhase -> L("Menyimpan rekaman...", "Saving recording...")
                                                isRecordingPhase -> L("Sedang merekam...", "Recording...")
                                                isLoading -> L("Menunggu data", "Waiting for data")
                                                else -> L("Siap merekam", "Ready to record")
                                            },
                                            color = cs.onSurfaceVariant,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                StatusPill(
                                    text = when {
                                        isLoading -> L("Memuat", "Loading")
                                        isCharging -> L("Mengisi", "Charging")
                                        else -> L("Dipakai", "On battery")
                                    },
                                    fg = when {
                                        isLoading -> cs.onSurfaceVariant
                                        tempHigh -> sem.warn
                                        isCharging -> sem.safe
                                        else -> cs.onSurfaceVariant
                                    },
                                    bg = when {
                                        isLoading -> settingsControlTrackColor()
                                        tempHigh -> sem.warn.copy(alpha = 0.14f)
                                        isCharging -> sem.safe.copy(alpha = 0.14f)
                                        else -> settingsControlTrackColor()
                                    }
                                )
                            }

                            // Plain-language status banner
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    isLoading -> settingsControlTrackColor()
                                    tempHigh -> sem.warn.copy(alpha = 0.14f)
                                    isCharging -> sem.safe.copy(alpha = 0.12f)
                                    else -> settingsControlTrackColor()
                                },
                                border = BorderStroke(
                                    0.6.dp,
                                    when {
                                        isLoading -> Color.Transparent
                                        tempHigh -> sem.warn.copy(alpha = 0.28f)
                                        isCharging -> sem.safe.copy(alpha = 0.30f)
                                        else -> Color.Transparent
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    if (tempHigh) {
                                        Icon(Icons.Rounded.WarningAmber, null, tint = sem.warn, modifier = Modifier.size(17.dp))
                                    } else {
                                        Box(
                                            Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(if (isCharging && !isLoading) sem.safe else cs.onSurfaceVariant.copy(alpha = 0.5f))
                                        )
                                    }
                                    Text(
                                        text = statusLine,
                                        color = if (tempHigh) sem.warn else if (isCharging && !isLoading) sem.safe else cs.onSurfaceVariant,
                                        fontSize = 11.8.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }

                            // Timer box
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = settingsControlTrackColor(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    LynxIndeterminateStrip(
                                        visible = isRecordingPhase || isStartingPhase || isStoppingPhase,
                                        color = if (isStoppingPhase) sem.warn else sem.safe,
                                        height = 2.5.dp
                                    )
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = L("Durasi rekaman", "Recording time"),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = if (isLoading) "--:--" else BatteryLabSessionManager.formatDuration(displayElapsedSec),
                                            color = if (isRecordingPhase) sem.safe else cs.onSurface,
                                            fontSize = 31.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace,
                                            letterSpacing = 1.6.sp
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        // Fixed single-line pill keeps timer box height steady so Start/Stop NEVER jumps.
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest
                                        ) {
                                            val delta = sessionState.currentLevel - sessionState.startLevel
                                            val timerSub = when {
                                                isStartingPhase -> L("Menyiapkan perekam...", "Preparing recorder...")
                                                isStoppingPhase -> L("Menyimpan sesi & log...", "Saving session & logs...")
                                                isRecordingPhase || sessionState.elapsedSeconds > 0 ->
                                                    "${sessionState.startLevel}% → ${sessionState.currentLevel}% (${if (delta >= 0) "+$delta" else "$delta"}%)"
                                                isLoading -> L("Membaca sensor...", "Reading sensors...")
                                                else -> L("Baterai $curLevel% · Siap", "Battery $curLevel% · Ready")
                                            }
                                            Text(
                                                text = timerSub,
                                                color = if (isStoppingPhase) sem.warn else cs.primary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Interactive lightweight chart box
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = settingsControlTrackColor(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest)
                                            .padding(2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        listOf(
                                            "live" to L("Arus", "Current"),
                                            "watt" to L("Daya", "Power"),
                                            "temp" to L("Suhu", "Temp")
                                        ).forEach { (id, lbl) ->
                                            val sel = chartMode == id
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 30.dp)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(if (sel) cs.primaryContainer else Color.Transparent)
                                                    .clickable { chartMode = id; selMinIdx = null },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = lbl,
                                                    color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                                    fontSize = 10.8.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    if (chartMode == "live") {
                                        val samples = when {
                                            sessionState.phase != BatteryLabPhase.IDLE && sessionState.liveCurrentSamples.isNotEmpty() ->
                                                sessionState.liveCurrentSamples
                                            previewSamples.isNotEmpty() -> previewSamples
                                            else -> details?.currentHistorySamples.orEmpty()
                                        }
                                        ChargingSparklineWaveform(
                                            samples = samples,
                                            currentMa = curMa,
                                            accentColor = if (tempHigh) cs.error else if (isCharging) sem.safe else cs.primary,
                                            displayCurrentText = if (isLoading) "—" else if (curMa > 0) "+$curMa mA" else "$curMa mA",
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        MinuteBarChart(
                                            buckets = sessionState.liveBuckets,
                                            mode = chartMode,
                                            selectedIdx = selMinIdx,
                                            onSelectIdx = { selMinIdx = it },
                                            viewMode = chartView,
                                            onViewModeChange = { chartView = it; selMinIdx = null },
                                            isLive = true,
                                            isCharging = isCharging,
                                            curLevel = curLevel,
                                            en = en
                                        )
                                    }
                                }
                            }

                            // 2x2 tappable metric tiles
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TappableMetricTile(
                                    title = L("Daya", "Power"),
                                    value = if (isLoading) "—" else String.format(Locale.US, "%.1f W", liveWatt),
                                    sub = if (isLoading) "—" else when {
                                        liveWatt >= 15f -> L("Cepat", "Fast")
                                        liveWatt >= 5f -> L("Standar", "Standard")
                                        else -> L("Ringan", "Light")
                                    },
                                    valueColor = if (isLoading) cs.onSurface else cs.primary,
                                    onClick = { activeSheet = BatSheet.Metric("power") },
                                    modifier = Modifier.weight(1f)
                                )
                                TappableMetricTile(
                                    title = if (isLoading) L("Arus", "Current") else if (isCharging) L("Arus masuk", "Current in") else L("Arus keluar", "Current out"),
                                    value = if (isLoading) "—" else "${if (curMa > 0) "+$curMa" else "$curMa"} mA",
                                    sub = when {
                                        isLoading -> "—"
                                        isCharging && abs(curMa) >= 1800 -> L("Isi cepat", "Fast charge")
                                        isCharging && curMa >= 700 -> L("Masuk stabil", "Steady charge")
                                        isCharging -> L("Arus ringan", "Light charge")
                                        else -> L("Pemakaian wajar", "Normal draw")
                                    },
                                    valueColor = cs.onSurface,
                                    onClick = { activeSheet = BatSheet.Metric("current") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TappableMetricTile(
                                    title = L("Tegangan", "Voltage"),
                                    value = if (isLoading) "—" else String.format(Locale.US, "%.2f V", curVolt / 1000f),
                                    sub = if (isLoading) "—" else L("Normal (3.6–4.4 V)", "Normal (3.6–4.4 V)"),
                                    valueColor = cs.onSurface,
                                    onClick = { activeSheet = BatSheet.Metric("volt") },
                                    modifier = Modifier.weight(1f)
                                )
                                TappableMetricTile(
                                    title = L("Suhu", "Temp"),
                                    value = if (isLoading) "—" else String.format(Locale.US, "%.1f°C", curTemp),
                                    sub = if (isLoading) "—" else "${if (tempHigh) L("Panas", "Hot") else if (tempWarm) L("Hangat", "Warm") else L("Aman", "Safe")} · +${sessionState.absorbedMah} mAh",
                                    valueColor = when {
                                        isLoading -> cs.onSurface
                                        tempHigh -> cs.error
                                        tempWarm -> sem.warn
                                        else -> cs.onSurface
                                    },
                                    onClick = { activeSheet = BatSheet.Metric("temp") },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Primary action button(s) — stable vertical position across all 4 phases.
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                when {
                                    isStartingPhase -> {
                                        Button(
                                            onClick = {},
                                            enabled = false,
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                disabledContainerColor = cs.primary.copy(alpha = 0.72f),
                                                disabledContentColor = cs.onPrimary
                                            ),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                color = cs.onPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(L("Memulai...", "Starting..."), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    isStoppingPhase -> {
                                        Button(
                                            onClick = {},
                                            enabled = false,
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                disabledContainerColor = cs.error.copy(alpha = 0.72f),
                                                disabledContentColor = cs.onError
                                            ),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                color = cs.onError,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(L("Menyimpan...", "Saving..."), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    isRecordingPhase -> {
                                        Button(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                BatteryLabSessionManager.markStopping()
                                                LynxBatteryLabService.stop(context, L("Manual", "Manual"))
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(L("Berhenti & simpan", "Stop & save"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    else -> {
                                        Button(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                BatteryLabSessionManager.markStarting(
                                                    seedSamples = previewSamples,
                                                    level = curLevel,
                                                    voltageMv = curVolt,
                                                    currentMa = curMa,
                                                    tempC = curTemp,
                                                    watt = liveWatt,
                                                    isPlugged = isPlugged,
                                                    isCharging = isCharging,
                                                    status = previewFast?.status ?: details?.status.orEmpty()
                                                )
                                                runCatching {
                                                    LynxBatteryLabService.start(context, curLevel)
                                                }.onFailure {
                                                    BatteryLabSessionManager.resetToIdle()
                                                    Toast.makeText(
                                                        context,
                                                        L("Gagal memulai perekam latar belakang", "Failed to start background recorder"),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            enabled = !isLoading,
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(19.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (isLoading) L("Menunggu sensor...", "Waiting for sensors...") else L("Mulai rekam", "Start recording"),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        if (sessionState.elapsedSeconds > 0 && !isLoading) {
                                            Surface(
                                                onClick = {
                                                    BatteryLabSessionManager.resetSession()
                                                    Toast.makeText(context, L("Hitungan waktu direset", "Timer reset"), Toast.LENGTH_SHORT).show()
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                color = settingsControlTrackColor(),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Row(
                                                    Modifier.padding(horizontal = 14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Refresh, null, tint = cs.onSurface, modifier = Modifier.size(17.dp))
                                                    Text(L("Reset", "Reset"), color = cs.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Placed BELOW the button so Start/Stop stays pinned at the exact same thumb position.
                            androidx.compose.animation.AnimatedVisibility(visible = isRecordingPhase) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(
                                        text = L("Tetap aktif saat layar mati", "Active with screen off"),
                                        fg = sem.safe,
                                        bg = sem.safe.copy(alpha = 0.14f)
                                    )
                                    Surface(
                                        onClick = {
                                            activeSheet = BatSheet.Events(
                                                sessionState.liveEvents,
                                                L("Sesi sedang berjalan", "Active session")
                                            )
                                        },
                                        shape = CircleShape,
                                        color = settingsControlTrackColor()
                                    ) {
                                        val evCnt = sessionState.liveEvents.size
                                        Text(
                                            text = if (en) "$evCnt ${if (evCnt == 1) "event" else "events"} logged ›"
                                            else "$evCnt kejadian tercatat ›",
                                            color = cs.primary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            sessionState.lastCompletedSessionSummary?.let { summary ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = sem.safe.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(Modifier.size(7.dp).clip(CircleShape).background(sem.safe))
                                        Text(summary, color = sem.safe, fontSize = 11.8.sp, lineHeight = 16.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Stages & Shortcuts group
                item(key = "grp_shortcuts") {
                    SettingsGroupLabel(L("Tahapan & pintasan", "Stages & shortcuts"))
                    SettingsGroupCard {
                        SettingsNavRow(
                            title = L("Tahap pengisian saat ini", "Current charging stage"),
                            subtitle = L("Lihat alur 4 tahap & detail teknis", "View 4 stages & technical detail"),
                            icon = Icons.Rounded.Bolt,
                            trailingText = BatteryLabSessionManager.friendlyStageName(activeStageTitle, en),
                            trailingColor = if (isCharging) sem.safe else cs.onSurfaceVariant,
                            onClick = { activeSheet = BatSheet.Stages }
                        )
                        SettingsInsetDivider()
                        SettingsNavRow(
                            title = L("Capaian persen sesi aktif", "Active session milestones"),
                            subtitle = L("Catatan waktu per kenaikan persen", "Timestamps per percentage mark"),
                            icon = Icons.Rounded.History,
                            trailingText = "${sessionState.milestones.size}",
                            trailingMono = true,
                            onClick = { activeSheet = BatSheet.Milestones }
                        )
                        SettingsInsetDivider()
                        SettingsNavRow(
                            title = L("Atur batas & mode pengisian", "Charging limits & modes"),
                            subtitle = limitSummary,
                            icon = Icons.Rounded.Tune,
                            onClick = { activeSheet = BatSheet.TuningInfo }
                        )
                    }
                }
            } else {
                // ── TAB 1: KESEHATAN & RIWAYAT ──────────────────────────────
                val hasDesign = health.designedCapacityMah > 0
                val hasActual = health.actualCapacityMah > 0
                val partial = !hasDesign || !hasActual
                val healthPct = if (!partial) {
                    ((health.actualCapacityMah.toFloat() / health.designedCapacityMah) * 100f).toInt().coerceIn(1, 100)
                } else 0
                val wlInfo = uiState.wakelockBlockerInfo
                val topWl = uiState.topWakelocks
                val blockedCount = wlInfo.blockedWakelocks.size
                val wlBusy = uiState.isLoadingWakelocks || !uiState.wakelocksLoaded

                item(key = "health_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest,
                        border = if (isDark) null else BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(L("Kesehatan baterai", "Battery health"), color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = when {
                                            isLoading -> L("Membaca data baterai…", "Reading battery data…")
                                            partial -> L("Perangkat ini tidak menampilkan kapasitas penuh baterai", "This device doesn't expose full battery capacity")
                                            else -> L("Level baterai saat ini $curLevel%", "Current battery level $curLevel%")
                                        },
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.8.sp
                                    )
                                }
                                StatusPill(
                                    text = when {
                                        isLoading -> L("Membaca…", "Reading…")
                                        partial -> L("Terbatas", "Limited")
                                        healthPct >= 85 -> L("Sangat baik", "Great")
                                        healthPct >= 75 -> L("Wajar", "Fair")
                                        else -> L("Perlu cek", "Check")
                                    },
                                    fg = when {
                                        isLoading -> cs.onSurfaceVariant
                                        partial -> cs.onPrimaryContainer
                                        healthPct >= 85 -> sem.safe
                                        else -> sem.warn
                                    },
                                    bg = when {
                                        isLoading -> settingsControlTrackColor()
                                        partial -> cs.primaryContainer
                                        healthPct >= 85 -> sem.safe.copy(alpha = 0.14f)
                                        else -> sem.warn.copy(alpha = 0.14f)
                                    }
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StaticMetricTile(
                                    title = L("Kapasitas awal", "Original capacity"),
                                    value = when {
                                        isLoading -> "—"
                                        hasDesign -> "${fmtMah(health.designedCapacityMah, en)} mAh"
                                        else -> L("Tidak tersedia", "Unavailable")
                                    },
                                    sub = if (isLoading) L("Membaca…", "Reading…") else L("Standar pabrik", "Factory rating"),
                                    valueColor = if (isLoading || !hasDesign) cs.onSurfaceVariant else cs.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                StaticMetricTile(
                                    title = L("Kapasitas sekarang", "Current capacity"),
                                    value = when {
                                        isLoading -> "—"
                                        hasActual -> "${fmtMah(health.actualCapacityMah, en)} mAh"
                                        else -> L("Tidak tersedia", "Unavailable")
                                    },
                                    sub = when {
                                        isLoading -> L("Membaca…", "Reading…")
                                        hasActual -> L("Terbaca sistem", "System reading")
                                        else -> L("Dibatasi perangkat", "Restricted by device")
                                    },
                                    valueColor = if (!isLoading && hasActual) sem.safe else cs.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(L("Perkiraan sisa kapasitas", "Estimated capacity left"), color = cs.onSurfaceVariant, fontSize = 11.8.sp)
                                    Text(
                                        when {
                                            isLoading || partial -> "—"
                                            else -> "$healthPct%"
                                        },
                                        color = if (isLoading || partial) cs.onSurfaceVariant else sem.safe,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                if (isLoading) {
                                    LynxIndeterminateStrip(
                                        visible = true,
                                        color = cs.primary,
                                        height = 6.dp,
                                        modifier = Modifier.clip(CircleShape)
                                    )
                                } else {
                                    LynxSmoothProgressBar(
                                        progress = if (partial) 0f else (healthPct / 100f).coerceIn(0f, 1f),
                                        color = if (partial) cs.outlineVariant else if (healthPct >= 80) sem.safe else sem.warn,
                                        trackColor = settingsControlTrackColor(),
                                        height = 7.dp
                                    )
                                }
                            }
                            if (!isLoading && partial) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = settingsControlTrackColor(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = L("Pengukuran daya, arus, dan suhu tetap berjalan normal.", "Power, current, and temperature readings remain accurate."),
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Siaga saat layar mati (collapsed, human-first wakelocks, NO inline switches!)
                item(key = "grp_standby") {
                    SettingsGroupLabel(L("Siaga saat layar mati", "Screen-off standby"))
                    SettingsGroupCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Bedtime, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(21.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = L("Hemat siaga agresif", "Aggressive standby saving"),
                                    color = cs.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (wlInfo.aggressiveDozeEnabled) {
                                        L("Aktif — pesan bisa masuk sedikit lebih lambat saat layar lama mati.", "Active — messages may arrive slightly later on long screen-off.")
                                    } else {
                                        L("Langsung tidur dalam saat layar mati", "Enters deep sleep promptly when screen turns off")
                                    },
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.6.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Switch(
                                checked = wlInfo.aggressiveDozeEnabled,
                                onCheckedChange = { viewModel.toggleAggressiveDoze(it) }
                            )
                        }
                        SettingsInsetDivider(fullWidth = true)
                        var showCalibConfirm by remember { mutableStateOf(false) }
                        if (showCalibConfirm) {
                            LynxConfirmDialog(
                                title = L("Kalibrasi statistik baterai?", "Calibrate battery stats?"),
                                message = L(
                                    "Menghapus catatan statistik pemakaian baterai Android agar perkiraan kapasitas & persentase dihitung ulang. Aman digunakan dan tidak mengubah kesehatan fisik sel.",
                                    "Clears Android battery usage stats so estimates recalculate cleanly. Safe and does not alter physical cell health."
                                ),
                                confirmLabel = L("Kalibrasi", "Calibrate"),
                                dismissLabel = L("Batal", "Cancel"),
                                icon = Icons.Rounded.RestartAlt,
                                onConfirm = {
                                    showCalibConfirm = false
                                    viewModel.calibrateBatteryStats()
                                },
                                onDismiss = { showCalibConfirm = false }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = L("Uji tidur dalam (Doze)", "Force deep sleep test"),
                                    color = cs.onSurface,
                                    fontSize = 13.8.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = L("Ukur konsumsi siaga tanpa menunggu timer", "Test standby drain without waiting for timers"),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                            }
                            androidx.compose.material3.TextButton(
                                onClick = { viewModel.restoreDozeTimer() },
                                modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                            ) {
                                Text(L("Normal", "Reset"), fontSize = 12.sp)
                            }
                            androidx.compose.material3.FilledTonalButton(
                                onClick = { viewModel.triggerDozeDeepSleep() },
                                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(L("Uji", "Test"), fontSize = 12.sp)
                            }
                        }
                        SettingsInsetDivider(fullWidth = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .clickable { showCalibConfirm = true }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = L("Kalibrasi statistik baterai", "Calibrate battery stats"),
                                    color = cs.onSurface,
                                    fontSize = 13.8.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = L("Reset catatan pemakaian baterai Android", "Reset Android battery usage statistics"),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        SettingsInsetDivider(fullWidth = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 58.dp)
                                .clickable { wlExpanded = !wlExpanded }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = L("Penyebab perangkat terbangun", "What woke the device"),
                                    color = cs.onSurface,
                                    fontSize = 13.8.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (wlBusy) {
                                        L("Memindai penyebab perangkat terbangun…", "Scanning wake triggers…")
                                    } else {
                                        L("${topWl.size} terdeteksi · Ketuk item untuk lihat fungsi & opsi batasi", "${topWl.size} detected · Tap any item to inspect or limit")
                                    },
                                    color = cs.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                            }
                            StatusPill(
                                text = when {
                                    wlBusy -> L("Memindai", "Scanning")
                                    blockedCount > 0 -> L("$blockedCount dibatasi", "$blockedCount limited")
                                    topWl.isEmpty() -> L("Bersih", "Clean")
                                    else -> L("${topWl.size} aktif", "${topWl.size} active")
                                },
                                fg = when {
                                    wlBusy -> cs.primary
                                    blockedCount > 0 -> sem.warn
                                    topWl.isEmpty() -> sem.safe
                                    else -> cs.onSurfaceVariant
                                },
                                bg = when {
                                    wlBusy -> cs.primary.copy(alpha = 0.14f)
                                    blockedCount > 0 -> sem.warn.copy(alpha = 0.14f)
                                    topWl.isEmpty() -> sem.safe.copy(alpha = 0.14f)
                                    else -> settingsControlTrackColor()
                                }
                            )
                            Icon(
                                imageVector = if (wlExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        LynxIndeterminateStrip(
                            visible = wlBusy,
                            color = cs.primary,
                            height = 2.dp
                        )
                        if (wlExpanded) {
                            val spinDeg = if (uiState.isLoadingWakelocks) {
                                rememberInfiniteTransition(label = "wl_refresh_spin").animateFloat(
                                    initialValue = 0f,
                                    targetValue = 360f,
                                    animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                                    label = "wl_refresh_deg"
                                ).value
                            } else 0f
                            Column(
                                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = when {
                                            wlBusy -> L("Sedang memeriksa aktivitas siaga…", "Checking standby activity…")
                                            wlInfo.isDriverSupported -> L("Status Normal = dibiarkan · Dibatasi = ditahan", "Normal = allowed · Limited = held back")
                                            else -> L("Mode lihat saja (kernel tidak mendukung blokir)", "Read-only (blocking unsupported)")
                                        },
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { viewModel.refreshWakelocks() },
                                        enabled = !uiState.isLoadingWakelocks,
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Refresh,
                                            L("Segarkan", "Refresh"),
                                            tint = if (uiState.isLoadingWakelocks) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = spinDeg }
                                        )
                                    }
                                }
                                if (wlBusy) {
                                    LynxSkeletonList(rowCount = 3, showIcon = false)
                                } else if (topWl.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = settingsControlTrackColor(),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = L("Tidak ada penyebab bangun tercatat saat ini.", "No wake triggers recorded right now."),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                } else {
                                    topWl.forEach { wl ->
                                        val desc = describeWakelock(wl.name, en)
                                        val isBlocked = wlInfo.blockedWakelocks.contains(wl.name)
                                        Surface(
                                            onClick = { activeSheet = BatSheet.Wakelock(wl) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = settingsControlTrackColor(),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 52.dp)
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        text = desc.title,
                                                        color = cs.onSurface,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${wl.activeCount}× · ${fmtMsHuman(wl.preventSuspendMs, en)}",
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 10.8.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                StatusPill(
                                                    text = if (isBlocked) L("Dibatasi", "Limited") else L("Normal", "Normal"),
                                                    fg = if (isBlocked) sem.warn else cs.onSurfaceVariant,
                                                    bg = if (isBlocked) sem.warn.copy(alpha = 0.16f) else (if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Riwayat pengujian (single-source .zip & text sharing!)
                item(key = "grp_history") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (sessionsLoaded) {
                                L("Riwayat pengujian (${savedSessions.size})", "Saved tests (${savedSessions.size})")
                            } else {
                                L("Riwayat pengujian", "Saved tests")
                            },
                            color = cs.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (sessionsLoaded && savedSessions.isNotEmpty()) {
                            Surface(
                                onClick = { showClearAll = true },
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, null, tint = cs.error, modifier = Modifier.size(14.dp))
                                    Text(L("Bersihkan", "Clear all"), color = cs.error, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                if (!sessionsLoaded) {
                    item(key = "loading_history") {
                        LynxSkeletonList(rowCount = 3, showIcon = false)
                    }
                } else if (savedSessions.isEmpty()) {
                    item(key = "empty_history") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = settingsControlTrackColor(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = L("Belum ada rekaman tersimpan", "No saved tests yet"),
                                    color = cs.onSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = L("Mulai rekaman di tab Pengisian lalu tekan \"Berhenti & simpan\".", "Start a recording in the Charging tab, then tap \"Stop & save\"."),
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(savedSessions.size, key = { savedSessions[it].id }) { idx ->
                        val s = savedSessions[idx]
                        val prev = savedSessions.getOrNull(idx + 1)
                        val deltaBadge: Pair<String, Boolean>? = if (prev != null) {
                            val dt = s.peakTempC - prev.peakTempC
                            val dw = s.peakWatt - prev.peakWatt
                            when {
                                abs(dt) >= 1.5f -> (if (dt < 0) String.format(Locale.US, "%.1f°C %s", abs(dt), L("lebih sejuk", "cooler"))
                                    else String.format(Locale.US, "+%.1f°C %s", dt, L("lebih hangat", "warmer"))) to (dt < 0)
                                abs(dw) >= 1.0f -> (if (dw > 0) String.format(Locale.US, "+%.1fW %s", dw, L("lebih cepat", "faster"))
                                    else String.format(Locale.US, "%.1fW %s", dw, L("lebih pelan", "slower"))) to (dw > 0)
                                else -> null
                            }
                        } else null

                        Surface(
                            onClick = { activeSheet = BatSheet.SessionDetail(s) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest,
                            border = if (isDark) null else BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        StatusPill("#${s.sessionNumber}", cs.onSurfaceVariant, settingsControlTrackColor())
                                        if (deltaBadge != null) {
                                            StatusPill(
                                                text = deltaBadge.first,
                                                fg = if (deltaBadge.second) sem.safe else sem.warn,
                                                bg = (if (deltaBadge.second) sem.safe else sem.warn).copy(alpha = 0.14f)
                                            )
                                        }
                                        Text(
                                            text = s.dateFormatted,
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { activeSheet = BatSheet.SessionReport(s) },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Rounded.Share, L("Bagikan", "Share"), tint = cs.primary, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = { sessionToDelete = s },
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, L("Hapus", "Delete"), tint = cs.error, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.padding(end = 8.dp).guardParentPagerSwipe().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatChip("${s.startLevel}%→${s.endLevel}%", sem.safe)
                                    StatChip(BatteryLabSessionManager.formatDuration(s.durationSeconds), cs.onSurface)
                                    StatChip(String.format(Locale.US, "%.1fW", s.peakWatt), cs.primary)
                                    StatChip("+${s.absorbedMah} mAh", cs.onSurface)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = BatteryLabSessionManager.friendlyStageName(s.activeStageName, en),
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = L("Detail ›", "Detail ›"),
                                        color = cs.primary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "bottom_pad") {
                Spacer(Modifier.height(28.dp).navigationBarsPadding())
            }
        }
        }
    }

    // ── Full-screen Overlays for dense/scrolling views (matches HTML & isolates swipes) ──
    when (val sheet = activeSheet) {
        is BatSheet.Events -> {
            LynxFullScreenOverlay(
                title = L("Log event tercatat", "Recorded event log"),
                subtitle = sheet.subtitle,
                onDismiss = { activeSheet = null },
                scrollableBody = true,
                bottomBar = {
                    SheetGhostBtn(L("Tutup", "Close"), Modifier.fillMaxWidth()) { activeSheet = null }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            if (sheet.list.isEmpty()) {
                                Text(L("Belum ada event tercatat.", "No events logged yet."), color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                            } else {
                                sheet.list.forEachIndexed { i, ev ->
                                    if (i > 0) SettingsInsetDivider(fullWidth = true)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = BatteryLabSessionManager.formatDuration(ev.elapsedSeconds),
                                            color = cs.onSurfaceVariant,
                                            fontSize = 10.8.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.width(44.dp).padding(top = 1.dp)
                                        )
                                        Text(
                                            text = ev.message,
                                            color = when (ev.severity) {
                                                "err" -> cs.error
                                                "warn" -> sem.warn
                                                "ok" -> sem.safe
                                                else -> cs.onSurface
                                            },
                                            fontSize = 12.2.sp,
                                            lineHeight = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = L("Perubahan penting (arus, suhu, tegangan, selisih persen) direkam otomatis meski di antara pergantian menit.", "Key changes (current, temp, voltage, level drift) are captured automatically between minutes."),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.4.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        is BatSheet.SessionDetail -> {
            val s = sheet.session
            var shMode by remember(s.id) { mutableStateOf("watt") }
            var shView by remember(s.id) { mutableStateOf("auto") }
            var shSel by remember(s.id) { mutableStateOf<Int?>(null) }
            val tempNote = when {
                s.peakTempC >= 43f -> L("Tinggi — baterai bisa dibatasi", "High — may throttle")
                s.peakTempC >= 39f -> L("Hangat wajar", "Warm, normal")
                else -> L("Suhu aman", "Cool & safe")
            }
            val capNote = if (health.designedCapacityMah > 0 && health.actualCapacityMah > 0) {
                L("Kapasitas baterai saat ini: ${fmtMah(health.actualCapacityMah, en)} / ${fmtMah(health.designedCapacityMah, en)} mAh", "Current battery capacity: ${fmtMah(health.actualCapacityMah, en)} / ${fmtMah(health.designedCapacityMah, en)} mAh")
            } else {
                L("Kapasitas baterai saat ini: Tidak tersedia", "Current battery capacity: Unavailable")
            }
            LynxFullScreenOverlay(
                title = L("Detail sesi #${s.sessionNumber}", "Session #${s.sessionNumber} detail"),
                subtitle = s.dateFormatted,
                onDismiss = { activeSheet = null },
                scrollableBody = true,
                bottomBar = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SheetGhostBtn(L("Tutup", "Close"), Modifier.weight(1f)) { activeSheet = null }
                        Button(
                            onClick = { activeSheet = BatSheet.SessionReport(s) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.3f).heightIn(min = 46.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(L("Bagikan", "Share"), fontSize = 12.6.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StaticMetricTile("Level", "${s.startLevel}→${s.endLevel}%", "${if (s.endLevel >= s.startLevel) "+" else ""}${s.endLevel - s.startLevel}%", sem.safe, Modifier.weight(1f))
                            StaticMetricTile(L("Durasi", "Duration"), BatteryLabSessionManager.formatDuration(s.durationSeconds), L("Aktif", "Active"), cs.onSurface, Modifier.weight(1f))
                            StaticMetricTile(L("Masuk", "Added"), "+${s.absorbedMah}", "mAh", cs.primary, Modifier.weight(1f))
                        }
                    }
                    if (s.buckets.isNotEmpty()) {
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsControlTrackColor()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(L("Riwayat per menit", "Per-minute log"), color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest)
                                            .padding(2.dp)
                                    ) {
                                        listOf("watt" to L("Daya", "Power"), "temp" to L("Suhu", "Temp")).forEach { (id, lbl) ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(if (shMode == id) cs.primaryContainer else Color.Transparent)
                                                    .clickable { shMode = id; shSel = null }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                            ) {
                                                Text(lbl, color = if (shMode == id) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 10.8.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                                MinuteBarChart(
                                    buckets = s.buckets,
                                    mode = shMode,
                                    selectedIdx = shSel,
                                    onSelectIdx = { shSel = it },
                                    viewMode = shView,
                                    onViewModeChange = { shView = it; shSel = null },
                                    isLive = false,
                                    isCharging = false,
                                    curLevel = s.endLevel,
                                    en = en
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StaticMetricTile(L("Daya tertinggi", "Peak power"), String.format(Locale.US, "%.1f W", s.peakWatt), "", cs.primary, Modifier.weight(1f))
                        StaticMetricTile(L("Arus tertinggi", "Peak current"), "${s.peakCurrentMa} mA", "", cs.onSurface, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StaticMetricTile(L("Tegangan akhir", "End voltage"), String.format(Locale.US, "%.2f V", s.endVoltageMv / 1000f), String.format(Locale.US, "%s: %.2f V", L("Awal", "Start"), s.startVoltageMv / 1000f), cs.onSurface, Modifier.weight(1f))
                        StaticMetricTile(L("Suhu tertinggi", "Peak temp"), String.format(Locale.US, "%.1f°C", s.peakTempC), tempNote, if (s.peakTempC >= 43f) cs.error else if (s.peakTempC >= 39f) sem.warn else cs.onSurface, Modifier.weight(1f))
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column(Modifier.fillMaxWidth().padding(13.dp)) {
                            Text(L("Tahap akhir", "Final stage"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                            Text(BatteryLabSessionManager.friendlyStageName(s.activeStageName, en), color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text(capNote, color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                        }
                    }
                    if (s.events.isNotEmpty()) {
                        Surface(
                            onClick = { activeSheet = BatSheet.Events(s.events, L("Sesi #${s.sessionNumber} · ${s.dateFormatted}", "Session #${s.sessionNumber} · ${s.dateFormatted}")) },
                            shape = RoundedCornerShape(16.dp),
                            color = settingsSheetCardColor(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(L("Log event tercatat", "Recorded event log"), color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(L("Perubahan penting di antara pergantian menit", "Key changes captured between minutes"), color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    StatusPill("${s.events.size}", cs.onSurfaceVariant, settingsControlTrackColor())
                                    Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    if (s.milestones.isNotEmpty()) {
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(L("Capaian persen (${s.milestones.size})", "Milestones (${s.milestones.size})"), color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                                s.milestones.forEach { m ->
                                    KvRow("${m.level}% (${BatteryLabSessionManager.formatDuration(m.elapsedSeconds)})", String.format(Locale.US, "%.1fW · %dmA · %.1f°C", m.watt, m.currentMa, m.tempC), mono = true)
                                }
                            }
                        }
                    }
                }
            }
        }

        is BatSheet.SessionReport -> {
            val s = sheet.session
            val reportText = remember(s.id, health, en) {
                BatteryLabSessionManager.buildBatteryReportText(s, health, details, chgCfg, en)
            }
            LynxFullScreenOverlay(
                title = L("Laporan lengkap sesi", "Full session report"),
                subtitle = L("Sesi #${s.sessionNumber} · ${s.dateFormatted}", "Session #${s.sessionNumber} · ${s.dateFormatted}"),
                onDismiss = { if (!isExportingZip) activeSheet = null },
                scrollableBody = true,
                bottomBar = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (isExportingZip) return@Button
                                isExportingZip = true
                                scope.launch {
                                    val res = BatteryLabSessionManager.exportSessionZip(context, s, health, details, chgCfg)
                                    isExportingZip = false
                                    if (res != null) {
                                        Toast.makeText(
                                            context,
                                            L("Tersimpan di ${res.displayLocation} (${res.entryCount} berkas)", "Saved to ${res.displayLocation} (${res.entryCount} files)"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        activeSheet = null
                                        BatteryLabSessionManager.shareZipFile(context, res.cacheFile)
                                    } else {
                                        Toast.makeText(context, L("Gagal membuat arsip .zip", "Failed to create .zip archive"), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            enabled = !isExportingZip,
                            colors = ButtonDefaults.buttonColors(containerColor = settingsControlTrackColor(), contentColor = cs.onSurface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                        ) {
                            if (isExportingZip) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp), color = cs.onSurface)
                                Spacer(Modifier.width(6.dp))
                                Text(L("Menyiapkan…", "Packing…"), fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(L("Ekspor .zip", "Export .zip"), fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = {
                                if (BatteryLabSessionManager.copyReportToClipboard(context, s, health, details, chgCfg)) {
                                    Toast.makeText(context, L("Laporan lengkap disalin", "Full report copied"), Toast.LENGTH_SHORT).show()
                                }
                                activeSheet = null
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(L("Salin teks", "Copy text"), fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = settingsSheetCardColor(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = reportText,
                            color = cs.onSurfaceVariant,
                            fontSize = 10.8.sp,
                            lineHeight = 15.8.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Text(
                        text = L("Arsip lengkap (.zip) akan disimpan ke /sdcard/Lynx/reports/.", "The complete archive (.zip) will be saved to /sdcard/Lynx/reports/."),
                        color = cs.onSurfaceVariant,
                        fontSize = 11.4.sp
                    )
                }
            }
        }

        else -> activeSheet?.let { sheet ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { if (!isExportingZip) activeSheet = null },
            sheetState = sheetState,
            containerColor = if (isDark) cs.surfaceContainerLow else cs.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (sheet) {
                    BatSheet.Guide -> {
                        SheetTitle(
                            L("Panduan cepat baterai", "Quick battery guide"),
                            L("Pilih tujuan yang paling sesuai kebutuhan Anda", "Pick the scenario that fits you")
                        )
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                GuideItem(
                                    "1. " + L("Cek kabel atau pengisi daya masih sehat", "Check cable or charger speed"),
                                    L("Sambungkan pengisi daya, lalu tekan Mulai rekam 2–3 menit dan lihat daya (W) serta arus tertinggi.", "Connect the charger, tap Start recording for 2–3 min, then check peak W and mA."),
                                    L("Buka tab Pengisian", "Open Charging tab")
                                ) { activeTab = 0; activeSheet = null }
                                SettingsInsetDivider(fullWidth = true)
                                GuideItem(
                                    "2. " + L("Baterai boros saat ditinggal tidur", "Battery drains overnight"),
                                    L("Cek Penyebab perangkat terbangun dan nyalakan Hemat siaga agresif di tab Kesehatan & riwayat.", "Check wake triggers and enable Aggressive standby saving."),
                                    L("Cek penyebab bangun", "Check wake triggers")
                                ) { activeTab = 1; wlExpanded = true; activeSheet = null }
                                SettingsInsetDivider(fullWidth = true)
                                GuideItem(
                                    "3. " + L("Perangkat terasa panas saat mengisi", "Device runs hot while charging"),
                                    L("Lepas casing tebal, jeda bermain game, atau turunkan batas arus di Tuning → Baterai.", "Remove thick cases, pause gaming, or lower current limit in Tuning → Battery."),
                                    L("Lihat penjelasan setelan", "Explain settings")
                                ) { activeSheet = BatSheet.TuningInfo }
                            }
                        }
                    }

                    is BatSheet.Metric -> {
                        val (title, what, normal, tip) = when (sheet.key) {
                            "power" -> listOf(
                                L("Daya (Watt / W)", "Power (Watt / W)"),
                                L("Seberapa cepat energi masuk atau keluar dari baterai.", "How fast energy enters or leaves the battery."),
                                L("5–14 W = Standar · 15 W+ = Cepat · < 5 W = Lambat atau pemakaian ringan.", "5–14 W = Standard · 15 W+ = Fast · < 5 W = Slow or light use."),
                                L("Jika mendadak sangat rendah padahal charger cepat, coba ganti kabel atau kepala charger.", "If unusually low on a fast charger, try another cable or adapter.")
                            )
                            "current" -> listOf(
                                L("Arus (mA)", "Current (mA)"),
                                L("Jumlah arus listrik. Tanda '+' berarti energi masuk (mengisi), '-' berarti sedang dipakai.", "Electrical current flow. '+' means charging in, '-' means draining out."),
                                L("+1000 mA ke atas = masuk stabil · −200 s/d −600 mA = pemakaian harian wajar.", "+1000 mA or higher = steady charge · −200 to −600 mA = normal use."),
                                L("Arus negatif besar saat layar mati bisa menandakan ada aplikasi latar belakang yang boros.", "Large negative draw with screen off may mean background drain.")
                            )
                            "volt" -> listOf(
                                L("Tegangan (Volt / V)", "Voltage (Volt / V)"),
                                L("Tekanan listrik di dalam sel baterai. Nilainya naik alami saat baterai makin penuh.", "Electrical pressure in the battery cell. Rises naturally as charge increases."),
                                L("3.6–4.4 V adalah rentang kerja normal.", "3.6–4.4 V is the normal operating range."),
                                L("Tidak perlu diatur manual — sistem menjaga batas ini otomatis.", "No manual tuning needed — managed automatically by hardware.")
                            )
                            else -> listOf(
                                L("Suhu baterai (°C)", "Battery temperature (°C)"),
                                L("Panas baterai saat dipakai atau diisi. Suhu tinggi mempercepat penurunan kesehatan baterai.", "Cell temperature during use or charging. Excess heat speeds up wear."),
                                L("Di bawah 39°C = Aman · 39–42°C = Hangat (wajar saat isi daya cepat) · 43°C+ = Panas.", "Under 39°C = Safe · 39–42°C = Warm (normal during fast charge) · 43°C+ = Hot."),
                                L("Jika 43°C+, hentikan game atau lepas casing agar baterai cepat mendingin.", "At 43°C+, pause gaming or remove thick cases to cool down.")
                            )
                        }
                        SheetTitle(title)
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                DictRow(L("Apa artinya?", "What is this?"), cs.primary, what)
                                SettingsInsetDivider(fullWidth = true)
                                DictRow(L("Rentang normal", "Normal range"), sem.safe, normal)
                                SettingsInsetDivider(fullWidth = true)
                                DictRow(L("Kapan perlu diperhatikan?", "When to check?"), sem.warn, tip)
                            }
                        }
                        SheetGhostBtn(L("Mengerti", "Got it")) { activeSheet = null }
                    }

                    BatSheet.Stages -> {
                        val stages = listOf(
                            StageRow(1, L("Isi cepat", "Fast charge"), "0–85%", L("Daya tinggi selama baterai masih sejuk.", "Higher power while the battery stays cool."), L("Fase arus puncak (CC / sesuai kemampuan chip pengisi perangkat).", "Peak current phase (CC / per device charger chip)."), isCharging && curLevel < 85),
                            StageRow(2, L("Penyesuaian suhu", "Thermal adjust"), "85–92%", L("Daya diturunkan pelan agar suhu tetap nyaman.", "Power steps down gently to keep temps in check."), L("Arus seimbang (CC) — penyesuaian suhu & resistansi sel.", "Balanced CC — thermal & cell resistance shaping."), isCharging && curLevel in 85..91),
                            StageRow(3, L("Pengisian halus", "Gentle top-off"), "92–100%", L("Melambat mendekati penuh untuk menjaga umur baterai.", "Slows down near full to preserve battery lifespan."), L("Pelambatan tegangan (CV) — menjaga tegangan puncak tetap stabil.", "CV tapering — stabilizing peak cell voltage."), isCharging && curLevel in 92..99),
                            StageRow(4, L("Berhenti otomatis", "Auto stop"), "100%", L("Arus diputus saat sudah penuh agar tidak panas.", "Charging cuts off at full to avoid overcharging."), L("Pemutusan arus otomatis saat pengisian penuh.", "Automatic charge cutoff at full charge."), curLevel >= 100)
                        )
                        SheetTitle(L("Tahap pengisian baterai", "Charging stages"), BatteryLabSessionManager.friendlyStageName(activeStageTitle, en))
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                stages.forEach { st ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (st.active) cs.primaryContainer.copy(alpha = 0.55f) else settingsControlTrackColor(),
                                        border = if (st.active) BorderStroke(0.8.dp, cs.primary.copy(alpha = 0.48f)) else null
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(10.dp),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(if (st.active) cs.primary else if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("${st.step}", color = if (st.active) cs.onPrimary else cs.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Text("${st.title} · ${st.range}", color = cs.onSurface, fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold)
                                                Text(if (pipeTech) st.tech else st.plain, color = cs.onSurfaceVariant, fontSize = 11.6.sp, lineHeight = 16.sp)
                                            }
                                            if (st.active) StatusPill(L("Sekarang", "Now"), cs.onPrimaryContainer, cs.primaryContainer)
                                        }
                                    }
                                }
                            }
                        }
                        Surface(
                            onClick = { pipeTech = !pipeTech },
                            shape = RoundedCornerShape(12.dp),
                            color = settingsControlTrackColor(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (pipeTech) L("Kembali ke penjelasan ringkas", "Back to plain explanation") else L("Lihat detail teknis (CC/CV)", "View technical details (CC/CV)"),
                                    color = cs.onSurface,
                                    fontSize = 12.2.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(if (pipeTech) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = cs.onSurfaceVariant)
                            }
                        }
                    }

                    BatSheet.Milestones -> {
                        SheetTitle(L("Capaian persen sesi aktif", "Active session milestones"), L("Dicatat otomatis tiap kenaikan level baterai", "Logged automatically as battery level rises"))
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (sessionState.milestones.isEmpty()) {
                                    Text(L("Belum ada capaian persen tercatat pada sesi ini.", "No milestones logged in this session yet."), color = cs.onSurfaceVariant, fontSize = 12.2.sp)
                                } else {
                                    sessionState.milestones.forEachIndexed { i, m ->
                                        if (i > 0) SettingsInsetDivider(fullWidth = true)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${m.level}% · ${BatteryLabSessionManager.formatDuration(m.elapsedSeconds)}", color = cs.onSurfaceVariant, fontSize = 12.sp)
                                            Text(String.format(Locale.US, "%.1f W · %d mA · %.1f°C", m.watt, m.currentMa, m.tempC), color = cs.onSurface, fontSize = 11.6.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                        SheetGhostBtn(L("Tutup", "Close")) { activeSheet = null }
                    }

                    BatSheet.TuningInfo -> {
                        SheetTitle(L("Setelan pengisian di Tuning", "Charging settings in Tuning"), limitSummary)
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                DictRow(L("Batas isi maksimal", "Max charge limit"), cs.primary, "${chgCfg.maxBatteryPercent}% — " + L("Bawaan 100% untuk pengisian penuh. Turunkan ke 80–90% jika sering terhubung semalaman.", "Defaults to 100% for full charges. Lower to 80–90% if left plugged in overnight."))
                                SettingsInsetDivider(fullWidth = true)
                                DictRow("Bypass charging", cs.onSurface, L("Saat bermain game sambil mengisi daya, daya dialirkan langsung ke perangkat (bila didukung) agar baterai tetap sejuk.", "Powers the device directly while gaming (if supported) to keep the battery cooler."))
                                SettingsInsetDivider(fullWidth = true)
                                DictRow(L("Batas kecepatan / arus", "Current speed limit"), cs.onSurface, L("Pilih pengisian lebih pelan saat tidur atau ketika baterai cepat terasa hangat.", "Pick slower charging overnight or whenever the battery warms up quickly."))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SheetGhostBtn(L("Tutup", "Close"), Modifier.weight(1f)) { activeSheet = null }
                            Button(
                                onClick = { activeSheet = null; onNavigateToTuningBattery() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1.3f).heightIn(min = 46.dp)
                            ) { Text(L("Buka Tuning → Baterai", "Open Tuning → Battery"), fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }

                    is BatSheet.Events -> Unit

                    is BatSheet.Wakelock -> {
                        val wl = sheet.item
                        val desc = describeWakelock(wl.name, en)
                        val isBlocked = uiState.wakelockBlockerInfo.blockedWakelocks.contains(wl.name)
                        val supported = uiState.wakelockBlockerInfo.isDriverSupported
                        SheetTitle(desc.title)
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                KvRow(L("Kode sistem", "System ID"), wl.name, mono = true)
                                SettingsInsetDivider(fullWidth = true)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(L("Status saat ini", "Current status"), color = cs.onSurfaceVariant, fontSize = 12.sp)
                                    StatusPill(if (isBlocked) L("Dibatasi", "Limited") else L("Normal", "Normal"), if (isBlocked) sem.warn else sem.safe, (if (isBlocked) sem.warn else sem.safe).copy(alpha = 0.14f))
                                }
                                SettingsInsetDivider(fullWidth = true)
                                KvRow(L("Aktivitas layar mati", "Screen-off activity"), "${wl.activeCount}× · ${fmtMsHuman(wl.preventSuspendMs, en)}", mono = true)
                            }
                        }
                        Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(L("Apa fungsinya?", "What does it do?"), color = cs.onSurface, fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(3.dp))
                                Text(desc.role, color = cs.onSurfaceVariant, fontSize = 12.4.sp, lineHeight = 17.sp)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (desc.risky) sem.warn.copy(alpha = 0.14f) else settingsControlTrackColor()
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(L("Kalau dibatasi:", "If limited:"), color = if (desc.risky) sem.warn else cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(desc.impact, color = if (desc.risky) sem.warn else cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }
                        if (!supported) {
                            Text(L("Perangkat ini hanya mendukung mode lihat.", "Read-only on this device."), color = cs.onSurfaceVariant, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                            SheetGhostBtn(L("Tutup", "Close")) { activeSheet = null }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SheetGhostBtn(L("Tutup", "Close"), Modifier.weight(1f)) { activeSheet = null }
                                Button(
                                    onClick = {
                                        viewModel.toggleWakelockBlocked(wl.name, !isBlocked)
                                        activeSheet = null
                                        Toast.makeText(
                                            context,
                                            if (isBlocked) L("${desc.title} dikembalikan normal", "${desc.title} set to Normal")
                                            else L("${desc.title} dibatasi", "${desc.title} limited"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isBlocked) cs.primary else if (desc.risky) cs.error else cs.primaryContainer,
                                        contentColor = if (isBlocked) cs.onPrimary else if (desc.risky) cs.onError else cs.onPrimaryContainer
                                    ),
                                    modifier = Modifier.weight(1.3f).heightIn(min = 46.dp)
                                ) {
                                    Text(if (isBlocked) L("Kembalikan normal", "Set back to Normal") else L("Batasi pemicu ini", "Limit this trigger"), fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    is BatSheet.SessionDetail, is BatSheet.SessionReport -> Unit
                }
            }
        }
    }
    }

    if (showClearAll) {
        LynxConfirmDialog(
            title = L("Bersihkan semua riwayat?", "Clear all history?"),
            message = L("Semua ${savedSessions.size} catatan pengujian baterai akan dihapus permanen.", "All ${savedSessions.size} battery test records will be deleted."),
            confirmLabel = L("Bersihkan", "Clear"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.DeleteOutline,
            onConfirm = { BatteryLabSessionManager.clearAllSessions(context); showClearAll = false },
            onDismiss = { showClearAll = false }
        )
    }

    sessionToDelete?.let { s ->
        LynxConfirmDialog(
            title = L("Hapus sesi #${s.sessionNumber}?", "Delete session #${s.sessionNumber}?"),
            message = L("Catatan sesi #${s.sessionNumber} (${s.dateFormatted}, ${s.startLevel}% → ${s.endLevel}%) akan dihapus permanen.", "Session #${s.sessionNumber} (${s.dateFormatted}, ${s.startLevel}% → ${s.endLevel}%) will be permanently deleted."),
            confirmLabel = L("Hapus", "Delete"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.DeleteOutline,
            onConfirm = { BatteryLabSessionManager.deleteSession(context, s.id); sessionToDelete = null },
            onDismiss = { sessionToDelete = null }
        )
    }
}

private data class StageRow(val step: Int, val title: String, val range: String, val plain: String, val tech: String, val active: Boolean)

@Composable
private fun MinuteBarChart(
    buckets: List<BatteryMinuteBucket>,
    mode: String,
    selectedIdx: Int?,
    onSelectIdx: (Int) -> Unit,
    viewMode: String,
    onViewModeChange: (String) -> Unit,
    isLive: Boolean,
    isCharging: Boolean,
    curLevel: Int,
    en: Boolean
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    fun L(id: String, e: String) = if (en) e else id

    if (buckets.isEmpty()) {
        Text(
            text = L("Data per menit muncul setelah 1 menit rekaman.", "Per-minute data appears after 1 min."),
            color = cs.onSurfaceVariant,
            fontSize = 11.4.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
        )
        return
    }
    val canScroll = buckets.size > 16
    val effView = if (canScroll) viewMode else "summary"
    val (items, step) = remember(buckets, effView) {
        if (effView == "summary") BatteryLabSessionManager.groupMinuteBuckets(buckets, 12)
        else BatteryLabSessionManager.groupMinuteBuckets(buckets, buckets.size)
    }
    val idx = (selectedIdx ?: items.lastIndex).coerceIn(0, items.lastIndex)
    val cur = items[idx]
    val isTemp = mode == "temp"
    val minVal = if (isTemp) 28f else 0f
    val maxVal = if (isTemp) maxOf(46f, items.maxOf { it.maxTempC }) else maxOf(1f, items.maxOf { it.avgWatt })
    val avgW = buckets.map { it.watt }.average()
    val avgMa = buckets.map { abs(it.ibatMa) }.average().toInt()
    val readout = if (cur.minuteStart == cur.minuteEnd) {
        if (en) {
            String.format(Locale.US, "Min %d · %.1f W · +%d mA · %.1f°C · %d%%", cur.minuteStart, cur.avgWatt, cur.avgMa, cur.maxTempC, cur.levelEnd)
        } else {
            String.format(Locale.US, "Mnt %d · %.1f W · +%d mA · %.1f°C · %d%%", cur.minuteStart, cur.avgWatt, cur.avgMa, cur.maxTempC, cur.levelEnd)
        }
    } else {
        if (en) {
            String.format(Locale.US, "Min %d–%d · avg %.1f W · peak %.1f°C · %d→%d%%", cur.minuteStart, cur.minuteEnd, cur.avgWatt, cur.maxTempC, cur.levelStart, cur.levelEnd)
        } else {
            String.format(Locale.US, "Mnt %d–%d · rata %.1f W · maks %.1f°C · %d→%d%%", cur.minuteStart, cur.minuteEnd, cur.avgWatt, cur.maxTempC, cur.levelStart, cur.levelEnd)
        }
    }
    val eta = if (isLive && isCharging && curLevel < 100) {
        val est = ((100 - curLevel) * 1.15f).toInt().coerceAtLeast(5)
        L("Perkiraan penuh ~$est menit", "Est. full ~$est min")
    } else {
        L("${buckets.size} menit tercatat", "${buckets.size} min logged")
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (canScroll) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (effView == "summary") L("$step mnt/batang · maks suhu dijaga", "${step}m/bar · keeps peak temp")
                    else L("1 batang = 1 menit asli (geser →)", "1 bar = 1 real min (scroll →)"),
                    color = cs.onSurfaceVariant,
                    fontSize = 10.3.sp
                )
                Row(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest)
                        .padding(2.dp)
                ) {
                    listOf("summary" to L("Ringkas", "Fit"), "scroll" to L("Geser", "Scroll")).forEach { (id, lbl) ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (effView == id) cs.primaryContainer else Color.Transparent)
                                .clickable { onViewModeChange(id) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(lbl, color = if (effView == id) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (isDark) cs.surfaceContainer else cs.surfaceContainerLowest)
                .padding(horizontal = 9.dp, vertical = 6.dp)
        ) {
            Text(readout, color = cs.onSurface, fontSize = 10.8.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        val scrollState = rememberScrollState()
        LaunchedEffect(effView, items.size) {
            if (effView == "scroll" && selectedIdx == null) scrollState.scrollTo(scrollState.maxValue)
        }
        val rowModifier = if (effView == "scroll") {
            Modifier.guardParentPagerSwipe().horizontalScroll(scrollState).height(66.dp)
        } else {
            Modifier.fillMaxWidth().height(66.dp)
        }
        Row(modifier = rowModifier, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(if (effView == "scroll") 4.dp else 5.dp)) {
            items.forEachIndexed { i, b ->
                val v = if (isTemp) b.maxTempC else b.avgWatt
                val frac = ((v - minVal) / (maxVal - minVal).coerceAtLeast(1f)).coerceIn(0.16f, 1f)
                val barColor = if (isTemp) when {
                    b.maxTempC >= 43f -> cs.error
                    b.maxTempC >= 39f -> sem.warn
                    else -> sem.safe
                } else cs.primary
                val showLbl = when {
                    effView == "scroll" -> b.minuteStart == 1 || b.minuteStart % 5 == 0 || i == items.lastIndex
                    step == 1 -> true
                    else -> i == 0 || i == items.lastIndex || i % 3 == 0
                }
                val colMod = if (effView == "scroll") Modifier.width(18.dp).fillMaxHeight() else Modifier.weight(1f).fillMaxHeight()
                Column(
                    modifier = colMod.clickable { onSelectIdx(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight(frac * 0.78f)
                            .width(if (effView == "scroll") 14.dp else 22.dp)
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(barColor.copy(alpha = if (i == idx) 1f else 0.56f))
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (showLbl) "${b.minuteEnd}m" else "",
                        color = if (i == idx) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.75f),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(String.format(Locale.US, "%s: %.1f W · +%d mA", L("Rata-rata", "Avg"), avgW, avgMa), color = cs.onSurfaceVariant, fontSize = 10.6.sp)
            Text(eta, color = cs.onSurfaceVariant, fontSize = 10.6.sp)
        }
    }
}

@Composable
private fun TappableMetricTile(
    title: String,
    value: String,
    sub: String,
    valueColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = settingsControlTrackColor(),
        modifier = modifier
    ) {
        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = cs.onSurfaceVariant, fontSize = 10.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.Info, null, tint = cs.onSurfaceVariant.copy(alpha = 0.55f), modifier = Modifier.size(13.dp))
            }
            Spacer(Modifier.height(2.dp))
            Text(value, color = valueColor, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
            Text(sub, color = cs.onSurfaceVariant.copy(alpha = 0.8f), fontSize = 10.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StaticMetricTile(title: String, value: String, sub: String, valueColor: Color, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(13.dp), color = settingsControlTrackColor(), modifier = modifier) {
        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
            Text(title, color = cs.onSurfaceVariant, fontSize = 10.4.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(value, color = valueColor, fontSize = 13.8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, color = cs.onSurfaceVariant.copy(alpha = 0.8f), fontSize = 10.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatusPill(text: String, fg: Color, bg: Color) {
    Box(Modifier.clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, color = fg, fontSize = 10.4.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun StatChip(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(settingsControlTrackColor()).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, maxLines = 1)
    }
}

@Composable
private fun SheetTitle(title: String, sub: String = "") {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(title, color = cs.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (sub.isNotBlank()) Text(sub, color = cs.onSurfaceVariant, fontSize = 11.8.sp)
    }
}

@Composable
private fun SheetGhostBtn(text: String, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = settingsControlTrackColor(), contentColor = cs.onSurface),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.heightIn(min = 46.dp)
    ) { Text(text, fontSize = 12.6.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun DictRow(label: String, labelColor: Color, body: String) {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(label, color = labelColor, fontSize = 11.6.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(body, color = cs.onSurface, fontSize = 12.4.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun KvRow(k: String, v: String, mono: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(k, color = cs.onSurfaceVariant, fontSize = 12.sp)
        Text(v, color = cs.onSurface, fontSize = if (mono) 11.sp else 12.sp, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun GuideItem(title: String, body: String, actionLabel: String, onAction: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = cs.onSurface, fontSize = 13.2.sp, fontWeight = FontWeight.Bold)
        Text(body, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp)
        Surface(
            onClick = onAction,
            shape = RoundedCornerShape(10.dp),
            color = cs.primaryContainer
        ) {
            Text(actionLabel, color = cs.onPrimaryContainer, fontSize = 11.8.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}
