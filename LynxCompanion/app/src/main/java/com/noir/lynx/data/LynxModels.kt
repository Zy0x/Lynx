package com.noir.lynx.data

import androidx.compose.runtime.Immutable
import com.noir.lynx.profiles.ProfileDomain

/**
 * Central data models for Lynx Universal v3.0 module state.
 *
 * All fields mirror keys in /data/adb/modules/Lynx/config.json.
 * Nested JSON objects are represented as dedicated data classes.
 */

// ============================================================
//  MASTER STATE
// ============================================================

@Immutable
data class LynxState(
    val moduleVersion: String = "3.0.0",
    val releaseType: String = "beta",
    val activeProfile: String = "dormant",
    /** Per-domain overrides layered on top of the dashboard's master profile. */
    val profileOverrides: Map<ProfileDomain, String> = emptyMap(),
    val targetSoc: String = "generic",
    val isSpoofed: Boolean = false,

    // Subsystem configs
    val overclock: OverclockConfig = OverclockConfig(),
    val memory: MemoryConfig = MemoryConfig(),
    val charging: ChargingConfig = ChargingConfig(),
    val uclamp: UclampConfig = UclampConfig(),
    val displayTouch: DisplayTouchConfig = DisplayTouchConfig(),
    val network: NetworkConfig = NetworkConfig(),
    val audio: AudioConfig = AudioConfig(),
    val oemNeutralizer: OemNeutralizerConfig = OemNeutralizerConfig(),
    val thermal: ThermalConfig = ThermalConfig(),
)

// ============================================================
//  SUBSYSTEM CONFIGS
// ============================================================

data class OverclockConfig(
    val enabled: Boolean = false,
    val cpuFloorRatio: Int = 85,
    val zramSizeMb: Int = 2048,
    val swappiness: Int = 80,
)

data class MemoryConfig(
    val zramSizeMb: Int = 2048,
    val swappiness: Int = 80,
    val mglruEnabled: Boolean = true,
    val compAlgorithm: String = "lz4",
)

data class ChargingConfig(
    val chargingMode: String = "standard",
    val bypassEnabled: Boolean = false,
    val extremeChargingEnabled: Boolean = false,
    val tempCutoffC: Int = 45,
    val limitCurrentMa: Int = 6000,
    val autoCutEnabled: Boolean = false,
    val maxBatteryPercent: Int = 100,
    val highCurrentTargetPercent: Int = 100,
    val emergencyTempGuardEnabled: Boolean = true,
    val thermalLockoutBypassEnabled: Boolean = false,
    val smartTaperingEnabled: Boolean = true,
    val isUnconstrainedMaxHw: Boolean = false,
    val customLimitCurrentMa: Int = 6000,
    val nightSleepGuardEnabled: Boolean = false,
    val dualCellMultiplier: Int = 1,
    val gameAutoBypassEnabled: Boolean = true,
    val gameAutoLimitEnabled: Boolean = true,
    val gameLimitCurrentMa: Int = 0,
)

data class UclampConfig(
    val gameMinRatio: Int = 70,
    val gameMaxRatio: Int = 100,
    val balanceMinRatio: Int = 20,
    val schedutilUpRateUs: Int = 500,
    val schedutilDownRateUs: Int = 20000,
)

data class DisplayTouchConfig(
    val touchboost: Boolean = false,
    val refreshRateLock: Int = 120,
    val surfaceFlingerOffsetNs: Int = 2000000,
    val skiaVulkanEnabled: Boolean = false,
)

@Immutable
data class NetworkConfig(
    val wifiPingStabilizer: Boolean = false,
    val tcpCongestion: String = "",
    val fqCodelEnabled: Boolean = false,
    val wifiPowerSaveInGame: Boolean = false,
    val tcpBuffers16m: Boolean = false,
    val tcpFastOpen: Boolean = false,
    val antiJitterScan: Boolean = false,
    val mtkHardwareAggregation: Boolean = false,
    val privateDnsMode: String = "off",
    val privateDnsSpecifier: String = "",
    val wifiGameAutoTrigger: Boolean = false,
    val activePreset: String = "custom",
    val qdisc: String = "",
    val ipv6Disabled: Boolean = false,
    val cellularHotStandby: Boolean = false,
    val tetherHardwareOffload: Boolean = false,
)

