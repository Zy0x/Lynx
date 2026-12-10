package com.noir.lynx.feature.battery.ui

import com.noir.lynx.core.locale.localizedUiText

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.data.BatteryDetails
import com.noir.lynx.data.ChargingConfig
import com.noir.lynx.data.TelemetryData
import com.noir.lynx.designsystem.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * ChargingHeroDisplayCard — Luxury Cyberpunk OLED Charging Display.
 *
 * Dedicated executive hero card for Dashboard:
 * - Ring Gauge: Displays Battery Level and Active Lynx Charging Mode (or Standby / Bypass).
 * - Right Banner: Displays Real Hardware Power Source & Protocol (Transsion, QC, USB-PD, VOOC, etc.).
 * - 2x2 Bento Grid: True real-time electrical telemetry (Watts, Temp, Volts, and Current).
 * - Zero Redundancy: Non-charging states are cleanly separated without duplicate labels.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChargingHeroDisplayCard(
    battery: BatteryDetails? = null,
    telemetry: TelemetryData? = null,
    chargingConfig: ChargingConfig = ChargingConfig(),
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onSelectChargingMode: ((String) -> Unit)? = null,
    onOpenBatterySettings: (() -> Unit)? = null,
    isScrollingProvider: () -> Boolean = { false },
    modifier: Modifier = Modifier
) {
    val primaryAccent = if (accentColor != Color.Unspecified) accentColor else MaterialTheme.colorScheme.primary
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val tertiaryAccent = MaterialTheme.colorScheme.tertiary
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val bypassAccent = if (isDarkSurface) Color(0xFFC084FC) else Color(0xFF7E22CE)
    val trackBgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val outlineSoft = BorderSubtle
    val tipCoreColor = TextPrimary
    val semanticWarn = SemanticWarn
    val context = LocalContext.current
    var osPlugged by remember { mutableStateOf(false) }
    var osCharging by remember { mutableStateOf(false) }
    var osLevel by remember { mutableIntStateOf(-1) }
    var showChargingModeModal by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    osPlugged = plugged > 0
                    osCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    if (level > 0) osLevel = level
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = context.registerReceiver(receiver, filter)
        sticky?.let { intent ->
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            osPlugged = plugged > 0
            osCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
            if (level > 0) osLevel = level
        }
        onDispose {
            try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
        }
    }

    // Direct Real-Time Hardware Electrical & Protocol Sampler (1.0s - 1.2s guaranteed cadence)
    var liveHardwareCurrentMa by remember { mutableIntStateOf(0) }
    var liveHardwareCurrentUa by remember { mutableStateOf(0L) }
    var liveHardwareVoltageMv by remember { mutableIntStateOf(0) }
    var liveHardwareTempC by remember { mutableFloatStateOf(0f) }
    var liveHardwareCapacity by remember { mutableIntStateOf(-1) }
    var liveHardwareSocCentiRaw by remember { mutableStateOf("") }
    var liveKernelHyperCharge by remember { mutableStateOf(false) }
    var liveKernelRfcFastTa by remember { mutableStateOf(false) }
    var liveHardwareAdapterMv by remember { mutableIntStateOf(0) }
    var liveMeasuredIbusMa by remember { mutableIntStateOf(0) }
    var liveHardwarePdActive by remember { mutableStateOf(false) }
    var liveHardwareChargeCounterUah by remember { mutableStateOf(0L) }
    var liveHardwareFullChargeUah by remember { mutableStateOf(0L) }
    var liveHardwareUsbOnline by remember { mutableIntStateOf(0) }
    var liveHardwareStatus by remember { mutableStateOf("Discharging") }
    var liveHardwareProtocol by remember { mutableStateOf("") }
    var liveChargingStateMode by remember { mutableStateOf("") }
    var liveBypassActive by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isScrollingProviderState = rememberUpdatedState(isScrollingProvider)

    LaunchedEffect(lifecycleOwner) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val currentNodes = listOf(
            File("/sys/class/power_supply/battery/current_now"),
            File("/sys/class/power_supply/bms/current_now"),
            File("/sys/class/power_supply/battery/BatteryAverageCurrent")
        )
        val voltageNodes = listOf(
            File("/sys/class/power_supply/battery/voltage_now"),
            File("/sys/class/power_supply/bms/voltage_now")
        )
        val tempNodes = listOf(
            File("/sys/class/power_supply/battery/temp"),
            File("/sys/class/power_supply/bms/temp")
        )
        val capacityNodes = listOf(
            File("/sys/class/power_supply/battery/capacity"),
            File("/sys/class/power_supply/bms/capacity")
        )
        val chargeCounterNodes = listOf(
            File("/sys/class/power_supply/battery/charge_counter"),
            File("/sys/class/power_supply/bms/charge_counter")
        )
        val fullChargeNodes = listOf(
            File("/sys/class/power_supply/battery/charge_full"),
            File("/sys/class/power_supply/bms/charge_full")
        )
        val onlineNodes = listOf(
            File("/sys/class/power_supply/usb/online"),
            File("/sys/class/power_supply/ac/online"),
            File("/sys/class/power_supply/charger/online")
        )
        val adapterVoltageNodes = listOf(
            File("/sys/devices/platform/charger/ADC_Charger_Voltage"),
            File("/sys/devices/platform/odm/odm:tran_battery/Pump_Express_VCharger"),
            File("/sys/class/power_supply/usb/voltage_now"),
            File("/sys/class/power_supply/battery/charger_voltage")
        )
        val busCurrentNodes = listOf(
            File("/sys/class/power_supply/usb/current_now"),
            File("/sys/class/power_supply/usb/input_current_now"),
            File("/sys/class/power_supply/main/current_now")
        )
        val socCentiNode = File("/proc/lynx/soc_centi")
        val lynxHyperNode = File("/proc/lynx/hyper_charge")
        val lynxStatusNode = File("/proc/lynx/status")
        val statusNodes = listOf(
            File("/sys/class/power_supply/battery/status"),
            File("/sys/class/power_supply/bms/status")
        )

        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            withContext(Dispatchers.IO) {
                while (isActive) {
            if (isScrollingProviderState.value()) {
                delay(250L)
                continue
            }
            var sampledCurrentUa = liveHardwareCurrentUa
            var sampledCurrentMa = liveHardwareCurrentMa
            var sampledVoltageMv = liveHardwareVoltageMv
            var sampledTempC = liveHardwareTempC
            var sampledCapacity = liveHardwareCapacity
            var sampledChargeCounterUah = liveHardwareChargeCounterUah
            var sampledFullChargeUah = liveHardwareFullChargeUah
            var sampledProtocol = liveHardwareProtocol
            var sampledSocCentiRaw: String
            var sampledKernelHyper: Boolean
            var sampledKernelTa = liveKernelRfcFastTa
            var sampledAdpMv = liveHardwareAdapterMv
            var sampledIbusMa = liveMeasuredIbusMa
            var sampledPdActive = liveHardwarePdActive

            // 1. Direct read of current (<0.05ms)
            var readCurrentUa: Long? = null
            for (node in currentNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        val raw = node.readText().trim().toLongOrNull()
                        if (raw != null && raw != 0L) {
                            readCurrentUa = if (kotlin.math.abs(raw) > 10_000L) raw else raw * 1000L
                            break
                        }
                    }
                } catch (_: Exception) {}
            }
            if (readCurrentUa == null && bm != null) {
                try {
                    val prop = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                    if (prop != Int.MIN_VALUE && prop != 0) {
                        readCurrentUa = if (kotlin.math.abs(prop) > 10_000) prop.toLong() else prop * 1000L
                    }
                } catch (_: Exception) {}
            }
            if (readCurrentUa != null && readCurrentUa != 0L) {
                sampledCurrentUa = readCurrentUa
                sampledCurrentMa = (readCurrentUa / 1000L).toInt()
            }

            // 2. Direct read of voltage
            for (node in voltageNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        val raw = node.readText().trim().toIntOrNull()
                        if (raw != null && raw > 0) {
                            sampledVoltageMv = if (raw > 100_000) raw / 1000 else raw
                            break
                        }
                    }
                } catch (_: Exception) {}
            }

            // 3. Direct read of temp
            for (node in tempNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        val raw = node.readText().trim().toFloatOrNull()
                        if (raw != null && raw > 0f) {
                            sampledTempC = if (raw > 1000f) raw / 1000f else if (raw > 100f) raw / 10f else raw
                            break
                        }
                    }
                } catch (_: Exception) {}
            }

            // Direct read of live hardware capacity (0..100)
            for (node in capacityNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        val cap = node.readText().trim().toIntOrNull()
                        if (cap != null && cap in 0..100) {
                            sampledCapacity = cap
                            break
                        }
                    }
                } catch (_: Exception) {}
            }

            // Keep the fuel-gauge's native µAh resolution for SOC interpolation.
            for (node in chargeCounterNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        val raw = node.readText().trim().toLongOrNull()
                        if (raw != null && raw > 0L) {
                            val uah = if (raw > 100_000L) raw else raw * 1000L
                            if (uah in 10_000L..30_000_000L) {
                                sampledChargeCounterUah = uah
                                break
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
            for (node in fullChargeNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        val raw = node.readText().trim().toLongOrNull()
                        if (raw != null && raw > 0L) {
                            val uah = if (raw > 100_000L) raw else raw * 1000L
                            if (uah in 100_000L..30_000_000L) {
                                sampledFullChargeUah = uah
                                break
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            // 4. Direct read of online & hardware status
            var anyOnline = 0
            for (node in onlineNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        if (node.readText().trim() == "1") {
                            anyOnline = 1
                            break
                        }
                    }
                } catch (_: Exception) {}
            }

            var sampledStatus = liveHardwareStatus
            for (node in statusNodes) {
                try {
                    if (node.exists() && node.canRead()) {
                        val st = node.readText().trim()
                        if (st.isNotBlank()) {
                            sampledStatus = st
                            break
                        }
                    }
                } catch (_: Exception) {}
            }

            // 5. Direct resolution of physical charger protocol
            if (anyOnline == 1 || sampledStatus.equals("Charging", ignoreCase = true)) {
                try {
                    fun safeRead(path: String): String = runCatching {
                        val f = File(path)
                        if (f.exists() && f.canRead()) f.readText().trim() else ""
                    }.getOrDefault("")

                    val mtkChgType = safeRead("/sys/devices/platform/charger/Charger_Type")
                    val peNode = safeRead("/sys/devices/platform/charger/Pump_Express")
                    val usbType = safeRead("/sys/class/power_supply/usb/type")
                    val usbRealType = safeRead("/sys/class/power_supply/usb/real_type")
                    val qcType = safeRead("/sys/class/power_supply/usb/quick_charge_type")
                    val qcomQc = safeRead("/sys/class/qcom-battery/qc_type")
                    val pdActive = safeRead("/sys/class/power_supply/usb/pd_active")
                    val typecPd = safeRead("/sys/class/typec/pd_active")
                    val typecPartnerPd = safeRead("/sys/class/typec/port0-partner/supports_usb_power_delivery")
                    val usbTypeDetails = safeRead("/sys/class/power_supply/usb/usb_type")
                    val vooc = safeRead("/sys/class/power_supply/battery/vooc_charging")
                    val miFast = safeRead("/sys/class/power_supply/battery/fastcharge_mode")

                    val ptyp = (usbRealType.ifBlank { usbType }).ifBlank { mtkChgType }
                    val qcSig = qcType.ifBlank { qcomQc }
                    val pdSig = pdActive.ifBlank { typecPd }
                    sampledPdActive = (pdSig == "1" || pdSig == "2" ||
                        typecPartnerPd.equals("yes", ignoreCase = true) ||
                        usbTypeDetails.contains("PD", ignoreCase = true) ||
                        ptyp.contains("PD", ignoreCase = true))

                    sampledAdpMv = 0
                    for (node in adapterVoltageNodes) {
                        val rawAdp = runCatching { if (node.exists() && node.canRead()) node.readText().trim().toIntOrNull() else null }.getOrNull()
                        if (rawAdp != null && rawAdp > 100) {
                            sampledAdpMv = if (rawAdp > 100_000) rawAdp / 1000 else rawAdp
                            if (sampledAdpMv >= 3500) break
                        }
                    }

                    sampledIbusMa = 0
                    for (node in busCurrentNodes) {
                        val rawIbus = runCatching { if (node.exists() && node.canRead()) node.readText().trim().toLongOrNull() else null }.getOrNull()
                        if (rawIbus != null && rawIbus > 0L) {
                            val normMa = if (rawIbus > 10_000L) rawIbus / 1000L else rawIbus
                            if (normMa in 21L..15_000L) {
                                sampledIbusMa = normMa.toInt()
                                break
                            }
                        }
                    }

                    sampledKernelTa = runCatching {
                        if (lynxStatusNode.exists() && lynxStatusNode.canRead()) {
                            lynxStatusNode.readText().lineSequence().any {
                                it.contains("Transsion RFC Fast TA") && it.trimEnd().endsWith(": 1")
                            }
                        } else false
                    }.getOrDefault(false)

                    sampledProtocol = resolveHardwareProtocolDirect(
                        rawPtyp = ptyp,
                        qcSig = qcSig,
                        pdSig = pdSig,
                        mtkChgType = mtkChgType,
                        peSig = peNode,
                        voocSig = vooc,
                        miSig = miFast,
                        typecPartnerPd = typecPartnerPd,
                        usbTypeDetails = usbTypeDetails
                    )
                } catch (_: Exception) {}
            } else {
                sampledProtocol = ""
                sampledKernelTa = false
                sampledAdpMv = 0
                sampledIbusMa = 0
                sampledPdActive = false
            }

            sampledKernelHyper = runCatching {
                lynxHyperNode.exists() && lynxHyperNode.canRead() && lynxHyperNode.readText().trim() == "1"
            }.getOrDefault(false)
            sampledSocCentiRaw = runCatching {
                if (socCentiNode.exists() && socCentiNode.canRead()) socCentiNode.readText().trim() else ""
            }.getOrDefault("")

            if (liveHardwareCurrentUa != sampledCurrentUa ||
                liveHardwareCurrentMa != sampledCurrentMa ||
                liveHardwareVoltageMv != sampledVoltageMv ||
                liveHardwareTempC != sampledTempC ||
                liveHardwareCapacity != sampledCapacity ||
                liveHardwareChargeCounterUah != sampledChargeCounterUah ||
                liveHardwareFullChargeUah != sampledFullChargeUah ||
                liveHardwareUsbOnline != anyOnline ||
                liveHardwareStatus != sampledStatus ||
                liveHardwareProtocol != sampledProtocol ||
                liveHardwareSocCentiRaw != sampledSocCentiRaw ||
                liveKernelHyperCharge != sampledKernelHyper ||
                liveKernelRfcFastTa != sampledKernelTa ||
                liveHardwareAdapterMv != sampledAdpMv ||
                liveMeasuredIbusMa != sampledIbusMa ||
                liveHardwarePdActive != sampledPdActive
            ) {
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                    if (liveHardwareCurrentUa != sampledCurrentUa) liveHardwareCurrentUa = sampledCurrentUa
                    if (liveHardwareCurrentMa != sampledCurrentMa) liveHardwareCurrentMa = sampledCurrentMa
                    if (liveHardwareVoltageMv != sampledVoltageMv) liveHardwareVoltageMv = sampledVoltageMv
                    if (liveHardwareTempC != sampledTempC) liveHardwareTempC = sampledTempC
                    if (liveHardwareCapacity != sampledCapacity) liveHardwareCapacity = sampledCapacity
                    if (liveHardwareChargeCounterUah != sampledChargeCounterUah) liveHardwareChargeCounterUah = sampledChargeCounterUah
                    if (liveHardwareFullChargeUah != sampledFullChargeUah) liveHardwareFullChargeUah = sampledFullChargeUah
                    if (liveHardwareUsbOnline != anyOnline) liveHardwareUsbOnline = anyOnline
                    if (liveHardwareStatus != sampledStatus) liveHardwareStatus = sampledStatus
                    if (liveHardwareProtocol != sampledProtocol) liveHardwareProtocol = sampledProtocol
                    if (liveHardwareSocCentiRaw != sampledSocCentiRaw) liveHardwareSocCentiRaw = sampledSocCentiRaw
                    if (liveKernelHyperCharge != sampledKernelHyper) liveKernelHyperCharge = sampledKernelHyper
                    if (liveKernelRfcFastTa != sampledKernelTa) liveKernelRfcFastTa = sampledKernelTa
                    if (liveHardwareAdapterMv != sampledAdpMv) liveHardwareAdapterMv = sampledAdpMv
                    if (liveMeasuredIbusMa != sampledIbusMa) liveMeasuredIbusMa = sampledIbusMa
                    if (liveHardwarePdActive != sampledPdActive) liveHardwarePdActive = sampledPdActive
                }
            }

            // 6. Direct sample of native lynxd charging state file (/dev/lynx_charging_state)
            try {
                var sampledMode = liveChargingStateMode
                val sampledBypass: Boolean
                val chgStateFile = File("/dev/lynx_charging_state")
                if (chgStateFile.exists() && chgStateFile.canRead()) {
                    val line = chgStateFile.readText().trim()
                    val rawMode = line.substringBefore(" ").substringAfter("state=").trim()
                    if (rawMode.isNotBlank()) {
                        sampledMode = when {
                            rawMode.startsWith("cool") -> "cool"
                            rawMode.startsWith("hyper") -> "hyper"
                            rawMode.startsWith("custom") -> "custom"
                            rawMode.startsWith("standard") -> "standard"
                            else -> ""
                        }
                        sampledBypass = rawMode.startsWith("bypass")
                    } else {
                        sampledBypass = File("/dev/lynx_bypass_active").exists()
                    }
                } else {
                    sampledBypass = File("/dev/lynx_bypass_active").exists()
                }
                if (liveChargingStateMode != sampledMode || liveBypassActive != sampledBypass) {
                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                        if (liveChargingStateMode != sampledMode) liveChargingStateMode = sampledMode
                        if (liveBypassActive != sampledBypass) liveBypassActive = sampledBypass
                    }
                }
            } catch (_: Exception) {}

                    delay(if (sampledStatus.equals("Charging", ignoreCase = true) || anyOnline == 1) 1000L else 2000L) // Fast 1.0s cadence while charging, calm 2.0s idle
                }
            }
        }
    }

    val batt = battery ?: BatteryDetails()
    val tel = telemetry ?: TelemetryData()

    val rawCurrentMa = when {
        liveHardwareCurrentMa != 0 -> liveHardwareCurrentMa
        batt.currentMa != 0 -> batt.currentMa
        else -> tel.battCurrentMa
    }

    val isHwPlugged = (liveHardwareUsbOnline == 1) || osPlugged
    val isHwStatusCharging = liveHardwareStatus.equals("Charging", ignoreCase = true) || osCharging
    val isHwStatusDischarging = liveHardwareStatus.equals("Discharging", ignoreCase = true)

    // Definitively check plugged: If OS and sysfs report offline and status is Discharging, it is 100% unplugged
    val isPlugged = (isHwPlugged || (isHwStatusCharging && rawCurrentMa > 50)) &&
            !(isHwStatusDischarging && !isHwPlugged && rawCurrentMa <= 0)

    // Ground-Truth Physical Electrical Flow Guard:
    // A battery cannot be in bypass (0mA) if the kernel reports active Charging status and significant electrical current (>150mA) is flowing into it.
    val isHardwareActivelyCharging = isHwStatusCharging && rawCurrentMa > 150
    val hasBypassIntentOrMarker = liveBypassActive || batt.isBypassActive || chargingConfig.bypassEnabled || batt.isSmartLimitLatched
    val isBypass = isPlugged && hasBypassIntentOrMarker && !isHardwareActivelyCharging

    // Charging is strictly active ONLY if plugged, not in bypass, and electrical flow is positive or not discharging
    val isCharging = isPlugged && !isBypass && (!isHwStatusDischarging || rawCurrentMa > 50)

    // Base Integer Battery Level (Direct Hardware Ground Truth prioritized)
    val baseLevel = (if (liveHardwareCapacity in 0..100) liveHardwareCapacity else if (osLevel in 0..100) osLevel else if (batt.level > 0) batt.level else tel.battLevel).coerceIn(0, 100)

    val remainingChargeUah = liveHardwareChargeCounterUah.takeIf { it > 0L }
        ?: (batt.chargeCounterMah.toLong() * 1000L)
    val fullChargeUah = liveHardwareFullChargeUah.takeIf { it > 0L }
        ?: (batt.fullChargeCapacityMah.toLong() * 1000L)
    val effectiveCurrentMa = when {
        isBypass || !isCharging -> 0f
        rawCurrentMa > 50 -> rawCurrentMa.toFloat()
        batt.adapterCurrentMa > 50 -> batt.adapterCurrentMa.toFloat()
        batt.chargerWatt > 1f && batt.voltageMv > 3000 -> (batt.chargerWatt * 1_000_000f) / batt.voltageMv.toFloat()
        else -> 0f
    }

    // Hardware Electrical Telemetry Calculations
    val liveVolts = (if (liveHardwareVoltageMv > 0) liveHardwareVoltageMv else if (batt.voltageMv > 0) batt.voltageMv else tel.battVoltMv) / 1000f
    val liveWatts = if (isBypass) 0.0f else if (tel.battWatt > 0.05f) tel.battWatt else {
        ((liveVolts * (if (isCharging) effectiveCurrentMa else kotlin.math.abs(rawCurrentMa.toFloat()))) / 1000f)
    }
    val effectiveAdapterMv = if (liveHardwareAdapterMv > 0) liveHardwareAdapterMv else batt.adapterVoltageMv
    val bypassBusMa = liveMeasuredIbusMa.takeIf { it > 20 }
        ?: batt.adapterCurrentMa.takeIf { it in 21..15_000 }
        ?: 0
    val bypassBusWatts = if (isBypass && bypassBusMa > 20 && effectiveAdapterMv >= 3500) {
        (effectiveAdapterMv.toFloat() * bypassBusMa.toFloat()) / 1_000_000f
    } else 0f
    val effectiveRfcFastTa = liveKernelRfcFastTa || batt.kernelRfcFastTa
    val activeChargingModePreview = when {
        chargingConfig.chargingMode.equals("hyper", ignoreCase = true) || chargingConfig.extremeChargingEnabled -> "hyper"
        liveChargingStateMode.isNotBlank() && !liveChargingStateMode.startsWith("bypass") -> liveChargingStateMode
        chargingConfig.chargingMode.isNotBlank() -> chargingConfig.chargingMode.lowercase()
        else -> "standard"
    }
    val isFastHardwareProtocol = HyperSocPrecision.isFastHardwareProtocolName(liveHardwareProtocol) ||
        HyperSocPrecision.isFastHardwareProtocolName(batt.fastChargeProtocol)
    val isHyperDecimalSupported = HyperSocPrecision.isHyperDecimalChargingEligible(
        isCharging = isCharging,
        isBypass = isBypass,
        baseLevel = baseLevel,
        liveWatts = liveWatts,
        effectiveCurrentMa = effectiveCurrentMa,
        adapterVoltageMv = effectiveAdapterMv,
        kernelRfcFastTa = effectiveRfcFastTa,
        isPdContract = liveHardwarePdActive,
        isFastHardwareProtocol = isFastHardwareProtocol,
        activeChargingMode = activeChargingModePreview,
        kernelHyperCharge = liveKernelHyperCharge
    )

    val kernelAnchorCenti = remember(liveHardwareSocCentiRaw, batt.capacityCenti, baseLevel) {
        HyperSocPrecision.parseKernelSocCenti(liveHardwareSocCentiRaw, baseLevel)
            ?: batt.capacityCenti.takeIf { it in (baseLevel * 100)..(if (baseLevel >= 100) 10_000 else baseLevel * 100 + 99) }
    }
    val coulombAnchorCenti = remember(remainingChargeUah, fullChargeUah, baseLevel, kernelAnchorCenti) {
        if (kernelAnchorCenti != null) null
        else HyperSocPrecision.resolveSubpercentFromCoulomb(remainingChargeUah, fullChargeUah, baseLevel)
    }
    val resolvedAnchorCenti = kernelAnchorCenti ?: coulombAnchorCenti
    val resolvedTier = when {
        kernelAnchorCenti != null -> 1
        coulombAnchorCenti != null -> 2
        else -> 3
    }

    val anchorCentiState = rememberUpdatedState(resolvedAnchorCenti)
    val sourceTierState = rememberUpdatedState(resolvedTier)
    val baseLevelState = rememberUpdatedState(baseLevel)
    val rawCurrentMaState = rememberUpdatedState(rawCurrentMa)
    val fullChargeUahState = rememberUpdatedState(fullChargeUah)
    var precisionState by remember { mutableStateOf(HyperSocPrecisionState()) }

    // Visual 250ms ticker ONLY active when foregrounded & genuine Hyper/Turbo Fast Charge is supported.
    // Anchored strictly to baseLevel & hardware centi-SOC with monotonic hold and micro-horizon brake.
    LaunchedEffect(lifecycleOwner, isHyperDecimalSupported, baseLevel) {
        if (!isHyperDecimalSupported) {
            precisionState = HyperSocPrecisionState(
                baseLevel = baseLevel,
                displayFloatCenti = (baseLevel * 100).toDouble(),
                displayCenti = baseLevel * 100,
                lastAnchorCenti = resolvedAnchorCenti ?: -1,
                sourceTier = resolvedTier
            )
            return@LaunchedEffect
        }

        precisionState = HyperSocPrecision.stepHyperSocCenti(
            prev = if (precisionState.baseLevel == baseLevel) precisionState else HyperSocPrecisionState(),
            baseLevel = baseLevel,
            anchorCenti = anchorCentiState.value,
            sourceTier = sourceTierState.value,
            elapsedSeconds = 0.0,
            rawCurrentMa = rawCurrentMaState.value,
            fullChargeUah = fullChargeUahState.value
        )

        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastTickNs = System.nanoTime()
            while (isActive) {
                delay(250L)
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastTickNs).coerceAtLeast(0L) / 1_000_000_000.0).coerceIn(0.05, 1.5)
                lastTickNs = nowNs
                precisionState = HyperSocPrecision.stepHyperSocCenti(
                    prev = precisionState,
                    baseLevel = baseLevelState.value,
                    anchorCenti = anchorCentiState.value,
                    sourceTier = sourceTierState.value,
                    elapsedSeconds = dt,
                    rawCurrentMa = rawCurrentMaState.value,
                    fullChargeUah = fullChargeUahState.value
                )
            }
        }
    }

    val clampedDisplayCenti = if (isHyperDecimalSupported) {
        val low = baseLevel * 100
        val high = if (baseLevel >= 100) 10_000 else low + 99
        precisionState.displayCenti.coerceIn(low, high)
    } else {
        baseLevel * 100
    }

    // Strictly anchored to baseLevel so integer NEVER desyncs with status bar:
    val integerStr = baseLevel.toString()
    val decimalStr = if (isHyperDecimalSupported) {
        String.format(Locale.US, ".%02d", clampedDisplayCenti % 100)
    } else ""
    val displayedSoc = if (isHyperDecimalSupported) {
        clampedDisplayCenti.toFloat() / 100f
    } else {
        baseLevel.toFloat()
    }

    val animatedSocState = animateFloatAsState(
        targetValue = displayedSoc,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "battery_soc_ring"
    )


    val tempFloat = when {
        liveHardwareTempC > 0f -> liveHardwareTempC
        batt.realPhysicalTempC > 0f -> batt.realPhysicalTempC
        tel.temp.toFloatOrNull() != null && tel.temp.toFloat() > 0f -> tel.temp.toFloat()
        else -> 28f
    }
    val tempColor = when {
        tempFloat >= 60f -> SemanticDanger
        tempFloat >= 45f -> SemanticWarn
        else -> SemanticSafe
    }

    val hasTranHw = remember {
        File("/sys/devices/platform/odm/odm:tran_battery").exists() ||
        File("/sys/devices/platform/tran_battery").exists() ||
        File("/sys/bus/i2c/drivers/rt9759").exists() ||
        File("/sys/devices/platform/charger/BN_TestMode").exists()
    }

    val hasXiaomiHw = remember {
        File("/sys/class/power_supply/battery/fastcharge_mode").exists() ||
        File("/sys/class/thermal/thermal_message").exists() ||
        File("/sys/class/power_supply/battery/turbo_power").exists() ||
        File("/sys/bus/i2c/drivers/ln8000").exists() ||
        File("/sys/bus/i2c/drivers/sc8551").exists()
    }

    val hasOplusHw = remember {
        File("/sys/class/power_supply/battery/vooc_charging").exists() ||
        File("/sys/class/oplus_chg").exists()
    }

    val hasSamsungHw = remember {
        File("/sys/class/power_supply/sec-battery").exists() ||
        File("/sys/class/sec/sec-battery").exists()
    }

    val hasQcomHw = remember {
        File("/sys/class/qcom-battery").exists() ||
        File("/sys/class/power_supply/bms").exists() ||
        File("/sys/devices/soc0").exists() ||
        File("/sys/class/kgsl").exists() ||
        File("/sys/bus/platform/drivers/pm8150b_charger").exists()
    }

    val isTranssionBrand = remember(hasTranHw, hasXiaomiHw, hasOplusHw, hasSamsungHw, hasQcomHw) {
        val m = android.os.Build.MANUFACTURER.uppercase(Locale.US)
        val b = android.os.Build.BRAND.uppercase(Locale.US)
        hasTranHw || (!hasXiaomiHw && !hasOplusHw && !hasSamsungHw && !hasQcomHw &&
                (m.contains("INFINIX") || m.contains("TECNO") || m.contains("TRANSSION") ||
                 b.contains("INFINIX") || b.contains("TECNO")))
    }

    val isXiaomiBrand = remember(hasTranHw, hasXiaomiHw, hasOplusHw, hasSamsungHw, hasQcomHw) {
        val m = android.os.Build.MANUFACTURER.uppercase(Locale.US)
        val b = android.os.Build.BRAND.uppercase(Locale.US)
        (hasXiaomiHw && !hasTranHw) || (!hasTranHw && !hasOplusHw && !hasSamsungHw && !hasQcomHw &&
                (m.contains("XIAOMI") || b.contains("XIAOMI") || b.contains("REDMI") || b.contains("POCO")))
    }

    val isSamsungBrand = remember(hasTranHw, hasXiaomiHw, hasOplusHw, hasSamsungHw) {
        val m = android.os.Build.MANUFACTURER.uppercase(Locale.US)
        val b = android.os.Build.BRAND.uppercase(Locale.US)
        (hasSamsungHw && !hasTranHw && !hasXiaomiHw) || (!hasTranHw && !hasXiaomiHw &&
                (m.contains("SAMSUNG") || b.contains("SAMSUNG")))
    }

    val isOppoRealmeBrand = remember(hasTranHw, hasXiaomiHw, hasOplusHw, hasSamsungHw) {
        val m = android.os.Build.MANUFACTURER.uppercase(Locale.US)
        val b = android.os.Build.BRAND.uppercase(Locale.US)
        (hasOplusHw && !hasTranHw && !hasXiaomiHw) || (!hasTranHw && !hasXiaomiHw &&
                (m.contains("OPPO") || m.contains("REALME") || m.contains("ONEPLUS") ||
                 b.contains("OPPO") || b.contains("REALME") || b.contains("ONEPLUS")))
    }

    val isQualcommBrand = remember(hasTranHw, hasXiaomiHw, hasOplusHw, hasSamsungHw, hasQcomHw) {
        val m = android.os.Build.MANUFACTURER.uppercase(Locale.US)
        val b = android.os.Build.BRAND.uppercase(Locale.US)
        (!hasTranHw && !hasXiaomiHw && !hasOplusHw && !hasSamsungHw) &&
                (hasQcomHw || m.contains("SONY") || b.contains("SONY") ||
                 m.contains("QUALCOMM") || b.contains("QUALCOMM") ||
                 m.contains("MOTOROLA") || b.contains("MOTO") ||
                 android.os.Build.HARDWARE.contains("qcom", ignoreCase = true) ||
                 android.os.Build.BOARD.contains("msm", ignoreCase = true) ||
                 android.os.Build.BOARD.contains("kona", ignoreCase = true) ||
                 android.os.Build.BOARD.contains("taro", ignoreCase = true))
    }

    val isPropsSpoofed = remember(hasTranHw, hasXiaomiHw, hasQcomHw) {
        val m = android.os.Build.MANUFACTURER.uppercase(Locale.US)
        val b = android.os.Build.BRAND.uppercase(Locale.US)
        batt.isPropsSpoofed ||
        (hasTranHw && (m.contains("XIAOMI") || b.contains("XIAOMI") || b.contains("REDMI") || b.contains("POCO") || m.contains("GOOGLE") || b.contains("GOOGLE") || m.contains("ASUS") || b.contains("ASUS") || m.contains("SONY") || b.contains("SONY"))) ||
        (hasXiaomiHw && (m.contains("INFINIX") || b.contains("INFINIX") || m.contains("GOOGLE") || b.contains("GOOGLE") || m.contains("ASUS") || b.contains("ASUS") || m.contains("SONY") || b.contains("SONY"))) ||
        (hasQcomHw && (m.contains("INFINIX") || b.contains("INFINIX") || m.contains("TECNO") || b.contains("TECNO")))
    }

    // Resolved Hardware Protocol Name for Banner
    val detectedProtocolName = remember(isPlugged, batt.fastChargeProtocol, liveHardwareProtocol, isTranssionBrand, isXiaomiBrand, isSamsungBrand, isOppoRealmeBrand, isQualcommBrand) {
        when {
            !isPlugged -> "Baterai Internal (Li-Ion)"
            batt.fastChargeProtocol.isNotBlank() && !batt.fastChargeProtocol.contains("Battery", true) -> {
                if (isXiaomiBrand && !isTranssionBrand && batt.fastChargeProtocol.contains("Transsion", ignoreCase = true)) {
                    "Xiaomi TurboCharge"
                } else if (isSamsungBrand && !isTranssionBrand && batt.fastChargeProtocol.contains("Transsion", ignoreCase = true)) {
                    "Samsung Fast Charging"
                } else if (isOppoRealmeBrand && !isTranssionBrand && batt.fastChargeProtocol.contains("Transsion", ignoreCase = true)) {
                    "SuperVOOC / Fast Charge"
                } else if (isQualcommBrand && !isTranssionBrand && batt.fastChargeProtocol.contains("Transsion", ignoreCase = true)) {
                    "Qualcomm Quick Charge"
                } else {
                    batt.fastChargeProtocol
                }
            }
            liveHardwareProtocol.isNotBlank() && !liveHardwareProtocol.contains("Standar") -> {
                if (isXiaomiBrand && !isTranssionBrand && liveHardwareProtocol.contains("Transsion", ignoreCase = true)) {
                    "Xiaomi TurboCharge"
                } else if (isSamsungBrand && !isTranssionBrand && liveHardwareProtocol.contains("Transsion", ignoreCase = true)) {
                    "Samsung Fast Charging"
                } else if (isOppoRealmeBrand && !isTranssionBrand && liveHardwareProtocol.contains("Transsion", ignoreCase = true)) {
                    "SuperVOOC / Fast Charge"
                } else if (isQualcommBrand && !isTranssionBrand && liveHardwareProtocol.contains("Transsion", ignoreCase = true)) {
                    "Qualcomm Quick Charge"
                } else {
                    liveHardwareProtocol
                }
            }
            isTranssionBrand -> "Transsion Super Charge (PE+)"
            isXiaomiBrand -> "Xiaomi Fast Charging"
            isSamsungBrand -> "Samsung Fast Charging"
            isOppoRealmeBrand -> "Fast Charging"
            isQualcommBrand -> "Qualcomm Quick Charge"
            else -> "Adaptor Daya Eksternal"
        }
    }

    // Active Lynx Charging Mode Resolution (Single Source of Truth)
    val activeChargingMode = remember(liveChargingStateMode, chargingConfig.chargingMode, chargingConfig.extremeChargingEnabled, chargingConfig.limitCurrentMa) {
        when {
            chargingConfig.chargingMode.equals("hyper", ignoreCase = true) || chargingConfig.extremeChargingEnabled -> "hyper"
            chargingConfig.chargingMode.equals("cool", ignoreCase = true) -> "cool"
            chargingConfig.chargingMode.equals("custom", ignoreCase = true) -> "custom"
            liveChargingStateMode.isNotBlank() && !liveChargingStateMode.startsWith("bypass") -> liveChargingStateMode
            chargingConfig.chargingMode.isNotBlank() -> chargingConfig.chargingMode.lowercase()
            chargingConfig.limitCurrentMa in 500..2500 -> "cool"
            chargingConfig.limitCurrentMa > 2500 && chargingConfig.limitCurrentMa != 6000 -> "custom"
            else -> "standard"
        }
    }

    // Unified MD3-compatible semantic mode accent colors (consistent across Card Border, Header, Ring, Banner, & Pill)
    val hyperAccent = semanticWarn // Signature warm Hyper Amber/Orange tuned for both Dark & Light MD3
    val targetSoc = if (chargingConfig.autoCutEnabled) chargingConfig.maxBatteryPercent.coerceIn(50, 100) else 100
    val remainingPct = (targetSoc - baseLevel).coerceAtLeast(0)
    val etaFullMah = if (fullChargeUah in 100_000L..30_000_000L) {
        fullChargeUah / 1000f
    } else {
        batt.fullChargeCapacityMah.takeIf { it in 500..20_000 }?.toFloat() ?: 0f
    }
    val etaMinutes = if (isCharging && !isBypass && effectiveCurrentMa > 200f && etaFullMah > 0f && remainingPct > 0) {
        ((remainingPct / 100.0) * (etaFullMah / effectiveCurrentMa) * 60.0).roundToInt()
    } else 0
    val etaDuration = when {
        etaMinutes in 1..59 -> "~$etaMinutes mnt"
        etaMinutes in 60..600 -> "~${etaMinutes / 60} jam ${etaMinutes % 60} mnt"
        else -> ""
    }
    val modeInfo = remember(isPlugged, isBypass, isCharging, bypassBusMa, detectedProtocolName, baseLevel, batt.isSmartLimitLatched, etaDuration, activeChargingMode, isPropsSpoofed, chargingConfig.limitCurrentMa, chargingConfig.autoCutEnabled, targetSoc, primaryAccent, secondaryAccent, tertiaryAccent, hyperAccent, bypassAccent) {
        when {
            !isPlugged -> {
                val standbyDesc = if (chargingConfig.autoCutEnabled && targetSoc < 100) {
                    "Aktif saat charger dicolok • Cutoff $targetSoc%"
                } else {
                    "Aktif saat charger dicolok"
                }
                when (activeChargingMode) {
                    "hyper" -> ChargingDisplayMode(
                        title = "Pengisian Hyper",
                        description = standbyDesc,
                        badgeColor = hyperAccent,
                        badgeBg = hyperAccent.copy(alpha = 0.14f),
                        icon = Icons.Default.Bolt
                    )
                    "cool" -> ChargingDisplayMode(
                        title = "Pengisian Sejuk",
                        description = standbyDesc,
                        badgeColor = secondaryAccent,
                        badgeBg = secondaryAccent.copy(alpha = 0.14f),
                        icon = Icons.Default.AcUnit
                    )
                    "custom" -> ChargingDisplayMode(
                        title = "Pengisian Kustom",
                        description = standbyDesc,
                        badgeColor = tertiaryAccent,
                        badgeBg = tertiaryAccent.copy(alpha = 0.14f),
                        icon = Icons.Default.Tune
                    )
                    else -> ChargingDisplayMode(
                        title = "Pengisian Standar",
                        description = standbyDesc,
                        badgeColor = primaryAccent,
                        badgeBg = primaryAccent.copy(alpha = 0.14f),
                        icon = Icons.Default.BatteryStd
                    )
                }
            }
            isBypass -> ChargingDisplayMode(
                title = "Bypass Charging",
                description = if (bypassBusMa > 20) "Daya langsung ke mesin • 0 mA ke sel" else "VSYS aktif dari adaptor (0 mA ke sel)",
                badgeColor = bypassAccent,
                badgeBg = bypassAccent.copy(alpha = 0.14f),
                icon = Icons.Default.Shield
            )
            else -> {
                val badgeCol = when (activeChargingMode) {
                    "hyper" -> hyperAccent
                    "cool" -> secondaryAccent
                    "custom" -> tertiaryAccent
                    else -> primaryAccent
                }
                val badgeB = badgeCol.copy(alpha = 0.14f)
                val isSmartCutLatched = chargingConfig.autoCutEnabled && targetSoc < 100 && batt.isSmartLimitLatched
                val baseDesc = when {
                    isSmartCutLatched -> "Auto-Cut $targetSoc% aktif"
                    !isCharging && baseLevel >= 100 -> "Baterai penuh 100%"
                    etaDuration.isNotEmpty() -> if (targetSoc < 100) "Estimasi $targetSoc%: $etaDuration" else "Estimasi penuh: $etaDuration"
                    isCharging -> "Menghitung estimasi charging..."
                    else -> "Daya terhubung"
                }
                val desc = if (isPropsSpoofed) "$baseDesc • 🛡️ Anti-Spoof" else baseDesc
                ChargingDisplayMode(
                    title = detectedProtocolName,
                    description = desc,
                    badgeColor = badgeCol,
                    badgeBg = badgeB,
                    icon = Icons.Default.Bolt
                )
            }
        }
    }
    val ringAccent = modeInfo.badgeColor

    // Layered charge animation: when plugged in or in bypass, energy sparks smoothly orbit the dial and glow breathes.
    // Dynamic orbit speed tuned per mode: Hyper (1800ms energetic), Standard/Bypass (2400ms balanced), Cool (3000ms calm).
    // When unplugged on battery, transitions are idle to ensure zero VSync wakeups and preserve battery.
    val orbitDuration = remember(isBypass, activeChargingMode) {
        when {
            isBypass -> 2400
            activeChargingMode == "hyper" -> 1800
            activeChargingMode == "cool" -> 3000
            else -> 2400
        }
    }

    val (ringAlphaState, orbitAngleState) = if (isLifecycleResumed && (isCharging || isBypass)) {
        val infiniteTransition = rememberInfiniteTransition(label = "charging_glow_ring")
        val alpha = infiniteTransition.animateFloat(
            initialValue = 0.70f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "ring_pulse"
        )
        val angle = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = orbitDuration, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "charge_orbit"
        )
        Pair(alpha, angle)
    } else {
        Pair(
            remember { mutableFloatStateOf(0.70f) },
            remember { mutableFloatStateOf(0f) }
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            0.8.dp,
            if (isPlugged || isBypass || activeChargingMode == "hyper") ringAccent.copy(alpha = 0.35f)
            else BorderSubtle
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            // Header Row matching RC426 (rn7_check_now.png) uppercase sleek header + optional compact Detail link
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (isPlugged) Icons.Default.Bolt else Icons.Default.BatteryFull,
                        contentDescription = null,
                        tint = ringAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            isHyperDecimalSupported && activeChargingMode == "hyper" -> "TAMPILAN PENGISIAN HYPER"
                            isHyperDecimalSupported -> "TAMPILAN PENGISIAN TURBO"
                            isPlugged -> "STATUS PENGISIAN DAYA"
                            else -> "STATUS DAYA & BATERAI"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isHyperDecimalSupported) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = ringAccent.copy(alpha = 0.14f),
                            border = BorderStroke(0.6.dp, ringAccent.copy(alpha = 0.38f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.5.dp, vertical = 1.5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(4.5.dp)
                                        .clip(CircleShape)
                                        .background(ringAccent.copy(alpha = ringAlphaState.value))
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = "0.01%",
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ringAccent,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                if (onOpenBatterySettings != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onOpenBatterySettings)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Detail",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Horizontal Split: Ring Gauge on Left (108dp), Protocol Banner & Compact Metrics 2x2 on Right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Central Ring Gauge: Battery Percentage & Active Lynx Charging Mode
                Box(
                    modifier = Modifier.size(108.dp),
                    contentAlignment = Alignment.Center
                ) {
                key(ringAccent, secondaryAccent, tertiaryAccent, trackBgColor, outlineSoft, tipCoreColor) {
                    // Layer 1: Cached recessed bezel, notches, and two-tone MD3 energy gradient arc
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val canvasSize = size.minDimension
                                val strokeW = 5.5.dp.toPx()
                                val glowW = 10.dp.toPx()
                                val radius = (canvasSize - glowW) / 2f
                                val orbitRadius = radius + 3.dp.toPx()
                                val centerOffset = Offset(size.width / 2f, size.height / 2f)
                                val trackStroke = Stroke(width = strokeW)
                                val guideStroke = Stroke(width = 0.75.dp.toPx())
                                val orbitRailStroke = Stroke(width = 0.8.dp.toPx())
                                val arcStroke = Stroke(width = strokeW, cap = StrokeCap.Round)
                                val outerGuideRadius = radius + (strokeW / 2f) + 1.dp.toPx()
                                val innerGuideRadius = radius - (strokeW / 2f) - 1.dp.toPx()
                                val notchRadius = 1.2.dp.toPx()
                                val notchOffsets = listOf(-90f, 0f, 90f, 180f).map { na ->
                                    val nRad = Math.toRadians(na.toDouble()).toFloat()
                                    Offset(
                                        centerOffset.x + radius * cos(nRad),
                                        centerOffset.y + radius * sin(nRad)
                                    )
                                }
                                val primaryColor = ringAccent
                                val guideOuterColor = outlineSoft.copy(alpha = 0.70f)
                                val guideInnerColor = outlineSoft.copy(alpha = 0.45f)
                                val notchColor = outlineSoft
                                val orbitRailColor = primaryColor.copy(alpha = 0.12f)
                                val startColor = if (isBypass) semanticWarn else tertiaryAccent.copy(alpha = 0.88f)
                                val arcBrush = Brush.linearGradient(
                                    colors = listOf(startColor, primaryColor),
                                    start = Offset(centerOffset.x, centerOffset.y - radius),
                                    end = Offset(centerOffset.x, centerOffset.y + radius)
                                )

                                onDrawBehind {
                                    val sweepAngle = (animatedSocState.value * 3.6f).coerceIn(1.5f, 360f)

                                    drawCircle(
                                        color = trackBgColor,
                                        radius = radius,
                                        center = centerOffset,
                                        style = trackStroke
                                    )
                                    drawCircle(
                                        color = guideOuterColor,
                                        radius = outerGuideRadius,
                                        center = centerOffset,
                                        style = guideStroke
                                    )
                                    drawCircle(
                                        color = guideInnerColor,
                                        radius = innerGuideRadius,
                                        center = centerOffset,
                                        style = guideStroke
                                    )
                                    drawCircle(
                                        color = orbitRailColor,
                                        radius = orbitRadius,
                                        center = centerOffset,
                                        style = orbitRailStroke
                                    )
                                    for (notchOffset in notchOffsets) {
                                        drawCircle(
                                            color = notchColor,
                                            radius = notchRadius,
                                            center = notchOffset
                                        )
                                    }
                                    drawArc(
                                        brush = arcBrush,
                                        startAngle = -90f,
                                        sweepAngle = sweepAngle,
                                        useCenter = false,
                                        style = arcStroke
                                    )
                                }
                            }
                    )

                    // Layer 2: Zero-alloc animated halo, orbiting energy sparks, bypass comet & tip bead
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val canvasSize = size.minDimension
                                val glowW = 10.dp.toPx()
                                val radius = (canvasSize - glowW) / 2f
                                val orbitRadius = radius + 3.dp.toPx()
                                val centerOffset = Offset(size.width / 2f, size.height / 2f)
                                val glowStroke = Stroke(width = glowW, cap = StrokeCap.Round)
                                val cometStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                val primaryColor = ringAccent
                                val bypassCometBaseColor = semanticWarn
                                val tipAuraBaseRadius = 4.5.dp.toPx()
                                val tipCoreRadius = 2.2.dp.toPx()
                                val sparkOuterRadii = FloatArray(3) { t -> (5.5f - t * 0.7f).dp.toPx() }
                                val sparkInnerRadii = FloatArray(3) { t -> (2.1f - t * 0.35f).dp.toPx() }

                                onDrawBehind {
                                    val ringAlpha = ringAlphaState.value
                                    val orbitAngle = orbitAngleState.value
                                    val sweepAngle = (animatedSocState.value * 3.6f).coerceIn(1.5f, 360f)

                                    if (isCharging || isBypass) {
                                        drawArc(
                                            color = primaryColor.copy(alpha = 0.16f * ringAlpha),
                                            startAngle = -90f,
                                            sweepAngle = sweepAngle,
                                            useCenter = false,
                                            style = glowStroke
                                        )
                                    }

                                    if (isCharging) {
                                        for (trail in 0..2) {
                                            val angle = Math.toRadians((orbitAngle - 90f - trail * 9f).toDouble())
                                            val sparkCenter = Offset(
                                                centerOffset.x + orbitRadius * cos(angle).toFloat(),
                                                centerOffset.y + orbitRadius * sin(angle).toFloat()
                                            )
                                            val fade = (1f - trail * 0.27f) * ringAlpha
                                            drawCircle(
                                                color = primaryColor.copy(alpha = 0.24f * fade),
                                                radius = sparkOuterRadii[trail],
                                                center = sparkCenter
                                            )
                                            drawCircle(
                                                color = if (trail == 0) tipCoreColor.copy(alpha = fade) else primaryColor.copy(alpha = fade),
                                                radius = sparkInnerRadii[trail],
                                                center = sparkCenter
                                            )
                                        }
                                    } else if (isBypass) {
                                        drawArc(
                                            color = bypassCometBaseColor.copy(alpha = 0.35f + 0.25f * ringAlpha),
                                            startAngle = orbitAngle - 90f,
                                            sweepAngle = 54f,
                                            useCenter = false,
                                            style = cometStroke
                                        )
                                    }

                                    val tipAngleRad = Math.toRadians((-90f + sweepAngle).toDouble()).toFloat()
                                    val tipOffset = Offset(
                                        centerOffset.x + radius * cos(tipAngleRad),
                                        centerOffset.y + radius * sin(tipAngleRad)
                                    )
                                    drawCircle(
                                        color = primaryColor.copy(alpha = if (isCharging) 0.50f * ringAlpha else 0.40f),
                                        radius = tipAuraBaseRadius * (if (isCharging) ringAlpha else 1.0f),
                                        center = tipOffset
                                    )
                                    drawCircle(
                                        color = tipCoreColor,
                                        radius = tipCoreRadius,
                                        center = tipOffset
                                    )
                                }
                            }
                    )

                    // Inner Dial Face (88dp balanced dial for crisp 2-decimal Hyper/Turbo typography)
                    val dialTop = MaterialTheme.colorScheme.surfaceContainerHigh
                    val dialBottom = MaterialTheme.colorScheme.surfaceContainerLowest
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        dialTop,
                                        dialBottom
                                    )
                                )
                            )
                            .border(
                                0.8.dp,
                                ringAccent.copy(alpha = if (isCharging) 0.35f else 0.22f),
                                CircleShape
                            )
                            .clickable { showChargingModeModal = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            // Main Percentage Row (2-decimal tabular display ONLY when Hyper/Turbo Fast Charge active)
                            val showDecimals = decimalStr.isNotEmpty()
                            val intFontSize = when {
                                showDecimals && baseLevel >= 100 -> 19.sp
                                showDecimals -> 22.sp
                                else -> 25.sp
                            }
                            val intLineHeight = when {
                                showDecimals && baseLevel >= 100 -> 21.sp
                                showDecimals -> 24.sp
                                else -> 27.sp
                            }
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = integerStr,
                                    fontSize = intFontSize,
                                    lineHeight = intLineHeight,
                                    fontWeight = FontWeight.Black,
                                    color = TextPrimary,
                                    fontFamily = FontFamily.SansSerif,
                                    letterSpacing = (-0.8).sp,
                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                )
                                Row(
                                    modifier = Modifier.padding(bottom = 2.dp, start = 1.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    if (showDecimals) {
                                        Text(
                                            text = decimalStr,
                                            fontSize = if (baseLevel >= 100) 10.sp else 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = ringAccent,
                                            fontFamily = FontFamily.Monospace,
                                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                        )
                                    }
                                    Text(
                                        text = "%",
                                        fontSize = if (showDecimals) 9.5.sp else 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isCharging || isBypass) ringAccent.copy(alpha = 0.85f) else TextSecondary.copy(alpha = 0.85f),
                                        fontFamily = FontFamily.SansSerif,
                                        modifier = Modifier.padding(start = 0.5.dp)
                                    )
                                }
                            }

                            if (isCharging || isBypass) {
                                Spacer(Modifier.height(3.dp))

                                val ringModeText = when {
                                    isBypass -> "BYPASS"
                                    activeChargingMode == "hyper" -> "HYPER"
                                    isHyperDecimalSupported -> "TURBO"
                                    activeChargingMode == "cool" -> "COOL"
                                    activeChargingMode == "custom" -> "CUSTOM"
                                    else -> "STD"
                                }
                                val activePillColor = ringAccent

                                Surface(
                                    shape = CircleShape,
                                    color = activePillColor.copy(alpha = 0.14f),
                                    border = BorderStroke(0.75.dp, activePillColor.copy(alpha = 0.42f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 5.5.dp, vertical = 1.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = modeInfo.icon,
                                            contentDescription = localizedUiText("Ketuk untuk ubah mode"),
                                            tint = activePillColor,
                                            modifier = Modifier.size(8.dp)
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Text(
                                            text = ringModeText,
                                            fontSize = 7.sp,
                                            lineHeight = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = activePillColor,
                                            letterSpacing = 0.3.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }

                Spacer(Modifier.width(10.dp))

                // Right Column: Hardware Protocol / Mode Banner + Compact 2x2 Bento Metrics Grid
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Protocol / Power Source Banner (compact elevated container matching rn7_check_now.png)
                    Surface(
                        onClick = { showChargingModeModal = true },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            0.8.dp,
                            modeInfo.badgeColor.copy(alpha = 0.30f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(modeInfo.badgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = modeInfo.icon,
                                    contentDescription = null,
                                    tint = modeInfo.badgeColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            Spacer(Modifier.width(7.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = modeInfo.title,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = modeInfo.description,
                                    fontSize = 9.5.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // 2x2 Hardware Telemetry Bento Grid: Direct Battery Cell & Fuel Gauge Telemetry
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            MetricMiniTile(
                                label = when {
                                    isBypass && bypassBusWatts > 0.1f -> "Daya Mesin"
                                    isBypass -> "Rel Daya"
                                    isCharging -> "Daya Baterai"
                                    else -> "Konsumsi"
                                },
                                value = when {
                                    isBypass && bypassBusWatts > 0.1f -> "${String.format(Locale.US, "%.1f", bypassBusWatts)} W"
                                    isBypass && effectiveAdapterMv >= 3500 -> "VSYS ${String.format(Locale.US, "%.2f", effectiveAdapterMv / 1000f)} V"
                                    isBypass -> "Direct VSYS"
                                    else -> "${String.format(Locale.US, "%.1f", liveWatts)} W"
                                },
                                color = when {
                                    isBypass -> bypassAccent
                                    isCharging && liveWatts >= 5f -> ringAccent
                                    else -> TextPrimary
                                },
                                modifier = Modifier.weight(1f)
                            )
                            MetricMiniTile(
                                label = "Suhu Baterai",
                                value = "${String.format(Locale.US, "%.1f", tempFloat)} °C",
                                color = tempColor,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            MetricMiniTile(
                                label = "Tegangan Sel",
                                value = "${String.format(Locale.US, "%.2f", liveVolts)} V",
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            MetricMiniTile(
                                label = when {
                                    isBypass && bypassBusMa > 20 -> "Arus Mesin"
                                    isBypass -> "Arus Sel"
                                    else -> "Arus Baterai"
                                },
                                value = when {
                                    isBypass && bypassBusMa > 20 -> "+$bypassBusMa mA (VSYS)"
                                    isBypass -> "0 mA (Bypass)"
                                    isCharging -> "+${effectiveCurrentMa.roundToInt()} mA"
                                    rawCurrentMa > 0 -> "+${rawCurrentMa} mA"
                                    else -> "${rawCurrentMa} mA"
                                },
                                color = when {
                                    isBypass -> bypassAccent
                                    isCharging -> ringAccent
                                    else -> TextPrimary
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showChargingModeModal) {
        QuickChargingModeModal(
            currentMode = if (isBypass || chargingConfig.bypassEnabled) "bypass" else activeChargingMode,
            customLimitMa = chargingConfig.limitCurrentMa,
            accentColor = primaryAccent,
            hyperAccent = hyperAccent,
            coolAccent = secondaryAccent,
            customAccent = tertiaryAccent,
            bypassAccent = bypassAccent,
            onSelectMode = { mode ->
                onSelectChargingMode?.invoke(mode)
            },
            onDismiss = { showChargingModeModal = false }
        )
    }
}

private data class ChargingModeOption(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val color: Color
)

@Composable
private fun RadioIndicator(
    selected: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(20.dp)
            .border(
                width = if (selected) 1.8.dp else 1.2.dp,
                color = if (selected) accentColor else BorderGlass,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .background(accentColor, CircleShape)
            )
        }
    }
}

@Composable
private fun QuickChargingModeModal(
    currentMode: String,
    customLimitMa: Int,
    accentColor: Color,
    hyperAccent: Color,
    coolAccent: Color,
    customAccent: Color,
    bypassAccent: Color,
    onSelectMode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val modes = listOf(
        ChargingModeOption(
            id = "hyper",
            title = "Pengisian Hyper",
            description = "Daya penuh maksimal sesuai adaptor",
            icon = Icons.Default.Bolt,
            color = hyperAccent
        ),
        ChargingModeOption(
            id = "standard",
            title = "Pengisian Standar",
            description = "Keseimbangan kecepatan & suhu OEM",
            icon = Icons.Default.Balance,
            color = accentColor
        ),
        ChargingModeOption(
            id = "cool",
            title = "Pengisian Sejuk",
            description = "Limit ~1.0A menjaga baterai tetap dingin",
            icon = Icons.Default.AcUnit,
            color = coolAccent
        ),
        ChargingModeOption(
            id = "custom",
            title = "Pengisian Kustom",
            description = "Batas arus manual (${customLimitMa} mA)",
            icon = Icons.Default.Tune,
            color = customAccent
        ),
        ChargingModeOption(
            id = "bypass",
            title = "Bypass Baterai",
            description = "Daya langsung ke mesin (0 mA ke sel)",
            icon = Icons.Default.Shield,
            color = bypassAccent
        )
    )

    val currentModeColor = when (currentMode.lowercase()) {
        "hyper" -> hyperAccent
        "cool" -> coolAccent
        "custom" -> customAccent
        "bypass" -> bypassAccent
        else -> accentColor
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = screenHeightDp * 0.85f)
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, BorderGlass),
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // Header (Compact Clean MD3 Style)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(currentModeColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = currentModeColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mode Pengisian Daya",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Pilih prioritas kecepatan dan kontrol termal",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = localizedUiText("Tutup"),
                            tint = TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Mode Selection Cards (Compact Single-Line Descriptions, Zero Orphan-Word Wrapping)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    modes.forEach { item ->
                        val isSelected = currentMode == item.id
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = if (isSelected) item.color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isSelected) 1.dp else 0.8.dp,
                                color = if (isSelected) item.color.copy(alpha = 0.42f) else BorderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .clickable {
                                    onSelectMode(item.id)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) item.color.copy(alpha = 0.16f)
                                            else MaterialTheme.colorScheme.surfaceContainerLowest
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = if (isSelected) item.color else TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                Spacer(Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = item.title,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) TextPrimary else TextPrimary.copy(alpha = 0.90f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isSelected) {
                                            Surface(
                                                shape = CircleShape,
                                                color = item.color.copy(alpha = 0.16f),
                                                border = BorderStroke(0.6.dp, item.color.copy(alpha = 0.40f))
                                            ) {
                                                Text(
                                                    text = "AKTIF",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = item.color,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(1.5.dp))
                                    Text(
                                        text = item.description,
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(Modifier.width(10.dp))

                                RadioIndicator(
                                    selected = isSelected,
                                    accentColor = item.color
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Footer (Minimalist Status)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Diterapkan langsung ke kernel tanpa restart",
                        fontSize = 10.5.sp,
                        color = TextTertiary,
                        letterSpacing = 0.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricMiniTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.6.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium,
                color = TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = value,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                color = color,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun resolveHardwareProtocolDirect(
    rawPtyp: String,
    qcSig: String,
    pdSig: String,
    mtkChgType: String,
    peSig: String,
    voocSig: String,
    miSig: String,
    typecPartnerPd: String = "",
    usbTypeDetails: String = ""
): String {
    val ptypUpper = rawPtyp.uppercase(Locale.US)
    val qcUpper = qcSig.uppercase(Locale.US)
    val mfgUpper = android.os.Build.MANUFACTURER.uppercase(Locale.US)
    val brandUpper = android.os.Build.BRAND.uppercase(Locale.US)

    // Hardware Ground Truth Tier 1: Hardware physical nodes ALWAYS override software props
    val hasTranHw = File("/sys/devices/platform/odm/odm:tran_battery").exists() ||
            File("/sys/devices/platform/tran_battery").exists() ||
            File("/sys/bus/i2c/drivers/rt9759").exists() ||
            File("/sys/devices/platform/charger/BN_TestMode").exists()

    val hasXiaomiHw = File("/sys/class/power_supply/battery/fastcharge_mode").exists() ||
            File("/sys/class/thermal/thermal_message").exists() ||
            File("/sys/class/power_supply/battery/turbo_power").exists() ||
            File("/sys/bus/i2c/drivers/ln8000").exists() ||
            File("/sys/bus/i2c/drivers/sc8551").exists()

    val hasOplusHw = File("/sys/class/power_supply/battery/vooc_charging").exists() ||
            File("/sys/class/oplus_chg").exists()

    val hasSamsungHw = File("/sys/class/power_supply/sec-battery").exists() ||
            File("/sys/class/sec/sec-battery").exists()

    val hasQcomHw = File("/sys/class/qcom-battery").exists() ||
            File("/sys/class/power_supply/bms").exists() ||
            File("/sys/devices/soc0").exists() ||
            File("/sys/class/kgsl").exists() ||
            File("/sys/bus/platform/drivers/pm8150b_charger").exists()

    val isTranssion = hasTranHw || (!hasXiaomiHw && !hasOplusHw && !hasSamsungHw && !hasQcomHw &&
            (mfgUpper.contains("INFINIX") || mfgUpper.contains("TECNO") || mfgUpper.contains("TRANSSION") ||
             brandUpper.contains("INFINIX") || brandUpper.contains("TECNO")))

    val isXiaomi = (hasXiaomiHw && !hasTranHw) || (!hasTranHw && !hasOplusHw && !hasSamsungHw &&
            (mfgUpper.contains("XIAOMI") || brandUpper.contains("XIAOMI") || brandUpper.contains("REDMI") || brandUpper.contains("POCO")))

    val isQualcomm = (!hasTranHw && !hasXiaomiHw && !hasOplusHw && !hasSamsungHw) &&
            (hasQcomHw || mfgUpper.contains("SONY") || brandUpper.contains("SONY") ||
             mfgUpper.contains("QUALCOMM") || brandUpper.contains("QUALCOMM") ||
             mfgUpper.contains("MOTOROLA") || brandUpper.contains("MOTO") ||
             android.os.Build.HARDWARE.contains("qcom", ignoreCase = true) ||
             android.os.Build.BOARD.contains("msm", ignoreCase = true) ||
             android.os.Build.BOARD.contains("kona", ignoreCase = true) ||
             android.os.Build.BOARD.contains("taro", ignoreCase = true))

    return when {
        // Transsion Fast Charge (ONLY on genuine Infinix / Tecno hardware)
        isTranssion && (mtkChgType == "9" || ptypUpper.contains("TRAN") || ptypUpper.contains("RFC")) -> {
            "Transsion Super Charge (PE+)"
        }
        // Xiaomi Turbo / HyperCharge
        isXiaomi && (miSig == "1" || miSig == "2" || ptypUpper.contains("TURBO") || ptypUpper.contains("HYPER")) -> {
            "Xiaomi TurboCharge"
        }
        // Qualcomm Quick Charge (HVDCP, HVDCP_3, HVDCP_3P5, QC 2.0/3.0/4.0/5.0)
        ptypUpper.contains("HVDCP_3P5") || qcUpper.contains("4") || qcUpper.contains("5") -> {
            "Qualcomm QC 4/5"
        }
        ptypUpper.contains("HVDCP_3") || qcUpper.contains("3") || qcUpper.contains("QC3") -> {
            "Qualcomm QC 3.0"
        }
        ptypUpper.contains("HVDCP") || qcUpper.contains("2") || qcUpper.contains("QC2") || qcUpper.contains("QC") -> {
            "Qualcomm QC"
        }
        // USB Power Delivery & PPS (mtkChgType 4 is STANDARD_CHARGER 5V DCP and 7 is APPLE_0_5A, NOT PD)
        pdSig == "1" || pdSig == "2" ||
        typecPartnerPd.equals("yes", ignoreCase = true) ||
        usbTypeDetails.contains("PD", ignoreCase = true) ||
        ptypUpper.contains("PD") || ptypUpper.contains("PPS") -> {
            if (pdSig == "2" || ptypUpper.contains("PPS") || usbTypeDetails.contains("PPS", ignoreCase = true)) "USB-PD / PPS"
            else "USB-PD"
        }
        // SuperVOOC / Dart Charge (OPPO / Realme / OnePlus)
        voocSig == "1" || voocSig == "2" || ptypUpper.contains("VOOC") || ptypUpper.contains("DART") -> {
            "SuperVOOC / Dart"
        }
        // Generic Xiaomi fallback
        miSig == "1" || miSig == "2" || ptypUpper.contains("TURBO") || ptypUpper.contains("HYPER") -> {
            "Xiaomi TurboCharge"
        }
        // MediaTek Pump Express
        mtkChgType == "8" || peSig.isNotBlank() && peSig != "0" || ptypUpper.contains("PUMP") || ptypUpper.contains("PE") -> {
            "MTK Pump Express"
        }
        // PC / Laptop Port
        ptypUpper.contains("SDP") || ptypUpper.contains("CDP") || ptypUpper.contains("PC") -> {
            "USB PC / Laptop"
        }
        // Qualcomm default fallback
        isQualcomm -> "Qualcomm Quick Charge"
        // Standard Adapter
        else -> "Adaptor Standar (DCP)"
    }
}

private data class ChargingDisplayMode(
    val title: String,
    val description: String,
    val badgeColor: Color,
    val badgeBg: Color,
    val icon: ImageVector
)
