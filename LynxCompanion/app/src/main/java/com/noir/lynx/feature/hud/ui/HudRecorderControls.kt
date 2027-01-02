package com.noir.lynx.feature.hud.ui

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.addins.*

/**
 * Game Screen Recording Studio (Tab Perekam & In-Game Sidebar):
 * Read-only in the main UI process so opening settings NEVER interrupts an active `:hud` recording.
 */
@Composable
internal fun HudRecorderMasterCard(context: Context) {
    val shared = HudGamingAddins.current?.recorder
    val recorder = remember(context, shared) { shared ?: HudScreenRecorder(context, isReadOnly = true) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(recorder, lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && recorder.isReadOnly) {
                recorder.refreshReadOnlyStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            if (shared == null) recorder.close()
        }
    }
    HudRecorderControls(recorder)
}

@Composable
internal fun HudRecorderControls(provided: HudScreenRecorder? = null) {
    val recorder = provided ?: HudGamingAddins.current?.recorder ?: return
    val state by recorder.state.collectAsState()
    val quality by recorder.quality.collectAsState()
    val audio by recorder.audioSource.collectAsState()
    val bitrate by recorder.bitrate.collectAsState()
    val compatibility by recorder.compatibility.collectAsState()
    val unlimited by recorder.unlimitedDuration.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero Recording Control
        RecorderHeroStudioCard(
            recorder = recorder,
            state = state,
            audio = audio,
            bitrate = bitrate,
            compatibility = compatibility,
            unlimited = unlimited
        )

        // 2. Video Quality, Bitrate & Duration
        RecorderVideoCard(
            recorder = recorder,
            quality = quality,
            bitrate = bitrate,
            unlimited = unlimited,
            isBusy = state.busy || state.externalRecording,
            compatibility = compatibility
        )

        // 3. Honest Microphone Audio Selector
        RecorderAudioCard(
            recorder = recorder,
            audio = audio,
            isBusy = state.busy || state.externalRecording
        )

        // 4. Collapsible Encoder & Storage
        RecorderAdvancedCard(
            recorder = recorder,
            compatibility = compatibility,
            unlimited = unlimited,
            isBusy = state.busy || state.externalRecording,
            softwareActive = state.software
        )
    }
}

