package com.noir.lynx.feature.media.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.media.MediaDecoderViewModel
import com.noir.lynx.feature.media.data.RegisteredDecoder
import com.noir.lynx.safety.LynxMediaSafeguardManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MediaCodecSubscreen — Laboratorium Akselerasi Video Hardware & Codec Terpadu.
 *
 * Murni berfokus pada tuning VPU hardware, ranking OpenMAX (OMX) vs Codec2,
 * pemulihan mediaserver mandiri (one-click self-heal), dan audit codec komprehensif.
 * Mematuhi edge-to-edge transparent scrolling dengan 135dp bottom clearance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCodecSubscreen(
    onBack: () -> Unit,
    mediaViewModel: MediaDecoderViewModel = viewModel()
) {
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    // Media Codec Inspector State
    var isHealing by remember { mutableStateOf(false) }
    var healStatus by remember { mutableStateOf<String?>(null) }
    var ccodecProp by remember { mutableStateOf("1") }
    var swapIntervalProp by remember { mutableStateOf("1") }
    val isSafeguardActive by LynxMediaSafeguardManager.isSafeguardEngaged.collectAsState()
    val protectedApp by LynxMediaSafeguardManager.activeProtectedPackage.collectAsState()

    // Codec Explorer Sheet
    var showCodecExplorer by rememberSaveable { mutableStateOf(false) }

    val state by mediaViewModel.state.collectAsState()

    fun refreshAll() {
        mediaViewModel.refresh()
        coroutineScope.launch(Dispatchers.IO) {
            ccodecProp = Shell.cmd("getprop debug.stagefright.ccodec").exec().out.firstOrNull()?.trim() ?: "1"
            swapIntervalProp = Shell.cmd("getprop debug.egl.swapinterval").exec().out.firstOrNull()?.trim() ?: "1"
        }
    }

    LaunchedEffect(Unit) {
        refreshAll()
    }

    // Deteksi Platform Hardware
    val platform = remember {
        val p = Shell.cmd("getprop ro.board.platform 2>/dev/null").exec().out.firstOrNull()?.trim()?.lowercase() ?: ""
        val m = Shell.cmd("getprop ro.soc.manufacturer 2>/dev/null").exec().out.firstOrNull()?.trim()?.lowercase() ?: ""
        if (p.startsWith("mt") || m.contains("mediatek")) "MediaTek VPU Hardware Engine"
        else if (p.startsWith("sm") || p.startsWith("sdm") || p.startsWith("msm") || m.contains("qualcomm")) "Qualcomm Spectra / Adreno VPU"
        else "Universal Android Video Engine"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeepOled)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // ── TOP BAR (Material 3 Touch-First 48dp) ─────────────────────────
            Surface(
                color = BgDeepOled.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 1. Back Button (48dp touch target)
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = BgElevated,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Kembali ke Pusat Alat",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // 2. Title & Subtitle
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Akselerasi Video & Codec",
                                color = TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "VPU Hardware Engine & Switch Decoder",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }

                        // 3. Quick Refresh (48dp touch target)
                        Surface(
                            onClick = { refreshAll() },
                            shape = CircleShape,
                            color = BgElevated,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Segarkan Status",
                                    tint = AccentCyan,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        // 4. Quick Self-Heal Header Action (48dp)
                        Surface(
                            onClick = {
                                if (!isHealing) {
                                    isHealing = true
                                    healStatus = null
                                    coroutineScope.launch(Dispatchers.IO) {
                                        Shell.cmd(
                                            "resetprop -d debug.stagefright.omx_default_rank 2>/dev/null",
                                            "resetprop -d debug.stagefright.omx_default_rank.sw-other 2>/dev/null",
                                            "setprop media.stagefright.thumbnail.prefer_hw_codecs true",
                                            "setprop debug.stagefright.ccodec 1",
                                            "setprop debug.egl.swapinterval 1",
                                            "killall -9 android.hardware.media.c2@1.0-service android.hardware.media.c2@1.1-service android.hardware.media.c2@1.2-service mediaserver media.swcodec 2>/dev/null"
                                        ).exec()
                                        Thread.sleep(800)
                                        refreshAll()
                                        withContext(Dispatchers.Main) {
                                            isHealing = false
                                            healStatus = "✅ Layanan media berhasil dipulihkan!"
                                        }
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = if (isHealing) AccentCyan.copy(alpha = 0.2f) else BgElevated,
                            border = BorderStroke(0.8.dp, if (isHealing) AccentCyan else BorderSubtle),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isHealing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = AccentCyan
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Healing,
                                        contentDescription = "Pulihkan Layanan Media",
                                        tint = AccentGreen,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = BorderGlass)
                }
            }

            // ── SCROLLABLE CONTENT (EDGE-TO-EDGE WITH 135DP CLEARANCE) ────────
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Hardware VPU Detection Banner
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(1.dp, BorderGlass),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = AccentCyan.copy(alpha = 0.15f),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Videocam,
                                            contentDescription = null,
                                            tint = AccentCyan,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = platform,
                                        color = TextPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Komponen aktif: ${state.status.activeDecoders.firstOrNull() ?: "OMX.MTK / c2.android"}",
                                        color = TextSecondary,
                                        fontSize = 10.5.sp
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (state.status.available) AccentGreen.copy(alpha = 0.15f) else AccentOrange.copy(alpha = 0.15f),
                                border = BorderStroke(0.8.dp, if (state.status.available) AccentGreen.copy(alpha = 0.6f) else AccentOrange)
                            ) {
                                Text(
                                    text = if (state.status.available) "TERHUBUNG" else "STANDBY",
                                    color = if (state.status.available) AccentGreen else AccentOrange,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        // Codec Capability Pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FormatPill(label = "H.264 (AVC) [HW]", isHw = true, modifier = Modifier.weight(1f))
                            FormatPill(label = "H.265 (HEVC) [HW]", isHw = true, modifier = Modifier.weight(1f))
                            FormatPill(label = "VP9 [HW]", isHw = true, modifier = Modifier.weight(1f))
                            FormatPill(label = "AV1 [SW]", isHw = false, modifier = Modifier.weight(0.9f))
                        }
                    }
                }

                // 2. Codec Asymmetry Warning / Advice Banner
                if (state.status.isCodecAsymmetric) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x1800E5FF),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = AccentCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Rekomendasi Cerdas: Asimetri Codec Terdeteksi",
                                    color = AccentCyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Hardware video decoding hanya tersedia via OpenMAX (OMX), sementara Codec2 berjalan di software. Mengaktifkan 'Kompatibilitas OMX' menjamin video 1080p/2K/4K hemat baterai & bebas stutter.",
                                    color = TextPrimary.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }

                // 3. Bento Mode Cards for Media Decoder
                Text(
                    text = "PROFIL AKSELERASI DECODER VIDEO",
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )

                val modes = listOf(
                    Triple(
                        "omx_compat",
                        "Kompatibilitas OpenMAX (OMX)",
                        "Nonaktifkan Codec2 software fallback & paksa decoding hardware OMX murni untuk efisiensi CPU maksimal."
                    ),
                    Triple(
                        "system",
                        "Codec2 Standar (Default)",
                        "Gunakan ranking bawaan sistem Android AOSP. Mengembalikan properti decoding ke kondisi stok."
                    ),
                    Triple(
                        "prefer_hardware",
                        "Prioritas Hardware OMX",
                        "Utamakan decoder hardware OMX sambil tetap mempertahankan dukungan Codec2 jika tersedia."
                    ),
                    Triple(
                        "prefer_software",
                        "Software Fallback",
                        "Paksa decoder software jika driver video hardware mengalami artefak atau glitch grafis."
                    )
                )

                modes.forEach { (modeId, title, desc) ->
                    val isSelected = state.selectedMode == modeId
                    Surface(
                        onClick = { mediaViewModel.select(modeId) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) AccentCyan.copy(alpha = 0.12f) else BgElevated,
                        border = BorderStroke(
                            if (isSelected) 1.2.dp else 0.8.dp,
                            if (isSelected) AccentCyan else BorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) AccentCyan.copy(alpha = 0.2f) else Color.Transparent,
                                border = BorderStroke(1.5.dp, if (isSelected) AccentCyan else BorderSubtle),
                                modifier = Modifier.size(20.dp)
                            ) {
                                if (isSelected) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Surface(
                                            shape = CircleShape,
                                            color = AccentCyan,
                                            modifier = Modifier.size(8.dp)
                                        ) {}
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = title,
                                        color = if (isSelected) TextPrimary else TextPrimary.copy(alpha = 0.85f),
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    if (modeId == "omx_compat" && state.status.isCodecAsymmetric) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = AccentGreen.copy(alpha = 0.15f),
                                            border = BorderStroke(0.6.dp, AccentGreen)
                                        ) {
                                            Text(
                                                text = "DIREKOMENDASIKAN",
                                                color = AccentGreen,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = desc,
                                    color = TextSecondary,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }

                // 4. Boot Persistence Toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Terapkan pilihan saat boot",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Konfigurasi disimpan dan aktif otomatis setiap booting",
                                color = TextSecondary,
                                fontSize = 10.5.sp
                            )
                        }
                        Switch(
                            checked = state.applyOnBoot,
                            onCheckedChange = { mediaViewModel.setBoot(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AccentCyan,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = BgSurfaceLowest
                            )
                        )
                    }
                }

                // 5. Apply Button (48dp Touch Target)
                Button(
                    onClick = { mediaViewModel.apply() },
                    enabled = state.status.available && !state.busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.Black
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Menerapkan Konfigurasi...", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Terapkan & Muat Ulang Mediaserver", color = Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Status Feedback Banner
                if (state.applied) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AccentGreen.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "✅ Pengaturan decoder berhasil diterapkan! Layanan media telah dimuat ulang bersih.",
                            color = AccentGreen,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                state.error?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AccentOrange.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, AccentOrange.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "⚠️ Gagal menerapkan konfigurasi: $err",
                            color = AccentOrange,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // 6. Mediaserver Health & Recovery Inspector
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(1.dp, BorderGlass),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Text("Inspektur Kesehatan & Pemulihan Video", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Text("Diagnostik ExoPlayer & pemulihan video Twitter/Browser", color = TextSecondary, fontSize = 10.5.sp)
                            }
                            Icon(imageVector = Icons.Default.Healing, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderGlass),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("Backend Decoder", color = TextSecondary, fontSize = 9.sp)
                                    Text(
                                        if (ccodecProp == "0") "OpenMAX (OMX)" else "Codec2 (Standar)",
                                        color = if (ccodecProp == "0") AccentCyan else AccentGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderGlass),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("VSync Interop", color = TextSecondary, fontSize = 9.sp)
                                    Text(
                                        if (swapIntervalProp == "0") "Bypass (Uncapped)" else "Sinkron (Aman)",
                                        color = if (swapIntervalProp == "0") AccentOrange else AccentGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (healStatus != null) {
                            Text(
                                text = healStatus!!,
                                color = AccentGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // One-Click Self-Heal Action Button (48dp)
                        Button(
                            onClick = {
                                if (!isHealing) {
                                    isHealing = true
                                    healStatus = null
                                    coroutineScope.launch(Dispatchers.IO) {
                                        Shell.cmd(
                                            "resetprop -d debug.stagefright.omx_default_rank 2>/dev/null",
                                            "resetprop -d debug.stagefright.omx_default_rank.sw-other 2>/dev/null",
                                            "setprop media.stagefright.thumbnail.prefer_hw_codecs true",
                                            "setprop debug.stagefright.ccodec 1",
                                            "setprop debug.egl.swapinterval 1",
                                            "killall -9 android.hardware.media.c2@1.0-service android.hardware.media.c2@1.1-service android.hardware.media.c2@1.2-service mediaserver media.swcodec 2>/dev/null"
                                        ).exec()
                                        Thread.sleep(800)
                                        refreshAll()
                                        withContext(Dispatchers.Main) {
                                            isHealing = false
                                            healStatus = "✅ Layanan media berhasil dipulihkan & Mediaserver di-restart!"
                                        }
                                    }
                                }
                            },
                            enabled = !isHealing,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Healing, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isHealing) "Merestart Layanan Media..." else "Pulihkan Decoder (One-Click Self-Heal)",
                                color = Color.Black,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // 7. Codec Explorer Entry Button (48dp touch target)
                Surface(
                    onClick = { showCodecExplorer = true },
                    shape = RoundedCornerShape(12.dp),
                    color = BgElevated,
                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Jelajahi Semua Decoder Terdaftar (${state.status.registeredDecoders.size} Entri)",
                            color = AccentCyan,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // 8. Bottom Clearance Spacer (135dp for floating navigation dock)
                Spacer(modifier = Modifier.height(135.dp).navigationBarsPadding())
            }
        }
    }

    // ── CODEC EXPLORER MODAL BOTTOM SHEET ─────────────────────────────
    if (showCodecExplorer) {
        CodecExplorerSheet(
            decoders = state.status.registeredDecoders,
            onDismiss = { showCodecExplorer = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CodecExplorerSheet(
    decoders: List<RegisteredDecoder>,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterType by remember { mutableStateOf("ALL") }

    val filtered = remember(decoders, searchQuery, filterType) {
        decoders.filter { dec ->
            val matchesQuery = dec.name.contains(searchQuery, ignoreCase = true) ||
                    dec.mime.contains(searchQuery, ignoreCase = true)
            val isHw = dec.kind == "hardware" || (dec.name.startsWith("OMX.") && !dec.name.startsWith("OMX.google."))
            val matchesFilter = when (filterType) {
                "HW" -> isHw
                "SW" -> !isHw
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BgElevated,
        contentColor = TextPrimary,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Daftar Decoder Terdaftar", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("${filtered.size} dari ${decoders.size} decoder aktif", color = TextSecondary, fontSize = 11.sp)
                }

                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary)
                }
            }

            Spacer(Modifier.height(12.dp))

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari codec (mis. avc, hevc, vp9, mtk)...", fontSize = 12.sp, color = TextSecondary) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Clear, contentDescription = "Hapus", tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = BorderGlass,
                    focusedContainerColor = BgSurfaceLowest,
                    unfocusedContainerColor = BgSurfaceLowest
                ),
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(Modifier.height(8.dp))

            // Filter Chips
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "Semua", "HW" to "Hardware (HW)", "SW" to "Software (SW)").forEach { (tag, label) ->
                    val selected = filterType == tag
                    FilterChip(
                        selected = selected,
                        onClick = { filterType = tag },
                        label = { Text(label, fontSize = 10.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyan.copy(alpha = 0.2f),
                            selectedLabelColor = AccentCyan
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            selectedBorderColor = AccentCyan,
                            borderColor = BorderGlass
                        ),
                        modifier = Modifier.height(34.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Decoder List
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("Tidak ada decoder yang cocok dengan pencarian", color = TextSecondary, fontSize = 12.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { "${it.name}_${it.mime}" }) { dec ->
                            val isHardware = dec.kind == "hardware" || (dec.name.startsWith("OMX.") && !dec.name.startsWith("OMX.google."))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderGlass),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(dec.name, color = TextPrimary, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Text(dec.mime, color = TextSecondary, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (isHardware) AccentCyan.copy(alpha = 0.18f) else Color.Gray.copy(alpha = 0.2f),
                                        border = BorderStroke(0.8.dp, if (isHardware) AccentCyan else Color.Gray)
                                    ) {
                                        Text(
                                            if (isHardware) "HARDWARE" else "SOFTWARE",
                                            color = if (isHardware) AccentCyan else TextSecondary,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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

@Composable
private fun FormatPill(label: String, isHw: Boolean, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (isHw) AccentCyan.copy(alpha = 0.12f) else BgElevated,
        border = BorderStroke(0.8.dp, if (isHw) AccentCyan.copy(alpha = 0.45f) else BorderGlass),
        modifier = modifier
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 5.dp)) {
            Text(
                text = label,
                color = if (isHw) AccentCyan else TextSecondary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
