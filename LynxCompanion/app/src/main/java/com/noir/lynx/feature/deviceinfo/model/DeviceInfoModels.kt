package com.noir.lynx.feature.deviceinfo.model

import com.noir.lynx.feature.deviceinfo.data.KernelTuningSection
import androidx.compose.runtime.Immutable

enum class DeviceInfoTab(val id: String, val label: String) {
    IDENTITY("identity", "Ringkasan"),
    SYSTEM("system", "Sistem & Keamanan"),
    SOC_GPU("soc_gpu", "SoC & GPU"),
    MEMORY("memory", "RAM & Memori"),
    PARTITIONS("partitions", "Penyimpanan"),
    BATTERY("battery", "Baterai & Termal"),
    DISPLAY_MEDIA("display_media", "Layar, Audio & Media"),
    CAMERA_NET("camera_net", "Kamera & Sensor"),
    DRIVERS("drivers", "Konektivitas & Hardware"),
    APPS("apps", "Aplikasi")
}

@Immutable
data class DetailSheetItem(
    val label: String,
    val value: String = "",
    val tag: String = "",
    val mono: Boolean = false
)

@Immutable
data class DetailSheetPayload(
    val title: String,
    val subtitle: String = "",
    val searchable: Boolean = true,
    val items: List<DetailSheetItem> = emptyList()
)

@Immutable
data class PlayIntegrityReport(
    val isChecked: Boolean = false,
    // Honest cryptographic & environment states: "PASS", "WARN", "FAIL"
    val keyboxState: String = "WARN",
    val keyboxLabel: String = "Belum diuji",
    val rootOfTrustState: String = "WARN",
    val rootOfTrustLabel: String = "Belum diuji",
    val environmentState: String = "WARN",
    val environmentLabel: String = "Belum diuji",
    val attestationSupported: Boolean = false,
    val securityLevel: String = "Belum diuji",
    val keymasterVersion: String = "",
    val deviceLocked: Boolean? = null,
    val verifiedBootState: String = "",
    val verifiedBootHash: String = "",
    val rootCaSubject: String = "",
    val isGoogleHardwareRoot: Boolean = false,
    val chainSignatureValid: Boolean = false,
    val certValidity: String = "",
    val crlChecked: Boolean = false,
    val crlRevoked: Boolean = false,
    val crlStatus: String = "Belum dicek",
    val crlRevokedSerial: String = "",
    val osPatchInCert: String = "",
    val bootPatchInCert: String = "",
    val vendorPatchInCert: String = "",
    val environmentSignals: List<String> = emptyList(),
    val diagnosis: String = "",
    val forensicItems: List<DetailSheetItem> = emptyList()
)

@Immutable
data class IdentityInfo(
    val manufacturer: String = "",
    val brand: String = "",
    val model: String = "",
    val deviceCodename: String = "",
    val product: String = "",
    val board: String = "",
    val hardware: String = "",
    val kernelVersion: String = "",
    val socMarketing: String = "",
    val socGroundTruth: String = "",
    val socGroundTruthPath: String = "",
    val socReportedProp: String = "",
    val isSpoofed: Boolean = false,
    val spoofReason: String = "",
    val spoofSuspectModules: String = "",
    val firstApiLevel: String = "",
    val buildFingerprint: String = "",
    val rootEnvironment: String = "",
    val selinuxMode: String = "",
    // Sensitive Personal / Hardware IDs (Default Masked/Blurred -> Tap to Reveal)
    val imei1: String = "",
    val imei2: String = "",
    val imsi: String = "",
    val iccid: String = "",
    val phoneNumber: String = "",
    val androidIdSsaid: String = "",
    val gsfIdReal: String = "",
    val hardwareSerial: String = "",
    val chipDieId: String = "",
    val bluetoothMac: String = "",
    val widevineDeviceId: String = "",
    val publicIpInfo: String = ""
)

