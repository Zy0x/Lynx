package com.noir.lynx.feature.media.ui

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxProgressCard
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxSkeletonList
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxSnackbar
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.media.MediaDecoderViewModel
import com.noir.lynx.feature.media.data.CodecFormatSummary
import com.noir.lynx.feature.media.data.MediaDecoderRepository
import com.noir.lynx.feature.media.data.RegisteredDecoder
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.noir.lynx.safety.LynxMediaSafeguardManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Suppress("DEPRECATION")
private fun readHdrSupportSummary(context: Context): String {
    return runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return "—"
        val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            display.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
        } else IntArray(0)
        if (types.isEmpty()) return "—"
        types.toList().mapNotNull {
            when (it) {
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                else -> null
            }
        }.distinct().joinToString(" · ").ifBlank { "—" }
    }.getOrDefault("—")
}

private fun humanizeMediaError(key: String?, en: Boolean): String {
    fun L(id: String, eng: String) = if (en) eng else id
    return when (key?.trim()) {
        "invalid_mode" -> L("Mode decoder yang dipilih tidak dikenali.", "The selected decoder mode is not recognized.")
        "native_unavailable" -> L("Layanan kontrol media belum tersedia di perangkat ini.", "Media control service is not available on this device.")
        "status_unavailable" -> L("Status layanan media belum dapat dibaca.", "Media service status could not be read.")
        "apply_failed" -> L("Gagal menerapkan mode decoder. Coba lagi sebentar.", "Failed to apply decoder mode. Please try again.")
        else -> L("Terjadi kendala saat mengatur layanan media.", "Could not update media service settings.")
    }
}

