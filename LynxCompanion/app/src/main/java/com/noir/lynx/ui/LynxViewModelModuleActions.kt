package com.noir.lynx.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.noir.lynx.data.*
import com.noir.lynx.feature.battery.BatteryInformationUiState
import com.noir.lynx.hardware.WriteResult
import com.noir.lynx.engine.CpuPolicyManager
import com.noir.lynx.engine.RecoveryManager
import com.noir.lynx.kernel.CpuIdleDetector
import com.noir.lynx.kernel.CpuSetBackendFactory
import com.noir.lynx.kernel.SchedulerBackendFactory
import com.noir.lynx.profiles.CpuControlProfile
import com.noir.lynx.safety.ProtectedTaskManager
import com.noir.lynx.service.LynxAppAutomationService
import com.noir.lynx.sync.StateFileObserver
import android.util.Log
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * LynxViewModel: Manages UI state and orchestrates root operations.
 *
 * Exposes a single [uiState] StateFlow consumed by MainActivity Compose UI.
 * Uses [StateFileObserver] for real-time inotify-based 2-way sync.
 */

fun LynxViewModel.switchTab(tabIndex: Int) {
    _uiState.update { current ->
        if (current.currentTab == tabIndex) {
            if (tabIndex == 1 && current.selectedTuningCategory != null) {
                current.copy(selectedTuningCategory = null)
            } else {
                current
            }
        } else {
            current.copy(currentTab = tabIndex)
        }
    }
    if (tabIndex == 1 && _uiState.value.selectedCpuTab == 2 && isForeground) {
        startCpuMonitorStream()
    } else {
        stopCpuMonitorStream()
    }
    if (tabIndex == 3 || tabIndex == 4) {
        refreshBackups()
    }
}

fun LynxViewModel.setSelectedTuningCategory(category: String?) {
    _uiState.update { it.copy(selectedTuningCategory = category) }
    if (category != null) {
        viewModelScope.launch(Dispatchers.IO) {
            when (category) {
                "thermal" -> if (!_uiState.value.isThermalHydrated) loadThermalSubsystemData()
                "charging" -> refreshChargingCapabilities(forceRefresh = false)
                "memory" -> loadMemorySubsystemData(forceRefresh = !_uiState.value.isMemoryHydrated)
                "network" -> {
                    if (!_uiState.value.isNetworkHydrated) {
                        refreshNetworkEngineAll(runPing = false)
                    }
                    if (_uiState.value.adbStatus.isBlank()) {
                        refreshAdbConfig()
                    }
                }
                "audio" -> if (!_uiState.value.isAudioHydrated) loadAudioSubsystemData()
                "system" -> loadSystemSubsystemData()
                "gpu" -> {
                    if (!_uiState.value.isGpuHydrated) {
                        refreshGpuInfo()
                        refreshGraphicsHwui()
                        refreshGraphicsCapabilities()
                        refreshDisplayRefreshRate()
                        refreshDisplayPipeline()
                        refreshDisplayCalibration()
                    }
                }
            }
        }
    }
}

fun LynxViewModel.loadThermalSubsystemData() {
    viewModelScope.launch(Dispatchers.IO) {
        refreshThermalCapabilities()
        val tz = LynxRepository.readThermalZones()
        if (tz.isNotEmpty()) {
            _uiState.update { it.copy(thermalZones = tz) }
        }
    }
}

internal suspend fun LynxViewModel.fetchMemorySubsystemSnapshot(forceRefresh: Boolean) {
    supervisorScope {
        val zramDef = async { LynxRepository.readZramCompAlgorithms() }
        val vmDef = async { LynxRepository.readVirtualMemoryAdvancedConfig(forceRefresh = forceRefresh) }
        val ksmDef = async { LynxRepository.readKsmStats(forceRefresh = forceRefresh) }
        val entDef = async { LynxRepository.readMemoryEntropy() }
        val ioDef = async { LynxRepository.readIoDevices(forceRefresh = forceRefresh) }
        val mxDef = async { fetchMountXStorageSnapshot() }

        val zramComp = zramDef.await()
        val vmAdvanced = vmDef.await()
        val ksmStats = ksmDef.await()
        val memoryEntropy = entDef.await()
        val ioDevices = ioDef.await()
        // Reuses cachedStorageVolumes populated by readIoDevices without re-running block scan.
        val volumes = LynxRepository.readStorageVolumes(forceRefresh = false)
        val mountXInfo = mxDef.await()

        _uiState.update {
            it.copy(
                isMemoryHydrated = true,
                isStorageHydrated = true,
                ksmStats = ksmStats,
                ioDevices = ioDevices,
                storageVolumes = volumes,
                mountXStorageInfo = mountXInfo,
                vmAdvanced = vmAdvanced,
                zramCompAlgorithm = zramComp.first.ifBlank { it.zramCompAlgorithm },
                availZramCompAlgorithms = zramComp.second.ifEmpty { it.availZramCompAlgorithms },
                memoryEntropy = memoryEntropy
            )
        }
    }
}

