package com.noir.lynx.feature.telemetry.ui

import com.noir.lynx.core.locale.localizedUiText

import java.util.Locale
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import kotlinx.coroutines.launch
import com.noir.lynx.designsystem.controls.SafeSlider as Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.navigation.model.TuningCategory

// ============================================================
//  Live Hardware Telemetry Card — Luxury Bento-Box Layout
// ============================================================

import com.noir.lynx.ui.*

@Composable
fun TelemetryGaugesCard(
    telemetry: TelemetryData?,
    cpuLoad: Int = 0,
    gpuLoad: Int = 0,
    gpuArchLabel: String = "",
    onOpenGpu: (() -> Unit)? = null,
    onOpenCpu: (() -> Unit)? = null
) {
    val tel = telemetry ?: TelemetryData()

    LynxCard(
        title = "Telemetri & Clock Hardware",
        icon = Icons.Default.Speed,
        accentColor = MaterialTheme.colorScheme.primary,
        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        compact = true
    ) {
        // Bento Row: GPU (Primary role) & CPU (Tertiary role) for calm MD3 visual separation
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // GPU Bento Box (Primary MD3 accent)
            val effectiveGpuLoad = if (gpuLoad > 0) gpuLoad else tel.gpuBusy
            val gpuAccent = MaterialTheme.colorScheme.primary
            val gpuContainer = MaterialTheme.colorScheme.primaryContainer
            val gpuOnContainer = MaterialTheme.colorScheme.onPrimaryContainer
            val gpuInner: @Composable () -> Unit = {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Grafis (GPU)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = gpuAccent,
                            letterSpacing = 0.sp
                        )
                        Icon(
                            imageVector = if (onOpenGpu != null) Icons.Default.ChevronRight else Icons.Default.Memory,
                            contentDescription = null,
                            tint = gpuAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (tel.gpuFreq > 0) "${tel.gpuFreq}" else "—",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        if (tel.gpuFreq > 0) {
                            Text(
                                text = " MHz",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary,
                                modifier = Modifier.padding(bottom = 3.dp, start = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = gpuContainer.copy(alpha = 0.65f),
                        border = BorderStroke(0.6.dp, gpuAccent.copy(alpha = 0.25f))
                    ) {
                        val archSuffix = if (gpuArchLabel.isNotBlank()) " • $gpuArchLabel" else ""
                        val gpuLoadText = if (effectiveGpuLoad > 0) {
                            "Beban ${effectiveGpuLoad}%$archSuffix"
                        } else {
                            "Siaga$archSuffix"
                        }
                        Text(
                            text = gpuLoadText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = gpuOnContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (onOpenGpu != null) {
                Surface(
                    onClick = onOpenGpu,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = gpuContainer.copy(alpha = 0.22f),
                    border = BorderStroke(0.8.dp, gpuAccent.copy(alpha = 0.28f)),
                    content = gpuInner
                )
            } else {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = gpuContainer.copy(alpha = 0.22f),
                    border = BorderStroke(0.8.dp, gpuAccent.copy(alpha = 0.28f)),
                    content = gpuInner
                )
            }

            // CPU Bento Box (Tertiary MD3 accent)
            val peakCpuKhz = tel.cpu.maxOrNull() ?: 0L
            val peakCpuMhz = (peakCpuKhz / 1000).toInt()
            val activeCoresCount = if (tel.cpu.isNotEmpty()) tel.cpu.count { it > 0 } else 8
            val cpuAccent = MaterialTheme.colorScheme.tertiary
            val cpuContainer = MaterialTheme.colorScheme.tertiaryContainer
            val cpuOnContainer = MaterialTheme.colorScheme.onTertiaryContainer

            val cpuInner: @Composable () -> Unit = {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Prosesor (CPU)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cpuAccent,
                            letterSpacing = 0.sp
                        )
                        Icon(
                            imageVector = if (onOpenCpu != null) Icons.Default.ChevronRight else Icons.Default.Speed,
                            contentDescription = null,
                            tint = cpuAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (peakCpuMhz > 0) "$peakCpuMhz" else "—",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        if (peakCpuMhz > 0) {
                            Text(
                                text = " MHz",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary,
                                modifier = Modifier.padding(bottom = 3.dp, start = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = cpuContainer.copy(alpha = 0.68f),
                        border = BorderStroke(0.6.dp, cpuAccent.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = if (cpuLoad > 0) {
                                "Beban ${cpuLoad}% • ${activeCoresCount} Inti"
                            } else {
                                "Siaga • ${activeCoresCount} Inti"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cpuOnContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (onOpenCpu != null) {
                Surface(
                    onClick = onOpenCpu,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = cpuContainer.copy(alpha = 0.24f),
                    border = BorderStroke(0.8.dp, cpuAccent.copy(alpha = 0.28f)),
                    content = cpuInner
                )
            } else {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = cpuContainer.copy(alpha = 0.24f),
                    border = BorderStroke(0.8.dp, cpuAccent.copy(alpha = 0.28f)),
                    content = cpuInner
                )
            }
        }
    }
}

@Composable
fun TelemetryMemoryCard(
    telemetry: TelemetryData?,
    onCleanRam: (() -> Unit)? = null,
    isCleaningRam: Boolean = false,
    onOpenMemory: (() -> Unit)? = null
) {
    val tel = telemetry ?: TelemetryData()
    var localIsCleaning by remember { mutableStateOf(false) }
    val isCleaning = isCleaningRam || localIsCleaning
    val coroutineScope = rememberCoroutineScope()

    LynxCard(
        title = "Alokasi Memori, ZRAM & Swap",
        icon = Icons.Default.Storage,
        accentColor = MaterialTheme.colorScheme.secondary,
        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        compact = true,
        onClick = onOpenMemory,
        action = if (onOpenMemory != null) {
            {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = "Detail",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        } else null
    ) {
        val primaryAccent = MaterialTheme.colorScheme.primary
        val tertiaryAccent = MaterialTheme.colorScheme.tertiary
        val surfaceLowest = MaterialTheme.colorScheme.surfaceContainerLowest
        val ramProgress = if (tel.ramTotalMb > 0) {
            (tel.ramUsedMb.toFloat() / tel.ramTotalMb.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val ramPercent = if (tel.ramTotalMb > 0) (ramProgress * 100).toInt() else 0
        val freeRamMb = (tel.ramTotalMb - tel.ramUsedMb).coerceAtLeast(0)
        val ramBarTint = if (ramPercent >= 90) SemanticWarn else primaryAccent

        // ── 1. BAR RAM FISIK (Dominan & Menonjol) ────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Storage,
                    contentDescription = null,
                    tint = ramBarTint,
                    modifier = Modifier
                        .size(14.dp)
                        .padding(end = 4.dp)
                )
                Text(
                    text = "RAM Fisik",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    letterSpacing = 0.sp
                )
            }
            Text(
                text = "${tel.ramUsedMb} / ${tel.ramTotalMb} MB ($ramPercent%)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = ramBarTint
            )
        }

        Spacer(modifier = Modifier.height(5.5.dp))

        // Prominent Physical RAM Progress Bar with Quick Clean Icon Button on the Right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(surfaceLowest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ramProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(ramBarTint.copy(alpha = 0.90f))
                )
            }

            Spacer(Modifier.width(8.dp))

            // Accessible clean RAM button (>= 44dp hit box)
            IconButton(
                onClick = {
                    if (!isCleaning) {
                        if (onCleanRam != null) {
                            onCleanRam()
                        } else {
                            coroutineScope.launch {
                                localIsCleaning = true
                                com.noir.lynx.data.LynxRepository.cleanRam()
                                localIsCleaning = false
                            }
                        }
                    }
                },
                modifier = Modifier.size(44.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(
                        0.8.dp,
                        if (isCleaning) primaryAccent else primaryAccent.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (isCleaning) {
                            CircularProgressIndicator(
                                strokeWidth = 1.6.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = localizedUiText("Bersihkan RAM"),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.5.dp))

        Text(
            text = "Tersedia: $freeRamMb MB",
            fontSize = 11.sp,
            color = TextSecondary
        )

        // ── 2. ZRAM disk swap bar (dynamic calculation) ────────
        val isZramActive = tel.zramTotalMb > 0
        if (isZramActive) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = BorderSubtle,
                thickness = 0.6.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            val zramProgress = (tel.zramUsedMb.toFloat() / tel.zramTotalMb.toFloat()).coerceIn(0f, 1f)
            val zramPercent = (zramProgress * 100).toInt()
            val freeZramMb = (tel.zramTotalMb - tel.zramUsedMb).coerceAtLeast(0)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = tertiaryAccent,
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "ZRAM Swap",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        letterSpacing = 0.sp
                    )
                }
                Text(
                    text = "${tel.zramUsedMb} / ${tel.zramTotalMb} MB ($zramPercent%)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tertiaryAccent
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            // ZRAM Progress Bar (4.5.dp, Tertiary accent for visual distinction vs Primary RAM bar)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.5.dp)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(surfaceLowest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(zramProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(tertiaryAccent.copy(alpha = 0.90f))
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = "Bebas: $freeZramMb MB",
                fontSize = 11.sp,
                color = TextSecondary
            )
        } else if (tel.swapTotalMb == 0) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = BorderSubtle,
                thickness = 0.6.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "ZRAM Swap",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        letterSpacing = 0.sp
                    )
                }
                Text(
                    text = "Nonaktif (0 MB)",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }

        // ── 3. Swap memory bar (dynamic disk swap calculation) ─
        val hasDedicatedDiskSwap = (tel.swapTotalMb > tel.zramTotalMb && (tel.swapTotalMb - tel.zramTotalMb) >= 64) ||
                (tel.swapTotalMb > 0 && !isZramActive)
        if (hasDedicatedDiskSwap) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = BorderSubtle,
                thickness = 0.6.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            val extraSwapTotal = if (isZramActive) tel.swapTotalMb - tel.zramTotalMb else tel.swapTotalMb
            val extraSwapUsed = if (isZramActive) (tel.swapUsedMb - tel.zramUsedMb).coerceAtLeast(0) else tel.swapUsedMb
            val swapProgress = if (extraSwapTotal > 0) (extraSwapUsed.toFloat() / extraSwapTotal.toFloat()).coerceIn(0f, 1f) else 0f
            val swapPercent = (swapProgress * 100).toInt()
            val freeSwapMb = (extraSwapTotal - extraSwapUsed).coerceAtLeast(0)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier
                            .size(13.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "Swap Virtual Disk",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        letterSpacing = 0.sp
                    )
                }
                Text(
                    text = "$extraSwapUsed / $extraSwapTotal MB ($swapPercent%)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            // Swap Progress Bar (4.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.5.dp)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(BgSurfaceLowest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(swapProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(primaryAccent.copy(alpha = 0.55f))
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Bebas: $freeSwapMb MB",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Text(
                    text = "Paging Disk File",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

