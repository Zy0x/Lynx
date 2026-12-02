package com.noir.lynx.feature.battery.ui.lab

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.battery.lab.BatteryLabSessionManager
import com.noir.lynx.feature.battery.lab.BatteryLabSessionState
import com.noir.lynx.feature.battery.lab.SavedBatteryLabSession
import com.noir.lynx.feature.battery.ui.ChargingSparklineWaveform
import com.noir.lynx.ui.*
import java.util.Locale

/**
 * BatteryLabSubscreen — Studio Lab Baterai & Daya Terpadu.
 * Dirancang dengan filosofi "Calm & Trustworthy Engineering" untuk menghilangkan kecemasan baterai (Battery Anxiety),
 * meminimalisir beban kognitif, mengeliminasi duplikasi data numerik, serta menyajikan telemetri pengisian daya
 * secara transparan, presisi, dan menenangkan bagi pengguna.
 */
@Composable
fun BatteryLabSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onNavigateToTuningBattery: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sessionState by BatteryLabSessionManager.sessionState.collectAsState()
    val savedSessions by BatteryLabSessionManager.savedSessions.collectAsState()
    val details = uiState.batteryDetails
    val health = uiState.batteryHealthStats

    var inspectedSession by remember { mutableStateOf<SavedBatteryLabSession?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var sessionToDelete by remember { mutableStateOf<SavedBatteryLabSession?>(null) }

    LaunchedEffect(Unit) {
        BatteryLabSessionManager.loadSessions(context)
    }

    // Pembaruan telemetri real-time saat sesi berjalan
    LaunchedEffect(details?.currentMa, details?.voltageMv, details?.level, details?.tempC) {
        if (sessionState.isRunning) {
            BatteryLabSessionManager.updateTelemetry(context, details, health)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── 1. Studio Pengujian Pengisian Daya & Stopwatch ─────────────────
        LiveChargingSessionCard(
            sessionState = sessionState,
            uiState = uiState,
            onStart = { BatteryLabSessionManager.startSession(details, health) },
            onStop = { BatteryLabSessionManager.stopSession(context, details, health) },
            onReset = { BatteryLabSessionManager.resetSession() }
        )

        // ── 2. Audit Kapasitas & Kesehatan Sel Baterai (Calm & Serene) ─────
        BatteryTrueCapacityAuditCard(
            uiState = uiState
        )

        // ── 3. Audit Efisiensi Siaga & Deep Sleep (Standby & Idle) ─────────
        BatteryDeepSleepStandbyCard(
            uiState = uiState,
            viewModel = viewModel
        )

        // ── 4. Alur Regulasi Tahapan Pengisian (Multi-Stage Pipeline) ──────
        IntelligentChargingPipelineCard(
            sessionState = sessionState,
            uiState = uiState
        )

        // ── 4. Milestone Capaian Pengisian (Tampil Saat Ada Data) ──────────
        if (sessionState.milestones.isNotEmpty()) {
            ChargingMilestonesCard(sessionState = sessionState)
        }

        // ── 5. Riwayat Arsip Sesi Pengujian (Pengujian 1, 2, 3...) ─────────
        SavedSessionsHistoryCard(
            savedSessions = savedSessions,
            onInspect = { inspectedSession = it },
            onDelete = { sessionToDelete = it },
            onClearAll = { showClearAllConfirm = true }
        )

        // ── 6. Ekspor Laporan Telemetri ────────────────────────────────────
        ChargingExportReportCard(
            onExport = {
                BatteryLabSessionManager.exportReportToClipboard(context, health, details)
            }
        )

        // ── 7. Navigasi Cepat ke Tab Tuning ────────────────────────────────
        NonRedundantTuningLinkCard(
            onNavigate = onNavigateToTuningBattery
        )

        Spacer(Modifier.height(115.dp).navigationBarsPadding())
    }

    // ── Dialog Detail Inspeksi Sesi ─────────────────────────────────────────
    if (inspectedSession != null) {
        BatterySessionDetailDialog(
            session = inspectedSession!!,
            health = health,
            onDismiss = { inspectedSession = null },
            onExport = {
                BatteryLabSessionManager.exportSavedSessionReport(context, inspectedSession!!, health)
            }
        )
    }

    // ── Dialog Konfirmasi Pembersihan Riwayat ──────────────────────────────
    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = AccentRed)
                    Text("Bersihkan Seluruh Riwayat?", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Text(
                    "Semua catatan riwayat pengujian baterai (${savedSessions.size} sesi) akan dihapus secara permanen dari penyimpanan perangkat.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        BatteryLabSessionManager.clearAllSessions(context)
                        showClearAllConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
                ) {
                    Text("Bersihkan", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showClearAllConfirm = false },
                    border = BorderStroke(0.8.dp, BorderSubtle)
                ) {
                    Text("Batal", color = TextSecondary)
                }
            },
            containerColor = BgCard,
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ── Dialog Konfirmasi Hapus Sesi Tunggal ───────────────────────────────
    if (sessionToDelete != null) {
        val s = sessionToDelete!!
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = AccentRed)
                    Text("Hapus Sesi #${s.sessionNumber}?", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Text(
                    "Catatan pengujian sesi #${s.sessionNumber} (${s.dateFormatted}, ${s.startLevel}% → ${s.endLevel}%) akan dihapus permanen.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        BatteryLabSessionManager.deleteSession(context, s.id)
                        sessionToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
                ) {
                    Text("Hapus", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { sessionToDelete = null },
                    border = BorderStroke(0.8.dp, BorderSubtle)
                ) {
                    Text("Batal", color = TextSecondary)
                }
            },
            containerColor = BgCard,
            shape = RoundedCornerShape(16.dp)
        )
    }
}

