package com.noir.lynx.feature.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
 * 0: Pipeline (Monitor, 1-Tap Presets, AAudio MMAP, Deep Buffer, DAC Offload, Resampler, Spatial, Hardware Gain)
 * 1: Bluetooth (A2DP Offload, Absolute Volume, LDAC Bitrate, SBC HD, aptX Adaptive, HFP HD Voice, LE Audio, AVRCP, USB)
 * 2: GSI & HAL (Treble/PHH Detection, System BT Audio HAL, SoundFX Bypass, CAF Policy, SoC HAL Fixes, Scanner, Reload)
 * 3: Haptic (Universal Haptic & Vibrator Strength, LRA Telemetry, Live Pulse Tester, Boot Persistence)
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
 * Supports both swipeable LynxTabPager (targetTab = 0..2) and standalone mode (targetTab = null).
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
            viewModel.refreshAudioSubsystem()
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── 1. Audio Subsystem & Output Monitor Card ─────
        LynxCard(
            title = "Audio Subsystem & Output Monitor",
            subtitle = "${audioTelem.codecDriverLabel} • ${audioTelem.serverStatus}",
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            accentColor = AccentCyan
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        audioTelem.activeDevice,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (state.audio.deepBufferBypass) "Pipeline: Real-Time Direct Stream"
                        else "Pipeline: Buffered AudioFlinger Stream",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isMmap) AccentCyan.copy(alpha = 0.15f) else BgElevated,
                    border = BorderStroke(1.dp, if (isMmap) AccentCyan.copy(alpha = 0.5f) else BorderGlass)
                ) {
                    Text(
                        if (isMmap) "● MMAP EXCLUSIVE" else "○ MIXER STANDARD",
                        color = if (isMmap) AccentCyan else TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Audio HAL", color = TextSecondary, fontSize = 11.sp)
                        Text(
                            audioTelem.socVendor.uppercase() + " Audio",
                            color = AccentCyan,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Latency Path", color = TextSecondary, fontSize = 11.sp)
                        Text(
                            if (isMmap) "MMAP Direct" else "Standard Mixer",
                            color = if (isMmap) AccentGreen else TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("PCM Sampling", color = TextSecondary, fontSize = 11.sp)
                        Text(
                            "${audioTelem.sampleRate} • ${audioTelem.bitDepthLabel.replace(" PCM", "")}",
                            color = AccentPurple,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // ── 2. Quick Audio Profile (1-Tap Preset) Card ──────────
        val activePreset = state.audio.activePreset
        LynxCard(
            title = "Quick Audio Profile (1-Tap Preset)",
            subtitle = "Pilih kombinasi konfigurasi pipeline audio instan",
            icon = Icons.Default.AutoAwesome,
            accentColor = AccentGreen
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val presets = listOf(
                    Triple("oem_default", "OEM Default", "Standar Pabrik"),
                    Triple("gaming_mmap", "Low-Latency", "MMAP + No Buffer"),
                    Triple("hires_dac", "Hi-Res & DAC", "32KB + A2DP Guard")
                )
                presets.forEach { (key, title, desc) ->
                    val isSelected = activePreset == key
                    val chipAccent = when (key) {
                        "gaming_mmap" -> AccentCyan
                        "hires_dac" -> AccentOrange
                        else -> AccentGreen
                    }
                    Surface(
                        onClick = { viewModel.applyAudioPreset(key) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) chipAccent.copy(alpha = 0.16f) else BgElevated,
                        border = BorderStroke(
                            width = if (isSelected) 1.2.dp else 0.8.dp,
                            color = if (isSelected) chipAccent else BorderGlass
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                title,
                                color = if (isSelected) chipAccent else TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                desc,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // ── 3. Low-Latency Gaming Audio (MMAP) Card ─────────────
        LynxCard(
            title = "Low-Latency Gaming Audio (MMAP)",
            subtitle = "Jalur memori audio langsung tanpa antrean mixer",
            icon = Icons.Default.Speed,
            accentColor = AccentCyan
        ) {
            LynxSwitch(
                label = "AAudio MMAP Direct DMA",
                subLabel = "Kirim audio langsung ke chip suara tanpa antrean mixer untuk menekan delay game.",
                checked = state.audio.lowLatencyMmap,
                onCheckedChange = { viewModel.setAudioMmap(it) },
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Deep Buffer Media Bypass",
                subLabel = "Matikan antrean buffer besar agar suara game dan video diputar secara real-time.",
                checked = state.audio.deepBufferBypass,
                onCheckedChange = { viewModel.setAudioDeepBufferBypass(it) },
            )
        }

        // ── 4. Hi-Res DAC, Resampler & Spatial Card ─────────────
        LynxCard(
            title = "Hi-Res DAC, Resampler & Spatial",
            subtitle = "Engine: ${audioTelem.detectedAudioEffectsLabel}",
            icon = Icons.Default.GraphicEq,
            accentColor = AccentOrange
        ) {
            LynxSwitch(
                label = "Direct DAC 32KB Offload Buffer",
                subLabel = "Perkecil buffer offload DAC (32 KB) agar detail musik lebih presisi dan bebas jitter.",
                checked = state.audio.directDacOffload,
                onCheckedChange = { viewModel.setAudioDirectDacOffload(it) },
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Hi-Res 24-Bit PCM & Sinc Resampler",
                subLabel = "Aktifkan resampler AudioFlinger kualitas tertinggi & offload PCM 24-bit ke DAC.",
                checked = state.audio.hiresResampler24Bit,
                onCheckedChange = { viewModel.setAudioHiresResampler24Bit(it) },
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "ASoC Codec Pop/Click Idle Guard",
                subLabel = "Cegah codec ALSA/ASoC tidur terlalu cepat saat jeda agar bebas bunyi 'pop/klik'.",
                checked = state.audio.codecIdlePopGuard,
                onCheckedChange = { viewModel.setAudioCodecIdlePopGuard(it) },
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Spatial Audio & Surround Engine",
                subLabel = "Aktifkan Spatializer Android & alokasi uClamp efek 3D untuk separasi arah suara.",
                checked = state.audio.spatializerBoost,
                onCheckedChange = { viewModel.setAudioSpatializerBoost(it) },
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Fine Media Volume Steps (30-Step)",
                subLabel = "Gandakan kehalusan tombol volume media dari 15 menjadi 30 langkah.",
                checked = state.audio.fineVolumeSteps30,
                onCheckedChange = { viewModel.setAudioFineVolumeSteps30(it) },
            )
        }

        // ── 5. Hardware Sound Gain (DAC Amplifier) Card ─────────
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
            title = "Hardware Sound Gain (DAC Amp)",
            subtitle = "Penguat sinyal register chip codec (dB Gain)",
            icon = Icons.Default.Tune,
            accentColor = AccentPurple
        ) {
            if (soundCtrl.isSupported) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Kernel Sound Control Aktif",
                        color = AccentGreen,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    TextButton(
                        onClick = { showResetGainConfirm = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Reset 0 dB", color = AccentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                var hpGain by remember(resetGainEpoch, soundCtrl.headphoneGainL) { mutableFloatStateOf(soundCtrl.headphoneGainL.toFloat()) }
                var spkGain by remember(resetGainEpoch, soundCtrl.speakerGain) { mutableFloatStateOf(soundCtrl.speakerGain.toFloat()) }
                var micGain by remember(resetGainEpoch, soundCtrl.micGain) { mutableFloatStateOf(soundCtrl.micGain.toFloat()) }

                key(resetGainEpoch) {
                    LynxSlider(
                        label = "Headphone Gain (L/R)",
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
                        accentColor = AccentPurple
                    )

                    LynxSlider(
                        label = "Speaker Gain",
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
                        accentColor = AccentPurple
                    )

                    LynxSlider(
                        label = "Microphone Gain",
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
                        accentColor = AccentPurple
                    )
                }

                Spacer(Modifier.height(4.dp))

                LynxSwitch(
                    label = "High-Performance Class-AB DAC Mode",
                    subLabel = "Mode daya penuh (Class-AB) pada amplifier DAC untuk menekan distorsi di volume tinggi.",
                    checked = soundCtrl.highPerfMode,
                    onCheckedChange = { hp ->
                        viewModel.setSoundGain(hpGain.roundToInt(), hpGain.roundToInt(), spkGain.roundToInt(), micGain.roundToInt(), hp)
                    }
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderGlass),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                "ALSA / ASoC Codec (${audioTelem.codecDriverLabel})",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Modul kernel sound_control tidak tersedia; penguatan sinyal diatur otomatis oleh driver codec.",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AccentPurple.copy(alpha = 0.14f),
                            border = BorderStroke(0.8.dp, AccentPurple.copy(alpha = 0.45f))
                        ) {
                            Text(
                                "CODEC MANAGED",
                                color = AccentPurple,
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

@Composable
private fun AudioBluetoothDevTab(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    val audio = uiState.state.audio
    val context = androidx.compose.ui.platform.LocalContext.current
    val hasBluetoothHw = remember(context) {
        try {
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH) ||
                java.io.File("/sys/class/bluetooth").exists()
        } catch (_: Exception) {
            true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── 1. Bluetooth A2DP & Volume Card ─────────────────────
        LynxCard(
            title = "Bluetooth A2DP & Volume",
            subtitle = "Jalur offload DSP & sinkronisasi volume TWS",
            icon = Icons.Default.BluetoothAudio,
            accentColor = AccentBlue,
            action = {
                val isHostStack = audio.disableA2dpHwOffload
                val badgeColor = if (isHostStack) AccentCyan else AccentBlue
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (isHostStack) "HOST STACK" else "HW OFFLOAD",
                        color = badgeColor,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        ) {
            LynxSwitch(
                label = "Disable Bluetooth A2DP Hardware Offload",
                subLabel = "Pindahkan proses audio Bluetooth dari DSP vendor ke host Android; solusi TWS bisu/putus di GSI.",
                checked = audio.disableA2dpHwOffload,
                onCheckedChange = { viewModel.setAudioA2dpHwOffloadDisabled(it) }
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Bluetooth A2DP Crackle & Drift Guard",
                subLabel = "Jaga sinkronisasi sinyal A2DP & naikkan prioritas proses Bluetooth agar suara TWS stabil.",
                checked = audio.btCrackleGuard,
                onCheckedChange = { viewModel.setAudioBtCrackleGuard(it) }
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            if (hasBluetoothHw) {
                LynxSwitch(
                    label = "Disable Bluetooth Absolute Volume",
                    subLabel = "Pisahkan volume ponsel dan volume internal TWS agar kenaikan suara lebih halus.",
                    checked = audio.disableAbsoluteVolume,
                    onCheckedChange = { viewModel.setAudioDisableAbsoluteVolume(it) }
                )
            } else {
                Text(
                    text = "Bluetooth Absolute Volume tidak tersedia — hardware Bluetooth tidak terdeteksi pada perangkat ini.",
                    color = AccentOrange,
                    fontSize = 11.sp
                )
            }
        }

        // ── 2. Codec Bluetooth, LDAC & AVRCP Card ───────────────
        LynxCard(
            title = "Codec Bluetooth, LDAC & AVRCP",
            subtitle = "Bitrate LDAC/SBC HD, aptX, LE Audio & protokol media",
            icon = Icons.Default.GraphicEq,
            accentColor = AccentCyan
        ) {
            Text(
                text = "LDAC Playback Quality & Bitrate Mode",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Atur target bitrate codec Sony LDAC antara kestabilan sinyal atau detail Hi-Res.",
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )

            val ldacOptions = listOf(
                Triple("adaptive", "Adaptive", "Best Effort"),
                Triple("balanced", "660 kbps", "Balanced"),
                Triple("hires_990", "990 kbps", "Hi-Res Audio")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ldacOptions.forEach { (key, title, sub) ->
                    val selected = audio.ldacQualityMode == key
                    Surface(
                        onClick = { viewModel.setAudioLdacQualityMode(key) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentCyan.copy(alpha = 0.16f) else BgElevated,
                        border = BorderStroke(
                            width = if (selected) 1.2.dp else 0.8.dp,
                            color = if (selected) AccentCyan else BorderGlass
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = title,
                                color = if (selected) AccentCyan else TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = sub,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "SBC Dual-Channel HD Audio (SBC XQ)",
                subLabel = "Naikkan bandwidth codec SBC ke Dual-Channel HD (~452–551 kbps) untuk TWS non-LDAC.",
                checked = audio.sbcDualChannelHd,
                onCheckedChange = { viewModel.setAudioSbcDualChannelHd(it) }
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Qualcomm aptX Adaptive R2.2 & TWS+",
                subLabel = "Aktifkan ekstensi aptX Adaptive R2.2 & dual-stream TWS+ untuk menekan delay suara.",
                checked = audio.aptxAdaptiveLowLatency,
                onCheckedChange = { viewModel.setAudioAptxAdaptiveLowLatency(it) }
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Bluetooth HFP HD Voice & NREC Bypass",
                subLabel = "Aktifkan suara 32 kHz & matikan NREC vendor agar audio game tidak mendem saat mic aktif.",
                checked = audio.btHfpHdVoiceNrecBypass,
                onCheckedChange = { viewModel.setAudioBtHfpHdVoiceNrecBypass(it) }
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            LynxSwitch(
                label = "Bluetooth LE Audio (LC3 Unicast BAP)",
                subLabel = "Kontrol profil LE Audio LC3; matikan bila TWS mengalami putus-sambung di GSI.",
                checked = audio.leAudioLc3Enabled,
                onCheckedChange = { viewModel.setAudioLeAudioLc3(it) }
            )

            HorizontalDivider(
                color = BorderGlass.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 10.dp)
            )

            Text(
                text = "Bluetooth AVRCP Protocol Version",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Pilih versi protokol kontrol media AVRCP untuk kompatibilitas tombol TWS & head-unit.",
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )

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
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) AccentBlue.copy(alpha = 0.16f) else BgElevated,
                                border = BorderStroke(
                                    width = if (selected) 1.2.dp else 0.8.dp,
                                    color = if (selected) AccentBlue else BorderGlass
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) AccentBlue else TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── 3. USB Audio DAC & Developer Routing ────────────────
        LynxCard(
            title = "USB Audio DAC & Routing",
            subtitle = "Kontrol pengalihan jalur audio port USB Type-C",
            icon = Icons.Default.Usb,
            accentColor = AccentPurple
        ) {
            LynxSwitch(
                label = "Disable USB Audio Automatic Routing",
                subLabel = "Cegah pengalihan suara otomatis ke port USB-C saat memasang cooler, hub, atau dock.",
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

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ── 1. Deteksi Treble GSI & Audio HAL Card ──────────────
        LynxCard(
            title = "Deteksi Treble GSI & Audio HAL",
            subtitle = "Status lingkungan ROM, Audio HAL & hook PHH",
            icon = Icons.Default.Build,
            accentColor = if (telem.isPhhGsiDetected) AccentOrange else AccentCyan,
            action = {
                val badgeText = if (telem.isPhhGsiDetected) "PHH GSI" else "TREBLE HAL"
                val badgeColor = if (telem.isPhhGsiDetected) AccentOrange else AccentCyan
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgElevated,
                border = BorderStroke(0.8.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = telem.romTypeLabel,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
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
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = if (telem.hasPhhPropHandler) {
                            "Handler phh-prop-handler.sh aktif — kebijakan GSI langsung memicu hook native PHH."
                        } else {
                            "ROM memakai Audio HAL Treble standar; perbaikan properti universal tetap tersedia."
                        },
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            if (!telem.isPhhGsiDetected) {
                Spacer(Modifier.height(8.dp))
                LynxSwitch(
                    label = "Compatibility Override (Kontrol PHH GSI)",
                    subLabel = "Tampilkan opsi kompatibilitas PHH Treble GSI secara manual pada ROM non-GSI.",
                    checked = audio.forceShowGsiControls,
                    onCheckedChange = { viewModel.setForceShowGsiControls(it) }
                )
            }
        }

        // ── 2. PHH Treble & GSI Audio Workarounds Card ──────────
        if (showPhhControls) {
            LynxCard(
                title = "PHH Treble & GSI Workarounds",
                subtitle = "Perbaikan Bluetooth bisu, efek DSP & telepon GSI",
                icon = Icons.Default.Healing,
                accentColor = AccentOrange
            ) {
                LynxSwitch(
                    label = "System Bluetooth Audio HAL (GSI A2DP)",
                    subLabel = "Gunakan System BT Audio HAL & nonaktifkan A2DP offload untuk mengatasi TWS bisu di GSI.",
                    checked = audio.systemBtAudioHalEnabled,
                    onCheckedChange = { viewModel.setAudioSystemBtAudioHal(it) }
                )

                HorizontalDivider(
                    color = BorderGlass.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                LynxSwitch(
                    label = "Disable SoundFX & Audio Effects",
                    subLabel = "Abaikan efek DSP vendor untuk mengatasi suara pecah, sember, atau pemutar musik crash.",
                    checked = audio.phhDisableAudioEffects,
                    onCheckedChange = { viewModel.setAudioPhhDisableEffects(it) }
                )

                HorizontalDivider(
                    color = BorderGlass.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                LynxSwitch(
                    label = "Alternate CAF / Vendor Audio Policy",
                    subLabel = "Gunakan kebijakan audio CAF alternatif untuk memperbaiki rute speaker dan headset.",
                    checked = audio.phhCafAudioPolicy,
                    onCheckedChange = { viewModel.setAudioPhhCafPolicy(it) }
                )

                HorizontalDivider(
                    color = BorderGlass.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                LynxSwitch(
                    label = "In-Call Voice & Fluence Route Fix",
                    subLabel = "Matikan rute voice_call_in bermasalah saat suara panggilan atau mikrofon hilang.",
                    checked = audio.phhDisableVoiceCallIn,
                    onCheckedChange = { viewModel.setAudioPhhVoiceCallRouteFix(it) }
                )

                HorizontalDivider(
                    color = BorderGlass.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                LynxSwitch(
                    label = "Incoming Call Binder Thread Fix",
                    subLabel = "Izinkan binder thread pada panggilan masuk agar telepon tidak membeku atau bisu.",
                    checked = audio.phhAllowIncomingCallBinder,
                    onCheckedChange = { viewModel.setAudioPhhIncomingCallBinder(it) }
                )
            }
        }

        // ── 3. Dynamic SoC Vendor Audio HAL Compatibility Card ──
        LynxCard(
            title = "Kompatibilitas HAL Vendor (${telem.socVendor.uppercase()})",
            subtitle = "Penyesuaian pustaka efek & penguat audio chipset",
            icon = Icons.Default.Memory,
            accentColor = AccentPurple
        ) {
            if (telem.socVendor == "qcom" || telem.hasVolumeListenerLib || showPhhControls) {
                LynxSwitch(
                    label = "Disable Qualcomm Volume Listener",
                    subLabel = "Putus efek libvolumelistener Qualcomm untuk mencegah lonjakan volume atau distorsi.",
                    checked = audio.phhDisableVolumeListener,
                    onCheckedChange = { viewModel.setAudioPhhDisableVolumeListener(it) }
                )

                HorizontalDivider(
                    color = BorderGlass.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                LynxSwitch(
                    label = "Qualcomm Fluence Dual-Mic Bypass",
                    subLabel = "Matikan pemrosesan dual-mic Fluence bila suara rekaman atau telepon terdengar robotik.",
                    checked = audio.qcomFluenceBypass,
                    onCheckedChange = { viewModel.setAudioQcomFluenceBypass(it) }
                )
            }

            if ((telem.socVendor == "qcom" || telem.hasVolumeListenerLib || showPhhControls) &&
                (telem.socVendor == "mtk" || telem.hasBesLoudnessSupport)
            ) {
                HorizontalDivider(
                    color = BorderGlass.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }

            if (telem.socVendor == "mtk" || telem.hasBesLoudnessSupport) {
                LynxSwitch(
                    label = "MediaTek BesLoudness Audio Enhancer",
                    subLabel = "Atur penguat speaker BesLoudness MediaTek; matikan jika suara terdengar tertekan.",
                    checked = audio.vendorBesLoudnessEnabled,
                    onCheckedChange = { viewModel.setAudioVendorBesLoudness(it) }
                )
            }
        }

        // ── 4. Dynamic Audio & Bluetooth HAL Property Scanner ───
        if (telem.discoveredVendorAudioProps.isNotEmpty()) {
            var showScanner by rememberSaveable { mutableStateOf(false) }
            LynxCard(
                title = "Scanner Properti Audio & BT HAL",
                subtitle = "${telem.discoveredVendorAudioProps.size} properti audio/Bluetooth aktif terdeteksi",
                icon = Icons.Default.Search,
                accentColor = AccentBlue
            ) {
                Surface(
                    onClick = { showScanner = !showScanner },
                    shape = RoundedCornerShape(10.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderGlass),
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
                            color = TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (showScanner) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = AccentBlue
                        )
                    }
                }

                if (showScanner) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BgDeepOled,
                        border = BorderStroke(0.6.dp, BorderGlass),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            telem.discoveredVendorAudioProps.forEach { (k, v) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = k,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Text(
                                        text = v.ifBlank { "(empty)" },
                                        color = AccentCyan,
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

        // ── 5. Reload AudioServer & Pemulihan OEM Card ──────────
        var showReloadAudioConfirm by remember { mutableStateOf(false) }
        var showRestoreOemAudioConfirm by remember { mutableStateOf(false) }

        if (showReloadAudioConfirm) {
            LynxConfirmDialog(
                title = "Reload AudioServer & Bluetooth HAL?",
                message = "Layanan audioserver dan HAL Bluetooth akan dimuat ulang agar perubahan properti langsung aktif. Pemutaran media atau panggilan suara dapat terjeda beberapa detik.",
                confirmLabel = "Reload Layanan",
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
                confirmLabel = "Restore OEM Baseline",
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
            title = "Reload AudioServer & Pemulihan OEM",
            subtitle = "Muat ulang layanan audio atau reset ke standar pabrik",
            icon = Icons.Default.Refresh,
            accentColor = AccentGreen
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LynxActionButton(
                    text = "Reload AudioServer & Bluetooth HAL (Tanpa Reboot)",
                    icon = Icons.Default.Refresh,
                    accentColor = AccentCyan,
                    onClick = { showReloadAudioConfirm = true }
                )
                LynxActionButton(
                    text = "Restore OEM Audio Baseline (Reset Standar Pabrik)",
                    icon = Icons.Default.Restore,
                    accentColor = AccentOrange,
                    onClick = { showRestoreOemAudioConfirm = true }
                )
            }
        }
    }
}
