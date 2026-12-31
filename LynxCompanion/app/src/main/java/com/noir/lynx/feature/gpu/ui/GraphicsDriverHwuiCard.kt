package com.noir.lynx.feature.gpu.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.*
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*

/**
 * Unified Graphics Driver, HWUI Compositor, and Render Pipeline Card.
 * Consolidates Updatable Game Driver, HWUI 5-Engine Backend, and Swapchain Buffering.
 */
@Composable
fun GraphicsDriverHwuiCard(
    graphics: GraphicsHwuiInfo,
    silicon: GpuSiliconInfo? = null,
    onSetGameDriver: (String) -> Unit,
    onSetRenderer: (String) -> Unit,
    onSetLatch: (Boolean) -> Unit,
    onSetMsaa: (Boolean) -> Unit,
    onSetOemShield: (Boolean) -> Unit,
    onSetDisableBackpressure: (Boolean) -> Unit = {},
    onSetGlBackpressure: (Boolean) -> Unit = {},
    onRefreshShaderCache: () -> Unit = {},
    onSetTextureCacheSize: ((Int) -> Unit)? = null,
    onSetAsyncShaderPipeline: ((Boolean) -> Unit)? = null,
    onSetPureHwVsync: ((Boolean) -> Unit)? = null,
    onSetEglMultifileCache: ((Boolean) -> Unit)? = null,
    onSetHwuiHintManager: ((Boolean) -> Unit)? = null,
    onSetHwuiSkipEmptyDamage: ((Boolean) -> Unit)? = null,
    wrapInCard: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cardAccent = MaterialTheme.colorScheme.primary

    val cardContent = @Composable {
        Column(Modifier.fillMaxWidth()) {
        // ── 1. UPDATABLE GAME DRIVER ──
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Driver Game Khusus", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BgElevated,
                    border = BorderStroke(0.6.dp, if (graphics.isGameDriverSupported) cardAccent.copy(alpha = 0.35f) else BorderSubtle)
                ) {
                    Text(
                        text = if (graphics.isGameDriverSupported) "Paket Terdeteksi" else "Tidak Terpasang",
                        color = if (graphics.isGameDriverSupported) cardAccent else SemanticWarn,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = if (graphics.isGameDriverSupported) {
                    "Aktifkan paket Updatable/Game Driver (${graphics.installedDriverPackages.joinToString(", ").ifBlank { "terdeteksi" }})"
                } else {
                    val pkgHint = if (graphics.installedDriverPackages.isNotEmpty()) {
                        "Terdeteksi: ${graphics.installedDriverPackages.joinToString(", ")}. Paket Game Driver eksternal tidak terpasang di ROM ini."
                    } else {
                        "Paket Game Driver / Updatable Driver tidak terpasang di ROM ini."
                    }
                    pkgHint
                },
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Pair("default", "Bawaan Sistem"),
                    Pair("all_apps", "Driver Game (Semua App)")
                ).forEach { (mode, label) ->
                    val isSel = graphics.updatableGameDriver == mode
                    val canSelect = mode == "default" || graphics.isGameDriverSupported
                    Surface(
                        onClick = { if (canSelect) onSetGameDriver(mode) },
                        enabled = canSelect,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .alpha(if (canSelect) 1f else 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) cardAccent.copy(alpha = 0.14f) else BgElevated,
                        border = BorderStroke(if (isSel) 1.dp else 0.8.dp, if (isSel) cardAccent.copy(alpha = 0.50f) else BorderSubtle)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)) {
                            Text(label, color = if (isSel) cardAccent else TextSecondary, fontSize = 11.5.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = BorderGlass, modifier = Modifier.padding(bottom = 8.dp))

        // ── 2. UI RENDERING ENGINE (HWUI) — 5-ENGINE PIPELINE ──
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Mesin Render Antarmuka (HWUI)", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BgElevated,
                    border = BorderStroke(0.6.dp, BorderGlass)
                ) {
                    val supportedCount = listOf("auto", "skiagl", "skiavk", "skiagraphite", "angle").count { graphics.isBackendSupported(it) }
                    Text(
                        text = "$supportedCount Engine Didukung",
                        color = cardAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Text("Pilih mesin pemrosesan grafis untuk antarmuka sistem", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))

            val backends = listOf(
                Triple("auto", "Default", "Stabil"),
                Triple("skiagl", "SkiaGL", "OpenGL ES"),
                Triple("skiavk", "SkiaVK", if (graphics.isVulkanSupported) "Vulkan" else "Tidak Didukung"),
                Triple("skiagraphite", "Graphite", if (graphics.isGraphiteSupported) "Skia Next" else "Tidak Didukung"),
                Triple("angle", "ANGLE", if (graphics.isAngleSupported) "Khronos" else "Tidak Didukung")
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                backends.chunked(3).forEach { chunk ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chunk.forEach { (backend, title, badge) ->
                            val isSupported = graphics.isBackendSupported(backend)
                            val isSel = graphics.hwuiRenderer == backend
                            Surface(
                                onClick = { if (isSupported) onSetRenderer(backend) },
                                enabled = isSupported,
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primaryContainer else if (!isSupported) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (isSel) 1.1.dp else 0.75.dp,
                                    if (isSel) cardAccent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .alpha(if (isSupported) 1f else 0.45f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = title,
                                        color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else if (!isSupported) TextSecondary else TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (isSel) cardAccent.copy(alpha = 0.18f) else BgSurfaceLowest,
                                        border = BorderStroke(0.6.dp, if (isSel) cardAccent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                                    ) {
                                        Text(
                                            text = if (!isSupported) "Tidak Didukung" else badge,
                                            color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else if (!isSupported) TextSecondary.copy(alpha = 0.8f) else TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                        )
                                    }
                                }
                            }
                        }
                        repeat(3 - chunk.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = BorderGlass, modifier = Modifier.padding(bottom = 8.dp))

        if (graphics.isGlesClientFallback) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SemanticWarn.copy(alpha = 0.12f),
                border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = SemanticWarn,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Terdeteksi Fallback Komposisi GLES 100% (CLIENT)",
                            color = SemanticWarn,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = graphics.glesFallbackReason.ifBlank {
                                "Seluruh layer dirender GPU via GLES (umumnya akibat color_saturation != 1.0 atau Managed ColorMode)."
                            },
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp
                        )
                    }
                }
            }
        }

        // ── 3. SURFACEFLINGER SWAPCHAIN BUFFERING ──
        if (graphics.isSfLatchSupported) {
            LynxSwitch(
                label = "Respon Sentuhan Cepat (Latch Unsignaled)",
                subLabel = "Memangkas jeda respon sentuhan hingga 1 frame untuk interaksi langsung",
                checked = graphics.surfaceFlingerLatchUnsignaled,
                onCheckedChange = { onSetLatch(it) }
            )
            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 8.dp))
        }

        LynxSwitch(
            label = "GL Backpressure SurfaceFlinger",
            subLabel = "Menahan sinkronisasi GLES (tersimpan dengan baseline rollback OEM aman)",
            checked = graphics.glBackpressureEnabled,
            onCheckedChange = { onSetGlBackpressure(it) }
        )
        HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 8.dp))

        if (graphics.isSfDisableBackpressureSupported) {
            LynxSwitch(
                label = "Bypass Antrean Frame Layar",
                subLabel = "Mengurangi antrean buffer tampilan untuk respon visual langsung",
                checked = graphics.surfaceFlingerDisableBackpressure,
                onCheckedChange = { onSetDisableBackpressure(it) }
            )
            HorizontalDivider(color = BorderGlass.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 8.dp))
        }

        // Force 4x MSAA
        LynxSwitch(
            label = "Penghalus Grafis 3D (4x MSAA)",
            subLabel = "Meningkatkan ketajaman tepi visual pada game 3D",
            checked = graphics.force4xMsaa,
            onCheckedChange = { onSetMsaa(it) }
        )

        // ── 5. MEMORY & SHADER PIPELINE DELEGATION ──
        GraphicsMemoryPipelineSection(
            graphics = graphics,
            cardAccent = cardAccent,
            onRefreshShaderCache = onRefreshShaderCache,
            onSetOemShield = onSetOemShield,
            onSetTextureCacheSize = onSetTextureCacheSize,
            onSetAsyncShaderPipeline = onSetAsyncShaderPipeline,
            onSetPureHwVsync = onSetPureHwVsync,
            onSetEglMultifileCache = onSetEglMultifileCache,
            onSetHwuiHintManager = onSetHwuiHintManager,
            onSetHwuiSkipEmptyDamage = onSetHwuiSkipEmptyDamage
        )
    }
    }

    if (wrapInCard) {
        LynxCard(
            title = "Pengaturan Grafis & Driver Game",
            subtitle = "Optimalisasi performa game, mesin render Vulkan, dan respon grafis",
            icon = Icons.Default.Speed,
            accentColor = cardAccent,
            modifier = modifier
        ) {
            cardContent()
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            cardContent()
        }
    }
}