@Immutable
data class SystemDetailInfo(
    val androidVersion: String = "",
    val apiLevel: String = "",
    val securityPatch: String = "",
    val buildId: String = "",
    val buildType: String = "",
    val buildTags: String = "",
    val buildIncremental: String = "",
    val buildDate: String = "",
    val buildHost: String = "",
    val baseband: String = "",
    val bootloader: String = "",
    val activeSlot: String = "",
    val dynamicPartitions: String = "",
    val trebleVndk: String = "",
    val encryptionState: String = "",
    val languageTimezone: String = "",
    val kernelVersionFull: String = "",
    val kernelCmdline: String = "",
    val selinuxMode: String = "",
    val verifiedBootState: String = "",
    val dmVerityMode: String = "",
    val vbmetaDigest: String = "",
    val rootEnvironment: String = "",
    val busyboxInfo: String = "",
    val javaVm: String = "",
    val gmsVersion: String = "",
    val webviewVersion: String = "",
    val sslVersion: String = "",
    val gsfId: String = "",
    val systemFeatures: List<DetailSheetItem> = emptyList(),
    val systemProperties: List<DetailSheetItem> = emptyList(),
    val installedAppsSummary: String = "",
    val installedAppsList: List<DetailSheetItem> = emptyList(),
    // Deep System & Security Forensics (B1-B5, D1-D7, E1, E5, G3)
    val uptimeAndDeepSleep: String = "",
    val kernelPageSize: String = "",
    val kernelMitigations: String = "",
    val mainlineAndApex: String = "",
    val caCertificatesSummary: String = "",
    val bootloaderFrpStatus: String = "",
    val debuggingRiskSummary: String = "",
    val trebleGsiRecommendation: String = "",
    val gkiKmiStatus: String = "",
    val schedulerAndTcp: String = "",
    val tzdataAndFonts: String = "",
    val kernelConfigItems: List<DetailSheetItem> = emptyList(),
    val modulePropOverrides: List<DetailSheetItem> = emptyList()
)

@Immutable
data class CpuOppStep(
    val freqMhz: Int,
    val voltageMv: String,
    val timeInStateFormatted: String,
    val percent: String
)

@Immutable
data class CpuClusterDetail(
    val policyId: String,
    val name: String,
    val coreArchitecture: String,
    val affectedCpus: String,
    val governor: String,
    val minMhz: Int,
    val maxMhz: Int,
    val voltageSource: String,
    val cacheSummary: String,
    val steps: List<CpuOppStep> = emptyList()
)

@Immutable
data class GpuOppStep(
    val oppIndex: Int,
    val freqMhz: Int,
    val voltageMv: String,
    val extraInfo: String
)

@Immutable
data class OpenGlDetail(
    val renderer: String = "",
    val vendor: String = "",
    val version: String = "",
    val glslVersion: String = "",
    val eglVersion: String = "",
    val eglVendor: String = "",
    val maxTextureSize: String = "",
    val max3dTextureSize: String = "",
    val maxViewportDims: String = "",
    val maxVertexAttribs: String = "",
    val maxTextureUnits: String = "",
    val capabilities: List<String> = emptyList(),
    val extensions: List<String> = emptyList()
)

@Immutable
data class VulkanDetail(
    val supported: Boolean = false,
    val apiVersion: String = "",
    val hardwareLevel: String = "",
    val deqpLevel: String = "",
    val driverHints: List<DetailSheetItem> = emptyList()
)

@Immutable
data class SocGpuDetailInfo(
    val socName: String = "",
    val socVendor: String = "",
    val boardPlatform: String = "",
    val supportedAbis: List<String> = emptyList(),
    val cpuCoresTotal: Int = 0,
    val isaExtensions: List<String> = emptyList(),
    val clusters: List<CpuClusterDetail> = emptyList(),
    val cciSteps: List<CpuOppStep> = emptyList(),
    val gpuPlatform: String = "",
    val gpuDriverNode: String = "",
    val gpuOppSteps: List<GpuOppStep> = emptyList(),
    val openGl: OpenGlDetail = OpenGlDetail(),
    val vulkan: VulkanDetail = VulkanDetail(),
    val pmicSummary: String = "",
    val regulators: List<DetailSheetItem> = emptyList(),
    // Deep SoC extras (B6-B9, F1)
    val npuDspHardware: String = "",
    val cpuIdleSummary: String = "",
    val bogomipsAndRev: String = "",
    val nnapiAndOpenCl: String = "",
    val coolingDevices: List<DetailSheetItem> = emptyList()
)

