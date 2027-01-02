package com.noir.lynx.feature.hud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.addins.HudFocusSession
import com.noir.lynx.feature.hud.addins.HudGameConsole
import com.noir.lynx.feature.hud.addins.MagicPointCodec
import com.noir.lynx.feature.hud.combo.ExecutionMode
import com.noir.lynx.feature.hud.combo.MacroComboCodec
import com.noir.lynx.feature.hud.combo.TouchShareParser
import com.noir.lynx.feature.hud.data.*
import com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine
import com.noir.lynx.feature.hud.touch.ZoneTouchHardwareState
import com.noir.lynx.feature.hud.touch.ZoneTouchProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

// ============================================================
// SHARED DETAIL CARD PRIMITIVES
// ============================================================

@Composable
private fun AddonDetailHeroCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusLabel: String,
    active: Boolean,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            if (active) 1.dp else 0.8.dp,
            if (active) colorScheme.primary.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (active) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = if (active) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = subtitle,
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.5.sp
                        )
                    }
                }
                if (checked != null && onCheckedChange != null) {
                    Switch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (active) semantic.safe.copy(alpha = 0.14f) else colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    0.7.dp,
                    if (active) semantic.safe.copy(alpha = 0.4f) else colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (active) semantic.safe else colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                    Text(
                        text = statusLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) semantic.safe else colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AddonToggleOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 14.5.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.heightIn(min = 48.dp)
        )
    }
}

// ============================================================
// EXCLUSIVE DETAIL 3: SMART COMBO & MACRO
// ============================================================

@Composable
internal fun ComboAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    ComboPerGameScreen(prefs = prefs, store = store, context = context)
}