fun LynxViewModel.loadMemorySubsystemData(forceRefresh: Boolean = false): kotlinx.coroutines.Job {
    return viewModelScope.launch(Dispatchers.IO) {
        fetchMemorySubsystemSnapshot(forceRefresh = forceRefresh)
    }
}

fun LynxViewModel.loadSystemSubsystemData() {
    viewModelScope.launch(Dispatchers.IO) {
        supervisorScope {
            val rulesDef = async { LynxRepository.readCustomRules() }
            val scriptsDef = async { LynxRepository.readCustomScripts() }
            val voltDef = async { LynxRepository.readVoltageInfo() }
            val battDef = async { LynxRepository.readBatteryHealth() }
            val backupsDef = async { LynxRepository.listBackups() }
            _uiState.update {
                it.copy(
                    customRulesScript = rulesDef.await(),
                    customScripts = scriptsDef.await(),
                    voltageInfo = voltDef.await(),
                    batteryHealthStats = battDef.await(),
                    backups = backupsDef.await()
                )
            }
        }
    }
}

fun LynxViewModel.loadAudioSubsystemData() {
    refreshAudioSubsystem()
}

fun LynxViewModel.loadWakelocksData() {
    _uiState.update { it.copy(isLoadingWakelocks = true) }
    viewModelScope.launch(Dispatchers.IO) {
        try {
            val wl = LynxRepository.readWakelocks()
            val wlBlocker = LynxRepository.readWakelockBlockerInfo()
            val topWl = LynxRepository.readTopWakelocks()
            _uiState.update {
                it.copy(
                    wakelocks = wl,
                    wakelockBlockerInfo = wlBlocker,
                    topWakelocks = topWl,
                    isLoadingWakelocks = false,
                    wakelocksLoaded = true
                )
            }
        } catch (_: Exception) {
            _uiState.update { it.copy(isLoadingWakelocks = false, wakelocksLoaded = true) }
        }
    }
}

fun LynxViewModel.refreshBackups() {
    viewModelScope.launch(Dispatchers.IO) {
        val backups = LynxRepository.listBackups()
        _uiState.update { it.copy(backups = backups) }
    }
}

fun LynxViewModel.backupBoot() {
    viewModelScope.launch(Dispatchers.IO) {
        _uiState.update { it.copy(isBackingUp = true) }
        val result = LynxRepository.backupBoot()
        val backups = LynxRepository.listBackups()
        _uiState.update {
            it.copy(
                isBackingUp = false,
                backups = backups,
                successMessage = if (!result.startsWith("Error")) result else null,
                errorMessage = if (result.startsWith("Error")) result else null
            )
        }
    }
}

fun LynxViewModel.restoreBoot(path: String) {
    viewModelScope.launch(Dispatchers.IO) {
        val result = LynxRepository.restoreBoot(path)
        _uiState.update {
            it.copy(
                successMessage = if (!result.startsWith("Error")) result else null,
                errorMessage = if (result.startsWith("Error")) result else null
            )
        }
    }
}

fun LynxViewModel.flashKernel(zipPath: String) {
    viewModelScope.launch(Dispatchers.IO) {
        _uiState.update { it.copy(isFlashing = true, flashLog = "Memulai proses flashing AnyKernel3...\n") }
        val result = LynxRepository.flashKernel(zipPath)
        val backups = LynxRepository.listBackups()
        _uiState.update {
            it.copy(
                isFlashing = false,
                flashLog = it.flashLog + "\n" + result,
                backups = backups,
                successMessage = if (!result.startsWith("Error")) "Flashing kernel berhasil!" else null,
                errorMessage = if (result.startsWith("Error")) result else null
            )
        }
    }
}

fun LynxViewModel.installLynxModule(zipPath: String) {
    viewModelScope.launch(Dispatchers.IO) {
        _uiState.update { it.copy(isFlashing = true, flashLog = "Menginstal modul Lynx...\n") }
        val result = LynxRepository.installLynxModule(zipPath)
        LynxRepository.invalidateModuleInstalledCache()
        val installed = LynxRepository.isModuleInstalled()
        val pendingReboot = !installed && com.topjohnwu.superuser.Shell.cmd(
            "[ -f /data/adb/modules_update/Lynx/module.prop ] && echo 1 || echo 0"
        ).exec().out.firstOrNull()?.trim() == "1"
        val isFailed = result.startsWith("Error", ignoreCase = true)
        val successMsg = when {
            isFailed -> null
            installed -> "Modul Lynx berhasil diinstal!"
            pendingReboot -> "Modul berhasil dipasang! Reboot perangkat untuk mengaktifkan."
            else -> null
        }
        val errorMsg = when {
            isFailed -> result
            !installed && !pendingReboot -> "Instalasi modul belum terverifikasi. Periksa log pemasangan."
            else -> null
        }
        _uiState.update {
            it.copy(
                isFlashing = false,
                isModuleInstalled = installed,
                flashLog = it.flashLog + "\n" + result,
                successMessage = successMsg,
                errorMessage = errorMsg
            )
        }
        if (installed) {
            refreshState()
            startFileObserver()
            startPeriodicSync()
        }
    }
}

// ----------------------------------------------------------------
//  Dynamic Zero-Hardcoding Controls
// ----------------------------------------------------------------