@Immutable
data class MemoryDetailInfo(
    val totalRamReadable: String = "",
    val usableRamReadable: String = "",
    val availableRamReadable: String = "",
    val dramTypeInfo: String = "",
    val dramProbeNode: String = "",
    val zramDisksize: String = "",
    val zramAlgorithm: String = "",
    val zramCompressionRatio: String = "",
    val swappiness: String = "",
    val meminfoRows: List<DetailSheetItem> = emptyList(),
    val storageTotalReadable: String = "",
    val storageUsedReadable: String = "",
    val storageFreeReadable: String = "",
    val flashInterface: String = "",
    val flashVendorModel: String = "",
    val flashId: String = "",
    val scsiInfo: String = "",
    val ioScheduler: String = "",
    val readAheadKb: String = "",
    val storageLifeA: String = "",
    val storageLifeB: String = "",
    val storagePreEol: String = "",
    val externalSdCard: String = "",
    // Deep Memory/Storage extras (B10-B11, F2)
    val psiSummary: String = "",
    val vmTuningSummary: String = "",
    val storageEncryptionDetail: String = "",
    val dataInodesSummary: String = ""
)

@Immutable
data class PartitionEntry(
    val name: String,
    val blockDevice: String,
    val sizeReadable: String,
    val blocksKb: Long,
    val byNamePath: String = ""
)

@Immutable
data class MountEntry(
    val mountPoint: String,
    val source: String,
    val fsType: String,
    val accessMode: String,
    val flags: String,
    val isPhysical: Boolean
)

@Immutable
data class PartitionsMountsInfo(
    val partitions: List<PartitionEntry> = emptyList(),
    val mounts: List<MountEntry> = emptyList(),
    val superBreakdown: List<DetailSheetItem> = emptyList()
)

@Immutable
data class BusDeviceEntry(
    val name: String,
    val busAddress: String,
    val detail: String
)

@Immutable
data class DriversHardwareInfo(
    val touchChip: String = "",
    val touchNode: String = "",
    val audioSoundCard: String = "",
    val audioAmpChip: String = "",
    val fingerprintChip: String = "",
    val pmicChip: String = "",
    val chargerChip: String = "",
    val fuelGaugeChip: String = "",
    val rtcChip: String = "",
    val hapticChip: String = "",
    val wlanBtChip: String = "",
    val nfcChip: String = "",
    val hasUwb: Boolean = false,
    val hasIrBlaster: Boolean = false,
    val usbSummary: String = "",
    val oemProjectInfo: String = "",
    val i2cDevices: List<BusDeviceEntry> = emptyList(),
    val spiDevices: List<BusDeviceEntry> = emptyList(),
    val iioDevices: List<BusDeviceEntry> = emptyList(),
    val platformDrivers: List<BusDeviceEntry> = emptyList(),
    val kernelModules: List<BusDeviceEntry> = emptyList(),
    val inputDevices: List<BusDeviceEntry> = emptyList(),
    val usbConnectedDevices: List<BusDeviceEntry> = emptyList(),
    // Deep Driver/Bus/Security/USB-C extras (B15, D1, D11, E4, F3)
    val securityHalSummary: String = "",
    val biometricDetail: String = "",
    val usbTypeCPortInfo: String = "",
    val externalPeripherals: String = "",
    val pcieSdioDevices: List<BusDeviceEntry> = emptyList()
)

@Immutable
data class CodecEntry(
    val name: String,
    val isEncoder: Boolean,
    val isHardware: Boolean,
    val mimeTypes: String,
    val detail: String
)

@Immutable
data class DisplayMediaInfo(
    val panelName: String = "",
    val panelNode: String = "",
    val resolutionPx: String = "",
    val resolutionDp: String = "",
    val diagonalAndMm: String = "",
    val densityInfo: String = "",
    val aspectRatio: String = "",
    val cutoutInfo: String = "",
    val currentRefreshHz: String = "",
    val supportedRefreshChips: List<String> = emptyList(),
    val hdrAndColorChips: List<String> = emptyList(),
    val luminanceRange: String = "",
    val soundCard: String = "",
    val audioOutputRoutes: List<String> = emptyList(),
    val audioCapabilities: List<String> = emptyList(),
    val widevineLevel: String = "",
    val widevineVendorVersion: String = "",
    val widevineHdcp: String = "",
    val widevineSystemId: String = "",
    val clearKeySupported: String = "",
    val codecs: List<CodecEntry> = emptyList(),
    // Deep Display/Audio/DRM/Decode extras (B12-B14, D8, E2)
    val backlightAndColorMode: String = "",
    val displayPipelineHwc: String = "",
    val audioHardwareLatency: String = "",
    val extraDrmSupport: String = "",
    val videoDecodeMatrix: List<String> = emptyList()
)