// ============================================================================
// 1. Live Charging Session Card with Waveform Sparkline
// ============================================================================
@Composable
private fun LiveChargingSessionCard(
    sessionState: BatteryLabSessionState,
    uiState: LynxUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onReset: () -> Unit
) {
    val details = uiState.batteryDetails
    val isRunning = sessionState.isRunning
    val isCharging = details?.isCharging == true || (details?.currentMa ?: 0) > 0
    val curVolt = details?.voltageMv ?: 0
    val curMa = details?.currentMa ?: 0
    val liveWatt = if ((details?.chargerWatt ?: 0f) > 0f) details!!.chargerWatt else ((curVolt * curMa) / 1_000_000f)
    val haptic = LocalHapticFeedback.current

    val infiniteTransition = rememberInfiniteTransition(label = "charging_dot_pulse")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "charging_dot_alpha"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BgCard,
        border = BorderStroke(1.dp, if (isRunning) AccentGreen.copy(alpha = 0.6f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: Judul Studio & Status Koneksi Daya
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isRunning) AccentGreen.copy(alpha = 0.16f) else BgElevated)
                            .border(
                                BorderStroke(0.8.dp, if (isRunning) AccentGreen.copy(alpha = 0.5f) else BorderSubtle),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isCharging) Icons.Default.Bolt else Icons.Default.BatteryChargingFull,
                            contentDescription = null,
                            tint = if (isRunning) AccentGreen else AccentCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "STUDIO PENGUJIAN PENGISIAN",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isRunning) AccentGreen else AccentCyan,
                            letterSpacing = 0.6.sp
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isRunning) AccentGreen.copy(alpha = dotAlpha)
                                        else TextSecondary.copy(alpha = 0.4f)
                                    )
                            )
                            Text(
                                text = if (isRunning) "Merekam Alur Daya Real-time" else "Siaga Pengujian Laboratorium",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }
                }

                // Status Badge Tenang & Positif
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isCharging) AccentGreen.copy(alpha = 0.15f) else BgElevated,
                    border = BorderStroke(0.8.dp, if (isCharging) AccentGreen.copy(alpha = 0.4f) else BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isCharging) {
                            Icon(Icons.Default.Bolt, null, tint = AccentGreen, modifier = Modifier.size(12.dp))
                        }
                        Text(
                            text = if (isCharging) "PENGISIAN AKTIF" else "KONSUMSI SISTEM",
                            color = if (isCharging) AccentGreen else TextSecondary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp
                        )
                    }
                }
            }

            // Stopwatch Banner Utama (Fokus, Tenang, Elegan)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF070B0E),
                border = BorderStroke(1.dp, if (isRunning) AccentGreen.copy(alpha = 0.35f) else BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "DURASI PENGUJIAN AKTIF",
                        color = TextTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = BatteryLabSessionManager.formatDuration(sessionState.elapsedSeconds),
                        color = if (isRunning) AccentGreen else TextPrimary,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    )

                    if (sessionState.startLevel > 0) {
                        Spacer(Modifier.height(4.dp))
                        val delta = sessionState.currentLevel - sessionState.startLevel
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AccentCyan.copy(alpha = 0.12f),
                            border = BorderStroke(0.6.dp, AccentCyan.copy(alpha = 0.3f))
                        ) {
                            Text(
                                text = "Progres: ${sessionState.startLevel}% → ${sessionState.currentLevel}% (${if (delta >= 0) "+$delta" else "$delta"}%)",
                                color = AccentCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Grafik Gelombang Arus Real-Time (Sparkline)
            val currentSamples = details?.currentHistorySamples ?: emptyList()
            if (currentSamples.isNotEmpty()) {
                ChargingSparklineWaveform(
                    samples = currentSamples,
                    currentMa = curMa,
                    accentColor = if (isCharging) AccentGreen else AccentCyan,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Grid Metrik 4-Tile: Bersih, Rapi, Tanpa Duplikasi
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricMiniTile(
                    title = "Daya Baterai",
                    value = "${String.format(Locale.US, "%.1f", liveWatt.coerceAtLeast(0f))} W",
                    subtitle = if (sessionState.peakWatt > 0f) "Puncak: ${String.format(Locale.US, "%.1f", sessionState.peakWatt)} W" else "Daya Pengisian Nyata",
                    accent = AccentGreen,
                    icon = Icons.Default.Bolt,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniTile(
                    title = if (isCharging) "Arus Pengisian" else "Arus Keluar Sistem",
                    value = "${if (curMa > 0) "+$curMa" else "$curMa"} mA",
                    subtitle = if (sessionState.peakCurrentMa > 0) "Puncak: ${sessionState.peakCurrentMa} mA" else if (isCharging) "Arus Masuk Sel" else "Beban Daya Standby",
                    accent = if (isCharging) AccentCyan else AccentCyan.copy(alpha = 0.85f),
                    icon = Icons.Default.Speed,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricMiniTile(
                    title = "Tegangan Sel",
                    value = "${String.format(Locale.US, "%.2f", curVolt / 1000f)} V",
                    subtitle = "Tegangan Kerja Stabil",
                    accent = AccentOrange,
                    icon = Icons.Default.FlashOn,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniTile(
                    title = "Suhu & Energi",
                    value = "${String.format(Locale.US, "%.1f", details?.tempC ?: 0f)}°C",
                    subtitle = "Energi: +${sessionState.absorbedMah} mAh",
                    accent = AccentPurple,
                    icon = Icons.Default.Thermostat,
                    modifier = Modifier.weight(1f)
                )
            }

            // Tombol Aksi Utama (Touch target nyaman min 50dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isRunning) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStart()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Mulai Sesi Uji Lab", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }

                    if (sessionState.elapsedSeconds > 0) {
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReset()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BorderGlass),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = BgElevated),
                            modifier = Modifier
                                .heightIn(min = 50.dp)
                                .defaultMinSize(minWidth = 50.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStop()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                    ) {
                        Icon(Icons.Default.Stop, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Hentikan & Catat Sesi", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Ringkasan Sesi Terakhir (Jika Selesai)
            sessionState.lastCompletedSessionSummary?.let { summary ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, AccentCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = summary,
                            color = TextPrimary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. True Battery Capacity & Label Audit Card (Tenang, Nyaman & Informatif)
// ============================================================================
@Composable
private fun BatteryTrueCapacityAuditCard(
    uiState: LynxUiState
) {
    val health = uiState.batteryHealthStats
    val details = uiState.batteryDetails

    val designMah = health.designedCapacityMah.coerceAtLeast(1000)
    val actualMah = health.actualCapacityMah.coerceAtLeast(1000)
    val healthPct = if (designMah > 0) ((actualMah.toFloat() / designMah.toFloat()) * 100f).toInt() else 100
    val isDegraded = healthPct < 80

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BgCard,
        border = BorderStroke(1.dp, if (isDegraded) AccentOrange.copy(alpha = 0.4f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: Judul & Status Kalibrasi
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDegraded) AccentOrange.copy(alpha = 0.15f) else AccentGreen.copy(alpha = 0.15f))
                            .border(
                                BorderStroke(0.8.dp, if (isDegraded) AccentOrange.copy(alpha = 0.4f) else AccentGreen.copy(alpha = 0.4f)),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isDegraded) Icons.Default.ShieldMoon else Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = if (isDegraded) AccentOrange else AccentGreen,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "KESEHATAN & KAPASITAS SEL",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDegraded) AccentOrange else AccentGreen,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = "Audit Fuel Gauge Kernel vs Spesifikasi",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isDegraded) AccentOrange.copy(alpha = 0.15f) else AccentGreen.copy(alpha = 0.15f),
                    border = BorderStroke(0.8.dp, if (isDegraded) AccentOrange.copy(alpha = 0.4f) else AccentGreen.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = if (isDegraded) "KONDISI ADAPTIF" else "TERKALIBRASI PRIMA",
                        color = if (isDegraded) AccentOrange else AccentGreen,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Kartu Status Kondisi Utama (Menenangkan Psikologis Pengguna)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF070B0E),
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isDegraded) AccentOrange else AccentGreen)
                            )
                            Text(
                                text = if (healthPct >= 90) "Kondisi Baterai Sangat Prima"
                                else if (healthPct >= 80) "Kondisi Baterai Sehat Normal"
                                else "Kapasitas Sel Beroperasi Adaptif",
                                color = if (isDegraded) AccentOrange else AccentGreen,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "Integritas $healthPct% • Proteksi Suhu & Arus Aktif",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }

                    // Level Baterai Saat Ini
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle)
                    ) {
                        Text(
                            text = "${details?.level ?: 0}% Terisi",
                            color = AccentCyan,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Komparasi Kapasitas: Desain OEM vs Aktual Kernel (Tersusun Seimbang)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Kapasitas Desain
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderGlass),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Kapasitas Desain OEM", color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text("$designMah mAh", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Standar pabrik perangkat", color = TextSecondary, fontSize = 9.5.sp)
                    }
                }

                // Kapasitas Fisik Terbaca
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, if (isDegraded) AccentOrange.copy(alpha = 0.35f) else BorderGlass),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Kapasitas Fisik Aktual", color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "$actualMah mAh",
                            color = if (isDegraded) AccentOrange else AccentGreen,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text("Sensor fuel gauge kernel", color = TextSecondary, fontSize = 9.5.sp)
                    }
                }
            }

            // Progress Bar Rasio Integritas Kapasitas
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Rasio Integritas Sel Nyata", color = TextSecondary, fontSize = 11.sp)
                    Text("$healthPct%", color = if (isDegraded) AccentOrange else AccentGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (healthPct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = if (isDegraded) AccentOrange else AccentGreen,
                    trackColor = BgElevated
                )
            }

            // Catatan Psikologis & Transparansi Sistem (Memberikan Rasa Tenang & Aman)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF070B0E),
                border = BorderStroke(0.8.dp, if (isDegraded) AccentOrange.copy(alpha = 0.25f) else BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isDegraded) Icons.Default.Info else Icons.Default.Verified,
                        contentDescription = null,
                        tint = if (isDegraded) AccentOrange else AccentGreen,
                        modifier = Modifier.size(16.dp).padding(top = 1.dp)
                    )
                    Text(
                        text = if (isDegraded) {
                            "Kapasitas kimia sel terbaca $actualMah mAh (~$healthPct% dari desain $designMah mAh). Kernel Lynx secara otomatis mengaktifkan modulasi arus cerdas untuk melindungi baterai dari panas berlebih dan memperpanjang masa pakainya."
                        } else {
                            "Fuel gauge kernel terkalibrasi akurat dengan baterai perangkat Anda ($actualMah / $designMah mAh, ~$healthPct%). Sistem proteksi Lynx aktif menjaga sel beroperasi dalam kondisi aman dan prima."
                        },
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}