@Immutable
data class WifiTelemetryInfo(
    val isConnected: Boolean = false,
    val ssid: String = "Tidak Terhubung",
    val bssid: String = "",
    val ipAddress: String = "",
    val frequencyMhz: Int = 0,
    val linkSpeedMbps: Int = 0,
    val maxLinkSpeedMbps: Int = 0,
    val rssiDbm: Int = 0,
    val wifiStandard: String = "Wi-Fi",
    val gatewayPingMs: Float = 0f,
    val isLowLatencyActive: Boolean = false,
    val rxLinkSpeedMbps: Int = 0,
    val txLinkSpeedMbps: Int = 0,
    val cellularConnected: Boolean = false,
    val cellularNetworkType: String = "",
    val cellularOperator: String = "",
    val activeTransport: String = "none",
    val activeIface: String = "",
    val gatewayIp: String = "",
    val gatewayJitterMs: Float = 0f,
    val gatewayLossPct: Float = 0f,
    val probeReachable: Boolean = false,
    val hasPingResult: Boolean = false,
    val probeMethod: String = "icmp",
    val activeMtu: Int = 1500,
)

@Immutable
data class NetworkIfaceInfo(
    val name: String = "",
    val kind: String = "",
    val state: String = "",
    val mtu: Int = 1500,
    val rxQueues: Int = 0,
    val txQueues: Int = 0,
    val rpsWritable: Boolean = false,
    val qdisc: String = "",
)

@Immutable
data class NetworkFeatureResult(
    val ok: Boolean = false,
    val status: String = "UNSUPPORTED",
    val attempted: Int = 0,
    val verified: Int = 0,
    val unsupported: Int = 0,
    val message: String = "",
)

@Immutable
data class NetworkEngineInfo(
    val isLoaded: Boolean = false,
    val currentAlgo: String = "",
    val bestAlgo: String = "",
    val availableAlgos: List<String> = emptyList(),
    val currentQdisc: String = "",
    val activeQdisc: String = "",
    val availableQdiscs: List<String> = emptyList(),
    val activeIface: String = "",
    val activeTransport: String = "none",
    val activeMtu: Int = 1500,
    val gatewayIp: String = "",
    val srcIp: String = "",
    val radioVendor: String = "unsupported",
    val radioLabel: String = "Memeriksa driver radio...",
    val supportsHwRadio: Boolean = false,
    val hasIw: Boolean = false,
    val hasIwpriv: Boolean = false,
    val hasWl: Boolean = false,
    val hasTc: Boolean = false,
    val hasWpaCli: Boolean = false,
    val androidSdk: Int = 0,
    val supportsHalLowLatency: Boolean = false,
    val supportsTcpLowLatency: Boolean = false,
    val supportsRpsXps: Boolean = false,
    val fastopenNodesPresent: Int = 0,
    val ramTierLabel: String = "",
    val effectiveRmemMaxMb: Float = 0f,
    val hasBaseline: Boolean = false,
    val activePreset: String = "custom",
    val lowLatencyActive: Boolean = false,
    val scanGuardActive: Boolean = false,
    val qdiscGuardActive: Boolean = false,
    val tcpBuffersScaled: Boolean = false,
    val tcpFastopenActive: Boolean = false,
    val hwRadioActive: Boolean = false,
    val rpsActive: Boolean = false,
    val ipv6Disabled: Boolean = false,
    val mobileStandbyActive: Boolean = false,
    val tetherOffloadEnabled: Boolean = true,
    val supportsTetherOffload: Boolean = false,
    val interfaces: List<NetworkIfaceInfo> = emptyList(),
)

data class DevOptsCapabilities(
    val sdkVersion: Int = android.os.Build.VERSION.SDK_INT,
    val supportsCachedAppsFreezer: Boolean = false,
    val supportsWindowBlurs: Boolean = android.os.Build.VERSION.SDK_INT >= 31,
    val supportsPhantomGuard: Boolean = android.os.Build.VERSION.SDK_INT >= 31,
    val supportsTetherOffload: Boolean = android.os.Build.VERSION.SDK_INT >= 28,
    val supportsGameDriver: Boolean = false,
    val supportsAngle: Boolean = false,
    val supportsBtAbsVol: Boolean = true,
    val driverPackages: List<String> = emptyList(),
)

