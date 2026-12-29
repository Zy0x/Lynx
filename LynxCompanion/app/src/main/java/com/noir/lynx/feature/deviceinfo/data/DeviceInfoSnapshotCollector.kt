package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoUiState
import com.noir.lynx.feature.deviceinfo.model.SectionLoadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class CollectedDevicePassport(
    val markdown: String,
    val json: String,
    val warnings: List<String>,
    val okTabs: Int,
    val totalTabs: Int
)

/**
 * Headless 10-tab Device Passport collector used by full bug-report diagnostic ZIPs.
 * Mirrors DeviceInfoViewModel's probe sequence while strictly avoiding on-demand
 * KeyStore Attestation and public WAN IP probes.
 */
object DeviceInfoSnapshotCollector {

    private const val TAB_TIMEOUT_MS = 10_000L
    private const val KERNEL_DUMP_TIMEOUT_MS = 18_000L

    suspend fun collectFullRedactedPassport(
        context: Context,
        english: Boolean = false,
        includeApps: Boolean = true,
        includeKernelDump: Boolean = true,
        onProgress: ((String) -> Unit)? = null
    ): CollectedDevicePassport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        var state = DeviceInfoUiState()
        val warnings = mutableListOf<String>()
        val loadedTabs = mutableSetOf<DeviceInfoTab>()
        val statuses = mutableMapOf<DeviceInfoTab, SectionLoadStatus>()
        var okCount = 0

        val tabs = DeviceInfoTab.entries.filter { includeApps || it != DeviceInfoTab.APPS }
        for (tab in tabs) {
            onProgress?.invoke(tab.label)
            val outcome = runCatching {
                withTimeoutOrNull(TAB_TIMEOUT_MS) {
                    when (tab) {
                        DeviceInfoTab.IDENTITY -> SocAndMemoryProbe.loadIdentity(appCtx)
                        DeviceInfoTab.SYSTEM -> SocAndMemoryProbe.loadSystem(appCtx)
                        DeviceInfoTab.SOC_GPU -> SocAndMemoryProbe.loadSocGpu(appCtx)
                        DeviceInfoTab.MEMORY -> SocAndMemoryProbe.loadMemory(appCtx)
                        DeviceInfoTab.PARTITIONS -> HardwareAndMediaProbe.loadPartitionsMounts()
                        DeviceInfoTab.DRIVERS -> HardwareAndMediaProbe.loadDriversHardware(appCtx)
                        DeviceInfoTab.DISPLAY_MEDIA -> HardwareAndMediaProbe.loadDisplayMedia(appCtx)
                        DeviceInfoTab.BATTERY -> HardwareAndMediaProbe.loadBattery(appCtx)
                        DeviceInfoTab.CAMERA_NET -> HardwareAndMediaProbe.loadCameraSensorsConn(appCtx)
                        DeviceInfoTab.APPS -> AppInspectorProbe.loadAllApps(appCtx)
                    }
                } ?: error("Timeout ${TAB_TIMEOUT_MS / 1000}s")
            }

            outcome.onSuccess { payload ->
                state = when (tab) {
                    DeviceInfoTab.IDENTITY -> state.copy(identity = payload as com.noir.lynx.feature.deviceinfo.model.IdentityInfo)
                    DeviceInfoTab.SYSTEM -> state.copy(system = payload as com.noir.lynx.feature.deviceinfo.model.SystemDetailInfo)
                    DeviceInfoTab.SOC_GPU -> state.copy(socGpu = payload as com.noir.lynx.feature.deviceinfo.model.SocGpuDetailInfo)
                    DeviceInfoTab.MEMORY -> state.copy(memory = payload as com.noir.lynx.feature.deviceinfo.model.MemoryDetailInfo)
                    DeviceInfoTab.PARTITIONS -> state.copy(partitionsMounts = payload as com.noir.lynx.feature.deviceinfo.model.PartitionsMountsInfo)
                    DeviceInfoTab.DRIVERS -> state.copy(driversHardware = payload as com.noir.lynx.feature.deviceinfo.model.DriversHardwareInfo)
                    DeviceInfoTab.DISPLAY_MEDIA -> state.copy(displayMedia = payload as com.noir.lynx.feature.deviceinfo.model.DisplayMediaInfo)
                    DeviceInfoTab.BATTERY -> state.copy(battery = payload as com.noir.lynx.feature.deviceinfo.model.BatteryHardwareDetail)
                    DeviceInfoTab.CAMERA_NET -> state.copy(cameraSensorsConn = payload as com.noir.lynx.feature.deviceinfo.model.CameraSensorsConnInfo)
                    @Suppress("UNCHECKED_CAST")
                    DeviceInfoTab.APPS -> state.copy(installedApps = payload as List<com.noir.lynx.feature.deviceinfo.model.AppEntrySummary>)
                }
                loadedTabs += tab
                statuses[tab] = SectionLoadStatus.OK
                okCount++
            }.onFailure { err ->
                statuses[tab] = SectionLoadStatus.FAILED
                warnings += "${tab.label}: ${err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName}"
            }
        }

        var kernelStatus = SectionLoadStatus.SKIPPED
        if (includeKernelDump) {
            onProgress?.invoke("Kernel Tuning Dump")
            val dumpOutcome = runCatching {
                withTimeoutOrNull(KERNEL_DUMP_TIMEOUT_MS) {
                    KernelTuningDumpProbe.probeAll()
                } ?: error("Timeout ${KERNEL_DUMP_TIMEOUT_MS / 1000}s")
            }
            dumpOutcome.onSuccess { sections ->
                if (sections.isEmpty()) {
                    kernelStatus = SectionLoadStatus.EMPTY
                    warnings += "Kernel Tuning Dump: empty / unavailable"
                } else {
                    state = state.copy(kernelTuningDump = sections)
                    kernelStatus = SectionLoadStatus.OK
                }
            }.onFailure { err ->
                kernelStatus = SectionLoadStatus.FAILED
                warnings += "Kernel Tuning Dump: ${err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName}"
            }
        }

        warnings += "Key Attestation & Play Integrity: skipped automatically (on-demand only)"
        warnings += "Public IP (WAN): skipped automatically (privacy-safe mode)"

        val finalState = state.copy(
            loadedTabs = loadedTabs,
            sectionStatuses = statuses,
            kernelDumpStatus = kernelStatus
        )

        val mdOptions = DeviceExportOptions(
            asJson = false,
            includeSensitive = false,
            includeApps = includeApps,
            includeKernelTuningDump = includeKernelDump,
            english = english
        )
        val jsonOptions = mdOptions.copy(asJson = true)

        val md = DeviceInfoExporter.build(finalState, mdOptions, warnings)
        val json = DeviceInfoExporter.build(finalState, jsonOptions, warnings)

        CollectedDevicePassport(
            markdown = md,
            json = json,
            warnings = warnings,
            okTabs = okCount,
            totalTabs = tabs.size
        )
    }
}
