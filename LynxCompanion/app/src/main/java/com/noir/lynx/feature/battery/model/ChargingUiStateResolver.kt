package com.noir.lynx.feature.battery.model

import com.noir.lynx.data.BatteryDetails
import com.noir.lynx.data.ChargingConfig
import java.util.Locale
import kotlin.math.abs

data class ChargingUiSummary(
    val activeModeKey: String,
    val effectiveCustomMa: Int,
    val hubBadgeText: String,
    val modeTitle: String,
    val modeDescription: String,
    val normalizedTempC: Float,
    val signedCurrentMa: Int,
    val formattedCurrentText: String,
)

/**
 * Single source of truth resolving charging mode identity, Tuning Hub badge,
 * Hero description, normalized temperature, and polarity-consistent current string.
 */
fun resolveChargingUiSummary(
    charging: ChargingConfig,
    batteryDetails: BatteryDetails?
): ChargingUiSummary {
    val activeKey = when {
        charging.chargingMode.equals("hyper", ignoreCase = true) || charging.extremeChargingEnabled -> "hyper"
        charging.chargingMode.equals("cool", ignoreCase = true) -> "cool"
        charging.chargingMode.equals("custom", ignoreCase = true) -> "custom"
        charging.chargingMode.equals("standard", ignoreCase = true) -> "standard"
        charging.chargingMode.isNotBlank() -> charging.chargingMode.lowercase(Locale.US)
        charging.limitCurrentMa in 500..1500 -> "cool"
        else -> "standard"
    }

    val customMa = (if (charging.customLimitCurrentMa > 0 && activeKey == "custom" && charging.limitCurrentMa == 6000) {
        charging.customLimitCurrentMa
    } else if (activeKey == "custom") {
        charging.limitCurrentMa.takeIf { it in 500..25000 } ?: charging.customLimitCurrentMa
    } else {
        charging.customLimitCurrentMa.takeIf { it in 500..25000 } ?: 6000
    }).coerceIn(500, 25000)

    val isPlugged = batteryDetails?.isPlugged == true
    val isManualBypass = isPlugged && charging.bypassEnabled && batteryDetails?.isBypassActive == true
    val isAutoCutLatched = isPlugged && charging.autoCutEnabled &&
        (batteryDetails?.isSmartLimitLatched == true || batteryDetails?.isOvernightBypassLatched == true)

    val hubBadge = when {
        isManualBypass || (charging.bypassEnabled && isPlugged) -> "Bypass"
        isAutoCutLatched -> "Auto-Cut ${charging.maxBatteryPercent}%"
        activeKey == "cool" -> "Sejuk ~1.0A"
        activeKey == "hyper" -> "Hyper Maks"
        activeKey == "custom" -> "$customMa mA"
        else -> "Standar OEM"
    }

    val modeTitle = when (activeKey) {
        "cool" -> "Mode Sejuk (~1.0A)"
        "hyper" -> "Mode Hyper Charge"
        "custom" -> "Arus Kustom ($customMa mA)"
        else -> "Standar Pabrikan OEM"
    }

    val modeDesc = when (activeKey) {
        "cool" -> "Membatasi arus pengisian ke ~1.0A agar suhu sel tetap rendah dan usia baterai awet."
        "hyper" -> "Membuka penuh batas arus negosiasi adaptor hingga puncak aman perangkat keras."
        "custom" -> "Mengunci permintaan arus manual di $customMa mA secara adaptif."
        else -> "Menggunakan kurva regulasi arus bawaan pabrik OEM secara alami."
    }

    val normTemp = when {
        (batteryDetails?.realPhysicalTempC ?: 0f) in 5f..95f -> batteryDetails!!.realPhysicalTempC
        (batteryDetails?.tempC ?: 0f) in 5f..95f -> batteryDetails!!.tempC
        else -> 0f
    }

    val rawMa = batteryDetails?.currentMa ?: 0
    val absMa = abs(rawMa)
    val signedMa = when {
        batteryDetails == null -> 0
        isManualBypass || isAutoCutLatched -> rawMa
        isPlugged && batteryDetails.isCharging -> absMa
        !isPlugged && absMa > 0 -> -absMa
        else -> rawMa
    }
    val formattedMa = when {
        signedMa > 0 -> "+$signedMa mA"
        signedMa < 0 -> "$signedMa mA"
        else -> "0 mA"
    }

    return ChargingUiSummary(
        activeModeKey = activeKey,
        effectiveCustomMa = customMa,
        hubBadgeText = hubBadge,
        modeTitle = modeTitle,
        modeDescription = modeDesc,
        normalizedTempC = normTemp,
        signedCurrentMa = signedMa,
        formattedCurrentText = formattedMa,
    )
}