// ============================================================================
// 3. Efisiensi Siaga & Deep Sleep (Standby & Idle)
// ============================================================================
@Composable
private fun BatteryDeepSleepStandbyCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val wlInfo = uiState.wakelockBlockerInfo

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: Judul & Status Deep Sleep
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentPurple.copy(alpha = 0.15f))
                            .border(
                                BorderStroke(0.8.dp, AccentPurple.copy(alpha = 0.4f)),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = null,
                            tint = AccentPurple,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "EFISIENSI SIAGA & DEEP SLEEP",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentPurple,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = "Manajemen Daya Mode Layar Mati",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AccentGreen.copy(alpha = 0.15f),
                    border = BorderStroke(0.8.dp, AccentGreen.copy(alpha = 0.45f))
                ) {
                    Text(
                        "DEEP SLEEP OPTIMAL",
                        color = AccentGreen,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp)
                    )
                }
            }

            // Info ringkas non-alarmist
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bedtime,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Kernel mengelola C-States otomatis saat layar dimatikan untuk mencegah penurunan persentase baterai saat standby.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            // Aggressive Doze Switch (Touch target ergonomis >= 48dp)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgElevated,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Aggressive Doze (Siaga Hemat Daya)",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        )
                        Text(
                            text = "Memaksa sistem memasuki status deep sleep segera setelah layar dimatikan",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Switch(
                        checked = wlInfo.aggressiveDozeEnabled,
                        onCheckedChange = { viewModel.toggleAggressiveDoze(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgDeepOled,
                            checkedTrackColor = AccentPurple,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = BgElevated
                        ),
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            // Sumber Bangun Latar Belakang (Wakelocks)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sumber Bangun Latar Belakang (${uiState.topWakelocks.size})",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = { viewModel.refreshWakelocks() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan"), tint = AccentPurple, modifier = Modifier.size(20.dp))
                }
            }

            if (uiState.topWakelocks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgElevated,
                    border = BorderStroke(1.dp, BorderGlass),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = AccentGreen, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Tidak ada proses yang menahan sistem. Penggunaan daya siaga berjalan optimal.",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.topWakelocks.take(4).forEach { wl ->
                        val isBlocked = wlInfo.blockedWakelocks.contains(wl.name)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgElevated,
                            border = BorderStroke(1.dp, if (isBlocked) AccentOrange.copy(alpha = 0.5f) else BorderGlass),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = wl.name,
                                            color = if (isBlocked) AccentOrange else TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (isBlocked) {
                                            Spacer(Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = AccentOrange.copy(alpha = 0.2f)
                                            ) {
                                                Text(
                                                    "DIBATASI",
                                                    color = AccentOrange,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "${wl.activeCount}x bangun",
                                            color = AccentCyan,
                                            fontSize = 10.5.sp
                                        )
                                        if (wl.preventSuspendMs > 0) {
                                            Text(
                                                text = "${wl.preventSuspendMs}ms aktif",
                                                color = AccentPurple,
                                                fontSize = 10.5.sp
                                            )
                                        }
                                    }
                                }

                                if (wlInfo.isDriverSupported) {
                                    Switch(
                                        checked = isBlocked,
                                        onCheckedChange = { viewModel.toggleWakelockBlocked(wl.name, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = BgDeepOled,
                                            checkedTrackColor = AccentOrange
                                        ),
                                        modifier = Modifier.size(48.dp)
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

// ============================================================================
// 4. Alur Regulasi Tahapan Pengisian (Multi-Stage Pipeline)
// ============================================================================
@Composable
private fun IntelligentChargingPipelineCard(
    sessionState: BatteryLabSessionState,
    uiState: LynxUiState
) {
    val details = uiState.batteryDetails
    val curLevel = details?.level ?: 0
    val isCharging = details?.isCharging == true || (details?.currentMa ?: 0) > 0

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentCyan.copy(alpha = 0.16f))
                        .border(BorderStroke(0.8.dp, AccentCyan.copy(alpha = 0.4f)), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Hub,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ALUR REGULASI PENGISIAN DAYA",
                        color = AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = "Manajemen Arus Cerdas Multi-Tahap",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Kartu Highlight Tahap Aktif
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AccentCyan.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "STATUS REGULASI AKTIF:",
                            color = AccentCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                        if (isCharging) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = AccentGreen.copy(alpha = 0.2f),
                                border = BorderStroke(0.6.dp, AccentGreen.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "CHARGING AKTIF",
                                    color = AccentGreen,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = sessionState.activeStageName,
                        color = TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = sessionState.activeStageDetail,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            // 4-Tahap Alur Regulasi (Mudah Dipahami, Tanpa Jargon Rumit)
            val stages = listOf(
                ChargingStageInfo(
                    step = 1,
                    title = "Arus Puncak Cepat (Rapid CC)",
                    desc = "0% – 85% • Pengisian optimal sesuai batas daya charger",
                    tag = "Arus Maksimal",
                    isCurrent = isCharging && curLevel < 85
                ),
                ChargingStageInfo(
                    step = 2,
                    title = "Regulasi Adaptif (Balanced CC)",
                    desc = "85% – 92% • Penyesuaian suhu dan beban termal sel",
                    tag = "Penyeimbangan",
                    isCurrent = isCharging && curLevel in 85..91
                ),
                ChargingStageInfo(
                    step = 3,
                    title = "Penjenuhan Halus (CV Tapering)",
                    desc = "92% – 100% • Penurunan arus bertahap demi keawetan baterai",
                    tag = "Penjenuhan",
                    isCurrent = isCharging && curLevel in 92..99
                ),
                ChargingStageInfo(
                    step = 4,
                    title = "Pemutusan Otomatis (AutoCut)",
                    desc = "100% • Arus diputus saat penuh untuk mencegah overcharge",
                    tag = "Proteksi Penuh",
                    isCurrent = curLevel >= 100
                )
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                stages.forEach { stage ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (stage.isCurrent) AccentCyan.copy(alpha = 0.12f) else BgElevated,
                        border = BorderStroke(
                            1.dp,
                            if (stage.isCurrent) AccentCyan.copy(alpha = 0.6f) else BorderGlass
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (stage.isCurrent) AccentCyan else BgSurfaceLowest)
                                        .border(BorderStroke(0.8.dp, if (stage.isCurrent) AccentCyan else BorderSubtle), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${stage.step}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (stage.isCurrent) Color.Black else TextSecondary
                                    )
                                }
                                Column {
                                    Text(
                                        text = stage.title,
                                        color = if (stage.isCurrent) AccentCyan else TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = if (stage.isCurrent) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = stage.desc,
                                        color = TextSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (stage.isCurrent) AccentCyan.copy(alpha = 0.2f) else BgSurfaceLowest,
                                border = BorderStroke(0.6.dp, if (stage.isCurrent) AccentCyan.copy(alpha = 0.4f) else BorderSubtle)
                            ) {
                                Text(
                                    text = if (stage.isCurrent) "AKTIF • ${stage.tag}" else stage.tag,
                                    color = if (stage.isCurrent) AccentCyan else TextTertiary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class ChargingStageInfo(
    val step: Int,
    val title: String,
    val desc: String,
    val tag: String,
    val isCurrent: Boolean
)

// ============================================================================
// 4. Milestone Timeline Card (Tampil Saat Merekam Milestone)
// ============================================================================
@Composable
private fun ChargingMilestonesCard(
    sessionState: BatteryLabSessionState
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Timeline, null, tint = AccentPurple, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Milestone Capaian Sesi (${sessionState.milestones.size})",
                    color = TextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            sessionState.milestones.forEach { m ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderGlass),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${m.level}%", color = AccentPurple, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    BatteryLabSessionManager.formatDuration(m.elapsedSeconds),
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Text(
                                m.stage,
                                color = TextSecondary,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${String.format(Locale.US, "%.1f", m.watt)} W",
                                color = AccentGreen,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${m.currentMa} mA  •  ${String.format(Locale.US, "%.1f", m.tempC)}°C",
                                color = TextTertiary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 5. Saved Sessions History Card (Pengujian 1, 2, 3, dst)
// ============================================================================
@Composable
private fun SavedSessionsHistoryCard(
    savedSessions: List<SavedBatteryLabSession>,
    onInspect: (SavedBatteryLabSession) -> Unit,
    onDelete: (SavedBatteryLabSession) -> Unit,
    onClearAll: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: Judul + Badge Jumlah Sesi + Tombol Bersihkan
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AccentPurple.copy(alpha = 0.15f))
                            .border(BorderStroke(0.8.dp, AccentPurple.copy(alpha = 0.4f)), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = AccentPurple,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "LOG RIWAYAT PENGUJIAN",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentPurple,
                                letterSpacing = 0.5.sp
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderGlass)
                            ) {
                                Text(
                                    text = "${savedSessions.size} Sesi",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "Daftar Riwayat Sesi Pengujian",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }

                if (savedSessions.isNotEmpty()) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClearAll()
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = AccentRed.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, AccentRed.copy(alpha = 0.4f)),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.DeleteSweep, null, tint = AccentRed, modifier = Modifier.size(15.dp))
                            Text("Bersihkan", fontSize = 10.5.sp, color = AccentRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(
                text = "Setiap pengujian charging yang dihentikan otomatis tersimpan secara lokal. Anda dapat membuka detail riwayat atau menghapus sesi kapan saja.",
                fontSize = 11.sp,
                color = TextSecondary,
                lineHeight = 15.sp
            )

            if (savedSessions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderGlass),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.HourglassEmpty,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Belum Ada Sesi Pengujian Tersimpan",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
                        Text(
                            text = "Jalankan pengujian di atas lalu tekan 'Hentikan & Catat Sesi' untuk menyimpan riwayat pengujian pertama Anda.",
                            fontSize = 10.5.sp,
                            color = TextTertiary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    savedSessions.forEach { session ->
                        SavedSessionItemRow(
                            session = session,
                            onInspect = { onInspect(session) },
                            onDelete = { onDelete(session) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedSessionItemRow(
    session: SavedBatteryLabSession,
    onInspect: () -> Unit,
    onDelete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val deltaLevel = session.endLevel - session.startLevel
    val formattedDuration = BatteryLabSessionManager.formatDuration(session.durationSeconds)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderGlass),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onInspect()
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Baris Atas: Badge Sesi + Tanggal + Tombol Hapus
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = AccentCyan.copy(alpha = 0.16f),
                        border = BorderStroke(0.8.dp, AccentCyan.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "SESI #${session.sessionNumber}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = session.dateFormatted,
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDelete()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Hapus Sesi"),
                        tint = AccentRed.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Baris Tengah: Chips Metrik Utama
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgCard,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("LEVEL", fontSize = 8.5.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                        Text(
                            "${session.startLevel}%→${session.endLevel}%",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (deltaLevel >= 0) AccentGreen else AccentOrange
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgCard,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("DURASI", fontSize = 8.5.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                        Text(formattedDuration, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgCard,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("PUNCAK", fontSize = 8.5.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                        Text("${String.format(Locale.US, "%.1f", session.peakWatt)}W", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AccentCyan)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BgCard,
                    border = BorderStroke(0.6.dp, BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("TERSERAP", fontSize = 8.5.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                        Text("${session.absorbedMah}mAh", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AccentPurple)
                    }
                }
            }

            // Baris Bawah: Tahap Regulasi & Tombol Buka Detail
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(AccentGreen)
                    )
                    Text(
                        text = session.activeStageName,
                        fontSize = 10.5.sp,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Buka Detail",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentCyan
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

// ============================================================================
// 6. Ekspor Laporan Pengujian
// ============================================================================
@Composable
private fun ChargingExportReportCard(
    onExport: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Ekspor Laporan Telemetri",
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Salin ringkasan daya, tegangan & audit kapasitas ke clipboard (format Markdown rapi)",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExport()
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPurple),
                modifier = Modifier.heightIn(min = 46.dp)
            ) {
                Icon(Icons.Default.ContentCopy, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Salin", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ============================================================================
// 7. Navigasi Pintasan ke Tab Tuning
// ============================================================================
@Composable
private fun NonRedundantTuningLinkCard(
    onNavigate: () -> Unit
) {
    Surface(
        onClick = onNavigate,
        shape = RoundedCornerShape(16.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Tune, null, tint = AccentGreen, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Konfigurasi Parameter Charging di Tuning Engine",
                        color = TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Atur Bypass Charging, batas arus mA, & AutoCut di Tab Tuning ↗",
                        color = TextSecondary,
                        fontSize = 10.5.sp
                    )
                }
            }

            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ============================================================================
// Modal Dialog Detail Sesi Pengujian
// ============================================================================
@Composable
private fun BatterySessionDetailDialog(
    session: SavedBatteryLabSession,
    health: com.noir.lynx.data.BatteryHealthStats,
    onDismiss: () -> Unit,
    onExport: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val deltaLevel = session.endLevel - session.startLevel
    val formattedDuration = BatteryLabSessionManager.formatDuration(session.durationSeconds)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = BgCard,
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.85f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                // Header Dialog
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Analytics, null, tint = AccentCyan, modifier = Modifier.size(22.dp))
                        Column {
                            Text("Detail Sesi Pengujian #${session.sessionNumber}", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(session.dateFormatted, color = TextSecondary, fontSize = 11.sp)
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BorderGlass)

                // Konten Scrollable Modal
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Ringkasan SoC & Durasi
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF070B0E),
                        border = BorderStroke(0.8.dp, BorderGlass),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceAround,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("PROGRES LEVEL", fontSize = 9.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "${session.startLevel}% → ${session.endLevel}%",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (deltaLevel >= 0) AccentGreen else AccentOrange
                                )
                                Text(if (deltaLevel >= 0) "+$deltaLevel%" else "$deltaLevel%", fontSize = 10.sp, color = TextSecondary)
                            }

                            VerticalDivider(modifier = Modifier.height(36.dp), color = BorderGlass)

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("DURASI WAKTU", fontSize = 9.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text(formattedDuration, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, fontFamily = FontFamily.Monospace)
                                Text("Detik Aktif", fontSize = 10.sp, color = TextSecondary)
                            }

                            VerticalDivider(modifier = Modifier.height(36.dp), color = BorderGlass)

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("ENERGI MASUK", fontSize = 9.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text("+${session.absorbedMah} mAh", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AccentPurple)
                                Text("Kapasitas Terserap", fontSize = 10.sp, color = TextSecondary)
                            }
                        }
                    }

                    // Grid 4 Metrik Puncak
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricMiniTile(
                            title = "Daya Puncak",
                            value = "${String.format(Locale.US, "%.1f", session.peakWatt)} W",
                            subtitle = "Maksimal sesi ini",
                            accent = AccentGreen,
                            icon = Icons.Default.Bolt,
                            modifier = Modifier.weight(1f)
                        )
                        MetricMiniTile(
                            title = "Arus Puncak",
                            value = "${session.peakCurrentMa} mA",
                            subtitle = "Arus masuk maksimal",
                            accent = AccentCyan,
                            icon = Icons.Default.Speed,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricMiniTile(
                            title = "Tegangan Akhir",
                            value = "${String.format(Locale.US, "%.2f", session.endVoltageMv / 1000f)} V",
                            subtitle = "Awal: ${String.format(Locale.US, "%.2f", session.startVoltageMv / 1000f)} V",
                            accent = AccentOrange,
                            icon = Icons.Default.FlashOn,
                            modifier = Modifier.weight(1f)
                        )
                        MetricMiniTile(
                            title = "Suhu Puncak",
                            value = "${String.format(Locale.US, "%.1f", session.peakTempC)} °C",
                            subtitle = "Rentang operasi aman",
                            accent = AccentPurple,
                            icon = Icons.Default.Thermostat,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Tahapan Regulasi Aktif
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderGlass),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("TAHAPAN REGULASI AKHIR", fontSize = 10.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(session.activeStageName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Kapasitas Desain: ${health.designedCapacityMah} mAh • Aktual: ${health.actualCapacityMah} mAh", fontSize = 10.5.sp, color = TextSecondary)
                        }
                    }

                    // Daftar Milestone Jika Tersedia
                    if (session.milestones.isNotEmpty()) {
                        Text("Capaian Milestone (${session.milestones.size})", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            session.milestones.forEach { m ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF070B0E),
                                    border = BorderStroke(0.6.dp, BorderGlass),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${m.level}% (${BatteryLabSessionManager.formatDuration(m.elapsedSeconds)})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AccentPurple)
                                        Text("${String.format(Locale.US, "%.1f", m.watt)}W • ${m.currentMa}mA • ${String.format(Locale.US, "%.1f", m.tempC)}°C", fontSize = 10.5.sp, color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BorderGlass)

                // Tombol Aksi Dialog
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                    ) {
                        Text("Tutup", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExport()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPurple),
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salin Laporan", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ============================================================================
// Helper Mini Tile
// ============================================================================
@Composable
private fun MetricMiniTile(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderGlass),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(title, color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                if (icon != null) {
                    Icon(icon, null, tint = accent.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(value, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextSecondary, fontSize = 9.5.sp)
        }
    }
}