@Composable
private fun RecorderHeroStudioCard(
    recorder: HudScreenRecorder,
    state: HudRecordingState,
    audio: Int,
    bitrate: Int,
    compatibility: Boolean,
    unlimited: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val primary = colorScheme.primary

    val isRecording = state.phase == HudRecordingPhase.RECORDING || state.externalRecording
    val isBusy = state.busy
    val isUnsupported = state.phase == HudRecordingPhase.UNSUPPORTED
    val isFailed = state.phase == HudRecordingPhase.FAILED

    val dotAlpha = if (isBusy || state.externalRecording) {
        val infiniteTransition = rememberInfiniteTransition(label = "recorder_dot_pulse")
        infiniteTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "recorder_dot_alpha"
        ).value
    } else 1.0f

    val statusColor = when {
        isRecording || isFailed -> semantic.danger
        isBusy || isUnsupported -> semantic.warn
        else -> primary
    }

    val statusText = when {
        state.externalRecording -> "Sedang merekam di Sidebar HUD"
        state.phase == HudRecordingPhase.CHECKING -> "Memeriksa encoder..."
        state.phase == HudRecordingPhase.UNSUPPORTED -> "Encoder tidak didukung"
        state.phase == HudRecordingPhase.COUNTDOWN -> "Mulai dalam ${state.countdown} dtk..."
        state.phase == HudRecordingPhase.RECORDING -> "Sedang merekam game"
        state.phase == HudRecordingPhase.SAVING -> "Menyimpan video..."
        state.phase == HudRecordingPhase.SAVED -> "Rekaman tersimpan"
        state.phase == HudRecordingPhase.FAILED -> "Gagal merekam"
        recorder.isReadOnly -> "Siap · Mulai dari Sidebar HUD"
        else -> "Studio siap merekam"
    }

    val outputDimensions = recorder.outputSize()
    val resolutionLabel = if (outputDimensions != null) "${outputDimensions.first}×${outputDimensions.second}" else "Otomatis"
    val bitrateLabel = "${listOf(4, 8, 16, 24).getOrElse(bitrate) { 8 }} Mbps"
    val audioLabel = when (audio) {
        0 -> "Bisu"
        1 -> "Mic"
        else -> "Mic LL"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            when {
                isRecording -> semantic.danger.copy(alpha = 0.65f)
                isBusy -> semantic.warn.copy(alpha = 0.5f)
                else -> colorScheme.outlineVariant.copy(alpha = 0.7f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(statusColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Default.FiberManualRecord else Icons.Default.Videocam,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Perekam Layar",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor.copy(alpha = dotAlpha))
                            )
                            Text(
                                text = statusText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isRecording || isBusy) statusColor else colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (compatibility) semantic.warn.copy(alpha = 0.15f) else colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = if (state.phase == HudRecordingPhase.RECORDING && state.segments > 0) "Segmen #${state.segments + 1}"
                        else if (compatibility) "CPU SW"
                        else "GPU HW",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (compatibility) semantic.warn else primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Compact Metadata Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RecorderSummaryChip(label = resolutionLabel, icon = Icons.Default.AspectRatio, modifier = Modifier.weight(1.1f))
                RecorderSummaryChip(label = bitrateLabel, icon = Icons.Default.Speed, modifier = Modifier.weight(0.9f))
                RecorderSummaryChip(label = audioLabel, icon = Icons.Default.Mic, modifier = Modifier.weight(0.85f))
                RecorderSummaryChip(
                    label = if (unlimited) "Tanpa Batas" else "3m / seg",
                    icon = Icons.Default.Timelapse,
                    modifier = Modifier.weight(1f),
                    activeColor = if (unlimited) semantic.safe else colorScheme.onSurfaceVariant
                )
            }

            if (recorder.isReadOnly) {
                // Honest main-UI state: never kill or steal :hud's recording session
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (state.externalRecording) semantic.danger.copy(alpha = 0.12f) else colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        0.8.dp,
                        if (state.externalRecording) semantic.danger.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (state.externalRecording) Icons.Default.FiberManualRecord else Icons.Default.Info,
                            contentDescription = null,
                            tint = if (state.externalRecording) semantic.danger else primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (state.externalRecording) {
                                "Rekaman aktif berjalan di layanan HUD. Mengatur ulang opsi di sini akan aktif setelah rekaman dihentikan dari Sidebar HUD."
                            } else {
                                "Mulai & hentikan rekaman langsung lewat Sidebar HUD saat game berjalan. Semua pengaturan di bawah otomatis tersinkron ke HUD."
                            },
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Hero CTA Pill (active inside :hud Sidebar)
                val ctaContainerColor = when {
                    isRecording -> semantic.danger
                    isBusy -> semantic.warn
                    isUnsupported -> colorScheme.surfaceContainerHigh
                    else -> primary
                }
                val ctaTextColor = when {
                    isRecording -> semantic.onDanger
                    isBusy -> semantic.onWarn
                    isUnsupported -> colorScheme.onSurfaceVariant
                    else -> colorScheme.onPrimary
                }

                Surface(
                    onClick = { if (isBusy) recorder.stop() else recorder.start() },
                    enabled = !isUnsupported && state.phase != HudRecordingPhase.CHECKING && state.phase != HudRecordingPhase.SAVING,
                    shape = CircleShape,
                    color = ctaContainerColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isRecording -> Icons.Default.Stop
                                isBusy -> Icons.Default.HourglassTop
                                else -> Icons.Default.FiberManualRecord
                            },
                            contentDescription = null,
                            tint = ctaTextColor,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isRecording -> "Hentikan & Simpan"
                                state.phase == HudRecordingPhase.COUNTDOWN -> "Mulai (${state.countdown} dtk) · Batal"
                                state.phase == HudRecordingPhase.SAVING -> "Menyimpan Video..."
                                isFailed -> "Coba Rekam Lagi"
                                else -> "Mulai Rekaman Game"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ctaTextColor
                        )
                    }
                }
            }

            if (state.lastUri != null && !isBusy) {
                Surface(
                    onClick = recorder::openLast,
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.7.dp, primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Putar Rekaman Terakhir",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "Tersimpan di Movies/Lynx/",
                                    fontSize = 10.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Putar"),
                            tint = primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecorderSummaryChip(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = activeColor,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecorderVideoCard(
    recorder: HudScreenRecorder,
    quality: Int,
    bitrate: Int,
    unlimited: Boolean,
    isBusy: Boolean,
    compatibility: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val primary = colorScheme.primary

    val nativeRounded = recorder.outputSize(2)
    val nativeLabel = nativeRounded?.let { "${it.first}×${it.second}" } ?: "kelipatan 16 px"
    val qualityOptions = listOf(
        Triple(0, "720p", "FPS stabil & hemat ruang"),
        Triple(1, "1080p", "Seimbang & jernih (Rekomendasi)"),
        Triple(2, "Asli", "Resolusi layar dibulatkan kelipatan 16 ($nativeLabel)")
    )
    val bitrateOptions = listOf(
        0 to "4 Mbps\nHemat",
        1 to "8 Mbps\nStandar",
        2 to "16 Mbps\nTinggi",
        3 to "24 Mbps\nStudio"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Kualitas & Bitrate Video",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (compatibility) {
                        Surface(
                            shape = CircleShape,
                            color = semantic.warn.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "Encoder CPU",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.warn,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    SmartSectionResetChip(
                        label = "Reset",
                        visible = !isBusy && (quality != 1 || bitrate != 1 || unlimited),
                        onClick = {
                            recorder.setQuality(1)
                            recorder.setBitrate(1)
                            recorder.setUnlimitedDuration(false)
                        }
                    )
                }
            }

            // 3 Resolution Pills (unlocked even with SW encoder)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                qualityOptions.forEach { (value, label, _) ->
                    val isSelected = quality == value
                    Surface(
                        onClick = { if (!isBusy) recorder.setQuality(value) },
                        enabled = !isBusy,
                        shape = CircleShape,
                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            if (isSelected) 1.dp else 0.7.dp,
                            if (isSelected) primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            val selectedDesc = qualityOptions.firstOrNull { it.first == quality }?.third
                ?: qualityOptions[1].third
            Text(
                text = if (compatibility) "$selectedDesc · Encoder CPU aktif (beban CPU lebih tinggi pada bitrate besar)." else selectedDesc,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )

            // 4 Bitrate Chips (unlocked even with SW encoder)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                bitrateOptions.forEach { (idx, label) ->
                    val isSelected = bitrate == idx
                    Surface(
                        onClick = { if (!isBusy) recorder.setBitrate(idx) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.65f) else colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            if (isSelected) 1.dp else 0.7.dp,
                            if (isSelected) primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                lineHeight = 13.5.sp
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Rekam Tanpa Batas (--time-limit 0)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = if (unlimited) "1 file MP4 kontinu sampai Anda tekan berhenti." else "Otomatis dibagi per 3 menit agar aman bila sesi terputus.",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
                Switch(
                    checked = unlimited,
                    onCheckedChange = { if (!isBusy) recorder.setUnlimitedDuration(it) },
                    enabled = !isBusy,
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}

@Composable
private fun RecorderAudioCard(
    recorder: HudScreenRecorder,
    audio: Int,
    isBusy: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val primary = colorScheme.primary

    val audioOptions = listOf(
        Triple(0, "Tanpa Suara", Icons.AutoMirrored.Filled.VolumeOff),
        Triple(1, "Mikrofon", Icons.Default.Mic),
        Triple(2, "Mic Latensi Rendah", Icons.Default.GraphicEq)
    )
    val audioDesc = when (audio) {
        0 -> "Video hening tanpa trek audio untuk ukuran file lebih kecil."
        1 -> "Merekam suara mikrofon standar (AAC 48 kHz)."
        else -> "Menggunakan input mikrofon VOICE_PERFORMANCE (latensi rendah). Bukan audio internal game — Android membatasi tangkapan suara internal tanpa izin proyeksi layar."
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sumber Audio",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmartSectionResetChip(
                        label = "Reset",
                        visible = !isBusy && audio != 0,
                        onClick = { recorder.setAudioSource(0) }
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = "AAC 48 kHz",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                audioOptions.forEach { (value, title, icon) ->
                    val isSelected = audio == value
                    Surface(
                        onClick = { if (!isBusy) recorder.setAudioSource(value) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) colorScheme.primaryContainer.copy(alpha = 0.6f) else colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            if (isSelected) 1.dp else 0.7.dp,
                            if (isSelected) primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 58.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSelected) primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = title,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                lineHeight = 13.sp,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Text(
                text = audioDesc,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun RecorderAdvancedCard(
    recorder: HudScreenRecorder,
    compatibility: Boolean,
    unlimited: Boolean,
    isBusy: Boolean,
    softwareActive: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val isCompatEffective = if (isBusy) compatibility || softwareActive else compatibility

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Encoder & Penyimpanan",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = if (isCompatEffective) "SW Aman" else "HW GPU",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isCompatEffective) semantic.warn else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "Tutup" else "Buka",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f), thickness = 0.8.dp)

                    // Software Encoder Fallback
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Encoder Perangkat Lunak (c2.android.avc)",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = if (recorder.isMediaTekSoC) {
                                        "Default aktif pada MediaTek untuk mencegah bug layar hijau (AFBC -9) di c2.mtk.avc.encoder. Resolusi & bitrate tetap bebas dipilih."
                                    } else {
                                        "Gunakan encoder CPU jika encoder GPU bermasalah di ROM kustom."
                                    },
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    lineHeight = 15.sp
                                )
                            }
                            Switch(
                                checked = isCompatEffective,
                                onCheckedChange = { if (!isBusy) recorder.setCompatibility(it) },
                                enabled = !isBusy,
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    // Storage Path Info
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "/sdcard/Movies/Lynx/",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.primary
                            )
                            Text(
                                text = if (unlimited) {
                                    "Mode tanpa batas aktif: satu file kontinu hingga dihentikan. File dipulihkan otomatis bila layanan HUD terhenti."
                                } else {
                                    "Otomatis dibagi per 3 menit sesuai default aman dan dipulihkan jika sesi terhenti mendadak. Frame rate mengikuti refresh rate layar (AOSP screenrecord tanpa flag --fps)."
                                },
                                fontSize = 10.5.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 14.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
