package com.noir.lynx.feature.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.*
import kotlin.math.roundToInt

/**
 * AudioTabRow — 4-segment Material Design 3 TabRow delegating to LynxSegmentedTabRow.
 * 0: Pipeline
 * 1: Bluetooth
 * 2: GSI & HAL
 * 3: Haptic
 */
@Composable
fun AudioTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem("Pipeline", Icons.Default.Speed),
        LynxTabItem("Bluetooth", Icons.Default.BluetoothAudio),
        LynxTabItem("GSI & HAL", Icons.Default.Build),
        LynxTabItem("Haptic", Icons.Default.Vibration)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier
    )
}

/**
 * Subscreen: Sound & Audio Hardware Subsystem
 */
@Composable
fun AudioSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    targetTab: Int? = null,
    modifier: Modifier = Modifier
) {
    var localTab by rememberSaveable { mutableIntStateOf(0) }
    val activeTab = targetTab ?: localTab

    if (targetTab == null) {
        LaunchedEffect(Unit) {
            if (!uiState.isAudioHydrated) {
                viewModel.refreshAudioSubsystem()
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (targetTab == null) {
            AudioTabRow(
                selectedTab = activeTab,
                onSelectTab = { localTab = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        when (activeTab) {
            0 -> AudioPipelineGamingTab(
                uiState = uiState,
                viewModel = viewModel
            )
            1 -> AudioBluetoothDevTab(
                uiState = uiState,
                viewModel = viewModel
            )
            2 -> AudioGsiHalFixTab(
                uiState = uiState,
                viewModel = viewModel
            )
            3 -> AudioHapticTab(
                uiState = uiState,
                viewModel = viewModel
            )
        }
    }
}

@Composable
private fun AudioPipelineGamingTab(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val state = uiState.state
    val audioTelem = uiState.audioTelemetry
    val soundCtrl = uiState.soundControl
    val isMmap = state.audio.lowLatencyMmap
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── 1. Monitor Subsistem & Output Audio ─────
        LynxCard(
            title = "Monitor Output Audio",
            subtitle = "${audioTelem.codecDriverLabel} • ${audioTelem.serverStatus}",
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            accentColor = primary,
            action = {
                AudioStatusPill(
                    text = if (isMmap) "MMAP Direct" else "Mixer Standar",
                    accentColor = if (isMmap) primary else null
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = audioTelem.activeDevice,
                        color = colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.audio.deepBufferBypass) {
                            "Aliran langsung waktu-nyata tanpa antrean buffer panjang"
                        } else {
                            "Aliran AudioFlinger standar dengan buffering seimbang"
                        },
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AudioTelemetryTile(
                        label = "Audio HAL",
                        value = "${audioTelem.socVendor.uppercase()} Audio",
                        valueColor = colorScheme.onSurface,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    AudioTelemetryTile(
                        label = "Jalur Audio",
                        value = if (isMmap) "MMAP Direct" else "Mixer Standar",
                        valueColor = if (isMmap) SemanticSafe else colorScheme.onSurface,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    AudioTelemetryTile(
                        label = "Sampling PCM",
                        value = "${audioTelem.sampleRate} • ${audioTelem.bitDepthLabel.replace(" PCM", "")}",
                        valueColor = primary,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }

        // ── 2. Profil Audio Cepat ──────────
        val activePreset = state.audio.activePreset
        val presets = listOf(
            Triple("oem_default", "OEM Standar", "Setelan seimbang bawaan pabrik dengan efisiensi daya penuh."),
            Triple("gaming_mmap", "Low-Latency", "Aktifkan jalur MMAP Direct & lewati deep-buffer untuk tekan delay game."),
            Triple("hires_dac", "Hi-Res & DAC", "Offload DAC 32 KB presisi tinggi dengan penjaga sinkronisasi A2DP.")
        )
        val activePresetDesc = presets.firstOrNull { it.first == activePreset }?.third
            ?: if (activePreset == "full_studio") {
                "Profil Full Studio aktif — seluruh akselerasi low-latency, DAC & Bluetooth dihidupkan."
            } else {
                "Kombinasi kustom aktif — pilih salah satu profil di atas untuk penyetelan cepat."
            }

        LynxCard(
            title = "Profil Audio Cepat",
            subtitle = "Pilih kombinasi konfigurasi jalur audio dalam satu ketukan",
            icon = Icons.Default.AutoAwesome,
            accentColor = primary
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (key, title, _) ->
                        val isSelected = activePreset == key
                        Surface(
                            onClick = { viewModel.applyAudioPreset(key) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                            border = BorderStroke(
                                width = if (isSelected) 1.dp else 0.7.dp,
                                color = if (isSelected) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 48.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = title,
                                    color = if (isSelected) primary else colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = activePresetDesc,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }
        }

        // ── 3. Audio Gaming Latensi Rendah (MMAP) ─────────────
        LynxCard(
            title = "Audio Gaming Latensi Rendah (MMAP)",
            subtitle = "Jalur memori audio langsung tanpa antrean mixer",
            icon = Icons.Default.Speed,
            accentColor = primary
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LynxSwitch(
                    label = "AAudio MMAP Direct DMA",
                    subLabel = "Kirim audio langsung ke chip suara tanpa antrean mixer untuk menekan delay game.",
                    checked = state.audio.lowLatencyMmap,
                    onCheckedChange = { viewModel.setAudioMmap(it) },
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Lewati Deep Buffer Media",
                    subLabel = "Matikan antrean buffer besar agar suara game dan video diputar secara waktu-nyata.",
                    checked = state.audio.deepBufferBypass,
                    onCheckedChange = { viewModel.setAudioDeepBufferBypass(it) },
                )
            }
        }

        // ── 4. Hi-Res DAC, Resampler & Spasial ─────────────
        LynxCard(
            title = "Hi-Res DAC, Resampler & Spasial",
            subtitle = "Rantai Efek: ${audioTelem.detectedAudioEffectsLabel}",
            icon = Icons.Default.GraphicEq,
            accentColor = primary
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LynxSwitch(
                    label = "Buffer Offload DAC Langsung 32 KB",
                    subLabel = "Perkecil ukuran buffer offload DAC (32 KB) agar detail musik lebih presisi dan minim jitter.",
                    checked = state.audio.directDacOffload,
                    onCheckedChange = { viewModel.setAudioDirectDacOffload(it) },
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "PCM 24-Bit & Sinc Resampler Hi-Res",
                    subLabel = "Aktifkan kualitas resampler AudioFlinger tertinggi & offload PCM 24-bit ke DAC.",
                    checked = state.audio.hiresResampler24Bit,
                    onCheckedChange = { viewModel.setAudioHiresResampler24Bit(it) },
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Penjaga Anti-Klik / Pop Codec",
                    subLabel = if (audioTelem.hasAsocPmdownNode) {
                        "Tahan codec ALSA/ASoC agar tidak tidur mendadak saat jeda sehingga bebas bunyi 'pop/klik'."
                    } else {
                        "Perpanjang batas standby AudioFlinger (node ALSA ASoC pmdown tidak diekspos kernel)."
                    },
                    checked = state.audio.codecIdlePopGuard,
                    onCheckedChange = { viewModel.setAudioCodecIdlePopGuard(it) },
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Mesin Audio Spasial & Surround",
                    subLabel = "Aktifkan Spatializer Android & alokasi uClamp efek 3D untuk separasi arah suara.",
                    checked = state.audio.spatializerBoost,
                    onCheckedChange = { viewModel.setAudioSpatializerBoost(it) },
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Langkah Volume Media Halus (30 Tahap)",
                    subLabel = "Gandakan presisi tombol volume dari 15 ke 30 tahap (efek penuh setelah muat ulang audio/reboot).",
                    checked = state.audio.fineVolumeSteps30,
                    onCheckedChange = { viewModel.setAudioFineVolumeSteps30(it) },
                )
            }
        }

        // ── 5. Penguatan Hardware Sound Gain (DAC Amp) ─────────
        var showResetGainConfirm by remember { mutableStateOf(false) }
        var resetGainEpoch by remember { mutableIntStateOf(0) }

        if (showResetGainConfirm) {
            LynxConfirmDialog(
                title = "Reset Gain Audio ke 0 dB?",
                message = "Penguatan Headphone, Speaker, dan Mikrofon pada register kernel akan dikembalikan ke level netral 0 dB.",
                confirmLabel = "Reset 0 dB",
                icon = Icons.Default.Restore,
                isDestructive = true,
                onConfirm = {
                    showResetGainConfirm = false
                    resetGainEpoch++
                    viewModel.setSoundGain(0, 0, 0, 0, soundCtrl.highPerfMode)
                },
                onDismiss = { showResetGainConfirm = false }
            )
        }

        LynxCard(
            title = "Penguatan Suara Hardware (DAC Amp)",
            subtitle = "Pengatur gain register chip codec audio (dB)",
            icon = Icons.Default.Tune,
            accentColor = primary,
            action = {
                AudioStatusPill(
                    text = if (soundCtrl.isSupported) "Sound Control Aktif" else "Dikelola Codec",
                    accentColor = if (soundCtrl.isSupported) SemanticSafe else null
                )
            }
        ) {
            if (soundCtrl.isSupported) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Register kernel sound_control terbaca",
                        color = SemanticSafe,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    TextButton(
                        onClick = { showResetGainConfirm = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Reset 0 dB", color = SemanticDanger, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                var hpGain by remember(resetGainEpoch, soundCtrl.headphoneGainL) { mutableFloatStateOf(soundCtrl.headphoneGainL.toFloat()) }
                var spkGain by remember(resetGainEpoch, soundCtrl.speakerGain) { mutableFloatStateOf(soundCtrl.speakerGain.toFloat()) }
                var micGain by remember(resetGainEpoch, soundCtrl.micGain) { mutableFloatStateOf(soundCtrl.micGain.toFloat()) }

                key(resetGainEpoch) {
                    LynxSlider(
                        label = "Gain Headphone (Kiri/Kanan)",
                        value = hpGain,
                        onValueChange = { hpGain = it },
                        onValueChangeFinished = {
                            viewModel.setSoundGain(
                                hpGain.roundToInt(),
                                hpGain.roundToInt(),
                                spkGain.roundToInt(),
                                micGain.roundToInt(),
                                soundCtrl.highPerfMode
                            )
                        },
                        valueRange = -20f..20f,
                        steps = 39,
                        displayValue = "${hpGain.roundToInt()} dB",
                        formatDisplay = { "${it.roundToInt()} dB" },
                        accentColor = primary
                    )

                    LynxSlider(
                        label = "Gain Speaker",
                        value = spkGain,
                        onValueChange = { spkGain = it },
                        onValueChangeFinished = {
                            viewModel.setSoundGain(
                                hpGain.roundToInt(),
                                hpGain.roundToInt(),
                                spkGain.roundToInt(),
                                micGain.roundToInt(),
                                soundCtrl.highPerfMode
                            )
                        },
                        valueRange = -20f..20f,
                        steps = 39,
                        displayValue = "${spkGain.roundToInt()} dB",
                        formatDisplay = { "${it.roundToInt()} dB" },
                        accentColor = primary
                    )

                    LynxSlider(
                        label = "Gain Mikrofon",
                        value = micGain,
                        onValueChange = { micGain = it },
                        onValueChangeFinished = {
                            viewModel.setSoundGain(
                                hpGain.roundToInt(),
                                hpGain.roundToInt(),
                                spkGain.roundToInt(),
                                micGain.roundToInt(),
                                soundCtrl.highPerfMode
                            )
                        },
                        valueRange = -20f..20f,
                        steps = 39,
                        displayValue = "${micGain.roundToInt()} dB",
                        formatDisplay = { "${it.roundToInt()} dB" },
                        accentColor = primary
                    )
                }

                Spacer(Modifier.height(4.dp))

                LynxSwitch(
                    label = "Mode DAC Performa Tinggi (Class-AB)",
                    subLabel = "Aktifkan daya penuh Class-AB pada amplifier DAC untuk menekan distorsi di volume tinggi.",
                    checked = soundCtrl.highPerfMode,
                    onCheckedChange = { hp ->
                        viewModel.setSoundGain(hpGain.roundToInt(), hpGain.roundToInt(), spkGain.roundToInt(), micGain.roundToInt(), hp)
                    }
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "ALSA / ASoC Codec (${audioTelem.codecDriverLabel})",
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "Kernel perangkat tidak mengekspos node register sound_control; penguatan level audio diatur langsung oleh driver codec OEM.",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioBluetoothDevTab(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val audio = uiState.state.audio
    val context = androidx.compose.ui.platform.LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary
    val hasBluetoothHw = remember(context) {
        try {
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH) ||
                java.io.File("/sys/class/bluetooth").exists()
        } catch (_: Exception) {
            true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── 1. Bluetooth A2DP & Sinkronisasi Volume ─────────────────────
        LynxCard(
            title = "Bluetooth A2DP & Volume",
            subtitle = "Jalur offload DSP & sinkronisasi kontrol suara TWS",
            icon = Icons.Default.BluetoothAudio,
            accentColor = primary,
            action = {
                AudioStatusPill(
                    text = if (audio.disableA2dpHwOffload) "Host Stack" else "HW Offload",
                    accentColor = if (audio.disableA2dpHwOffload) primary else null
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LynxSwitch(
                    label = "Nonaktifkan A2DP Hardware Offload",
                    subLabel = "Pindahkan pemrosesan audio Bluetooth dari DSP vendor ke host Android; ampuh mengatasi TWS bisu/putus di GSI.",
                    checked = audio.disableA2dpHwOffload,
                    onCheckedChange = { viewModel.setAudioA2dpHwOffloadDisabled(it) }
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Penjaga Stabilitas A2DP (Anti-Patah)",
                    subLabel = "Jaga sinkronisasi paket A2DP & naikkan prioritas proses Bluetooth agar audio TWS tidak patah-patah.",
                    checked = audio.btCrackleGuard,
                    onCheckedChange = { viewModel.setAudioBtCrackleGuard(it) }
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                if (hasBluetoothHw) {
                    LynxSwitch(
                        label = "Nonaktifkan Absolute Volume Bluetooth",
                        subLabel = "Pisahkan kendali volume ponsel dan volume internal TWS agar kenaikan suara lebih halus.",
                        checked = audio.disableAbsoluteVolume,
                        onCheckedChange = { viewModel.setAudioDisableAbsoluteVolume(it) }
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Opsi Absolute Volume disembunyikan karena hardware Bluetooth tidak terdeteksi pada perangkat ini.",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        // ── 2. Codec Bluetooth, LDAC & AVRCP ───────────────
        LynxCard(
            title = "Codec Bluetooth, LDAC & AVRCP",
            subtitle = "Kualitas bitrate LDAC/SBC HD, aptX, LE Audio & versi AVRCP",
            icon = Icons.Default.GraphicEq,
            accentColor = primary
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Kualitas & Bitrate Codec Sony LDAC",
                        color = colorScheme.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Atur target bitrate LDAC antara kestabilan koneksi atau detail audio Hi-Res.",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }

                val ldacOptions = listOf(
                    Triple("adaptive", "Adaptif", "Otomatis"),
                    Triple("balanced", "660 kbps", "Seimbang"),
                    Triple("hires_990", "990 kbps", "Hi-Res")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ldacOptions.forEach { (key, title, sub) ->
                        val selected = audio.ldacQualityMode == key
                        Surface(
                            onClick = { viewModel.setAudioLdacQualityMode(key) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                            border = BorderStroke(
                                width = if (selected) 1.dp else 0.7.dp,
                                color = if (selected) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 52.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = title,
                                    color = if (selected) primary else colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                                Text(
                                    text = sub,
                                    color = if (selected) primary.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "SBC Dual-Channel HD (SBC XQ)",
                    subLabel = "Naikkan bandwidth codec SBC ke Dual-Channel HD (~452–551 kbps) untuk TWS non-LDAC.",
                    checked = audio.sbcDualChannelHd,
                    onCheckedChange = { viewModel.setAudioSbcDualChannelHd(it) }
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Qualcomm aptX Adaptive R2.2 & TWS+",
                    subLabel = "Aktifkan ekstensi aptX Adaptive R2.2 & dual-stream TWS+ untuk menekan delay suara.",
                    checked = audio.aptxAdaptiveLowLatency,
                    onCheckedChange = { viewModel.setAudioAptxAdaptiveLowLatency(it) }
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Suara Panggilan HD & Bypass NREC HFP",
                    subLabel = "Aktifkan wideband 32 kHz & matikan reduksi noise paksa agar suara game tidak mendem saat mic aktif.",
                    checked = audio.btHfpHdVoiceNrecBypass,
                    onCheckedChange = { viewModel.setAudioBtHfpHdVoiceNrecBypass(it) }
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                LynxSwitch(
                    label = "Bluetooth LE Audio (LC3 Unicast)",
                    subLabel = "Kontrol profil LE Audio LC3; matikan bila TWS sering putus-sambung pada ROM GSI.",
                    checked = audio.leAudioLc3Enabled,
                    onCheckedChange = { viewModel.setAudioLeAudioLc3(it) }
                )

                HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Versi Protokol Kontrol Media AVRCP",
                        color = colorScheme.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Pilih versi AVRCP untuk kompatibilitas tombol TWS & sistem head-unit kendaraan.",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    )
                }

                val avrcpOptions = listOf(
                    "default" to "Default",
                    "avrcp14" to "AVRCP 1.4",
                    "avrcp15" to "AVRCP 1.5",
                    "avrcp16" to "AVRCP 1.6"
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    avrcpOptions.chunked(2).forEach { rowOptions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowOptions.forEach { (key, label) ->
                                val selected = audio.avrcpVersion == key
                                Surface(
                                    onClick = { viewModel.setAudioAvrcpVersion(key) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) primary.copy(alpha = 0.14f) else BgSurfaceLowest,
                                    border = BorderStroke(
                                        width = if (selected) 1.dp else 0.7.dp,
                                        color = if (selected) primary.copy(alpha = 0.50f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (selected) primary else colorScheme.onSurface,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── 3. USB Audio DAC & Routing ────────────────
        LynxCard(
            title = "USB Audio DAC & Rute Port",
            subtitle = "Kontrol pengalihan suara otomatis melalui port USB Type-C",
            icon = Icons.Default.Usb,
            accentColor = primary
        ) {
            LynxSwitch(
                label = "Cegah Pengalihan Audio USB Otomatis",
                subLabel = "Pertahankan suara di speaker/Bluetooth saat memasang cooler, hub, atau dock USB-C tanpa DAC.",
                checked = audio.disableUsbAudioRouting,
                onCheckedChange = { viewModel.setAudioDisableUsbRouting(it) }
            )
        }
    }
}

@Composable
private fun AudioGsiHalFixTab(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val audio = uiState.state.audio
    val telem = uiState.audioTelemetry
    val showPhhControls = telem.isPhhGsiDetected || audio.forceShowGsiControls
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── 1. Deteksi Treble GSI & Audio HAL ──────────────
        LynxCard(
            title = "Deteksi Treble GSI & Audio HAL",
            subtitle = "Status lingkungan ROM, layanan HAL Audio & hook PHH",
            icon = Icons.Default.Build,
            accentColor = primary,
            action = {
                AudioStatusPill(
                    text = if (telem.isPhhGsiDetected) "PHH GSI" else "Treble HAL",
                    accentColor = if (telem.isPhhGsiDetected) primary else null
                )
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = telem.romTypeLabel,
                            color = colorScheme.onSurface,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 17.sp,
                            maxLines = 2
                        )
                        val halMeta = buildString {
                            append("Audio HAL: ${telem.audioHalServiceLabel}")
                            if (telem.btAudioHalServiceLabel.isNotBlank()) {
                                append(" • BT HAL: ${telem.btAudioHalServiceLabel}")
                            }
                            append(" • SoC: ${telem.socVendor.uppercase()}")
                        }
                        Text(
                            text = halMeta,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 15.sp
                        )
                        Text(
                            text = if (telem.hasPhhPropHandler) {
                                "Handler phh-prop-handler.sh aktif — kebijakan GSI langsung memicu hook native PHH."
                            } else {
                                "ROM memakai Audio HAL Treble standar; penyesuaian properti universal tetap tersedia."
                            },
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                if (!telem.isPhhGsiDetected) {
                    LynxSwitch(
                        label = "Paksa Tampilkan Kontrol Kompatibilitas GSI",
                        subLabel = "Aktifkan panel workaround PHH Treble GSI secara manual pada ROM non-GSI.",
                        checked = audio.forceShowGsiControls,
                        onCheckedChange = { viewModel.setForceShowGsiControls(it) }
                    )
                }
            }
        }

        // ── 2. Perbaikan Audio PHH Treble & GSI ──────────
        if (showPhhControls) {
            LynxCard(
                title = "Perbaikan PHH Treble & GSI",
                subtitle = "Mengatasi TWS bisu, efek DSP rusak & rute telepon GSI",
                icon = Icons.Default.Healing,
                accentColor = primary
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LynxSwitch(
                        label = "System Bluetooth Audio HAL (GSI A2DP)",
                        subLabel = "Gunakan System BT Audio HAL & matikan A2DP offload untuk mengatasi TWS bisu di GSI.",
                        checked = audio.systemBtAudioHalEnabled,
                        onCheckedChange = { viewModel.setAudioSystemBtAudioHal(it) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                    LynxSwitch(
                        label = "Nonaktifkan SoundFX & Efek Audio",
                        subLabel = "Abaikan efek DSP vendor untuk mencegah suara pecah, sember, atau pemutar musik force-close.",
                        checked = audio.phhDisableAudioEffects,
                        onCheckedChange = { viewModel.setAudioPhhDisableEffects(it) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                    LynxSwitch(
                        label = "Kebijakan Audio Alternatif (CAF)",
                        subLabel = "Gunakan kebijakan audio CAF alternatif untuk memperbaiki rute speaker dan headset.",
                        checked = audio.phhCafAudioPolicy,
                        onCheckedChange = { viewModel.setAudioPhhCafPolicy(it) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                    LynxSwitch(
                        label = "Perbaikan Rute Suara & Mic Panggilan",
                        subLabel = "Matikan rute voice_call_in bermasalah saat suara panggilan telepon atau mic hilang.",
                        checked = audio.phhDisableVoiceCallIn,
                        onCheckedChange = { viewModel.setAudioPhhVoiceCallRouteFix(it) }
                    )

                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                    LynxSwitch(
                        label = "Binder Thread Panggilan Masuk",
                        subLabel = "Izinkan binder thread saat panggilan masuk agar telepon tidak membeku atau bisu.",
                        checked = audio.phhAllowIncomingCallBinder,
                        onCheckedChange = { viewModel.setAudioPhhIncomingCallBinder(it) }
                    )
                }
            }
        }

        // ── 3. Kompatibilitas HAL Vendor (hanya muncul bila ada kontrol vendor relevan) ──
        val showQcomVendorControls = telem.socVendor == "qcom" || telem.hasVolumeListenerLib || showPhhControls
        val showMtkVendorControls = telem.socVendor == "mtk" || telem.hasBesLoudnessSupport
        if (showQcomVendorControls || showMtkVendorControls) {
            LynxCard(
                title = "Kompatibilitas HAL Vendor (${telem.socVendor.uppercase()})",
                subtitle = "Penyesuaian pustaka efek & penguat audio khusus chipset",
                icon = Icons.Default.Memory,
                accentColor = primary
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (showQcomVendorControls) {
                        LynxSwitch(
                            label = "Matikan Qualcomm Volume Listener",
                            subLabel = "Putus efek libvolumelistener Qualcomm untuk mencegah lonjakan volume atau distorsi.",
                            checked = audio.phhDisableVolumeListener,
                            onCheckedChange = { viewModel.setAudioPhhDisableVolumeListener(it) }
                        )

                        HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)

                        LynxSwitch(
                            label = "Bypass Dual-Mic Qualcomm Fluence",
                            subLabel = "Matikan pemrosesan Fluence bila suara rekaman atau panggilan terdengar robotik.",
                            checked = audio.qcomFluenceBypass,
                            onCheckedChange = { viewModel.setAudioQcomFluenceBypass(it) }
                        )
                    }

                    if (showQcomVendorControls && showMtkVendorControls) {
                        HorizontalDivider(color = BorderGlass.copy(alpha = 0.55f), thickness = 0.7.dp)
                    }

                    if (showMtkVendorControls) {
                        LynxSwitch(
                            label = "Penguat Speaker MediaTek BesLoudness",
                            subLabel = "Atur BesLoudness MediaTek; matikan jika karakter suara speaker terasa terkompres.",
                            checked = audio.vendorBesLoudnessEnabled,
                            onCheckedChange = { viewModel.setAudioVendorBesLoudness(it) }
                        )
                    }
                }
            }
        }

        // ── 4. Scanner Properti Audio & Bluetooth HAL ───
        if (telem.discoveredVendorAudioProps.isNotEmpty()) {
            var showScanner by rememberSaveable { mutableStateOf(false) }
            LynxCard(
                title = "Scanner Properti Audio & BT HAL",
                subtitle = "${telem.discoveredVendorAudioProps.size} properti audio/Bluetooth aktif terdeteksi",
                icon = Icons.Default.Search,
                accentColor = primary
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { showScanner = !showScanner },
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (showScanner) "Sembunyikan Daftar Properti HAL" else "Lihat Properti Audio & Bluetooth HAL",
                                color = colorScheme.onSurface,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = if (showScanner) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = primary
                            )
                        }
                    }

                    if (showScanner) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                telem.discoveredVendorAudioProps.forEach { (k, v) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = k,
                                            color = colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        Text(
                                            text = v.ifBlank { "(kosong)" },
                                            color = primary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── 5. Muat Ulang Layanan & Pemulihan OEM ──────────
        var showReloadAudioConfirm by remember { mutableStateOf(false) }
        var showRestoreOemAudioConfirm by remember { mutableStateOf(false) }

        if (showReloadAudioConfirm) {
            LynxConfirmDialog(
                title = "Muat Ulang AudioServer & Bluetooth HAL?",
                message = "Layanan audioserver dan HAL Bluetooth akan dimuat ulang agar perubahan properti langsung aktif. Pemutaran media atau panggilan suara dapat terjeda beberapa detik.",
                confirmLabel = "Muat Ulang",
                icon = Icons.Default.Refresh,
                onConfirm = {
                    showReloadAudioConfirm = false
                    viewModel.reloadAudioServerAndHal()
                },
                onDismiss = { showReloadAudioConfirm = false }
            )
        }

        if (showRestoreOemAudioConfirm) {
            LynxConfirmDialog(
                title = "Kembalikan Audio ke Standar OEM?",
                message = "Seluruh penyesuaian pipeline audio, Bluetooth A2DP/codec, dan perbaikan GSI HAL dari Lynx akan dihapus dan dikembalikan ke setelan awal pabrik.",
                confirmLabel = "Pulihkan OEM",
                icon = Icons.Default.Restore,
                isDestructive = true,
                onConfirm = {
                    showRestoreOemAudioConfirm = false
                    viewModel.restoreAudioOemBaseline()
                },
                onDismiss = { showRestoreOemAudioConfirm = false }
            )
        }

        LynxCard(
            title = "Layanan Audio & Pemulihan OEM",
            subtitle = "Terapkan properti aktif tanpa reboot atau reset ke standar pabrik",
            icon = Icons.Default.Refresh,
            accentColor = primary
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LynxActionButton(
                    text = "Muat Ulang AudioServer & BT HAL",
                    icon = Icons.Default.Refresh,
                    accentColor = primary,
                    onClick = { showReloadAudioConfirm = true }
                )
                LynxActionButton(
                    text = "Kembalikan Setelan Audio OEM",
                    icon = Icons.Default.Restore,
                    accentColor = SemanticDanger,
                    onClick = { showRestoreOemAudioConfirm = true }
                )
            }
        }
    }
}

@Composable
internal fun AudioTelemetryTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = value,
                color = valueColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2
            )
        }
    }
}

@Composable
internal fun AudioStatusPill(
    text: String,
    accentColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val fg = accentColor ?: TextSecondary
    val bg = accentColor?.copy(alpha = 0.14f) ?: BgSurfaceLowest
    val border = accentColor?.copy(alpha = 0.42f) ?: colorScheme.outlineVariant.copy(alpha = 0.75f)
    Surface(
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.7.dp, border),
        modifier = modifier
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}