data class DevOptsState(
    val isLoaded: Boolean = false,
    val capabilities: DevOptsCapabilities = DevOptsCapabilities(),
    val windowAnimationScale: Float = 1.0f,
    val transitionAnimationScale: Float = 1.0f,
    val animatorDurationScale: Float = 1.0f,
    val disableWindowBlurs: Boolean = false,
    val blursMode: String = "oem", // "off" | "auto" | "oem"
    val cachedAppsFreezer: String = "device_default", // "device_default" | "enabled" | "disabled"
    val gameBgProcessLimit: Int = -1, // -1 (OEM), 1..4 (Game-only)
    val disablePhantomProcs: Boolean = false,
    val logdSize: String = "default", // "default" | "64K" | "256K" | "1M" | "4M" | "OFF"
    val stayAwake: Boolean = false,
    val adbVerifierDisabled: Boolean = false,
    val baselineCaptured: Boolean = false,
    val baselineKeysCount: Int = 0,
    val baselineTimestamp: Long = 0L,
)

data class AudioConfig(
    val lowLatencyMmap: Boolean = false,
    val fastTrackEnabled: Boolean = false,
    val btCrackleGuard: Boolean = false,
    val deepBufferBypass: Boolean = false,
    val directDacOffload: Boolean = false,
    val hiresResampler24Bit: Boolean = false,
    val codecIdlePopGuard: Boolean = false,
    val spatializerBoost: Boolean = false,
    val activePreset: String = "oem_default",
    // Tab 2: Bluetooth & Dev Audio
    val disableA2dpHwOffload: Boolean = false,
    val systemBtAudioHalEnabled: Boolean = false,
    val disableAbsoluteVolume: Boolean = false,
    val ldacQualityMode: String = "adaptive", // "adaptive", "balanced", "hires_990"
    val sbcDualChannelHd: Boolean = false,
    val aptxAdaptiveLowLatency: Boolean = false,
    val leAudioLc3Enabled: Boolean = false,
    val btHfpHdVoiceNrecBypass: Boolean = false,
    val avrcpVersion: String = "default", // "default", "avrcp14", "avrcp15", "avrcp16"
    val disableUsbAudioRouting: Boolean = false,
    // Tab 3: GSI & Audio HAL Fix
    val phhDisableAudioEffects: Boolean = false,
    val phhCafAudioPolicy: Boolean = false,
    val phhDisableVolumeListener: Boolean = false,
    val phhDisableVoiceCallIn: Boolean = false,
    val phhAllowIncomingCallBinder: Boolean = false,
    val qcomFluenceBypass: Boolean = false,
    val vendorBesLoudnessEnabled: Boolean = false,
    val fineVolumeSteps30: Boolean = false,
    val forceShowGsiControls: Boolean = false,
)

data class AudioTelemetryInfo(
    val activeDevice: String = "Internal Speaker",
    val sampleRate: String = "48.0 kHz",
    val bitDepthLabel: String = "16-bit PCM",
    val codecDriverLabel: String = "AudioFlinger HAL",
    val btCodecLabel: String = "",
    val isMmapForced: Boolean = false,
    val isDeepBufferBypassed: Boolean = false,
    val isDirectDacOffload: Boolean = false,
    val isBtCrackleGuardActive: Boolean = false,
    val isHiresResamplerActive: Boolean = false,
    val isCodecIdlePopGuardActive: Boolean = false,
    val isSpatializerBoostActive: Boolean = false,
    val serverStatus: String = "audioserver (Active)",
    // Dynamic ROM / GSI / Vendor HAL discovery across all OEMs & SoCs
    val isPhhGsiDetected: Boolean = false,
    val hasPhhPropHandler: Boolean = false,
    val isTrebleEnabled: Boolean = true,
    val romTypeLabel: String = "Treble ROM",
    val socVendor: String = "generic", // "qcom", "mtk", "exynos", "tensor", "unisoc", "generic"
    val oemBrand: String = "",
    val audioHalServiceLabel: String = "vendor.audio-hal",
    val btAudioHalServiceLabel: String = "",
    val detectedAudioEffectsLabel: String = "Standard AOSP AudioFX",
    val hasAsocPmdownNode: Boolean = false,
    val hasVolumeListenerLib: Boolean = false,
    val hasBesLoudnessSupport: Boolean = false,
    val hasAptxEncoderSupport: Boolean = false,
    val hasLeAudioSupport: Boolean = false,
    val a2dpOffloadDisabledLive: Boolean = false,
    val systemBtAudioHalLive: Boolean = false,
    val absoluteVolumeDisabledLive: Boolean = false,
    val ldacQualityModeLive: String = "adaptive",
    val sbcDualChannelHdLive: Boolean = false,
    val aptxAdaptiveLive: Boolean = false,
    val leAudioLc3Live: Boolean = false,
    val btHfpHdVoiceNrecBypassLive: Boolean = false,
    val avrcpVersionLive: String = "default",
    val usbRoutingDisabledLive: Boolean = false,
    val phhDisableAudioEffectsLive: Boolean = false,
    val phhCafAudioPolicyLive: Boolean = false,
    val phhDisableVolumeListenerLive: Boolean = false,
    val phhDisableVoiceCallInLive: Boolean = false,
    val phhAllowIncomingCallBinderLive: Boolean = false,
    val qcomFluenceBypassLive: Boolean = false,
    val vendorBesLoudnessLive: Boolean = false,
    val fineVolumeSteps30Live: Boolean = false,
    val discoveredVendorAudioProps: List<Pair<String, String>> = emptyList(),
)

