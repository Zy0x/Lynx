package com.noir.lynx.feature.battery.ui.lab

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.battery.lab.BatteryLabSessionManager
import com.noir.lynx.feature.battery.lab.BatteryLabSessionState
import com.noir.lynx.feature.battery.lab.SavedBatteryLabSession
import com.noir.lynx.feature.battery.ui.ChargingSparklineWaveform
import com.noir.lynx.ui.*
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * BatteryLabSubscreen — Studio Lab Baterai & Daya Terpadu.
 * Menyajikan telemetri pengisian daya real-time, audit kapasitas fisik,
 * manajemen deep sleep, dan riwayat sesi pengujian.
 */
@Composable
fun BatteryLabSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onNavigateToTuningBattery: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snackbarHostState = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()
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

        // ── 2. Audit Kapasitas & Kesehatan Sel Baterai ─────────────────────
        BatteryTrueCapacityAuditCard(
            uiState = uiState
        )

        // ── 3. Audit Efisiensi Siaga & Deep Sleep ──────────────────────────
        BatteryDeepSleepStandbyCard(
            uiState = uiState,
            viewModel = viewModel
        )

        // ── 4. Alur Regulasi Tahapan Pengisian ─────────────────────────────
        IntelligentChargingPipelineCard(
            sessionState = sessionState,
            uiState = uiState
        )

        // ── 5. Milestone Capaian Pengisian ─────────────────────────────────
        if (sessionState.milestones.isNotEmpty()) {
            ChargingMilestonesCard(sessionState = sessionState)
        }

        // ── 6. Riwayat Arsip Sesi Pengujian ────────────────────────────────
        SavedSessionsHistoryCard(
            savedSessions = savedSessions,
            onInspect = { inspectedSession = it },
            onDelete = { sessionToDelete = it },
            onClearAll = { showClearAllConfirm = true }
        )

        // ── 7. Ekspor Laporan Telemetri ────────────────────────────────────
        ChargingExportReportCard(
            onExport = {
                val ok = BatteryLabSessionManager.exportReportToClipboard(context, health, details)
                if (ok) {
                    scope.launch {
                        snackbarHostState?.showSnackbar(localizeUiText(context, "Laporan telemetri baterai disalin ke papan klip"))
                    }
                }
            }
        )

        // ── 8. Navigasi Cepat ke Tab Tuning ────────────────────────────────
        NonRedundantTuningLinkCard(
            onNavigate = onNavigateToTuningBattery
        )

        Spacer(Modifier.height(8.dp))
    }

    // ── Dialog Detail Inspeksi Sesi ─────────────────────────────────────────
    if (inspectedSession != null) {
        BatterySessionDetailDialog(
            session = inspectedSession!!,
            health = health,
            onDismiss = { inspectedSession = null },
            onExport = {
                val ok = BatteryLabSessionManager.exportSavedSessionReport(context, inspectedSession!!, health)
                if (ok) {
                    scope.launch {
                        snackbarHostState?.showSnackbar(localizeUiText(context, "Laporan sesi #${inspectedSession!!.sessionNumber} disalin ke papan klip"))
                    }
                }
            }
        )
    }

    // ── Dialog Konfirmasi Pembersihan Riwayat ──────────────────────────────
    if (showClearAllConfirm) {
        LynxConfirmDialog(
            title = "Bersihkan Seluruh Riwayat?",
            message = "Semua catatan pengujian baterai (${savedSessions.size} sesi) akan dihapus permanen.",
            confirmLabel = "Bersihkan",
            isDestructive = true,
            icon = Icons.Default.DeleteSweep,
            onConfirm = {
                BatteryLabSessionManager.clearAllSessions(context)
                showClearAllConfirm = false
            },
            onDismiss = { showClearAllConfirm = false }
        )
    }

    // ── Dialog Konfirmasi Hapus Sesi Tunggal ───────────────────────────────
    if (sessionToDelete != null) {
        val s = sessionToDelete!!
        LynxConfirmDialog(
            title = "Hapus Sesi #${s.sessionNumber}?",
            message = "Catatan sesi #${s.sessionNumber} (${s.dateFormatted}, ${s.startLevel}% → ${s.endLevel}%) akan dihapus permanen.",
            confirmLabel = "Hapus",
            isDestructive = true,
            icon = Icons.Default.DeleteOutline,
            onConfirm = {
                BatteryLabSessionManager.deleteSession(context, s.id)
                sessionToDelete = null
            },
            onDismiss = { sessionToDelete = null }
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
    val primary = MaterialTheme.colorScheme.primary
    val details = uiState.batteryDetails
    val isRunning = sessionState.isRunning
    val isCharging = details?.isCharging == true || (details?.currentMa ?: 0) > 0
    val curVolt = details?.voltageMv ?: 0
    val curMa = details?.currentMa ?: 0
    val tempC = details?.tempC ?: 0f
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, if (isRunning) SemanticSafe.copy(alpha = 0.5f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isRunning) SemanticSafe.copy(alpha = 0.14f) else BgElevated)
                            .border(
                                BorderStroke(0.8.dp, if (isRunning) SemanticSafe.copy(alpha = 0.45f) else BorderSubtle),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isCharging) Icons.Default.Bolt else Icons.Default.BatteryChargingFull,
                            contentDescription = null,
                            tint = if (isRunning) SemanticSafe else primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "STUDIO PENGUJIAN PENGISIAN",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isRunning) SemanticSafe else TextSecondary,
                            letterSpacing = 0.5.sp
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
                                        if (isRunning) SemanticSafe.copy(alpha = dotAlpha)
                                        else TextSecondary.copy(alpha = 0.4f)
                                    )
                            )
                            Text(
                                text = if (isRunning) "Merekam Alur Daya Real-time" else "Siaga Pengujian Lab",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (isCharging) SemanticSafe.copy(alpha = 0.14f) else BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, if (isCharging) SemanticSafe.copy(alpha = 0.4f) else BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isCharging) {
                            Icon(Icons.Default.Bolt, null, tint = SemanticSafe, modifier = Modifier.size(12.dp))
                        }
                        Text(
                            text = if (isCharging) "PENGISIAN" else "KONSUMSI",
                            color = if (isCharging) SemanticSafe else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Stopwatch Banner Utama
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, if (isRunning) SemanticSafe.copy(alpha = 0.35f) else BorderSubtle),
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
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = BatteryLabSessionManager.formatDuration(sessionState.elapsedSeconds),
                        color = if (isRunning) SemanticSafe else TextPrimary,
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
                            color = BgElevated,
                            border = BorderStroke(0.6.dp, BorderSubtle)
                        ) {
                            Text(
                                text = "Progres: ${sessionState.startLevel}% → ${sessionState.currentLevel}% (${if (delta >= 0) "+$delta" else "$delta"}%)",
                                color = primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Grafik Gelombang Arus Real-Time
            val currentSamples = details?.currentHistorySamples ?: emptyList()
            if (currentSamples.isNotEmpty()) {
                ChargingSparklineWaveform(
                    samples = currentSamples,
                    currentMa = curMa,
                    accentColor = if (isCharging) SemanticSafe else primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Grid Metrik 2x2
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricMiniTile(
                    title = "Daya Baterai",
                    value = "${String.format(Locale.US, "%.1f", liveWatt.coerceAtLeast(0f))} W",
                    subtitle = if (sessionState.peakWatt > 0f) "Puncak: ${String.format(Locale.US, "%.1f", sessionState.peakWatt)} W" else "Daya Pengisian",
                    accent = primary,
                    icon = Icons.Default.Bolt,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniTile(
                    title = if (isCharging) "Arus Masuk" else "Arus Keluar",
                    value = "${if (curMa > 0) "+$curMa" else "$curMa"} mA",
                    subtitle = if (sessionState.peakCurrentMa > 0) "Puncak: ${sessionState.peakCurrentMa} mA" else if (isCharging) "Arus Sel" else "Beban Standby",
                    accent = TextPrimary,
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
                    subtitle = "Tegangan Kerja",
                    accent = TextPrimary,
                    icon = Icons.Default.FlashOn,
                    modifier = Modifier.weight(1f)
                )
                MetricMiniTile(
                    title = "Suhu & Energi",
                    value = "${String.format(Locale.US, "%.1f", tempC)}°C",
                    subtitle = "Energi: +${sessionState.absorbedMah} mAh",
                    accent = when {
                        tempC >= 43f -> SemanticDanger
                        tempC >= 39f -> SemanticWarn
                        else -> TextPrimary
                    },
                    icon = Icons.Default.Thermostat,
                    modifier = Modifier.weight(1f)
                )
            }

            // Tombol Aksi Utama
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Mulai Sesi Uji Lab", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }

                    if (sessionState.elapsedSeconds > 0) {
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReset()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, BorderGlass),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = BgElevated),
                            modifier = Modifier
                                .heightIn(min = 50.dp)
                                .defaultMinSize(minWidth = 50.dp)
                        ) {
                            Icon(Icons.Default.Refresh, localizedUiText("Reset"), tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStop()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SemanticDanger,
                            contentColor = LocalLynxSemanticColors.current.onDanger
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                    ) {
                        Icon(Icons.Default.Stop, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Hentikan & Catat Sesi", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            sessionState.lastCompletedSessionSummary?.let { summary ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = SemanticSafe, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = summary,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. True Battery Capacity & Label Audit Card
// ============================================================================
@Composable
private fun BatteryTrueCapacityAuditCard(
    uiState: LynxUiState
) {
    val primary = MaterialTheme.colorScheme.primary
    val health = uiState.batteryHealthStats
    val details = uiState.batteryDetails

    val hasDesign = health.designedCapacityMah > 0
    val hasMeasuredActual = health.actualCapacityMah > 0
    val designMah = health.designedCapacityMah
    val actualMah = health.actualCapacityMah
    val healthPct = if (hasDesign && hasMeasuredActual) {
        ((actualMah.toFloat() / designMah.toFloat()) * 100f).toInt().coerceIn(1, 100)
    } else 0
    val isPartial = !hasMeasuredActual || !hasDesign
    val isDegraded = !isPartial && healthPct < 80
    val statusColor = when {
        isPartial -> primary
        isDegraded -> SemanticWarn
        else -> SemanticSafe
    }
    val badgeLabel = when {
        isPartial -> "PARSIAL"
        isDegraded -> "ADAPTIF"
        else -> "PRIMA"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, if (isDegraded) SemanticWarn.copy(alpha = 0.4f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(statusColor.copy(alpha = 0.14f))
                            .border(
                                BorderStroke(0.8.dp, statusColor.copy(alpha = 0.38f)),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isDegraded) Icons.Default.ShieldMoon else Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "KESEHATAN & KAPASITAS SEL",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = "Audit Fuel Gauge Kernel",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = badgeLabel,
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                text = when {
                                    isPartial -> "Pembacaan Fuel Gauge Terbatas"
                                    healthPct >= 90 -> "Kondisi Baterai Sangat Prima"
                                    healthPct >= 80 -> "Kondisi Baterai Sehat Normal"
                                    else -> "Kapasitas Sel Beroperasi Adaptif"
                                },
                                color = statusColor,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (isPartial) {
                                "Kernel hanya mengekspor sebagian node fuel gauge"
                            } else {
                                "Integritas $healthPct% • Proteksi Suhu & Arus Aktif"
                            },
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle)
                    ) {
                        Text(
                            text = "${details?.level ?: 0}%",
                            color = primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Kapasitas Desain", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (hasDesign) "$designMah mAh" else "Tidak terbaca",
                            color = TextPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text("Standar pabrik / OEM", color = TextSecondary, fontSize = 11.sp)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.8.dp, if (isDegraded) SemanticWarn.copy(alpha = 0.35f) else BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Kapasitas Aktual", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (hasMeasuredActual) "$actualMah mAh" else "Tidak diekspos",
                            color = if (hasMeasuredActual) statusColor else TextSecondary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (hasMeasuredActual) "Sensor fuel gauge" else "Node charge_full terkunci",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Rasio Integritas Sel Nyata", color = TextSecondary, fontSize = 11.5.sp)
                    Text(
                        if (isPartial) "N/A" else "$healthPct%",
                        color = statusColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (isPartial) 0f else (healthPct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = statusColor,
                    trackColor = BgElevated
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, if (isDegraded) SemanticWarn.copy(alpha = 0.25f) else BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isDegraded || isPartial) Icons.Default.Info else Icons.Default.Verified,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp).padding(top = 2.dp)
                    )
                    Text(
                        text = when {
                            isPartial -> "Kernel tidak mengekspos register charge_full secara langsung. Metrik voltase, arus mA, dan suhu sel tetap dipantau akurat."
                            isDegraded -> "Kapasitas terbaca $actualMah mAh (~$healthPct%). Modulasi arus cerdas aktif melindungi baterai dari panas berlebih."
                            else -> "Fuel gauge terkalibrasi akurat ($actualMah / $designMah mAh, ~$healthPct%). Proteksi sel aktif menjaga kondisi aman."
                        },
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}

// ============================================================================
// 3. Efisiensi Siaga & Deep Sleep (Uses LynxSwitch)
// ============================================================================
@Composable
private fun BatteryDeepSleepStandbyCard(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val primary = MaterialTheme.colorScheme.primary
    val wlInfo = uiState.wakelockBlockerInfo

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(BgElevated)
                            .border(
                                BorderStroke(0.8.dp, BorderSubtle),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = null,
                            tint = primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "EFISIENSI SIAGA & DEEP SLEEP",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = "Manajemen Daya Layar Mati",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = SemanticSafe.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, SemanticSafe.copy(alpha = 0.4f))
                ) {
                    Text(
                        "OPTIMAL",
                        color = SemanticSafe,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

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
                        tint = primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Kernel mengelola C-States otomatis saat layar mati untuk menekan konsumsi siaga.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                LynxSwitch(
                    label = "Aggressive Doze (Siaga Hemat Daya)",
                    subLabel = "Masuk ke status deep sleep segera setelah layar dimatikan",
                    checked = wlInfo.aggressiveDozeEnabled,
                    onCheckedChange = { viewModel.toggleAggressiveDoze(it) },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sumber Bangun Latar Belakang (${uiState.topWakelocks.size})",
                    color = TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { viewModel.refreshWakelocks() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Refresh, localizedUiText("Segarkan"), tint = primary, modifier = Modifier.size(20.dp))
                }
            }

            if (uiState.topWakelocks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = SemanticSafe, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Tidak ada wakelock yang menahan sistem. Konsumsi daya siaga optimal.",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.topWakelocks.take(4).forEach { wl ->
                        val isBlocked = wlInfo.blockedWakelocks.contains(wl.name)
                        val sub = buildString {
                            append("${wl.activeCount}x bangun")
                            if (wl.preventSuspendMs > 0) append(" • ${wl.preventSuspendMs}ms aktif")
                            if (isBlocked) append(" • DIBATASI")
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgElevated,
                            border = BorderStroke(0.8.dp, if (isBlocked) SemanticWarn.copy(alpha = 0.45f) else BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (wlInfo.isDriverSupported) {
                                LynxSwitch(
                                    label = wl.name,
                                    subLabel = sub,
                                    checked = isBlocked,
                                    onCheckedChange = { viewModel.toggleWakelockBlocked(wl.name, it) },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            } else {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(
                                        text = wl.name,
                                        color = if (isBlocked) SemanticWarn else TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = sub,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(top = 2.dp)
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
    val primary = MaterialTheme.colorScheme.primary
    val details = uiState.batteryDetails
    val curLevel = details?.level ?: 0
    val isCharging = details?.isCharging == true || (details?.currentMa ?: 0) > 0

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgElevated)
                        .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Hub,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ALUR REGULASI PENGISIAN DAYA",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = "Manajemen Arus Cerdas Multi-Tahap",
                        color = TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = primary.copy(alpha = 0.08f),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.3f)),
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
                            color = primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isCharging) {
                            Surface(
                                shape = CircleShape,
                                color = SemanticSafe.copy(alpha = 0.16f),
                                border = BorderStroke(0.6.dp, SemanticSafe.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "CHARGING",
                                    color = SemanticSafe,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    val liveStageTitle = when {
                        sessionState.isRunning -> sessionState.activeStageName
                        isCharging && curLevel >= 100 -> "Pemutusan Otomatis (AutoCut)"
                        isCharging && curLevel >= 92 -> "Penjenuhan Halus (CV Tapering)"
                        isCharging && curLevel >= 85 -> "Regulasi Adaptif (Balanced CC)"
                        isCharging -> "Arus Puncak Cepat (Rapid CC)"
                        else -> sessionState.activeStageName
                    }
                    val liveStageDetail = when {
                        sessionState.isRunning -> sessionState.activeStageDetail
                        isCharging -> "Pengisi daya terhubung pada kapasitas $curLevel%. Tahap regulasi menjaga sel tetap stabil dan aman."
                        else -> sessionState.activeStageDetail
                    }
                    Text(
                        text = liveStageTitle,
                        color = TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = liveStageDetail,
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            val stages = listOf(
                ChargingStageInfo(
                    step = 1,
                    title = "Arus Puncak Cepat (Rapid CC)",
                    desc = "0% – 85% • Pengisian optimal sesuai batas charger",
                    tag = "Maksimal",
                    isCurrent = isCharging && curLevel < 85
                ),
                ChargingStageInfo(
                    step = 2,
                    title = "Regulasi Adaptif (Balanced CC)",
                    desc = "85% – 92% • Penyesuaian suhu dan beban termal sel",
                    tag = "Adaptif",
                    isCurrent = isCharging && curLevel in 85..91
                ),
                ChargingStageInfo(
                    step = 3,
                    title = "Penjenuhan Halus (CV Tapering)",
                    desc = "92% – 100% • Penurunan arus bertahap menjaga sel",
                    tag = "Tapering",
                    isCurrent = isCharging && curLevel in 92..99
                ),
                ChargingStageInfo(
                    step = 4,
                    title = "Pemutusan Otomatis (AutoCut)",
                    desc = "100% • Arus diputus saat penuh mencegah overcharge",
                    tag = "Penuh",
                    isCurrent = curLevel >= 100
                )
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                stages.forEach { stage ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (stage.isCurrent) primary.copy(alpha = 0.12f) else BgElevated,
                        border = BorderStroke(
                            0.8.dp,
                            if (stage.isCurrent) primary.copy(alpha = 0.55f) else BorderSubtle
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
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(if (stage.isCurrent) primary else BgSurfaceLowest)
                                        .border(BorderStroke(0.8.dp, if (stage.isCurrent) primary else BorderSubtle), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${stage.step}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (stage.isCurrent) MaterialTheme.colorScheme.onPrimary else TextSecondary
                                    )
                                }
                                Column {
                                    Text(
                                        text = stage.title,
                                        color = if (stage.isCurrent) primary else TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (stage.isCurrent) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = stage.desc,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (stage.isCurrent) primary.copy(alpha = 0.16f) else BgSurfaceLowest,
                                border = BorderStroke(0.6.dp, if (stage.isCurrent) primary.copy(alpha = 0.4f) else BorderSubtle)
                            ) {
                                Text(
                                    text = if (stage.isCurrent) "AKTIF" else stage.tag,
                                    color = if (stage.isCurrent) primary else TextTertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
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
// 5. Milestone Timeline Card
// ============================================================================
@Composable
private fun ChargingMilestonesCard(
    sessionState: BatteryLabSessionState
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Timeline, null, tint = primary, modifier = Modifier.size(20.dp))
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
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${m.level}%", color = primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${String.format(Locale.US, "%.1f", m.watt)} W",
                                color = TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${m.currentMa} mA  •  ${String.format(Locale.US, "%.1f", m.tempC)}°C",
                                color = TextTertiary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 6. Saved Sessions History Card
// ============================================================================
@Composable
private fun SavedSessionsHistoryCard(
    savedSessions: List<SavedBatteryLabSession>,
    onInspect: (SavedBatteryLabSession) -> Unit,
    onDelete: (SavedBatteryLabSession) -> Unit,
    onClearAll: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BgElevated)
                            .border(BorderStroke(0.8.dp, BorderSubtle), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = primary,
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
                                color = TextSecondary,
                                letterSpacing = 0.5.sp
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderSubtle)
                            ) {
                                Text(
                                    text = "${savedSessions.size} Sesi",
                                    fontSize = 11.sp,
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
                        shape = RoundedCornerShape(10.dp),
                        color = SemanticDanger.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.4f)),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.DeleteSweep, null, tint = SemanticDanger, modifier = Modifier.size(16.dp))
                            Text("Bersihkan", fontSize = 11.5.sp, color = SemanticDanger, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(
                text = "Sesi pengujian yang dihentikan tersimpan otomatis secara lokal untuk ditinjau kapan saja.",
                fontSize = 11.5.sp,
                color = TextSecondary,
                lineHeight = 16.sp
            )

            if (savedSessions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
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
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
                        Text(
                            text = "Mulai pengujian di atas lalu tekan 'Hentikan & Catat Sesi' untuk menyimpan riwayat.",
                            fontSize = 11.5.sp,
                            color = TextTertiary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val deltaLevel = session.endLevel - session.startLevel
    val formattedDuration = BatteryLabSessionManager.formatDuration(session.durationSeconds)

    val metrics = listOf(
        Triple("LEVEL", "${session.startLevel}%→${session.endLevel}%", if (deltaLevel >= 0) SemanticSafe else SemanticWarn),
        Triple("DURASI", formattedDuration, TextPrimary),
        Triple("PUNCAK", "${String.format(Locale.US, "%.1f", session.peakWatt)}W", primary),
        Triple("TERSERAP", "${session.absorbedMah}mAh", TextPrimary)
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle)
                    ) {
                        Text(
                            text = "SESI #${session.sessionNumber}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = session.dateFormatted,
                        fontSize = 11.5.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDelete()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = localizedUiText("Hapus Sesi"),
                        tint = SemanticDanger.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Responsive 2x2 Metric Chips Grid
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                metrics.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pair.forEach { (label, value, color) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgCard,
                                border = BorderStroke(0.6.dp, BorderSubtle),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(label, fontSize = 11.sp, color = TextTertiary, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(
                                        value,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = color,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(SemanticSafe)
                    )
                    Text(
                        text = session.activeStageName,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Buka Detail",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primary
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

// ============================================================================
// 7. Ekspor Laporan Pengujian
// ============================================================================
@Composable
private fun ChargingExportReportCard(
    onExport: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
                    text = "Salin ringkasan daya, tegangan & audit kapasitas ke papan klip",
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }

            FilledTonalButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExport()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Salin", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ============================================================================
// 8. Navigasi Pintasan ke Tab Tuning
// ============================================================================
@Composable
private fun NonRedundantTuningLinkCard(
    onNavigate: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onNavigate,
        shape = RoundedCornerShape(22.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Tune, null, tint = primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Konfigurasi Parameter Charging di Tuning Engine",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Atur Bypass Charging, batas arus mA & AutoCut",
                        color = TextSecondary,
                        fontSize = 11.5.sp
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
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val deltaLevel = session.endLevel - session.startLevel
    val formattedDuration = BatteryLabSessionManager.formatDuration(session.durationSeconds)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = BgModalSheet,
            border = BorderStroke(0.8.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.85f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Analytics, null, tint = primary, modifier = Modifier.size(22.dp))
                        Column {
                            Text("Detail Sesi Pengujian #${session.sessionNumber}", color = TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                            Text(session.dateFormatted, color = TextSecondary, fontSize = 11.5.sp)
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, localizedUiText("Tutup"), tint = TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BorderSubtle)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.8.dp, BorderSubtle),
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
                                Text("LEVEL", fontSize = 11.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "${session.startLevel}% → ${session.endLevel}%",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (deltaLevel >= 0) SemanticSafe else SemanticWarn
                                )
                                Text(if (deltaLevel >= 0) "+$deltaLevel%" else "$deltaLevel%", fontSize = 11.sp, color = TextSecondary)
                            }

                            VerticalDivider(modifier = Modifier.height(36.dp), color = BorderSubtle)

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("DURASI", fontSize = 11.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text(formattedDuration, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, fontFamily = FontFamily.Monospace)
                                Text("Aktif", fontSize = 11.sp, color = TextSecondary)
                            }

                            VerticalDivider(modifier = Modifier.height(36.dp), color = BorderSubtle)

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("ENERGI", fontSize = 11.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text("+${session.absorbedMah} mAh", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = primary)
                                Text("Terserap", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricMiniTile(
                            title = "Daya Puncak",
                            value = "${String.format(Locale.US, "%.1f", session.peakWatt)} W",
                            subtitle = "Maksimal sesi",
                            accent = primary,
                            icon = Icons.Default.Bolt,
                            modifier = Modifier.weight(1f)
                        )
                        MetricMiniTile(
                            title = "Arus Puncak",
                            value = "${session.peakCurrentMa} mA",
                            subtitle = "Arus masuk maks",
                            accent = TextPrimary,
                            icon = Icons.Default.Speed,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricMiniTile(
                            title = "Tegangan Akhir",
                            value = "${String.format(Locale.US, "%.2f", session.endVoltageMv / 1000f)} V",
                            subtitle = "Awal: ${String.format(Locale.US, "%.2f", session.startVoltageMv / 1000f)} V",
                            accent = TextPrimary,
                            icon = Icons.Default.FlashOn,
                            modifier = Modifier.weight(1f)
                        )
                        MetricMiniTile(
                            title = "Suhu Puncak",
                            value = "${String.format(Locale.US, "%.1f", session.peakTempC)} °C",
                            subtitle = "Rentang aman",
                            accent = when {
                                session.peakTempC >= 43f -> SemanticDanger
                                session.peakTempC >= 39f -> SemanticWarn
                                else -> TextPrimary
                            },
                            icon = Icons.Default.Thermostat,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgElevated,
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("TAHAPAN REGULASI AKHIR", fontSize = 11.sp, color = TextTertiary, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(session.activeStageName, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Desain: ${health.designedCapacityMah} mAh • Aktual: ${health.actualCapacityMah} mAh", fontSize = 11.sp, color = TextSecondary)
                        }
                    }

                    if (session.milestones.isNotEmpty()) {
                        Text("Capaian Milestone (${session.milestones.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            session.milestones.forEach { m ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = BgSurfaceLowest,
                                    border = BorderStroke(0.6.dp, BorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${m.level}% (${BatteryLabSessionManager.formatDuration(m.elapsedSeconds)})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = primary)
                                        Text("${String.format(Locale.US, "%.1f", m.watt)}W • ${m.currentMa}mA • ${String.format(Locale.US, "%.1f", m.tempC)}°C", fontSize = 11.sp, color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BorderSubtle)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.8.dp, BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Tutup", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExport()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salin Laporan", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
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
        color = BgSurfaceLowest,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(title, color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (icon != null) {
                    Icon(icon, null, tint = accent.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(value, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