@Immutable
data class PowerSupplyNode(
    val name: String,
    val attributes: List<DetailSheetItem> = emptyList()
)

@Immutable
data class BatteryHardwareDetail(
    val levelPercent: Int = 0,
    val status: String = "",
    val health: String = "",
    val technology: String = "",
    val tempC: String = "",
    val voltageMv: String = "",
    val currentMa: String = "",
    val designCapacityKernel: String = "",
    val powerProfileCapacity: String = "",
    val actualFullCapacity: String = "",
    val estimatedHealthPct: String = "",
    val cycleCount: String = "",
    val chargeSource: String = "",
    val powerSupplyNodes: List<PowerSupplyNode> = emptyList(),
    // Deep Battery extras (B16-B17, D14)
    val livePowerWatts: String = "",
    val fastChargeProtocol: String = "",
    val vbusIbusReading: String = "",
    val topWakelocks: List<DetailSheetItem> = emptyList()
)

@Immutable
data class CameraDetailEntry(
    val id: String,
    val title: String,
    val facing: String,
    val megapixels: String,
    val kernelSensorIc: String,
    val aperture: String,
    val focalLength: String,
    val focal35mm: String,
    val fovDegrees: String,
    val opticalFormat: String,
    val sensorSizeMm: String,
    val pixelArray: String,
    val pixelPitchUm: String,
    val cropFactor: String,
    val maxDigitalZoom: String,
    val hardwareLevel: String,
    val colorFilter: String,
    val capabilities: List<String> = emptyList(),
    val afModes: List<String> = emptyList(),
    val fpsRanges: String = "",
    val maxVideoResolution: String = "",
    val photoResolutions: List<String> = emptyList(),
    val rawResolutions: List<String> = emptyList(),
    val highSpeedVideo: List<String> = emptyList(),
    val isoRange: String = "",
    val exposureRange: String = "",
    val videoStabilization: String = ""
)

@Immutable
data class MemsSensorEntry(
    val key: String,
    val type: Int,
    val name: String,
    val vendor: String,
    val typeName: String,
    val powerMa: String,
    val resolution: String,
    val maxRange: String,
    val delayRange: String,
    val reportingMode: String,
    val isWakeUp: Boolean
)

@Immutable
data class ConnectivityDetailInfo(
    val wifiStatus: String = "",
    val wifiSsid: String = "",
    val wifiBssid: String = "",
    val wifiStandard: String = "",
    val wifiLinkSpeed: String = "",
    val wifiFrequencyChannel: String = "",
    val wifiRssi: String = "",
    val wifiIpV4: String = "",
    val wifiIpV6: String = "",
    val wifiGateway: String = "",
    val wifiDns: String = "",
    val wifiMac: String = "",
    val wifiVpnStatus: String = "",
    val wifiFeatures: List<String> = emptyList(),
    val simSummary: String = "",
    val simSlotsDetail: List<String> = emptyList(),
    val cellOperator: String = "",
    val cellNetworkType: String = "",
    val cellCountryIso: String = "",
    val cellSignalStrength: String = "",
    val bluetoothState: String = "",
    val bluetoothFeatures: List<String> = emptyList(),
    val bluetoothAudioCodecs: List<String> = emptyList(),
    val gnssFeatures: List<String> = emptyList(),
    // Deep Radio/Wi-Fi/BT/NFC extras (B18-B20, D12-D13)
    val cellRadioDetail: String = "",
    val volteVowifiStatus: String = "",
    val wifiChannelDetail: String = "",
    val nfcCapabilities: List<String> = emptyList(),
    val networkInterfaces: List<DetailSheetItem> = emptyList()
)

@Immutable
data class CameraSensorsConnInfo(
    val cameras: List<CameraDetailEntry> = emptyList(),
    val sensors: List<MemsSensorEntry> = emptyList(),
    val thermalZones: List<DetailSheetItem> = emptyList(),
    val connectivity: ConnectivityDetailInfo = ConnectivityDetailInfo()
)

