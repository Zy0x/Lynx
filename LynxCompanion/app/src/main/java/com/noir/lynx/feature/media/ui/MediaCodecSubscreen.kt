package com.noir.lynx.feature.media.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.media.MediaDecoderViewModel
import com.noir.lynx.feature.media.data.RegisteredDecoder
import com.noir.lynx.safety.LynxMediaSafeguardManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MediaCodecSubscreen — Laboratorium Akselerasi Video Hardware & Codec Terpadu.
 *
 * Berfokus pada tuning VPU hardware, ranking OpenMAX (OMX) vs Codec2,
 * pemulihan mediaserver mandiri (one-click self-heal), dan audit codec komprehensif.
 */
private fun detectVpuPlatformFast(): String {
    val board = Build.BOARD.lowercase()
    val hw = Build.HARDWARE.lowercase()
    val socMfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER.lowercase() else ""
    val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.lowercase() else ""
    val signals = "$board $hw $socMfg $socModel"
    return when {
        signals.contains("mt") || signals.contains("mediatek") || signals.contains("dimensity") || signals.contains("helio") ->
            "MediaTek VPU Hardware Engine"
        signals.contains("qcom") || signals.contains("qualcomm") || signals.contains("snapdragon") ||
            Regex("\\b(sm|sdm|msm)[0-9]").containsMatchIn(signals) ->
            "Qualcomm Spectra / Adreno VPU"
        signals.contains("exynos") || signals.contains("samsung") ->
            "Samsung Exynos MFC Video Engine"
        signals.contains("tensor") || signals.contains("google") ->
            "Google Tensor BigOcean VPU"
        else -> "Universal Android Video Engine"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCodecSubscreen(
    onBack: () -> Unit,
    mediaViewModel: MediaDecoderViewModel = viewModel()
) {
    val primary = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = LocalLynxSnackbar.current

    // Media Codec Inspector State
    var isHealing by remember { mutableStateOf(false) }
    var healStatus by remember { mutableStateOf<String?>(null) }
    var ccodecProp by remember { mutableStateOf("1") }
    var swapIntervalProp by remember { mutableStateOf("1") }
    val isSafeguardActive by LynxMediaSafeguardManager.isSafeguardEngaged.collectAsState()
    val protectedApp by LynxMediaSafeguardManager.activeProtectedPackage.collectAsState()

    // Sheets & Confirmation Dialogs
    var showCodecExplorer by rememberSaveable { mutableStateOf(false) }
    var showSelfHealConfirm by remember { mutableStateOf(false) }
    var showApplyCodecConfirm by remember { mutableStateOf(false) }
    var showMediaRestoreConfirm by remember { mutableStateOf(false) }
    var isRestoringStockMedia by remember { mutableStateOf(false) }
    var mediaRestoreFeedback by remember { mutableStateOf<String?>(null) }

    val state by mediaViewModel.state.collectAsState()
    val stateCcodec = state.status.properties["debug.stagefright.ccodec"]
    val effectiveCcodec = stateCcodec?.takeIf { it.isNotBlank() } ?: ccodecProp

    fun refreshPropsAsync() {
        coroutineScope.launch(Dispatchers.IO) {
            val out = Shell.cmd(
                "echo \"CC:\$(getprop debug.stagefright.ccodec 2>/dev/null)\"; " +
                    "echo \"SW:\$(getprop debug.egl.swapinterval 2>/dev/null)\""
            ).exec().out
            var cc = "1"
            var sw = "1"
            for (line in out) {
                when {
                    line.startsWith("CC:") -> cc = line.removePrefix("CC:").trim().ifEmpty { "1" }
                    line.startsWith("SW:") -> sw = line.removePrefix("SW:").trim().ifEmpty { "1" }
                }
            }
            withContext(Dispatchers.Main) {
                ccodecProp = cc
                swapIntervalProp = sw
            }
        }
    }

    fun refreshAll(forceViewModel: Boolean = true) {
        if (forceViewModel) mediaViewModel.refresh(force = true) else mediaViewModel.refresh(force = false)
        refreshPropsAsync()
    }

    fun executeSelfHeal() {
        if (isHealing) return
        isHealing = true
        healStatus = null
        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                Shell.cmd(
                    "resetprop -d debug.stagefright.omx_default_rank 2>/dev/null",
                    "resetprop -d debug.stagefright.omx_default_rank.sw-other 2>/dev/null",
                    "setprop media.stagefright.thumbnail.prefer_hw_codecs true",
                    "setprop debug.stagefright.ccodec 1",
                    "setprop debug.egl.swapinterval 1",
                    "killall -9 android.hardware.media.c2@1.0-service android.hardware.media.c2@1.1-service android.hardware.media.c2@1.2-service mediaserver cameraserver media.swcodec 2>/dev/null"
                ).exec()
            }
            delay(700L)
            refreshAll(forceViewModel = true)
            isHealing = false
            val msg = "Layanan media berhasil dipulihkan & mediaserver dimulai ulang."
            healStatus = msg
            snackbarHostState?.showSnackbar(localizeUiText(context, msg))
        }
    }

    LaunchedEffect(Unit) {
        refreshAll(forceViewModel = false)
    }

    LaunchedEffect(state.applied) {
        if (state.applied) {
            snackbarHostState?.showSnackbar(localizeUiText(context, "Profil decoder berhasil diterapkan"))
        }
    }

    // Deteksi Platform Hardware (instan tanpa blokir Main Thread)
    val platform = remember { detectVpuPlatformFast() }

    Scaffold(
        containerColor = BgDeepOled,
        topBar = {
            LynxSubscreenTopBar(
                title = "Video & Codec VPU",
                subtitle = "Engine VPU & Switch Codec",
                onBack = onBack,
                backContentDescription = "Kembali ke Pusat Alat",
                categoryIcon = Icons.Default.Videocam,
                categoryAccent = primary,
                includeStatusBarPadding = true,
                actions = {
                    IconButton(
                        onClick = { refreshAll() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = localizedUiText("Segarkan Status"),
                            tint = primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { if (!isHealing) showSelfHealConfirm = true },
                        enabled = !isHealing,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (isHealing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Healing,
                                contentDescription = localizedUiText("Pulihkan Layanan Media"),
                                tint = primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        val modes = remember {
            listOf(
                Triple(
                    "omx_compat",
                    "Kompatibilitas OpenMAX (OMX)",
                    "Nonaktifkan fallback software Codec2 dan utamakan hardware OMX untuk efisiensi daya."
                ),
                Triple(
                    "system",
                    "Codec2 Standar (Default)",
                    "Gunakan ranking bawaan Android AOSP dengan mengembalikan properti decoding ke stok."
                ),
                Triple(
                    "prefer_hardware",
                    "Prioritas Hardware OMX",
                    "Utamakan decoder hardware OMX sambil mempertahankan dukungan Codec2 yang tersedia."
                ),
                Triple(
                    "prefer_software",
                    "Software Fallback",
                    "Gunakan decoder software bila driver video hardware mengalami artefak atau glitch."
                )
            )
        }
        val decoders = state.status.registeredDecoders
        val hasAvcHw = remember(decoders) { decoders.isEmpty() || decoders.any { it.mime == "video/avc" && it.kind != "software" } }
        val hasHevcHw = remember(decoders) { decoders.isEmpty() || decoders.any { it.mime == "video/hevc" && it.kind != "software" } }
        val hasVp9Hw = remember(decoders) { decoders.isEmpty() || decoders.any { it.mime == "video/x-vnd.on2.vp9" && it.kind != "software" } }
        val hasAv1Hw = remember(decoders) { decoders.any { it.mime == "video/av01" && it.kind != "software" } }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Hardware VPU Detection Banner
            item(key = "vpu_banner") {
                LynxCard(
                    title = platform,
                    subtitle = "Komponen aktif: ${state.status.activeDecoders.firstOrNull() ?: if (state.busy) "Memindai..." else "Idle"}",
                    icon = Icons.Default.Videocam,
                    accentColor = primary,
                    action = {
                        Surface(
                            shape = CircleShape,
                            color = if (state.status.available) SemanticSafe.copy(alpha = 0.14f) else SemanticWarn.copy(alpha = 0.14f),
                            border = BorderStroke(0.8.dp, if (state.status.available) SemanticSafe.copy(alpha = 0.5f) else SemanticWarn.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = if (state.status.available) "TERHUBUNG" else "STANDBY",
                                color = if (state.status.available) SemanticSafe else SemanticWarn,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FormatPill(label = if (hasAvcHw) "H.264 [HW]" else "H.264 [SW]", isHw = hasAvcHw, modifier = Modifier.weight(1f))
                            FormatPill(label = if (hasHevcHw) "H.265 [HW]" else "H.265 [SW]", isHw = hasHevcHw, modifier = Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FormatPill(label = if (hasVp9Hw) "VP9 [HW]" else "VP9 [SW]", isHw = hasVp9Hw, modifier = Modifier.weight(1f))
                            FormatPill(label = if (hasAv1Hw) "AV1 [HW]" else "AV1 [SW]", isHw = hasAv1Hw, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // 2. Codec Asymmetry Warning / Advice Banner
            if (state.status.isCodecAsymmetric) {
                item(key = "asymmetry_advice") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Rekomendasi Cerdas: Asimetri Codec Terdeteksi",
                                    color = primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Decoding hardware tersedia via OpenMAX (OMX), sedangkan Codec2 berjalan di software. Pilih 'Kompatibilitas OMX' agar pemutaran video lebih stabil dan hemat daya.",
                                    color = TextPrimary.copy(alpha = 0.88f),
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }
            }

            // 3. Bento Mode Cards for Media Decoder
            item(key = "modes_header") {
                Text(
                    text = "PROFIL AKSELERASI DECODER VIDEO",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                )
            }

            items(modes, key = { it.first }) { (modeId, title, desc) ->
                val isSelected = state.selectedMode == modeId
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        if (isSelected) 1.dp else 0.8.dp,
                        if (isSelected) primary else BorderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { mediaViewModel.select(modeId) }
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) primary.copy(alpha = 0.2f) else Color.Transparent,
                            border = BorderStroke(1.5.dp, if (isSelected) primary else BorderSubtle),
                            modifier = Modifier.size(20.dp)
                        ) {
                            if (isSelected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Surface(
                                        shape = CircleShape,
                                        color = primary,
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
                                    color = if (isSelected) TextPrimary else TextPrimary.copy(alpha = 0.88f),
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (modeId == "omx_compat" && state.status.isCodecAsymmetric) {
                                    Surface(
                                        shape = CircleShape,
                                        color = SemanticSafe.copy(alpha = 0.14f),
                                        border = BorderStroke(0.6.dp, SemanticSafe.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = "DIREKOMENDASIKAN",
                                            color = SemanticSafe,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = desc,
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }
            }

            // 4. Boot Persistence Toggle (LynxSwitch)
            item(key = "boot_switch") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    LynxSwitch(
                        label = "Terapkan pilihan saat boot",
                        subLabel = "Konfigurasi disimpan dan aktif otomatis setiap booting",
                        checked = state.applyOnBoot,
                        onCheckedChange = { mediaViewModel.setBoot(it) },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // 5. Apply Button (48dp Touch Target + Mandatory Confirmation)
            item(key = "apply_btn") {
                Button(
                    onClick = { showApplyCodecConfirm = true },
                    enabled = state.status.available && !state.busy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .heightIn(min = 50.dp)
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Memuat Status Media...", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Terapkan & Muat Ulang Mediaserver", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Status Feedback Banner
            if (state.applied) {
                item(key = "applied_banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SemanticSafe.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, SemanticSafe.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, null, tint = SemanticSafe, modifier = Modifier.size(16.dp))
                            Text(
                                "Pengaturan decoder berhasil diterapkan. Layanan media telah dimuat ulang.",
                                color = SemanticSafe,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            state.error?.let { err ->
                item(key = "error_banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SemanticWarn.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, SemanticWarn.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Warning, null, tint = SemanticWarn, modifier = Modifier.size(16.dp))
                            Text(
                                "Gagal menerapkan konfigurasi: $err",
                                color = SemanticWarn,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // 6. Mediaserver Health & Recovery Inspector
            item(key = "health_inspector") {
                LynxCard(
                    title = "Inspektur Kesehatan & Pemulihan Video",
                    subtitle = "Diagnostik ExoPlayer & pemulihan video browser",
                    icon = Icons.Default.Healing,
                    accentColor = primary
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isSafeguardActive && protectedApp != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SemanticSafe.copy(alpha = 0.12f),
                                border = BorderStroke(0.8.dp, SemanticSafe.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Shield, contentDescription = null, tint = SemanticSafe, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Safety Shield aktif untuk $protectedApp",
                                        color = SemanticSafe,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderSubtle),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("Backend Decoder", color = TextSecondary, fontSize = 11.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        if (effectiveCcodec == "0") "OpenMAX (OMX)" else "Codec2 (Standar)",
                                        color = if (effectiveCcodec == "0") primary else TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderSubtle),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("VSync Interop", color = TextSecondary, fontSize = 11.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        if (swapIntervalProp == "0") "Bypass (Uncapped)" else "Sinkron (Aman)",
                                        color = if (swapIntervalProp == "0") SemanticWarn else SemanticSafe,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (healStatus != null) {
                            Text(
                                text = healStatus!!,
                                color = SemanticSafe,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // One-Click Self-Heal Action Button (48dp + Mandatory Confirmation)
                        FilledTonalButton(
                            onClick = { if (!isHealing) showSelfHealConfirm = true },
                            enabled = !isHealing,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Healing, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isHealing) "Merestart Layanan Media..." else "Pulihkan Decoder (One-Click Self-Heal)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 7. Codec Explorer Entry Button (48dp touch target)
            item(key = "codec_explorer_btn") {
                Surface(
                    onClick = { showCodecExplorer = true },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .heightIn(min = 50.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Jelajahi Semua Decoder Terdaftar (${state.status.registeredDecoders.size} Entri)",
                            color = primary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 7.5 Pemulihan Media Stok & Default OEM
            item(key = "media_stock_restore") {
                LynxCard(
                    title = "Pemulihan Media Stok & Default",
                    subtitle = "Kembalikan properti Stagefright, rank codec & swapinterval ke stok pabrik",
                    icon = Icons.Default.Restore,
                    accentColor = SemanticDanger
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        mediaRestoreFeedback?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SemanticSafe.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, SemanticSafe.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = msg,
                                    color = SemanticSafe,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Button(
                            onClick = { if (!isRestoringStockMedia) showMediaRestoreConfirm = true },
                            enabled = !isRestoringStockMedia,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SemanticDanger.copy(alpha = 0.12f),
                                contentColor = SemanticDanger
                            ),
                            border = BorderStroke(0.8.dp, SemanticDanger.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            if (isRestoringStockMedia) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = SemanticDanger)
                                Spacer(Modifier.width(8.dp))
                                Text("Mengembalikan...", color = SemanticDanger, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Restore, contentDescription = null, tint = SemanticDanger, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Kembalikan Setelan Media ke Stok", color = SemanticDanger, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 8. Bottom Clearance Spacer (subscreen hides bottom dock)
            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
            }
        }
    }

    // ── Confirmation: One-Click Self-Heal / Restart Mediaserver ─────────────
    if (showSelfHealConfirm) {
        LynxConfirmDialog(
            title = "Pulihkan Layanan Media?",
            message = "Properti decoder media akan disetel ulang dan layanan mediaserver, cameraserver, serta media.swcodec akan dimulai ulang.\n\nPemutaran video, audio, atau kamera yang sedang berjalan akan terhenti sementara.",
            confirmLabel = "Pulihkan Sekarang",
            isDestructive = true,
            icon = Icons.Default.Healing,
            onConfirm = {
                showSelfHealConfirm = false
                executeSelfHeal()
            },
            onDismiss = { showSelfHealConfirm = false }
        )
    }

    // ── Confirmation: Apply Decoder Mode & Restart Mediaserver ──────────────
    if (showApplyCodecConfirm) {
        LynxConfirmDialog(
            title = "Terapkan Profil Decoder?",
            message = "Profil decoder terpilih akan diterapkan dan layanan mediaserver akan dimuat ulang agar perubahan aktif. Pemutaran media atau rekaman aktif mungkin terhenti sejenak.",
            confirmLabel = "Terapkan & Muat Ulang",
            isDestructive = true,
            icon = Icons.Default.Videocam,
            onConfirm = {
                showApplyCodecConfirm = false
                mediaViewModel.apply()
            },
            onDismiss = { showApplyCodecConfirm = false }
        )
    }

    // ── Confirmation: Restore Media Properties to Stock ─────────────────────
    if (showMediaRestoreConfirm) {
        LynxConfirmDialog(
            title = "Kembalikan Setelan Media?",
            message = "Properti debug.stagefright.ccodec, media.stagefright.omx-codec, dan debug.egl.swapinterval akan dihapus serta layanan mediaserver akan dimulai ulang.",
            confirmLabel = "Kembalikan",
            isDestructive = true,
            icon = Icons.Default.Restore,
            onConfirm = {
                showMediaRestoreConfirm = false
                isRestoringStockMedia = true
                coroutineScope.launch {
                    withContext(Dispatchers.IO) {
                        Shell.cmd(
                            "resetprop -p --delete debug.stagefright.ccodec 2>/dev/null",
                            "resetprop -p --delete debug.egl.swapinterval 2>/dev/null",
                            "resetprop -p --delete media.stagefright.omx-codec 2>/dev/null",
                            "killall -9 mediaserver cameraserver media.swcodec 2>/dev/null"
                        ).exec()
                    }
                    delay(700L)
                    val restoredMsg = "Setelan media berhasil dikembalikan ke bawaan stok!"
                    mediaRestoreFeedback = restoredMsg
                    isRestoringStockMedia = false
                    refreshAll(forceViewModel = true)
                    snackbarHostState?.showSnackbar(localizeUiText(context, restoredMsg))
                }
            },
            onDismiss = { showMediaRestoreConfirm = false }
        )
    }

    // ── CODEC EXPLORER MODAL BOTTOM SHEET ─────────────────────────────
    if (showCodecExplorer) {
        CodecExplorerSheet(
            decoders = state.status.registeredDecoders,
            onDismiss = { showCodecExplorer = false }
        )
    }
}

@Composable
private fun CodecExplorerSheet(
    decoders: List<RegisteredDecoder>,
    onDismiss: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    var searchQuery by remember { mutableStateOf("") }
    var filterType by remember { mutableStateOf("ALL") }
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp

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

    LynxModalBottomSheet(
        title = "Daftar Decoder Terdaftar",
        subtitle = "${filtered.size} dari ${decoders.size} decoder aktif",
        onDismiss = onDismiss,
        scrollableBody = false
    ) {
        LynxSearchField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Cari codec (mis. avc, hevc, vp9, mtk)..."
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ALL" to "Semua", "HW" to "Hardware (HW)", "SW" to "Software (SW)").forEach { (tag, label) ->
                val selected = filterType == tag
                FilterChip(
                    selected = selected,
                    onClick = { filterType = tag },
                    label = {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = primary.copy(alpha = 0.14f),
                        selectedLabelColor = primary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        selectedBorderColor = primary,
                        borderColor = BorderSubtle
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        val distinctFiltered = remember(filtered) { filtered.distinctBy { it.name to it.mime } }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(0.8.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp, max = screenHeightDp * 0.55f)
        ) {
            if (distinctFiltered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Tidak ada decoder yang cocok dengan pencarian", color = TextSecondary, fontSize = 12.sp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(distinctFiltered, key = { "${it.name}\u0000${it.mime}" }) { dec ->
                        val isHardware = dec.kind == "hardware" || (dec.name.startsWith("OMX.") && !dec.name.startsWith("OMX.google."))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgElevated,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                ) {
                                    Text(
                                        dec.name,
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        dec.mime,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = BgSurfaceLowest,
                                    border = BorderStroke(0.8.dp, BorderSubtle)
                                ) {
                                    Text(
                                        if (isHardware) "HARDWARE" else "SOFTWARE",
                                        color = if (isHardware) primary else TextSecondary,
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
}

@Composable
private fun FormatPill(label: String, isHw: Boolean, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = BgElevated,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp)) {
            Text(
                text = label,
                color = if (isHw) primary else TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