data class OemNeutralizerConfig(
    val joyoseNeutralize: Boolean = true,
    val gosNeutralize: Boolean = true,
    val freezeMethod: String = "sigstop",
)

data class ThermalConfig(
    val mode: String = "stable", // "default", "stable", "performance", "hardware_safety_dominant", "custom"
    val fullBypass: Boolean = false,
    val customTempLimitC: Int = 52,
    val tripPointOverrideC: Int = 150,
    val hardwareSafetyDominant: Boolean = false,
    val antiDimming: Boolean = true,
)

enum class ThermalEngineMode {
    DEFAULT_OEM,
    THERMAL_STABLE,
    PERFORMANCE,
    HARDWARE_SAFETY_DOMINANT,
    CUSTOM
}

fun resolveThermalEngineMode(thermal: ThermalConfig): ThermalEngineMode {
    val key = thermal.mode.trim().lowercase()
    return when {
        thermal.fullBypass ||
            thermal.hardwareSafetyDominant ||
            key == "hardware_safety_dominant" ||
            key == "unrestricted" ||
            key == "dominant" -> ThermalEngineMode.HARDWARE_SAFETY_DOMINANT
        key == "default" || key == "default_oem" -> ThermalEngineMode.DEFAULT_OEM
        key == "performance" -> ThermalEngineMode.PERFORMANCE
        key == "custom" -> ThermalEngineMode.CUSTOM
        key == "stable" || key == "thermal_stable" -> {
            if (thermal.customTempLimitC != 52 && thermal.customTempLimitC > 0) {
                ThermalEngineMode.CUSTOM
            } else {
                ThermalEngineMode.THERMAL_STABLE
            }
        }
        else -> when (thermal.customTempLimitC) {
            45 -> ThermalEngineMode.DEFAULT_OEM
            52 -> ThermalEngineMode.THERMAL_STABLE
            58 -> ThermalEngineMode.PERFORMANCE
            75 -> ThermalEngineMode.HARDWARE_SAFETY_DOMINANT
            else -> ThermalEngineMode.CUSTOM
        }
    }
}

data class ThermalStatusDetails(
    val activeMode: ThermalEngineMode = ThermalEngineMode.THERMAL_STABLE,
    val softwareThrottlingActive: Boolean = false,
    val hardwareSafetyActive: Boolean = true,
    val batteryGuardActive: Boolean = true,
    val lastAppliedTimestamp: String = "Belum Diterapkan",
    val writableZonesCount: Int = 0,
    val totalZonesCount: Int = 0,
    val transactionId: String = ""
)

// ============================================================
//  TELEMETRY & CPU CLUSTER MODELS (Kernel Manager)
// ============================================================

