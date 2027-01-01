package com.noir.lynx.feature.hud.ui

import android.content.res.Configuration
import android.os.Build
import android.view.InputDevice
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.addins.HudGamingAddins
import com.noir.lynx.feature.hud.data.*
import com.topjohnwu.superuser.Shell
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun HudTouchPage(
    touchStatus: HudTouchStatus,
    busy: Boolean,
    onToggleTouchBoost: (Boolean) -> Unit
) {
    var touchSample by remember { mutableStateOf(HudTouchSample()) }
    var resetToken by remember { mutableIntStateOf(0) }
    var showTouchesEnabled by remember { mutableStateOf(false) }
    var nvtPresent by remember { mutableStateOf(false) }
    var nvtGain by remember { mutableIntStateOf(1) }
    var nvtEdgeGuard by remember { mutableIntStateOf(48) }
    var isScrollLocked by rememberSaveable { mutableStateOf(true) }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val coroutineScope = rememberCoroutineScope()
    val view = LocalView.current

    DisposableEffect(view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            view.requestUnbufferedDispatch(InputDevice.SOURCE_TOUCHSCREEN)
        }
        onDispose { }
    }

    val runtime = HudGamingAddins.current
    val zoneTouch = runtime?.zoneTouch

    LaunchedEffect(Unit) {
        zoneTouch?.refreshHardwareState()
        withContext(Dispatchers.IO) {
            val out = Shell.cmd(
                "settings get system show_touches; echo '---'; [ -e /proc/nvt_micro_gain ] && echo 1 || echo 0; cat /proc/nvt_micro_gain 2>/dev/null; cat /proc/nvt_edge_guard 2>/dev/null"
            ).exec().out
            val splitIdx = out.indexOf("---")
            showTouchesEnabled = out.firstOrNull()?.trim() == "1"
            if (splitIdx >= 0) {
                nvtPresent = out.getOrNull(splitIdx + 1)?.trim() == "1"
                out.getOrNull(splitIdx + 2)?.trim()?.toIntOrNull()?.let { nvtGain = it.coerceIn(0, 12) }
                out.getOrNull(splitIdx + 3)?.trim()?.toIntOrNull()?.let { nvtEdgeGuard = it.coerceIn(0, 240) }
            }
        }
    }

    val esportsEnabled by zoneTouch?.esportsEnabled?.collectAsState() ?: remember { mutableStateOf(false) }
    val samplingBoost by zoneTouch?.samplingBoost?.collectAsState() ?: remember { mutableStateOf(false) }
    val autoMaxHz by zoneTouch?.autoMaxHz?.collectAsState() ?: remember { mutableStateOf(false) }
    val ztProfile by zoneTouch?.profile?.collectAsState() ?: remember { mutableStateOf(com.noir.lynx.feature.hud.touch.ZoneTouchProfile()) }
    val hwState by zoneTouch?.hardwareState?.collectAsState() ?: remember { mutableStateOf(com.noir.lynx.feature.hud.touch.ZoneTouchHardwareState()) }

    val touchCapText = hudString(
        when (touchStatus.capability) {
            HudCapability.READY -> R.string.hud_cap_ready
            HudCapability.NEEDS_ROOT -> R.string.hud_cap_needs_root
            HudCapability.UNSUPPORTED -> R.string.hud_cap_unsupported
            HudCapability.CHECKING -> R.string.hud_cap_checking
        }
    )
    val touchCapColor = when (touchStatus.capability) {
        HudCapability.READY -> if (touchStatus.enabled || esportsEnabled) HudCyan else HudBlue
        HudCapability.NEEDS_ROOT -> HudOrange
        HudCapability.UNSUPPORTED -> HudMuted
        HudCapability.CHECKING -> HudBlue
    }

    val touchInfo = buildString {
        append(hudString(R.string.hud_lab_touch_desc))
        append("\n\n")
        append(hudString(R.string.hud_touch_info_bullets))
    }

    // 2 Subpages: 0 = Setelan (Controls & Fine Tuning), 1 = Uji Sentuh (Spacious Unbuffered Test Pad)
    HudSubpages(listOf(R.string.hud_detail_controls, R.string.hud_detail_test)) { section ->
        if (section == 0) {
            HudSection(
                title = hudString(R.string.hud_lab_touch_title),
                badge = touchCapText,
                accentColor = touchCapColor,
                info = touchInfo
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // 1. Master Kernel Touch Boost Switch
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = hudString(R.string.hud_touch_boost_label),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                            Text(
                                text = if (touchStatus.backendLabel.isNotBlank()) touchStatus.backendLabel else hudString(R.string.hud_lab_touch_desc),
                                fontSize = 10.5.sp,
                                fontFamily = if (touchStatus.backendLabel.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
                                color = if (touchStatus.enabled) HudCyan else HudMuted
                            )
                        }
                        Switch(
                            checked = touchStatus.enabled,
                            onCheckedChange = { isChecked ->
                                onToggleTouchBoost(isChecked)
                            },
                            enabled = touchStatus.capability == HudCapability.READY && !busy,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = HudBlueBadge,
                                uncheckedThumbColor = HudMuted,
                                uncheckedTrackColor = HudElevated
                            )
                        )
                    }

                    // 2. Esports & Digitizer Fine-Tuning (per-game isolated or inherits global)
                    if (zoneTouch != null) {
                        AddinToggle(
                            label = hudString(R.string.hud_zonetouch_esports),
                            checked = esportsEnabled,
                            info = "Mengaktifkan Game Mode IC layar, input mentah 1:1 (ro.input.resampling=false), anti-debounce, kernel touch boost, dan prioritas tinggi nice -20 khusus pada thread InputReader/InputDispatcher (tanpa mengganggu FPS game).",
                            onChange = zoneTouch::setEsportsEnabled
                        )

                        if (esportsEnabled) {
                            // 1. Sensitivitas Ketuk (CPU Pulse + IC Game Mode)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Sensitivitas Ketuk (Boost CPU)", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    listOf(0 to "Standar", 1 to "Responsif", 2 to "Esports").forEach { (lv, lbl) ->
                                        val sel = ztProfile.tapBoostLevel == lv
                                        Surface(
                                            onClick = {
                                                zoneTouch.setTapBoostLevel(lv)
                                                if (lv == 2 && hwState.microFilterSupported) {
                                                    zoneTouch.setMicroAccuracy(0)
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (sel) HudCyan.copy(alpha = 0.2f) else HudElevated,
                                            border = BorderStroke(1.dp, if (sel) HudCyan else HudBorder),
                                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(lbl, fontSize = 10.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) HudCyan else Color.White)
                                            }
                                        }
                                    }
                                }
                            }

                            // 2. Sensitivitas Geser (Real /proc/nvt_micro_gain or honest Tidak Support)
                            if (hwState.swipeGainSupported) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Sensitivitas Geser (${com.noir.lynx.feature.hud.touch.ZoneTouchProfile.swipeGainLabel(ztProfile.swipeGainLevel)})", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf(-1 to "Auto", 0 to "1.0×", 1 to "1.5×", 2 to "2.0×", 4 to "3.0×").forEach { (lv, lbl) ->
                                            val sel = ztProfile.swipeGainLevel == lv
                                            Surface(
                                                onClick = { zoneTouch.setSwipeGain(lv) },
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (sel) HudCyan.copy(alpha = 0.2f) else HudElevated,
                                                border = BorderStroke(1.dp, if (sel) HudCyan else HudBorder),
                                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(lbl, fontSize = 10.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) HudCyan else Color.White)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (hwState.probed) {
                                Text("Sensitivitas Geser: Tidak Support di driver ini", fontSize = 10.sp, color = HudMuted)
                            }

                            // 3. Akurasi Kontrol Mikro (Real jitter/smooth IC filter or honest Tidak Support)
                            if (hwState.microFilterSupported) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Akurasi Kontrol Mikro", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf(0 to "Mentah", 1 to "Seimbang", 2 to "Stabil").forEach { (lv, lbl) ->
                                            val sel = ztProfile.microAccuracyLevel == lv
                                            Surface(
                                                onClick = { zoneTouch.setMicroAccuracy(lv) },
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (sel) HudCyan.copy(alpha = 0.2f) else HudElevated,
                                                border = BorderStroke(1.dp, if (sel) HudCyan else HudBorder),
                                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(lbl, fontSize = 10.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) HudCyan else Color.White)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (hwState.probed) {
                                Text("Akurasi Kontrol Mikro: Tidak Support di driver ini", fontSize = 10.sp, color = HudMuted)
                            }

                            if (hwState.displayMaxRefreshHz >= 90) {
                                AddinToggle(
                                    label = "Kunci ${hwState.displayMaxRefreshHz} Hz (Sesi Game)",
                                    checked = autoMaxHz,
                                    info = "Mengunci layar sementara ke refresh rate tertinggi selama game agar polling sentuh tidak tertahan di refresh rate rendah. Otomatis pulih saat keluar game.",
                                    onChange = zoneTouch::setAutoMaxHz
                                )
                            }

                            if (hwState.spiBoostSupported != false) {
                                AddinToggle(
                                    label = hudString(R.string.hud_zonetouch_sampling),
                                    checked = samplingBoost,
                                    info = "Meminta report rate maksimum panel sentuh & menguji clock SPI aman (dengan verifikasi baca ulang otomatis).",
                                    onChange = zoneTouch::setSamplingBoost
                                )
                            } else {
                                Text(
                                    text = "Boost SPI: Dikunci kernel ${String.format(Locale.US, "%.1f", hwState.nvtSpiHz / 1_000_000.0)} MHz (Tidak Support)",
                                    fontSize = 10.sp,
                                    color = HudOrange
                                )
                            }
                        }

                        if (hwState.probed && hwState.hasRoot) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MiniStatusChip(
                                    text = if (hwState.gameModeActive) "IC ON" else "IC OFF",
                                    active = hwState.gameModeActive,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniStatusChip(
                                    text = if (hwState.isRawInputActive) "RAW 1:1" else "RESAMP",
                                    active = hwState.isRawInputActive,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniStatusChip(
                                    text = hwState.inputReaderNice?.let { "IR:$it" } ?: "IR:—",
                                    active = hwState.isInputThreadsBoosted,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // 3. Session-restorable Show Touches Toggle (restored automatically by HudTouchSession.restore())
                    AddinToggle(
                        label = hudString(R.string.hud_touch_show_touches),
                        checked = showTouchesEnabled,
                        info = hudString(R.string.hud_touch_show_touches_desc),
                        onChange = { isChecked ->
                            showTouchesEnabled = isChecked
                            coroutineScope.launch(Dispatchers.IO) {
                                val touchSession = runtime?.touch
                                if (touchSession != null) {
                                    touchSession.recordSessionShowTouches(isChecked)
                                } else {
                                    Shell.cmd(
                                        "if [ ! -f /dev/lynx_hud_orig_show_touches ]; then settings get system show_touches 2>/dev/null > /dev/lynx_hud_orig_show_touches; chmod 600 /dev/lynx_hud_orig_show_touches 2>/dev/null; fi; " +
                                            "settings put system show_touches ${if (isChecked) 1 else 0}"
                                    ).exec()
                                }
                            }
                        }
                    )

                    // 4. Novatek Micro-Sense fallback (hidden when unified ZoneTouch Sensitivitas Geser is shown above)
                    if (nvtPresent && !(esportsEnabled && zoneTouch != null && hwState.swipeGainSupported)) {
                        val hudCtx = androidx.compose.ui.platform.LocalContext.current
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Novatek Micro-Sense (${com.noir.lynx.data.TouchPrecisionConfig.gainMultiplierText(nvtGain)} • Guard ${nvtEdgeGuard}px)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = HudCyan
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "1.0x" to 0,
                                    "1.5x" to 1,
                                    "2.0x" to 2,
                                    "3.0x" to 4
                                ).forEach { (label, lv) ->
                                    val sel = nvtGain == lv
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (sel) HudCyan.copy(alpha = 0.2f) else HudElevated,
                                        border = BorderStroke(1.dp, if (sel) HudCyan else HudBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                nvtGain = lv
                                                coroutineScope.launch(Dispatchers.IO) {
                                                    val touchSession = runtime?.touch
                                                    if (runtime?.activeScopedPackage != null && touchSession != null) {
                                                        touchSession.recordSessionNvtGain(lv)
                                                    } else {
                                                        com.noir.lynx.data.LynxTouchPrecisionRepository.quickSetNovatekMicroSense(hudCtx, lv)
                                                    }
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                color = if (sel) HudCyan else Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Uji Sentuh (Hardware-accelerated unbuffered MotionEvent test pad)
            HudSection(
                title = hudString(R.string.hud_lab_touch_title),
                badge = if ((touchSample.rateHz ?: 0) > 0) "${touchSample.rateHz} Hz" else "Siap Uji",
                accentColor = if ((touchSample.rateHz ?: 0) > 0) HudCyan else HudBlue,
                info = "Pad Uji Sentuh Unbuffered:\n\nMembaca timestamp asli driver MotionEvent tanpa buffering VSYNC. Geser 1–5 jari untuk mengukur laju rata-rata/puncak (Hz), interval (ms), dan jitter secara nyata."
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isScrollLocked) HudCyan.copy(alpha = 0.08f) else HudElevated)
                            .border(
                                width = 1.dp,
                                color = if (isScrollLocked) HudCyan.copy(alpha = 0.35f) else HudBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { isScrollLocked = !isScrollLocked }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isScrollLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = if (isScrollLocked) HudCyan else HudOrange,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text(
                                    text = if (isScrollLocked) "Kunci Halaman Saat Uji" else "Scroll Halaman Aktif",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                Text(
                                    text = if (isScrollLocked)
                                        "Gerakan sentuhan pad tidak menggeser halaman"
                                    else
                                        "Geser pad ke atas/bawah untuk menggulir halaman",
                                    fontSize = 9.5.sp,
                                    color = if (isScrollLocked) HudCyan.copy(alpha = 0.8f) else HudMuted
                                )
                            }
                        }
                        Switch(
                            checked = isScrollLocked,
                            onCheckedChange = { isScrollLocked = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = HudBlueBadge,
                                uncheckedThumbColor = HudMuted,
                                uncheckedTrackColor = HudCard
                            ),
                            modifier = Modifier.scale(0.8f)
                        )
                    }

                    TouchResponseMotionPad(
                        sample = touchSample,
                        resetToken = resetToken,
                        scrollLocked = isScrollLocked,
                        accentColorArgb = HudCyan.toArgb(),
                        ringColorArgb = HudCyan.toArgb(),
                        backgroundColorArgb = HudElevated.toArgb(),
                        hintText = hudString(R.string.hud_touch_pad_hint),
                        onMetricsUpdate = { next -> touchSample = next },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isLandscape) 180.dp else 230.dp)
                    )

                    HudStatGrid(listOf(
                        hudString(R.string.hud_touch_rate) to (touchSample.rateHz?.let { avg ->
                            val peak = touchSample.peakHz
                            if (peak != null && peak > avg) "$avg/$peak Hz" else "$avg Hz"
                        } ?: "—"),
                        hudString(R.string.hud_touch_interval) to (touchSample.intervalMs?.let {
                            String.format(Locale.US, "%.1f ms", it)
                        } ?: "—"),
                        hudString(R.string.hud_touch_fingers) to (if (touchSample.maxFingers > 0) hudString(R.string.hud_touch_fingers_val, touchSample.maxFingers) else "—")
                    ))

                    if ((touchSample.sampleCount) > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = HudElevated,
                                border = BorderStroke(1.dp, HudBorder),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        touchSample = HudTouchSample()
                                        resetToken++
                                    }
                            ) {
                                Text(
                                    text = "Reset",
                                    fontSize = 11.sp,
                                    color = HudCyan,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStatusChip(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) HudCyan.copy(alpha = 0.14f) else HudElevated,
        border = BorderStroke(1.dp, if (active) HudCyan.copy(alpha = 0.45f) else HudBorder),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            Text(
                text = text,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (active) HudCyan else HudMuted,
                maxLines = 1
            )
        }
    }
}