// ============================================================
// EXCLUSIVE DETAIL 4: ZONE TOUCH & LIVE SAMPLING CANVAS
// ============================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZoneTouchAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hwState by remember { mutableStateOf(ZoneTouchHardwareState()) }
    var liveTestActive by remember { mutableStateOf(false) }
    var liveTestBusy by remember { mutableStateOf(false) }
    var pendingReapplyProfile by remember { mutableStateOf<Pair<ZoneTouchProfile, Boolean>?>(null) }
    var sample by remember { mutableStateOf(HudTouchSample()) }
    var resetToken by remember { mutableIntStateOf(0) }
    var showFullscreenPad by rememberSaveable { mutableStateOf(false) }

    val effectiveSampling = prefs.touchEsportsEnabled && prefs.touchSamplingBoost
    val currentProfile = remember(
        prefs.touchTapBoostLevel,
        prefs.touchSwipeGain,
        prefs.touchMicroAccuracy,
        prefs.touchEdgeGuardPx
    ) {
        ZoneTouchProfile(
            tapBoostLevel = prefs.touchTapBoostLevel,
            swipeGainLevel = prefs.touchSwipeGain,
            microAccuracyLevel = prefs.touchMicroAccuracy,
            edgeGuardPx = prefs.touchEdgeGuardPx
        )
    }

    LaunchedEffect(Unit) {
        hwState = runCatching { ZoneTouchHardwareEngine.probe(context) }.getOrDefault(ZoneTouchHardwareState(probed = true))
    }

    DisposableEffect(hostView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hostView.requestUnbufferedDispatch(InputDevice.SOURCE_TOUCHSCREEN)
        }
        onDispose { }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if ((event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) && liveTestActive) {
                liveTestActive = false
                CoroutineScope(Dispatchers.IO).launch { ZoneTouchHardwareEngine.restore(context) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (liveTestActive) {
                CoroutineScope(Dispatchers.IO).launch { ZoneTouchHardwareEngine.restore(context) }
            }
        }
    }

    fun applyLiveTest(
        enable: Boolean,
        profileOverride: ZoneTouchProfile = currentProfile,
        samplingOverride: Boolean = prefs.touchSamplingBoost,
        autoMaxHzOverride: Boolean = prefs.touchAutoMaxHz
    ) {
        if (liveTestBusy) return
        liveTestBusy = true
        scope.launch {
            val next = if (enable) {
                liveTestActive = true
                ZoneTouchHardwareEngine.apply(
                    esports = true,
                    sampling = samplingOverride,
                    profile = profileOverride,
                    context = context,
                    autoMaxHz = autoMaxHzOverride
                )
            } else {
                liveTestActive = false
                ZoneTouchHardwareEngine.restore(context)
            }
            hwState = next
            liveTestBusy = false
            val msg = if (enable) {
                if (next.lastApplyOk == true) {
                    "Uji aktif · ${next.changedNodeCount} diubah, ${next.alreadyActiveCount} bawaan ROM"
                } else {
                    "Gagal mengaktifkan (periksa akses root)"
                }
            } else {
                "Mode Uji Langsung selesai · Parameter dipulihkan"
            }
            if (enable && next.lastApplyOk != true) {
                liveTestActive = false
            }
            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, msg), Toast.LENGTH_SHORT).show()
        }
    }

    fun reapplyIfTesting(
        nextProfile: ZoneTouchProfile,
        autoMaxHzOverride: Boolean = prefs.touchAutoMaxHz
    ) {
        if (!liveTestActive) return
        pendingReapplyProfile = nextProfile to autoMaxHzOverride
        if (liveTestBusy) return
        scope.launch {
            liveTestBusy = true
            try {
                while (pendingReapplyProfile != null && liveTestActive) {
                    val (target, targetMaxHz) = pendingReapplyProfile ?: break
                    pendingReapplyProfile = null
                    hwState = ZoneTouchHardwareEngine.apply(
                        esports = true,
                        sampling = prefs.touchSamplingBoost,
                        profile = target,
                        context = context,
                        autoMaxHz = targetMaxHz
                    )
                }
            } finally {
                pendingReapplyProfile = null
                liveTestBusy = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.Gamepad,
            title = "Zona Sentuh & Respons",
            subtitle = "Atur Sensitivitas Ketuk, Sensitivitas Geser, dan Akurasi Kontrol Mikro layaknya Game Booster — hanya memakai kontrol yang benar-benar didukung perangkat Anda.",
            statusLabel = when {
                liveTestActive -> "Uji Aktif · ${hwState.changedNodeCount} diubah · ${hwState.alreadyActiveCount} bawaan"
                !prefs.touchEsportsEnabled -> "Nonaktif · Mode bawaan OEM"
                hwState.probed && !hwState.hasRoot -> "Butuh Akses Root untuk Node Kernel"
                hwState.gameModeSupported -> "Siap Sesi Game · ${hwState.touchIcLabel}"
                hwState.probed -> "Siap Sesi Game · Kontrol Standar"
                else -> "Memeriksa dukungan hardware sentuh..."
            },
            active = prefs.touchEsportsEnabled || liveTestActive,
            checked = prefs.touchEsportsEnabled,
            onCheckedChange = { enabled ->
                store.setTouchEsportsEnabled(enabled)
                if (!enabled && liveTestActive) {
                    applyLiveTest(false)
                }
            }
        )

        // Infinix Game Booster-style 3 Real Controls Card (honest capability gating!)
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Kontrol Sentuh Game",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                // 1. Sensitivitas Ketuk (Touch Boost CPU Pulse + Game Mode IC)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sensitivitas Ketuk & Boost", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                        ZoneSupportBadge(
                            text = if (hwState.usrtchPresent || hwState.qcomBoostPresent || hwState.gameModeSupported) "Support" else "Standar",
                            supported = hwState.usrtchPresent || hwState.qcomBoostPresent || hwState.gameModeSupported
                        )
                    }
                    Text(
                        text = if (hwState.tapThresholdSupported)
                            "Mengatur threshold ketuk IC dan boost CPU sesaat saat layar disentuh."
                        else
                            "Threshold ketuk IC: Tidak Support di perangkat ini. Kontrol ini mengatur Game Mode IC & boost CPU sesaat saat disentuh.",
                        fontSize = 10.8.sp,
                        lineHeight = 14.5.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Standar", 1 to "Responsif", 2 to "Esports").forEach { (lvl, label) ->
                            val selected = prefs.touchTapBoostLevel == lvl
                            Surface(
                                onClick = {
                                    store.setTouchTapBoostLevel(lvl)
                                    val nextProfile = if (lvl == 2 && hwState.microFilterSupported) {
                                        // Mode Esports otomatis ke Mentah 1:1 (latensi terendah), tetap bebas diubah manual.
                                        store.setTouchMicroAccuracy(0)
                                        currentProfile.copy(tapBoostLevel = lvl, microAccuracyLevel = 0)
                                    } else {
                                        currentProfile.copy(tapBoostLevel = lvl)
                                    }
                                    reapplyIfTesting(nextProfile)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(if (selected) 1.dp else 0.7.dp, if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

                // 2. Sensitivitas Geser (Real Novatek /proc/nvt_micro_gain — NEVER fake pointer_speed!)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sensitivitas Geser", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                        ZoneSupportBadge(
                            text = if (!hwState.probed) "Memindai..." else if (hwState.swipeGainSupported) "Support" else "Tidak Support",
                            supported = hwState.swipeGainSupported
                        )
                    }
                    if (hwState.swipeGainSupported || !hwState.probed) {
                        Text(
                            text = "Pengali gerak jari langsung di driver layar (${ZoneTouchProfile.swipeGainLabel(prefs.touchSwipeGain)}). Terasa langsung saat membidik atau menggeser kamera.",
                            fontSize = 10.8.sp,
                            lineHeight = 14.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(-1 to "Auto", 0 to "1.0×", 1 to "1.5×", 2 to "2.0×", 4 to "3.0×").forEach { (lv, lbl) ->
                                val selected = prefs.touchSwipeGain == lv
                                Surface(
                                    onClick = {
                                        store.setTouchSwipeGain(lv)
                                        reapplyIfTesting(currentProfile.copy(swipeGainLevel = lv))
                                    },
                                    enabled = hwState.swipeGainSupported,
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(if (selected) 1.dp else 0.7.dp, if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(lbl, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Tidak Support — driver touchscreen perangkat ini tidak menyediakan kontrol sensitivitas geser (pointer_speed Android hanya berlaku untuk mouse/trackpad).",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

                // 3. Akurasi Kontrol Mikro (Real Novatek jitter & smooth filter registers)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Akurasi Kontrol Mikro", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                        ZoneSupportBadge(
                            text = if (!hwState.probed) "Memindai..." else if (hwState.microFilterSupported) "Support" else "Tidak Support",
                            supported = hwState.microFilterSupported
                        )
                    }
                    if (hwState.microFilterSupported || !hwState.probed) {
                        Text(
                            text = "Atur filter peredam getaran jari IC layar: Mentah 1:1 (tanpa filter, paling tajam), Seimbang, atau Stabil (lebih halus untuk aim mikro).",
                            fontSize = 10.8.sp,
                            lineHeight = 14.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0 to "Mentah 1:1", 1 to "Seimbang", 2 to "Stabil").forEach { (lv, lbl) ->
                                val selected = prefs.touchMicroAccuracy == lv
                                Surface(
                                    onClick = {
                                        store.setTouchMicroAccuracy(lv)
                                        reapplyIfTesting(currentProfile.copy(microAccuracyLevel = lv))
                                    },
                                    enabled = hwState.microFilterSupported,
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(if (selected) 1.dp else 0.7.dp, if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(lbl, fontSize = 11.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = if (hwState.nvtCompatMode)
                                "Tidak Support — panel sedang dalam compat mode."
                            else
                                "Tidak Support — driver touchscreen perangkat ini tidak membuka kontrol filter mikro IC.",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 4. Kunci Tepi Anti-Salah Sentuh (when supported)
                if (hwState.edgeGuardSupported) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Kunci Tepi Anti-Salah Sentuh", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                            ZoneSupportBadge(text = "Support", supported = true)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(-1 to "Auto", 0 to "0 px", 24 to "24 px", 48 to "48 px", 72 to "72 px").forEach { (px, lbl) ->
                                val selected = prefs.touchEdgeGuardPx == px
                                Surface(
                                    onClick = {
                                        store.setTouchEdgeGuardPx(px)
                                        reapplyIfTesting(currentProfile.copy(edgeGuardPx = px))
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(if (selected) 1.dp else 0.7.dp, if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(lbl, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                if (hwState.displayMaxRefreshHz >= 90) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Kunci ${hwState.displayMaxRefreshHz} Hz Saat Game / Uji",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "Temporer selama game atau Uji Aktif agar polling sentuh tidak tertahan di refresh rate rendah (otomatis pulih saat keluar).",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 14.5.sp
                            )
                        }
                        Switch(
                            checked = prefs.touchAutoMaxHz,
                            onCheckedChange = { checked ->
                                store.setTouchAutoMaxHz(checked)
                                reapplyIfTesting(currentProfile, autoMaxHzOverride = checked)
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

                // 5. Boost Sampling Rate & Bus SPI (with honest kernel-lock detection!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Boost Sampling Rate & Bus SPI",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (prefs.touchEsportsEnabled && hwState.spiBoostSupported != false) colorScheme.onSurface else colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = when {
                                hwState.spiBoostSupported == false -> "Dikunci kernel pada ${String.format(Locale.US, "%.1f", hwState.nvtSpiHz / 1_000_000.0)} MHz (Tidak Support)"
                                prefs.touchEsportsEnabled -> "Uji naikkan laju lapor & clock SPI aman (verifikasi baca ulang otomatis)"
                                else -> "Aktifkan sakelar utama Zona Sentuh terlebih dahulu"
                            },
                            fontSize = 11.sp,
                            color = if (hwState.spiBoostSupported == false) semantic.warn else colorScheme.onSurfaceVariant,
                            lineHeight = 14.5.sp
                        )
                    }
                    Switch(
                        checked = effectiveSampling && hwState.spiBoostSupported != false,
                        enabled = prefs.touchEsportsEnabled && hwState.spiBoostSupported != false,
                        onCheckedChange = { checked ->
                            store.setTouchSamplingBoost(checked)
                            if (liveTestActive) {
                                applyLiveTest(true, currentProfile, checked)
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

                // 6. Live Screen-Scoped Test Trigger
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Uji Mode Gaming di Layar Ini",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (liveTestActive)
                                "Aktif sementara · otomatis pulih saat keluar dari layar ini"
                            else
                                "Terapkan langsung ke driver untuk tes perbandingan nyata di pad",
                            fontSize = 11.sp,
                            color = if (liveTestActive) semantic.safe else colorScheme.onSurfaceVariant,
                            lineHeight = 14.5.sp
                        )
                    }
                    FilledTonalButton(
                        onClick = { applyLiveTest(!liveTestActive) },
                        enabled = !liveTestBusy && (!hwState.probed || hwState.hasRoot),
                        shape = CircleShape,
                        colors = if (liveTestActive) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = semantic.safe.copy(alpha = 0.18f),
                                contentColor = semantic.safe
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors()
                        },
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        if (liveTestBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = if (liveTestActive) "Pulihkan" else "Uji Aktif",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Honest Hardware Verification Card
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Status Hardware Langsung",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    IconButton(
                        onClick = { scope.launch { hwState = ZoneTouchHardwareEngine.probe(context) } },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Segarkan status hardware",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (!hwState.probed) {
                    Text("Memindai driver sentuh & prioritas thread...", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                } else if (!hwState.hasRoot) {
                    Text("Akses root belum tersedia — kontrol kernel dinonaktifkan.", fontSize = 11.5.sp, color = semantic.warn)
                } else {
                    if (hwState.displayRefreshHz > 0) {
                        val panelMs = String.format(Locale.US, "%.1f ms", 1000.0 / hwState.displayRefreshHz)
                        val renderTag = if (hwState.displayRenderHz > 0 && hwState.displayRenderHz < hwState.displayRefreshHz) {
                            " (render ${hwState.displayRenderHz} Hz)"
                        } else ""
                        val note = if (hwState.displayMaxRefreshHz > hwState.displayRefreshHz) {
                            "${hwState.displayRefreshHz} Hz$renderTag · Maks ${hwState.displayMaxRefreshHz} Hz"
                        } else {
                            "${hwState.displayRefreshHz} Hz$renderTag ($panelMs/frame)"
                        }
                        ZoneTouchStatusRow(
                            label = "Refresh Rate Layar",
                            value = note,
                            positive = hwState.displayRefreshHz >= hwState.displayMaxRefreshHz
                        )
                        if (hwState.displayMaxRefreshHz > hwState.displayRefreshHz) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Panel aktif di ${hwState.displayRefreshHz} Hz$renderTag. Naikkan sementara ke ${hwState.displayMaxRefreshHz} Hz agar polling sentuh & frame rate optimal.",
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    color = semantic.warn,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        store.setTouchAutoMaxHz(true)
                                        if (liveTestActive) {
                                            reapplyIfTesting(currentProfile, autoMaxHzOverride = true)
                                        } else {
                                            applyLiveTest(true, currentProfile, prefs.touchSamplingBoost, autoMaxHzOverride = true)
                                        }
                                    },
                                    enabled = !liveTestBusy,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Text("Pakai ${hwState.displayMaxRefreshHz} Hz", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    ZoneTouchStatusRow(
                        label = "IC Touch Game Mode",
                        value = when {
                            !hwState.gameModeSupported -> "Tidak Support"
                            hwState.gameModeActive -> "ON (${hwState.touchIcLabel})"
                            else -> "OFF (${hwState.touchIcLabel})"
                        },
                        positive = hwState.gameModeActive
                    )
                    ZoneTouchStatusRow(
                        label = "Sensitivitas Geser (Gain)",
                        value = when {
                            !hwState.swipeGainSupported -> "Tidak Support"
                            else -> "${ZoneTouchProfile.swipeGainLabel(hwState.swipeGainLevel)} (lv ${hwState.swipeGainLevel})"
                        },
                        positive = hwState.swipeGainSupported && hwState.swipeGainLevel > 0
                    )
                    ZoneTouchStatusRow(
                        label = "Akurasi Mikro (Filter IC)",
                        value = when {
                            !hwState.microFilterSupported -> "Tidak Support"
                            else -> "jitter=0x0${hwState.nvtJitterLevel.coerceAtLeast(0)} · smooth=0x0${hwState.nvtSmoothLevel.coerceAtLeast(0)}"
                        },
                        positive = hwState.microFilterSupported
                    )
                    ZoneTouchStatusRow(
                        label = "Bus SPI Panel",
                        value = hwState.honestSpiLabel,
                        positive = hwState.spiBoostSupported == true
                    )
                    ZoneTouchStatusRow(
                        label = "Input Mentah (Resampling)",
                        value = when {
                            !hwState.resamplingSupported -> "Tidak dipakai ROM"
                            hwState.isRawInputActive -> "1:1 Mentah (bawaan ROM)"
                            else -> "Prediksi VSYNC (${hwState.resamplingValue})"
                        },
                        positive = hwState.isRawInputActive
                    )
                    ZoneTouchStatusRow(
                        label = "Kernel Touch Boost",
                        value = hwState.shortKernelLabel,
                        positive = hwState.isKernelBoostActive
                    )
                    ZoneTouchStatusRow(
                        label = "InputReader / Dispatcher",
                        value = if (hwState.inputReaderNice != null || hwState.inputDispatcherNice != null) {
                            "nice ${hwState.inputReaderNice ?: "?"} / ${hwState.inputDispatcherNice ?: "?"}"
                        } else {
                            "Tidak terdeteksi"
                        },
                        positive = hwState.isInputThreadsBoosted
                    )
                    if (hwState.nvtPresent) {
                        val hzVal = hwState.driverHzDouble
                        val drvText = if (hzVal == null) {
                            "Usap layar untuk ukur Hz"
                        } else {
                            val dtAvg = if (hwState.nvtDtAvgUs > 0) String.format(Locale.US, " (%.2f ms)", hwState.nvtDtAvgUs / 1000.0) else ""
                            "${hwState.nvtHzAvg} Hz$dtAvg · err=${hwState.nvtSpiErrors}"
                        }
                        ZoneTouchStatusRow(
                            label = "Telemetri Polling Driver",
                            value = drvText,
                            positive = hzVal != null && hwState.nvtSpiErrors == 0 && hwState.nvtCsumErrors == 0
                        )
                    }
                    if (hwState.nvtPresent && !hwState.nvtHopFixActive) {
                        ZoneTouchStatusRow(
                            label = "Hop-Fix (0x75)",
                            value = "Tidak Support / tidak aktif",
                            positive = false
                        )
                    }
                }
            }
        }

        // Live Interactive Unbuffered MotionEvent Canvas Tester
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Uji Respons & Sampling Sentuh Langsung",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showFullscreenPad = true },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Perluas layar penuh",
                                tint = colorScheme.primary
                            )
                        }
                        TextButton(
                            onClick = {
                                sample = HudTouchSample()
                                resetToken++
                            },
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text("Reset", fontSize = 11.5.sp)
                        }
                    }
                }

                // Live Telemetry Pill Row (Unbuffered MotionEvent Timestamps)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniMetricBox(
                        label = "Polling (Avg/Peak)",
                        value = sample.rateHz?.let { avg ->
                            val peak = sample.peakHz
                            if (peak != null && peak > avg) "$avg / $peak Hz" else "$avg Hz"
                        } ?: "—",
                        highlight = sample.rateHz != null,
                        modifier = Modifier.weight(1.15f)
                    )
                    MiniMetricBox(
                        label = "Interval / Jitter",
                        value = sample.intervalMs?.let { iv ->
                            val j = sample.jitterMs ?: 0.0
                            String.format(Locale.US, "%.1f / %.1f ms", iv, j)
                        } ?: "—",
                        highlight = sample.intervalMs != null,
                        modifier = Modifier.weight(1.15f)
                    )
                    MiniMetricBox(
                        label = "Multi-Touch",
                        value = "${sample.activeFingers} / ${sample.maxFingers}",
                        highlight = sample.maxFingers > 0,
                        modifier = Modifier.weight(0.75f)
                    )
                }

                TouchResponseMotionPad(
                    sample = sample,
                    resetToken = resetToken,
                    scrollLocked = true,
                    onMetricsUpdate = { next -> sample = next },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                )

                Text(
                    text = "Catatan: Perubahan ro.input.resampling=false berlaku untuk game/jendela baru. Pengaturan hanya memprioritaskan InputReader/Dispatcher (tidak memaksa SurfaceFlinger atau animasi sistem agar FPS game tetap stabil).",
                    fontSize = 10.5.sp,
                    lineHeight = 14.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showFullscreenPad) {
        Dialog(
            onDismissRequest = { showFullscreenPad = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(
                color = colorScheme.background,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    TouchResponseMotionPad(
                        sample = sample,
                        resetToken = resetToken,
                        scrollLocked = true,
                        hintText = "Geser satu atau beberapa jari bebas di seluruh layar",
                        onMetricsUpdate = { next -> sample = next },
                        modifier = Modifier.fillMaxSize()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniMetricBox(
                            label = "Avg / Peak",
                            value = sample.rateHz?.let { avg ->
                                val peak = sample.peakHz
                                if (peak != null && peak > avg) "$avg/$peak Hz" else "$avg Hz"
                            } ?: "—",
                            highlight = sample.rateHz != null,
                            modifier = Modifier.weight(1.1f)
                        )
                        MiniMetricBox(
                            label = "Interval",
                            value = sample.intervalMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "—",
                            highlight = sample.intervalMs != null,
                            modifier = Modifier.weight(0.9f)
                        )
                        MiniMetricBox(
                            label = "Jari",
                            value = "${sample.activeFingers}/${sample.maxFingers}",
                            highlight = sample.maxFingers > 0,
                            modifier = Modifier.weight(0.7f)
                        )
                        Surface(
                            onClick = {
                                sample = HudTouchSample()
                                resetToken++
                            },
                            shape = CircleShape,
                            color = colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Refresh, contentDescription = "Reset", tint = colorScheme.onSurface)
                            }
                        }
                        Surface(
                            onClick = { showFullscreenPad = false },
                            shape = CircleShape,
                            color = colorScheme.primaryContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.FullscreenExit, contentDescription = "Tutup layar penuh", tint = colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoneSupportBadge(
    text: String,
    supported: Boolean
) {
    val semantic = LocalLynxSemanticColors.current
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (supported) semantic.safe.copy(alpha = 0.16f) else colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (supported) semantic.safe else colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ZoneTouchStatusRow(
    label: String,
    value: String,
    positive: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = if (positive) semantic.safe else colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MiniMetricBox(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, fontSize = 10.sp, color = colorScheme.onSurfaceVariant, maxLines = 1)
            Text(
                text = value,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (highlight) colorScheme.primary else colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 5: PENSTABIL JARINGAN & LIVE PING PROBE
// ============================================================

@Composable
internal fun NetworkAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    onOpenNetwork: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val repo = remember(context) { HudLabRepository(context) }
    val scope = rememberCoroutineScope()
    val hudAlive = remember(context) {
        com.noir.lynx.service.LynxFloatingHudService.isHudProcessAlive(context)
    }

    var selectedHost by rememberSaveable { mutableStateOf("1.1.1.1") }
    var probing by remember { mutableStateOf(false) }
    var showSideEffects by rememberSaveable { mutableStateOf(false) }
    var networkSample by remember { mutableStateOf<HudNetworkSample?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.NetworkCheck,
            title = "Penstabil Jaringan & Wi-Fi",
            subtitle = "Mengunci Wi-Fi latensi rendah, menekan pemindaian latar, dan mengoptimalkan antrean TCP khusus saat sesi game aktif.",
            statusLabel = when {
                prefs.netTurboEnabled && hudAlive -> "Siap Otomatis · Layanan HUD Aktif"
                prefs.netTurboEnabled -> "Aktif Saat Game · HUD Belum Berjalan"
                else -> "Mode Siaga · Menunggu Aktivasi"
            },
            active = prefs.netTurboEnabled,
            checked = prefs.netTurboEnabled,
            onCheckedChange = store::setNetTurboEnabled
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Opsi Stabilizer",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                AddonToggleOptionRow(
                    title = "Data Seluler Siaga (Hot-Standby)",
                    subtitle = "Hanya menimpa mobile_data_always_on selama game aktif; dipulihkan ke Tuning Jaringan saat keluar game",
                    checked = prefs.netCellularStandby,
                    onCheckedChange = store::setNetCellularStandby
                )
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                AddonToggleOptionRow(
                    title = "Penstabil TCP Anti-Antrean",
                    subtitle = "Menerapkan profil gaming pada engine jaringan saat Turbo menyala (rollback otomatis saat dimatikan)",
                    checked = prefs.netTcpTuning,
                    onCheckedChange = store::setNetTcpTuning
                )

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { showSideEffects = !showSideEffects },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Efek Samping Profil Gaming",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showSideEffects) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (showSideEffects) "Tutup" else "Buka",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                AnimatedVisibility(visible = showSideEffects) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Saat Profil Gaming aktif: CAM Wi-Fi=1 (hemat daya Wi-Fi dinonaktifkan), ble_scan_always_enabled=0, wifi_wakeup_enabled=0, interval pindai Wi-Fi 300 dtk, serta penyetelan tcp_buffers, tcp_fastopen & RPS/XPS. Semua dikembalikan ke preset asal saat keluar game.",
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Live TCP Connect Latency & Jitter Probe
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Uji Latensi TCP (Port 443)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "Mengukur waktu jabat tangan TCP port 443 (bukan ICMP ping).",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "1.1.1.1" to "Cloudflare",
                        "8.8.8.8" to "Google DNS",
                        "9.9.9.9" to "Quad9"
                    ).forEach { (host, label) ->
                        val active = selectedHost == host
                        Surface(
                            onClick = { selectedHost = host },
                            shape = CircleShape,
                            color = if (active) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (active) 1.dp else 0.7.dp,
                                if (active) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                networkSample?.let { res ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniMetricBox(
                            label = "TCP 443",
                            value = res.avgMs?.let { "${it.roundToInt()} ms" } ?: "Timeout",
                            highlight = res.avgMs != null,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricBox(
                            label = "Jitter",
                            value = res.jitterMs?.let { "${String.format(java.util.Locale.US, "%.1f", it)} ms" } ?: "—",
                            highlight = res.jitterMs != null,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricBox(
                            label = "Skor / Loss",
                            value = "${res.score} / ${res.lossPct}%",
                            highlight = res.lossPct == 0,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Button(
                    onClick = {
                        if (!probing) {
                            probing = true
                            scope.launch {
                                networkSample = runCatching { repo.probeNetwork(host = selectedHost, port = 443, attempts = 4) }
                                    .getOrDefault(HudNetworkSample())
                                probing = false
                            }
                        }
                    },
                    enabled = !probing,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    if (probing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Mengukur TCP 443 ($selectedHost)...", fontSize = 12.sp)
                    } else {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Uji Latensi TCP 443 ($selectedHost)", fontSize = 12.sp)
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.SyncAlt, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                    Text(
                        text = "Sinkron dengan Tuning → Jaringan & Wi-Fi (sumber utama profil harian & kustom). Ekstensi ini hanya menumpuk pengaturan selama game aktif dan memulihkan snapshot asal (termasuk custom, TCP & qdisc) saat keluar. Kontrol Wi-Fi Lock tunggal & QoS tersedia di Sidebar HUD → Boost → Network. Catatan: hook daemon lynxd saat masuk/keluar game tetap terpisah (invarian RC646).",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onOpenNetwork,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Buka Tuning Jaringan & Wi-Fi", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 7: MODE FOKUS & BLOKIR HEADS-UP (TIER 2)
// ============================================================

@Composable
internal fun FocusAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val repo = remember(context) { HudLabRepository(context) }
    val session = remember(context) { HudFocusSession(context) }
    val scope = rememberCoroutineScope()

    var shieldStatus by remember { mutableStateOf(HudShieldStatus()) }
    var testCountdownSec by remember { mutableIntStateOf(0) }
    var testInFlight by remember { mutableStateOf(false) }

    suspend fun refreshProbe() {
        shieldStatus = runCatching { repo.probeShield() }.getOrDefault(HudShieldStatus())
    }

    LaunchedEffect(Unit) { refreshProbe() }

    // Safety guarantee: always restore if test started (even while withContext(IO) is in flight)
    DisposableEffect(Unit) {
        onDispose {
            if (testInFlight || testCountdownSec > 0) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { session.restore() }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.NotificationsOff,
            title = "Mode Fokus & Blokir Heads-Up",
            subtitle = "Aktif otomatis hanya ketika sesi HUD/Game berjalan, dan memulihkan notifikasi ke kondisi awal saat game ditutup.",
            statusLabel = if (prefs.focusAutoSession) "Auto-Aktif Saat Sesi Game" else "Manual dari Bilah Samping Game",
            active = prefs.focusAutoSession,
            checked = prefs.focusAutoSession,
            onCheckedChange = store::setFocusAutoSession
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Preferensi Sesi Fokus",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        1 to "Prioritas",
                        2 to "Senyap Total",
                        3 to "Alarm Saja"
                    ).forEach { (level, label) ->
                        val chosen = prefs.focusAutoLevel == level
                        Surface(
                            onClick = { store.setFocusAutoLevel(level) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (chosen) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (chosen) 1.dp else 0.7.dp,
                                if (chosen) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                                    color = if (chosen) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                AddonToggleOptionRow(
                    title = "Blokir Pop-up Heads-Up Saat Fokus",
                    subtitle = "Mencegah banner notifikasi mengambang di bagian atas layar game",
                    checked = prefs.focusBlockHeadsUp,
                    onCheckedChange = store::setFocusBlockHeadsUp
                )
            }
        }

        // Safe 3-second Auto-Restore Test Card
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Uji Aman Mode Fokus (3 Detik)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Surface(shape = CircleShape, color = colorScheme.surfaceContainerHigh) {
                        Text(
                            text = when (shieldStatus.capability) {
                                HudCapability.READY -> if (shieldStatus.zenMode > 0) "DND Aktif" else "Siap Root"
                                HudCapability.NEEDS_ROOT -> "Perlu Root"
                                HudCapability.CHECKING -> "Memeriksa..."
                                HudCapability.UNSUPPORTED -> "Tidak Didukung"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (shieldStatus.capability == HudCapability.READY) semantic.safe else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = "Mengaktifkan level fokus terpilih selama 3 detik untuk memastikan izin DND sistem berfungsi, lalu otomatis memulihkannya kembali.",
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 15.5.sp
                )
                FilledTonalButton(
                    onClick = {
                        if (!testInFlight && testCountdownSec == 0) {
                            testInFlight = true
                            scope.launch {
                                try {
                                    val applied = withContext(Dispatchers.IO) {
                                        val zOk = session.set("zen_mode", prefs.focusAutoLevel.coerceIn(1, 3))
                                        if (!zOk) return@withContext false
                                        val hOk = if (prefs.focusBlockHeadsUp) session.set("heads_up_notifications_enabled", 0) else true
                                        if (!hOk) {
                                            // Atomic rollback when zen_mode succeeded but heads_up failed
                                            session.restore()
                                        }
                                        hOk
                                    }
                                    refreshProbe()
                                    if (applied) {
                                        for (s in 3 downTo 1) {
                                            testCountdownSec = s
                                            delay(1000L)
                                        }
                                        withContext(Dispatchers.IO) { session.restore() }
                                        testCountdownSec = 0
                                        refreshProbe()
                                        Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Uji selesai · Status notifikasi dipulihkan"), Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Gagal menulis DND/Heads-Up · perubahan dibatalkan"), Toast.LENGTH_SHORT).show()
                                    }
                                } finally {
                                    testCountdownSec = 0
                                    testInFlight = false
                                }
                            }
                        }
                    },
                    enabled = !testInFlight && testCountdownSec == 0 && shieldStatus.capability == HudCapability.READY,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Text(
                        text = when {
                            testCountdownSec > 0 -> "DND Aktif · Pulih dalam ${testCountdownSec}d..."
                            testInFlight -> "Menerapkan..."
                            else -> "Uji Mode Fokus 3 Detik"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 8: KUNCI KECERAHAN & TETAP MENYALA (TIER 2)
// ============================================================

@Composable
internal fun AwakeAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val console = remember(context) { HudGameConsole(context) }
    val consoleState by console.state.collectAsState()
    val scope = rememberCoroutineScope()
    var testCountdownSec by remember { mutableIntStateOf(0) }
    var testInFlight by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { console.refreshSettings() }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (testInFlight || testCountdownSec > 0) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { console.restore() }
            }
        }
    }

    val anyAuto = prefs.awakeAutoSession || prefs.brightnessLockAutoSession
    val timeoutAlreadyLong = consoleState.screenTimeoutMs >= 30 * 60 * 1000
    val timeoutMins = if (consoleState.screenTimeoutMs > 0) consoleState.screenTimeoutMs / 60_000 else 0

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.BrightnessHigh,
            title = "Kunci Kecerahan & Tetap Menyala",
            subtitle = "Pengaturan khusus sesi game (bukan permanen) yang di-journal aman & dipulihkan otomatis saat HUD ditutup.",
            statusLabel = if (anyAuto) "Otomatis diterapkan saat Game/HUD aktif" else "Manual lewat Konsol Bilah Samping",
            active = anyAuto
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Otomasi Layar Sesi Game",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                AddonToggleOptionRow(
                    title = "Layar Tetap Menyala (Timeout 30 Menit)",
                    subtitle = "Mencegah layar meredup saat menonton cutscene atau idle di lobby game",
                    checked = prefs.awakeAutoSession,
                    onCheckedChange = store::setAwakeAutoSession
                )
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                AddonToggleOptionRow(
                    title = "Kunci Kecerahan Manual Saat Bermain",
                    subtitle = "Mematikan Auto-Brightness sementara selama sesi HUD aktif",
                    checked = prefs.brightnessLockAutoSession,
                    onCheckedChange = store::setBrightnessLockAutoSession
                )
            }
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
                Text(
                    text = "Status Sistem & Uji Jurnal Layar",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniMetricBox(
                        label = "Kecerahan",
                        value = when {
                            consoleState.brightnessLocked -> "Terkunci Lynx"
                            consoleState.brightnessUserManual -> "Manual Sistem"
                            else -> "Adaptif / OEM"
                        },
                        highlight = consoleState.brightnessLocked,
                        modifier = Modifier.weight(1f)
                    )
                    MiniMetricBox(
                        label = "Timeout Layar",
                        value = when {
                            consoleState.awakeRequested -> "Aktif 30m (Lynx)"
                            timeoutMins > 0 -> "${timeoutMins}m (Sistem)"
                            consoleState.screenTimeoutMs > 0 -> "${consoleState.screenTimeoutMs / 1000}d"
                            else -> "Memeriksa..."
                        },
                        highlight = consoleState.awakeRequested,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (timeoutAlreadyLong && !consoleState.awakeRequested) {
                    Text(
                        text = "Timeout layar sistem sudah ≥ 30 menit — tidak ada perubahan timeout yang perlu diuji. Anda tetap bisa menguji Kunci Kecerahan.",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (!testInFlight && testCountdownSec == 0) {
                                testInFlight = true
                                scope.launch {
                                    try {
                                        val ok = withContext(Dispatchers.IO) { console.setAwake(true) }
                                        if (ok) {
                                            for (s in 3 downTo 1) {
                                                testCountdownSec = s
                                                delay(1000L)
                                            }
                                            withContext(Dispatchers.IO) { console.restore() }
                                            testCountdownSec = 0
                                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Jurnal timeout diverifikasi & dipulihkan"), Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Gagal menguji write timeout (perlu akses root)"), Toast.LENGTH_SHORT).show()
                                        }
                                    } finally {
                                        testCountdownSec = 0
                                        testInFlight = false
                                    }
                                }
                            }
                        },
                        enabled = !testInFlight && testCountdownSec == 0 && !timeoutAlreadyLong,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Text(
                            text = if (testCountdownSec > 0) "Pulih ${testCountdownSec}d..." else if (timeoutAlreadyLong) "Sudah 30m" else "Uji Timeout",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (!testInFlight && testCountdownSec == 0) {
                                testInFlight = true
                                scope.launch {
                                    try {
                                        val wasManual = consoleState.brightnessUserManual
                                        val ok = withContext(Dispatchers.IO) { console.setBrightnessLock(true) }
                                        if (ok) {
                                            for (s in 3 downTo 1) {
                                                testCountdownSec = s
                                                delay(1000L)
                                            }
                                            withContext(Dispatchers.IO) { console.restore() }
                                            testCountdownSec = 0
                                            val msg = if (wasManual) {
                                                "Kecerahan sudah manual — jurnal diverifikasi tanpa mengubah mode"
                                            } else {
                                                "Jurnal kunci kecerahan diverifikasi & dipulihkan"
                                            }
                                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, msg), Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Gagal menguji kunci kecerahan (perlu akses root)"), Toast.LENGTH_SHORT).show()
                                        }
                                    } finally {
                                        testCountdownSec = 0
                                        testInFlight = false
                                    }
                                }
                            }
                        },
                        enabled = !testInFlight && testCountdownSec == 0,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                    ) {
                        Text(
                            text = if (testCountdownSec > 0) "Pulih ${testCountdownSec}d..." else "Uji Kecerahan",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 9: TIMER PENGINGAT COOLDOWN (TIER 2)
// ============================================================

@Composable
internal fun TimerAddonDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context
) {
    val colorScheme = MaterialTheme.colorScheme
    val slots = if (prefs.timerPresetsSec.size == 4) prefs.timerPresetsSec else DEFAULT_TIMER_PRESETS
    var activeSlotIndex by rememberSaveable { mutableIntStateOf(0) }
    val presetChoices = listOf(5, 15, 30, 45, 60, 90, 120, 180, 300, 600, 1200, 1800)

    fun triggerTestVibration() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                val timings = longArrayOf(0, 180, 80, 220)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val amplitudes = intArrayOf(0, 255, 0, 255)
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(timings, -1)
                }
                Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Pola getar peringatan dipicu"), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Motor getar tidak tersedia di perangkat"), Toast.LENGTH_SHORT).show()
            }
        }.onFailure { err ->
            Toast.makeText(
                context,
                com.noir.lynx.core.locale.localizeUiText(context, "Gagal memicu getar: ${err.message ?: "error"}"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AddonDetailHeroCard(
            icon = Icons.Default.Timer,
            title = "Timer Pengingat Cooldown",
            subtitle = "Atur 4 slot preset (5 dtk – 30 mnt) yang tampil di Sidebar HUD. Timer tetap berjalan meski sidebar ditutup atau berganti tab.",
            statusLabel = slots.joinToString(" · ") { formatTimerPresetLabel(it) },
            active = true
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Kustomisasi 4 Slot Preset Sidebar",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    TextButton(onClick = { store.setTimerPresetsSec(DEFAULT_TIMER_PRESETS) }) {
                        Text("Reset", fontSize = 11.5.sp)
                    }
                }

                // 4 Slots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    slots.forEachIndexed { idx, sec ->
                        val selected = activeSlotIndex == idx
                        Surface(
                            onClick = { activeSlotIndex = idx },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (selected) 1.2.dp else 0.7.dp,
                                if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("Slot ${idx + 1}", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                Text(
                                    text = formatTimerPresetLabel(sec),
                                    fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Pilih durasi untuk Slot ${activeSlotIndex + 1}:",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )

                // Grid of preset durations
                presetChoices.chunked(3).forEach { rowChoices ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowChoices.forEach { sec ->
                            val isCurrent = slots.getOrNull(activeSlotIndex) == sec
                            Surface(
                                onClick = {
                                    val updated = slots.toMutableList()
                                    updated[activeSlotIndex] = sec
                                    store.setTimerPresetsSec(updated)
                                },
                                shape = CircleShape,
                                color = if (isCurrent) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    0.7.dp,
                                    if (isCurrent) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = formatTimerPresetLabel(sec),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

                FilledTonalButton(
                    onClick = ::triggerTestVibration,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Icon(Icons.Default.Vibration, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tes Getar Peringatan Sekarang", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