@Immutable
data class TelemetryData(
    val cpu: List<Long> = emptyList(),
    val gpuFreq: Int = 0,
    val gpuBusy: Int = 0,
    val temp: String = "0.0",
    val battLevel: Int = 0,
    val battCurrentMa: Int = 0,
    val battVoltMv: Int = 0,
    val battWatt: Float = 0f,
    val isCharging: Boolean = false,
    val ramUsedMb: Int = 0,
    val ramTotalMb: Int = 0,
    val zramUsedMb: Int = 0,
    val zramTotalMb: Int = 0,
    val swapUsedMb: Int = 0,
    val swapTotalMb: Int = 0,
    val thermalZones: List<ThermalZoneInfo> = emptyList(),
)

@Immutable
data class CpuClusterInfo(
    val id: Int = 0,
    val role: String = "Little",
    val cpus: String = "0",
    val curMin: Long = 0L,
    val curMax: Long = 0L,
    val curGov: String = "schedutil",
    val availFreqs: List<Long> = emptyList(),
    val availGovs: List<String> = emptyList(),
    val isLocked: Boolean = false,
) {
    fun containsCore(coreId: Int): Boolean {
        return cpus.split(Regex("[\\s,]+")).any { token ->
            if (token.contains("-")) {
                val parts = token.split("-")
                val start = parts.getOrNull(0)?.toIntOrNull() ?: -1
                val end = parts.getOrNull(1)?.toIntOrNull() ?: -1
                coreId in start..end
            } else {
                token.toIntOrNull() == coreId
            }
        }
    }
}

data class CpuProcessInfo(
    val pid: Int = 0,
    val name: String = "",
    val packageName: String = "",
    val cpuPercent: Float = 0f,
    val rawCpuPercent: Float = 0f,
)

data class CpuProcessDetail(
    val pid: Int = 0,
    val name: String = "",
    val packageName: String = "",
    val state: String = "S (Sleeping)",
    val threadsCount: Int = 1,
    val rssMemoryMb: Float = 0f,
    val nicePriority: Int = 0,
    val oomScoreAdj: Int = 0,
    val cpusAllowedList: String = "0-7",
    val isSystemCritical: Boolean = false,
)

data class CpuMonitorSnapshot(
    val totalCpuLoadPercent: Int = 0,
    val topProcesses: List<CpuProcessInfo> = emptyList(),
    val perCoreLoads: Map<Int, Int> = emptyMap(),
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class CpuCoreInfo(
    val coreId: Int = 0,
    val isOnline: Boolean = true,
    val isSwitchable: Boolean = true,
    val curFreqKhz: Long = 0L,
    val loadPercent: Int = 0,
    val minFreqKhz: Long = 0L,
    val maxFreqKhz: Long = 0L,
    val isLocked: Boolean = false,
)

data class OppResidencyItem(
    val freqMhz: Int = 0,
    val percentage: Float = 0f,
)

data class ClusterSiliconDetail(
    val policyId: Int = 0,
    val microArchName: String = "ARM Cortex",
    val revisionLabel: String = "",
    val coreCount: Int = 0,
    val coreRangeLabel: String = "0",
    val easCapacity: Int = 1024,
    val vprocMv: Int = 0,
    val vsramMv: Int = 0,
    val transitionLatencyUs: Int = 0,
    val totalTransitions: Long = 0L,
    val topResidencies: List<OppResidencyItem> = emptyList(),
)

data class CpuSiliconTopologyDetails(
    val isaArchitecture: String = "ARMv8.2-A (64-bit)",
    val implementerName: String = "ARM Limited",
    val scalingDriver: String = "cpufreq",
    val cciFreqMhz: Int = 0,
    val cciVoltMv: Int = 0,
    val interconnectBusLabel: String = "",
    val cStateSummary: String = "",
    val instructionSummary: String = "",
    val clusterDetails: Map<Int, ClusterSiliconDetail> = emptyMap(),
)


enum class CpuHealthQuality(val label: String, val subtitle: String) {
    HEALTHY("Healthy", "CPU bekerja normal"),
    WARM("Warm", "Suhu meningkat"),
    THROTTLED("Throttled", "Performa dibatasi sistem")
}

data class BootBackupInfo(
    val name: String = "",
    val path: String = "",
    val size: Long = 0L,
    val date: String = "",
)

// ============================================================
//  GPU ADVANCED INFO & GRAPHICS PROCESSES
// ============================================================