@Immutable
data class AppEntrySummary(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val targetSdk: Int,
    val minSdk: Int,
    val isSystem: Boolean,
    val isEnabled: Boolean,
    val isDebuggable: Boolean,
    val apkSizeBytes: Long,
    val apkSizeReadable: String,
    val splitCount: Int,
    val primaryAbi: String,
    val installerSource: String,
    val firstInstallTime: Long,
    val lastUpdateTime: Long
)

@Immutable
data class AppDetailPayload(
    val summary: AppEntrySummary,
    val uid: Int,
    val sourceDir: String,
    val dataDir: String,
    val signingSha256: String,
    val signingIssuer: String,
    val signingValidity: String,
    val permissionsGranted: List<String>,
    val permissionsDenied: List<String>,
    val activities: List<String>,
    val services: List<String>,
    val receivers: List<String>,
    val providers: List<String>,
    val nativeLibs: List<String>
)

enum class SectionLoadStatus {
    IDLE,
    LOADING,
    OK,
    EMPTY,
    FAILED,
    SKIPPED,
    NOT_RUN
}

enum class ExportPhase {
    IDLE,
    PROBING,
    SERIALIZING,
    READY,
    READY_WITH_WARNINGS,
    FAILED
}

@Immutable
data class PreparedDeviceExport(
    val content: String,
    val previewText: String,
    val byteSize: Int,
    val lineCount: Int,
    val asJson: Boolean,
    val includeSensitive: Boolean,
    val includeApps: Boolean,
    val includeKernelTuningDump: Boolean,
    val generatedAtMs: Long,
    val warnings: List<String> = emptyList()
)

@Immutable
data class ExportPrepState(
    val phase: ExportPhase = ExportPhase.IDLE,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val currentLabel: String = "",
    val warnings: List<String> = emptyList(),
    val failedTabs: Set<DeviceInfoTab> = emptySet(),
    val kernelDumpFailed: Boolean = false,
    val prepared: PreparedDeviceExport? = null
)

@Immutable
data class DeviceInfoUiState(
    val selectedTab: DeviceInfoTab = DeviceInfoTab.IDENTITY,
    val searchQuery: String = "",
    val isSearchOpen: Boolean = false,
    val privacyShield: Boolean = false,
    val loadingTabs: Set<DeviceInfoTab> = emptySet(),
    val loadedTabs: Set<DeviceInfoTab> = emptySet(),
    val sectionStatuses: Map<DeviceInfoTab, SectionLoadStatus> = emptyMap(),
    val sectionErrors: Map<DeviceInfoTab, String> = emptyMap(),
    val sectionLoadedAtMs: Map<DeviceInfoTab, Long> = emptyMap(),
    val isIntegrityChecking: Boolean = false,
    val isPublicIpLoading: Boolean = false,
    val identity: IdentityInfo = IdentityInfo(),
    val playIntegrity: PlayIntegrityReport = PlayIntegrityReport(),
    val system: SystemDetailInfo = SystemDetailInfo(),
    val socGpu: SocGpuDetailInfo = SocGpuDetailInfo(),
    val memory: MemoryDetailInfo = MemoryDetailInfo(),
    val partitionsMounts: PartitionsMountsInfo = PartitionsMountsInfo(),
    val driversHardware: DriversHardwareInfo = DriversHardwareInfo(),
    val displayMedia: DisplayMediaInfo = DisplayMediaInfo(),
    val battery: BatteryHardwareDetail = BatteryHardwareDetail(),
    val cameraSensorsConn: CameraSensorsConnInfo = CameraSensorsConnInfo(),
    val installedApps: List<AppEntrySummary> = emptyList(),
    val kernelTuningDump: List<KernelTuningSection> = emptyList(),
    val isKernelDumpLoading: Boolean = false,
    val kernelDumpStatus: SectionLoadStatus = SectionLoadStatus.IDLE,
    val kernelDumpError: String? = null,
    val kernelDumpLoadedAtMs: Long = 0L,
    val exportPrep: ExportPrepState = ExportPrepState(),
    val activeAppDetail: AppDetailPayload? = null,
    val isAppDetailLoading: Boolean = false,
    val activeLiveSensorKey: String? = null,
    val activeLiveSensorReading: String = "",
    val activeSheet: DetailSheetPayload? = null
)
