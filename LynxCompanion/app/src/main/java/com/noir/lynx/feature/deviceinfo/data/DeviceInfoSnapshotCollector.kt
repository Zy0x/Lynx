package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoUiState
import com.noir.lynx.feature.deviceinfo.model.SectionLoadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

data class CollectedDevicePassport(
    val markdown: String,
    val json: String,
    val warnings: List<String>,
    val okTabs: Int,
    val totalTabs: Int
)

/**
 * Headless 10-tab Device Passport collector used by full bug-report diagnostic ZIPs.
 * Runs the non-root lane concurrently with the root lane to significantly reduce export time,
 * while strictly avoiding on-demand KeyStore Attestation and public WAN IP probes.
 */
object DeviceInfoSnapshotCollector {

    private const val TAB_TIMEOUT_MS = 8_000L
    private const val KERNEL_DUMP_TIMEOUT_MS = 14_000L

    private val NON_ROOT_TABS = setOf(
        DeviceInfoTab.DISPLAY_MEDIA,
        DeviceInfoTab.BATTERY,
        DeviceInfoTab.CAMERA_NET,
        DeviceInfoTab.APPS
    )

    suspend fun collectFullRedactedPassport(
        context: Context,
        english: Boolean = false,
        includeApps: Boolean = true,
        includeKernelDump: Boolean = true,
        onProgress: ((done: Int, total: Int, label: String) -> Unit)? = null
    ): CollectedDevicePassport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val tabs = DeviceInfoTab.entries.filter { includeApps || it != DeviceInfoTab.APPS }
        val totalSteps = tabs.size + if (includeKernelDump) 1 else 0
        val completed = AtomicInteger(0)

        val fastTabs = tabs.filter { it in NON_ROOT_TABS }
        val rootTabs = tabs.filter { it !in NON_ROOT_TABS }

        data class TabResult(
            val tab: DeviceInfoTab,
            val payload: Any? = null,
            val error: String? = null
        )

        suspend fun runTab(tab: DeviceInfoTab): TabResult {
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
            val doneNow = completed.incrementAndGet()
            onProgress?.invoke(doneNow, totalSteps, tab.label)
            return outcome.fold(
                onSuccess = { TabResult(tab = tab, payload = it) },
                onFailure = { err ->
                    TabResult(
                        tab = tab,
                        error = err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName
                    )
                }
            )
        }

        val (fastResults, rootResults, kernelResult) = coroutineScope {
            val fastJob = async(Dispatchers.IO) {
                fastTabs.map { runTab(it) }
            }
            val rootJob = async(Dispatchers.IO) {
                val list = rootTabs.map { runTab(it) }
                val dump = if (includeKernelDump) {
                    val outcome = runCatching {
                        withTimeoutOrNull(KERNEL_DUMP_TIMEOUT_MS) {
                            KernelTuningDumpProbe.probeAll()
                        } ?: error("Timeout ${KERNEL_DUMP_TIMEOUT_MS / 1000}s")
                    }
                    onProgress?.invoke(completed.incrementAndGet(), totalSteps, "Kernel")
                    outcome
                } else {
                    null
                }
                list to dump
            }
            val f = fastJob.await()
            val (r, k) = rootJob.await()
            Triple(f, r, k)
        }

        var state = DeviceInfoUiState()
        val warnings = mutableListOf<String>()
        val loadedTabs = mutableSetOf<DeviceInfoTab>()
        val statuses = mutableMapOf<DeviceInfoTab, SectionLoadStatus>()
        var okCount = 0

        for (res in fastResults + rootResults) {
            val payload = res.payload
            if (payload != null) {
                state = when (res.tab) {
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
                loadedTabs += res.tab
                statuses[res.tab] = SectionLoadStatus.OK
                okCount++
            } else {
                statuses[res.tab] = SectionLoadStatus.FAILED
                warnings += "${res.tab.label}: ${res.error ?: "Failed"}"
            }
        }

        var kernelStatus = SectionLoadStatus.SKIPPED
        kernelResult?.let { outcome ->
            outcome.onSuccess { sections ->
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