/**
 * MediaCodecSubscreen — Redesigned M3 dark/light aware Video Acceleration & Codec lab.
 * Uses algorithmic C2/OMX stack detection with zero hardcoded device/vendor assumptions,
 * safe decoder backup/restore, and full-screen Codec Catalog overlay.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCodecSubscreen(
    onBack: () -> Unit,
    mediaViewModel: MediaDecoderViewModel = viewModel()
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = LocalLynxSnackbar.current
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id

    var isHealing by remember { mutableStateOf(false) }
    var healStageIndex by remember { mutableStateOf(0) }
    var healStageLabel by remember { mutableStateOf("") }
    var ccodecProp by remember { mutableStateOf<String?>(null) }
    var swapIntervalProp by remember { mutableStateOf<String?>(null) }
    val isSafeguardActive by LynxMediaSafeguardManager.isSafeguardEngaged.collectAsState()
    val protectedApp by LynxMediaSafeguardManager.activeProtectedPackage.collectAsState()

    val protectedAppLabel = remember(protectedApp, context) {
        val pkg = protectedApp?.trim().orEmpty()
        if (pkg.isEmpty()) null else runCatching {
            val pm = context.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    var showCodecExplorer by rememberSaveable { mutableStateOf(false) }
    var explorerInitialQuery by rememberSaveable { mutableStateOf("") }
    var showGuideSheet by remember { mutableStateOf(false) }
    var showSelfHealConfirm by remember { mutableStateOf(false) }
    var showApplyCodecConfirm by remember { mutableStateOf(false) }
    var showMediaRestoreConfirm by remember { mutableStateOf(false) }
    var isRestoringStockMedia by remember { mutableStateOf(false) }
    var restoreStageIndex by remember { mutableStateOf(0) }
    var restoreStageLabel by remember { mutableStateOf("") }
    var isPullRefreshing by remember { mutableStateOf(false) }

    val state by mediaViewModel.state.collectAsState()
    val hdrSummary = remember(context) { readHdrSupportSummary(context) }
    val stateCcodec = state.status.properties["debug.stagefright.ccodec"]
    val effectiveCcodec = stateCcodec?.takeIf { it.isNotBlank() } ?: ccodecProp.orEmpty()

    val plan = remember(state.status.registeredDecoders) {
        MediaDecoderRepository.computeCodecPlan(state.status.registeredDecoders)
    }

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    fun refreshPropsAsync() {
        scope.launch(Dispatchers.IO) {
            val out = Shell.cmd(
                "echo \"CC:\$(getprop debug.stagefright.ccodec 2>/dev/null)\"; " +
                    "echo \"SW:\$(getprop debug.egl.swapinterval 2>/dev/null)\""
            ).exec().out
            var cc = ""
            var sw = ""
            for (line in out) {
                when {
                    line.startsWith("CC:") -> cc = line.removePrefix("CC:").trim()
                    line.startsWith("SW:") -> sw = line.removePrefix("SW:").trim()
                }
            }
            withContext(Dispatchers.Main) {
                ccodecProp = cc
                swapIntervalProp = sw
            }
        }
    }

    fun refreshAll(forceViewModel: Boolean = true) {
        mediaViewModel.refresh(force = forceViewModel)
        refreshPropsAsync()
    }

    fun executeSelfHeal() {
        if (isHealing) return
        isHealing = true
        healStageIndex = 1
        healStageLabel = L("Menyimpan cadangan…", "Saving backup…")
        scope.launch {
            val alive = withContext(Dispatchers.IO) {
                // Save original decoder property once before recovery
                MediaDecoderRepository.backupOriginalCcodecIfNeeded(context)
                withContext(Dispatchers.Main) {
                    healStageIndex = 2
                    healStageLabel = L("Memulai ulang layanan…", "Restarting services…")
                }
                Shell.cmd(
                    "resetprop -d debug.stagefright.omx_default_rank 2>/dev/null || true",
                    "resetprop -d debug.stagefright.omx_default_rank.sw-other 2>/dev/null || true",
                    "setprop media.stagefright.thumbnail.prefer_hw_codecs true 2>/dev/null || true",
                    "setprop debug.egl.swapinterval 1 2>/dev/null || true",
                    "killall -9 android.hardware.media.c2@1.0-service android.hardware.media.c2@1.1-service android.hardware.media.c2@1.2-service mediaserver cameraserver media.swcodec 2>/dev/null || true"
                ).exec()
                withContext(Dispatchers.Main) {
                    healStageIndex = 3
                    healStageLabel = L("Memeriksa status…", "Checking status…")
                }
                delay(900L)
                val check = Shell.cmd("pidof mediaserver media.swcodec 2>/dev/null").exec().out.joinToString(" ").trim()
                check.isNotBlank()
            }
            refreshAll(forceViewModel = true)
            isHealing = false
            healStageIndex = 0
            healStageLabel = ""
            val msg = if (alive) {
                L("Layanan media pulih dan aktif kembali.", "Media services recovered and active.")
            } else {
                L("Restart selesai. Uji putar video untuk memastikan layanan aktif.", "Restart sent. Test video playback to confirm status.")
            }
            snackbarHostState?.showSnackbar(msg)
        }
    }

    fun executeRestoreDefaults() {
        if (isRestoringStockMedia) return
        isRestoringStockMedia = true
        restoreStageIndex = 1
        restoreStageLabel = L("Menyimpan cadangan…", "Saving backup…")
        scope.launch {
            withContext(Dispatchers.IO) {
                val orig = MediaDecoderRepository.getSavedOriginalCcodec(context)
                withContext(Dispatchers.Main) {
                    restoreStageIndex = 2
                    restoreStageLabel = L("Memulai ulang layanan…", "Restarting services…")
                }
                val ccodecCmd = when {
                    orig == null || orig.isBlank() -> "resetprop -p --delete debug.stagefright.ccodec 2>/dev/null || true"
                    else -> "setprop debug.stagefright.ccodec ${ShellEscape.quote(orig)} 2>/dev/null || true"
                }
                Shell.cmd(
                    ccodecCmd,
                    "resetprop -p --delete debug.stagefright.omx_default_rank 2>/dev/null || true",
                    "resetprop -p --delete debug.stagefright.omx_default_rank.sw-other 2>/dev/null || true",
                    "resetprop -p --delete media.stagefright.thumbnail.prefer_hw_codecs 2>/dev/null || true",
                    "resetprop -p --delete debug.egl.swapinterval 2>/dev/null || true",
                    "resetprop -p --delete media.stagefright.omx-codec 2>/dev/null || true",
                    "killall -9 mediaserver cameraserver media.swcodec 2>/dev/null || true"
                ).exec()
                if (state.status.available) {
                    MediaDecoderRepository.apply("system", false)
                }
                withContext(Dispatchers.Main) {
                    restoreStageIndex = 3
                    restoreStageLabel = L("Memeriksa status…", "Checking status…")
                }
                delay(800L)
            }
            isRestoringStockMedia = false
            restoreStageIndex = 0
            restoreStageLabel = ""
            refreshAll(forceViewModel = true)
            snackbarHostState?.showSnackbar(
                L("Setelan video & codec kembali ke bawaan perangkat.", "Video & codec settings restored to device defaults.")
            )
        }
    }

    // ViewModel.init already performs the initial status read; only probe display props here.
    LaunchedEffect(Unit) { refreshPropsAsync() }
    LaunchedEffect(state.applied) {
        if (state.applied) {
            mediaViewModel.consumeApplied()
            snackbarHostState?.showSnackbar(
                L("Mode decoder diterapkan. Uji putar video untuk memastikan kestabilan.", "Decoder mode applied. Test video playback to confirm stability.")
            )
        }
    }

    val modes = remember(en) {
        listOf(
            Triple("system", L("Bawaan sistem", "System default"), L("Gunakan pengaturan decoder standar perangkat.", "Use device default decoder ranking.")),
            Triple("prefer_hardware", L("Prioritas hardware", "Prefer hardware"), L("Utamakan decoder HW sambil mempertahankan Codec2.", "Prefer HW decoders while keeping Codec2 active.")),
            Triple("omx_compat", L("Kompatibilitas OMX", "OMX compatibility"), L("Utamakan OMX; hanya cocok bila C2 tidak memiliki HW.", "Prefer OMX; best only when C2 lacks HW support.")),
            Triple("prefer_software", L("Fallback software", "Software fallback"), L("Pakai CPU bila driver hardware mengalami artefak.", "Use CPU decoding if hardware drivers glitch."))
        )
    }

    val hasCatalog = state.status.registeredDecoders.isNotEmpty()
    val isInitialLoading = state.isLoading && !hasCatalog
    val anyBusy = state.busy || isHealing || isRestoringStockMedia
    val hasActiveModal = showGuideSheet ||
        showSelfHealConfirm ||
        showApplyCodecConfirm ||
        showMediaRestoreConfirm ||
        showCodecExplorer
    val pullRefreshEnabled = (!anyBusy || isPullRefreshing) && !hasActiveModal

    fun triggerPullRefresh() {
        if (isPullRefreshing || anyBusy) return
        isPullRefreshing = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    refreshAll(forceViewModel = true)
                    delay(120L)
                    while (mediaViewModel.state.value.busy) {
                        delay(80L)
                    }
                }
            } finally {
                isPullRefreshing = false
            }
        }
    }
    val statusBadge = when {
        isInitialLoading -> L("Memeriksa…", "Checking…") to cs.primary
        state.status.pendingRestart -> L("Menunggu restart", "Pending restart") to sem.warn
        plan.stackKind == "hybrid_mixed" -> (if (en) plan.stackLabelEn else plan.stackLabelId) to sem.warn
        plan.stackKind == "hybrid_dual" -> (if (en) plan.stackLabelEn else plan.stackLabelId) to cs.primary
        state.status.sessionPropertyVerified -> (if (en) plan.stackLabelEn else plan.stackLabelId) to sem.safe
        else -> (if (en) plan.stackLabelEn else plan.stackLabelId) to cs.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Video & codec", "Video & codecs"),
            subtitle = L("Akselerasi decoder & info format", "Decoder acceleration & formats"),
            onBack = onBack,
            backContentDescription = L("Kembali ke Alat", "Back to Tools"),
            categoryIcon = Icons.Rounded.Movie,
            categoryAccent = cs.primary,
            containerColor = if (isDark) cs.background else cs.surfaceContainerHigh,
            showDivider = isScrolled,
            actions = {
                IconButton(
                    onClick = { refreshAll(true) },
                    enabled = !anyBusy,
                    modifier = Modifier.size(48.dp)
                ) {
                    val rot = if (state.isLoading || state.isRefreshing) {
                        val inf = rememberInfiniteTransition(label = "media_refresh_spin")
                        inf.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 900, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "media_refresh_angle"
                        ).value
                    } else 0f
                    Icon(
                        Icons.Rounded.Refresh,
                        L("Segarkan", "Refresh"),
                        tint = if (state.isLoading || state.isRefreshing) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = rot }
                    )
                }
                IconButton(onClick = { showGuideSheet = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, L("Panduan", "Guide"), tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        )
        LynxIndeterminateStrip(visible = anyBusy)

        LynxPullToRefreshBox(
            isRefreshing = isPullRefreshing,
            onRefresh = { triggerPullRefresh() },
            enabled = pullRefreshEnabled,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
            // 1. Device Video Engine & Dynamic Format Matrix
            item(key = "engine_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = L("Mesin video perangkat", "Device video engine"),
                                    color = cs.onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = when {
                                        isInitialLoading -> L("Memeriksa codec perangkat…", "Checking device codecs…")
                                        hasCatalog -> "${plan.hwCount} HW · ${plan.swCount} SW · ${plan.encoderCount} encoder"
                                        else -> L("Daftar codec belum terbaca", "Codec catalog unavailable")
                                    },
                                    color = cs.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = statusBadge.second.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = statusBadge.first,
                                    color = statusBadge.second,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // 2x2 tappable dynamic format matrix (skeleton while loading)
                        if (isInitialLoading) {
                            CodecFormatSkeletonGrid()
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                plan.formats.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { fmt ->
                                            CodecFormatTile(
                                                summary = fmt,
                                                modifier = Modifier.weight(1f),
                                                onClick = {
                                                    explorerInitialQuery = fmt.queryToken
                                                    showCodecExplorer = true
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f), thickness = 0.6.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(L("Dukungan HDR", "HDR support"), color = cs.onSurfaceVariant, fontSize = 12.sp)
                            Text(hdrSummary, color = cs.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 2. Dynamic Algorithmic Recommendation Banner
            if (plan.adviceTitleId.isNotBlank()) {
                item(key = "advice_banner") {
                    Spacer(Modifier.height(10.dp))
                    val bannerColor = if (plan.stackKind == "hybrid_mixed") sem.warn else cs.primary
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = bannerColor.copy(alpha = if (isDark) 0.12f else 0.09f),
                        border = BorderStroke(0.8.dp, bannerColor.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (plan.stackKind == "hybrid_mixed") Icons.Rounded.WarningAmber else Icons.Rounded.Info,
                                contentDescription = null,
                                tint = bannerColor,
                                modifier = Modifier.size(18.dp).padding(top = 1.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (en) plan.adviceTitleEn else plan.adviceTitleId,
                                    color = bannerColor,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (en) plan.adviceBodyEn else plan.adviceBodyId,
                                    color = cs.onSurface,
                                    fontSize = 11.8.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            }

            // 3. Decoder Mode Card
            item(key = "grp_mode") {
                SettingsGroupLabel(L("Mode decoder", "Decoder mode"))
                val isDefaultMode = state.selectedMode == "system"
                SettingsGroupCard {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        modes.forEach { (modeId, title, desc) ->
                            val isSelected = state.selectedMode == modeId
                            val isSupported = modeId in state.status.supportedModes
                            val isRec = plan.recommendedMode == modeId
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) cs.primaryContainer.copy(alpha = if (isDark) 0.42f else 0.58f) else Color.Transparent,
                                border = if (isSelected) BorderStroke(1.dp, cs.primary.copy(alpha = 0.72f)) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .alpha(if (isSupported || !state.status.available) 1f else 0.45f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .selectable(
                                        selected = isSelected,
                                        enabled = isSupported && !state.busy,
                                        role = Role.RadioButton,
                                        onClick = { mediaViewModel.select(modeId) }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) cs.primary.copy(alpha = 0.16f) else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Transparent,
                                            border = BorderStroke(1.8.dp, if (isSelected) cs.primary else cs.outline),
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            if (isSelected) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(cs.primary)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = title,
                                                color = cs.onSurface,
                                                fontSize = 13.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isRec) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = sem.safe.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = L("Disarankan", "Recommended"),
                                                        color = sem.safe,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = desc,
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.5.sp,
                                            lineHeight = 15.5.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(
                            color = cs.outlineVariant.copy(alpha = 0.35f),
                            thickness = 0.6.dp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )

                        Box(modifier = Modifier.alpha(if (isDefaultMode) 0.52f else 1f)) {
                            LynxSwitch(
                                label = L("Terapkan saat boot", "Apply on boot"),
                                subLabel = if (isDefaultMode) {
                                    L("Tidak diperlukan pada bawaan sistem", "Not needed for system default")
                                } else {
                                    L("Aktif otomatis tiap perangkat menyala", "Applied automatically on startup")
                                },
                                checked = state.applyOnBoot && !isDefaultMode,
                                enabled = !isDefaultMode && !state.busy,
                                onCheckedChange = { mediaViewModel.setBoot(it) },
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }

                        Button(
                            onClick = { showApplyCodecConfirm = true },
                            enabled = state.status.available && !anyBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .heightIn(min = 48.dp)
                        ) {
                            when {
                                state.isApplying -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = cs.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(L("Menerapkan…", "Applying…"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                state.isLoading || state.isRefreshing -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = cs.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(L("Memuat…", "Loading…"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                else -> {
                                    Text(L("Terapkan & muat ulang media", "Apply & restart media"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        if (!state.isLoading && !state.status.available) {
                            val reasonMsg = humanizeMediaError(state.unavailableReason ?: state.readError, en)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = sem.warn.copy(alpha = if (isDark) 0.14f else 0.10f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp)
                            ) {
                                Text(
                                    text = reasonMsg,
                                    color = sem.warn,
                                    fontSize = 11.4.sp,
                                    lineHeight = 15.5.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            state.applyError?.let { errKey ->
                item(key = "apply_err") {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = sem.warn.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = humanizeMediaError(errKey, en),
                            color = sem.warn,
                            fontSize = 11.8.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            // 4. Services & Safeguard
            item(key = "grp_services") {
                SettingsGroupLabel(L("Layanan & perlindungan", "Services & protection"))
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = L("Perlindungan pemutar video", "Video player safeguard"),
                                color = cs.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (isSafeguardActive) sem.safe.copy(alpha = 0.14f) else settingsControlTrackColor()
                            ) {
                                Text(
                                    text = if (isSafeguardActive) {
                                        protectedAppLabel?.let { L("Aktif ($it)", "Active ($it)") } ?: L("Aktif", "Active")
                                    } else L("Mati", "Off"),
                                    color = if (isSafeguardActive) sem.safe else cs.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val stackText = when {
                                isInitialLoading -> L("Memeriksa…", "Checking…")
                                effectiveCcodec == "0" -> "OMX"
                                plan.stackKind.startsWith("hybrid") -> "C2 + OMX"
                                else -> "Codec2"
                            }
                            val vsyncText = when (swapIntervalProp) {
                                null -> L("Memeriksa…", "Checking…")
                                "0" -> L("Nonaktif", "Off")
                                "1" -> L("Aktif", "On")
                                else -> L("Bawaan", "Default")
                            }
                            val vsyncColor = when (swapIntervalProp) {
                                null -> cs.onSurfaceVariant
                                "0" -> sem.warn
                                "1" -> sem.safe
                                else -> cs.onSurfaceVariant
                            }
                            CodecMiniTile(
                                label = L("Stack sesi", "Session stack"),
                                value = stackText,
                                valueColor = when {
                                    isInitialLoading -> cs.onSurfaceVariant
                                    effectiveCcodec == "0" -> sem.warn
                                    else -> cs.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CodecMiniTile(
                                label = L("Sinkron layar", "VSync sync"),
                                value = vsyncText,
                                valueColor = vsyncColor,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (isHealing) {
                            val healProgress = when (healStageIndex) {
                                1 -> 0.25f
                                2 -> 0.65f
                                3 -> 0.92f
                                else -> 0.15f
                            }
                            LynxProgressCard(
                                title = L("Memulihkan layanan media", "Recovering media services"),
                                subtitle = healStageLabel,
                                progress = healProgress,
                                accentColor = cs.primary
                            )
                        }

                        FilledTonalButton(
                            onClick = { if (!isHealing) showSelfHealConfirm = true },
                            enabled = !isHealing && !isRestoringStockMedia,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            if (isHealing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Healing, null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isHealing) L("Memulihkan layanan…", "Recovering services…") else L("Pulihkan layanan media", "Recover media services"),
                                fontSize = 12.8.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 5. Codec Catalog Entry Row
            item(key = "catalog_entry") {
                Spacer(Modifier.height(10.dp))
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .clickable {
                                explorerInitialQuery = ""
                                showCodecExplorer = true
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isInitialLoading) {
                                    L("Daftar codec", "Codec catalog")
                                } else {
                                    L("Daftar codec (${state.status.registeredDecoders.size})", "Codec catalog (${state.status.registeredDecoders.size})")
                                },
                                color = cs.onSurface,
                                fontSize = 13.8.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = L("Decoder, encoder, API (C2/OMX) & resolusi", "Decoders, encoders, API (C2/OMX) & limits"),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.6.sp
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // 6. Recovery Card
            item(key = "grp_recovery") {
                SettingsGroupLabel(L("Pemulihan", "Recovery"))
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = L(
                                "Pengaturan decoder asli perangkat disimpan sebelum diubah dan dipulihkan saat reset.",
                                "Original device decoder settings are saved before changes and restored on reset."
                            ),
                            color = cs.onSurfaceVariant,
                            fontSize = 11.8.sp,
                            lineHeight = 16.sp
                        )
                        if (isRestoringStockMedia) {
                            val restoreProgress = when (restoreStageIndex) {
                                1 -> 0.25f
                                2 -> 0.65f
                                3 -> 0.92f
                                else -> 0.15f
                            }
                            LynxProgressCard(
                                title = L("Mengembalikan setelan bawaan", "Restoring device defaults"),
                                subtitle = restoreStageLabel,
                                progress = restoreProgress,
                                accentColor = cs.error
                            )
                        }
                        OutlinedButton(
                            onClick = { if (!isRestoringStockMedia) showMediaRestoreConfirm = true },
                            enabled = !isRestoringStockMedia && !isHealing,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, cs.error.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            if (isRestoringStockMedia) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = cs.error)
                                Spacer(Modifier.width(8.dp))
                                Text(L("Mengembalikan…", "Restoring…"), fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(L("Kembalikan ke bawaan", "Restore defaults"), fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(28.dp).navigationBarsPadding())
            }
        }
        }
    }

    if (showGuideSheet) {
        LynxModalBottomSheet(
            title = L("Panduan codec", "Codec guide"),
            onDismiss = { showGuideSheet = false }
        ) {
            Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GuideBlock(
                        title = L("Codec2 vs OpenMAX (OMX)", "Codec2 vs OpenMAX (OMX)"),
                        body = L("Codec2 adalah standar Android modern. OMX dipakai chipset atau ROM lama. Di stack campuran, Prioritas hardware menjaga keduanya tetap optimal.", "Codec2 is the modern Android stack. OMX is used on older chipsets or ported ROMs. On mixed stacks, Prefer hardware keeps both working well.")
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f), thickness = 0.6.dp)
                    GuideBlock(
                        title = L("Kapan perlu pulihkan media", "When to recover media"),
                        body = L("Gunakan bila video macet, layar hitam dengan suara berjalan, atau kamera gagal terbuka.", "Use if playback stalls, shows a black screen, or the camera fails to open.")
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(
                onClick = { showGuideSheet = false },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(L("Mengerti", "Got it"))
            }
        }
    }

    if (showSelfHealConfirm) {
        LynxConfirmDialog(
            title = L("Pulihkan layanan media?", "Recover media services?"),
            message = L(
                "Layanan video, audio, dan kamera sistem akan dimulai ulang lalu diperiksa kembali. Pemutaran yang sedang berjalan akan terhenti sementara.",
                "System video, audio, and camera services will restart and be verified. Active playback or camera may pause briefly."
            ),
            confirmLabel = L("Pulihkan", "Recover"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.Healing,
            onConfirm = {
                showSelfHealConfirm = false
                executeSelfHeal()
            },
            onDismiss = { showSelfHealConfirm = false }
        )
    }

    if (showApplyCodecConfirm) {
        val warnOmxHybrid = state.selectedMode == "omx_compat" && plan.stackKind.startsWith("hybrid")
        LynxConfirmDialog(
            title = L("Terapkan mode decoder?", "Apply decoder mode?"),
            message = buildString {
                append(L("Layanan media akan dimuat ulang. Pemutaran video atau kamera aktif akan terhenti sejenak.", "Media services will restart. Active playback or camera may pause briefly."))
                if (warnOmxHybrid) {
                    append("\n\n")
                    append(L("Peringatan: perangkat ini memiliki Codec2 HW. Memaksa OMX dapat menonaktifkan decoder C2 yang sudah sehat.", "Warning: this device has Codec2 HW. Forcing OMX may disable working C2 decoders."))
                }
            },
            confirmLabel = L("Terapkan", "Apply"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = warnOmxHybrid,
            icon = Icons.Rounded.Movie,
            onConfirm = {
                showApplyCodecConfirm = false
                mediaViewModel.apply(context)
            },
            onDismiss = { showApplyCodecConfirm = false }
        )
    }

    if (showMediaRestoreConfirm) {
        LynxConfirmDialog(
            title = L("Kembalikan setelan media?", "Restore media defaults?"),
            message = L(
                "Mode boot direset, pengaturan decoder dan sinkronisasi layar dikembalikan ke bawaan perangkat, lalu layanan media dimulai ulang.",
                "Resets boot mode, restores decoder and display-sync settings to device defaults, and restarts media services."
            ),
            confirmLabel = L("Kembalikan", "Restore"),
            dismissLabel = L("Batal", "Cancel"),
            isDestructive = true,
            icon = Icons.Rounded.RestartAlt,
            onConfirm = {
                showMediaRestoreConfirm = false
                executeRestoreDefaults()
            },
            onDismiss = { showMediaRestoreConfirm = false }
        )
    }

    if (showCodecExplorer) {
        CodecCatalogOverlay(
            initialCatalog = state.status.registeredDecoders,
            initialQuery = explorerInitialQuery,
            isParentBusy = state.isApplying || isHealing || isRestoringStockMedia,
            en = en,
            onDismiss = { showCodecExplorer = false }
        )
    }
}

@Composable
private fun CodecFormatTile(
    summary: CodecFormatSummary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val badgeColor = when {
        !summary.isHw -> cs.onSurfaceVariant
        summary.hasC2Hw && summary.hasOmxHw -> cs.primary
        summary.hasOmxHw && !summary.hasC2Hw -> sem.warn
        else -> sem.safe
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = settingsControlTrackColor(),
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(summary.label, color = cs.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Text(summary.pathBadge, color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            if (summary.detail.isNotBlank()) {
                Text(summary.detail, color = cs.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CodecMiniTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = settingsControlTrackColor(),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 11.sp)
            Text(value, color = valueColor, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun GuideBlock(title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun CodecFormatSkeletonGrid() {
    val cs = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "codec_fmt_skel")
    val pulse by transition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "codec_fmt_skel_alpha"
    )
    val bone = cs.surfaceContainerHighest
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(2) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = settingsControlTrackColor(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 11.dp, vertical = 10.dp)
                                .alpha(pulse),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(46.dp)
                                        .height(12.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(bone)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(42.dp)
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(bone.copy(alpha = 0.78f))
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height(9.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(bone.copy(alpha = 0.65f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodecCatalogOverlay(
    initialCatalog: List<RegisteredDecoder>,
    initialQuery: String,
    isParentBusy: Boolean,
    en: Boolean,
    onDismiss: () -> Unit
) {
    fun L(id: String, eng: String) = if (en) eng else id
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val scope = rememberCoroutineScope()

    var catalog by remember(initialCatalog) { mutableStateOf(initialCatalog) }
    var isLoadingFull by remember { mutableStateOf(true) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    var searchQuery by remember(initialQuery) { mutableStateOf(initialQuery) }
    var roleIdx by rememberSaveable { mutableStateOf(0) } // 0 = Decoder, 1 = Encoder
    var hwFilter by rememberSaveable { mutableStateOf("ALL") }
    var apiFilter by rememberSaveable { mutableStateOf("ALL") }

    // Enrich lazily with encoders & max resolution/fps when user opens explorer
    LaunchedEffect(Unit) {
        isLoadingFull = true
        try {
            val full = MediaDecoderRepository.readFullCodecCatalog()
            if (full.isNotEmpty()) catalog = full
        } finally {
            isLoadingFull = false
        }
    }

    fun triggerCatalogRefresh() {
        if (isPullRefreshing || isLoadingFull || isParentBusy) return
        isPullRefreshing = true
        isLoadingFull = true
        scope.launch {
            try {
                withTimeoutOrNull(4500L) {
                    val full = MediaDecoderRepository.readFullCodecCatalog()
                    if (full.isNotEmpty()) catalog = full
                }
            } finally {
                isLoadingFull = false
                isPullRefreshing = false
            }
        }
    }

    val byRole = remember(catalog, roleIdx) {
        catalog.filter { if (roleIdx == 0) !it.isEncoder else it.isEncoder }
    }
    val decCount = remember(catalog) { catalog.count { !it.isEncoder } }
    val encCount = remember(catalog) { catalog.count { it.isEncoder } }

    val filtered = remember(byRole, searchQuery, hwFilter, apiFilter) {
        val q = searchQuery.trim()
        byRole.filter { dec ->
            val matchQ = q.isEmpty() || dec.name.contains(q, ignoreCase = true) || dec.mime.contains(q, ignoreCase = true)
            val matchHw = when (hwFilter) {
                "HW" -> dec.isHardware
                "SW" -> !dec.isHardware
                else -> true
            }
            val matchApi = apiFilter == "ALL" || dec.api == apiFilter
            matchQ && matchHw && matchApi
        }.distinctBy { Triple(it.name, it.mime, it.isEncoder) }
    }

    val showSkeleton = isLoadingFull && catalog.isEmpty()

    LynxFullScreenOverlay(
        title = L("Daftar codec", "Codec catalog"),
        subtitle = if (showSkeleton) {
            L("Memuat daftar codec…", "Loading codec catalog…")
        } else {
            L("${filtered.size} dari ${byRole.size} entri", "${filtered.size} of ${byRole.size} entries")
        },
        onDismiss = onDismiss,
        scrollableBody = false
    ) {
        LynxSegmentedTabRow(
            tabs = listOf(
                LynxTabItem(if (showSkeleton) "Decoder" else "Decoder ($decCount)"),
                LynxTabItem(if (showSkeleton) "Encoder" else "Encoder ($encCount)")
            ),
            selectedIndex = roleIdx,
            onSelect = { roleIdx = it }
        )
        LynxIndeterminateStrip(visible = isLoadingFull)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LynxSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = L("Cari codec (avc, hevc, vp9, av1)…", "Search codec (avc, hevc, vp9, av1)…"),
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .guardParentPagerSwipe()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL" to L("Semua", "All"), "HW" to "HW", "SW" to "SW").forEach { (k, lbl) ->
                    CompactCodecFilterChip(lbl, selected = hwFilter == k) { hwFilter = k }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .guardParentPagerSwipe()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ALL" to L("Semua API", "All APIs"),
                    "C2" to "Codec2 (C2)",
                    "OMX" to "OpenMAX (OMX)"
                ).forEach { (k, lbl) ->
                    CompactCodecFilterChip(lbl, selected = apiFilter == k) { apiFilter = k }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (showSkeleton) {
            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                LynxSkeletonList(rowCount = 6, showIcon = false)
            }
        } else {
            LynxPullToRefreshBox(
                isRefreshing = isPullRefreshing,
                onRefresh = { triggerCatalogRefresh() },
                enabled = (!isLoadingFull || isPullRefreshing) && !isParentBusy,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(L("Tidak ada codec yang cocok.", "No matching codecs."), color = cs.onSurfaceVariant, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(filtered, key = { "${it.name}\u0000${it.mime}\u0000${it.isEncoder}" }) { dec ->
                            val badgeLabel = "${dec.api} · ${if (dec.isHardware) "HW" else "SW"}"
                            val badgeColor = when {
                                !dec.isHardware -> cs.onSurfaceVariant
                                dec.api == "OMX" -> sem.warn
                                else -> cs.primary
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = settingsSheetCardColor(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dec.name,
                                            color = cs.onSurface,
                                            fontSize = 11.8.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (dec.maxSummary.isNotBlank()) "${dec.mime} · ${dec.maxSummary}" else dec.mime,
                                            color = cs.onSurfaceVariant,
                                            fontSize = 10.8.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = if (dec.isHardware) badgeColor.copy(alpha = 0.14f) else settingsControlTrackColor()
                                    ) {
                                        Text(
                                            text = badgeLabel,
                                            color = badgeColor,
                                            fontSize = 10.2.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
private fun CompactCodecFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) cs.primaryContainer else settingsSheetCardColor(),
        border = if (selected) BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f)) else null,
        modifier = Modifier.heightIn(min = 38.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
            Text(
                text = label,
                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                fontSize = 11.8.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
