package com.noir.lynx.ui

import androidx.lifecycle.viewModelScope
import com.noir.lynx.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update


    fun LynxViewModel.setSelectedGpuTab(tab: Int) {
        _uiState.update { it.copy(selectedGpuTab = tab.coerceIn(0, 2)) }
    }

fun LynxViewModel.selectGpuTab(tab: Int) = setSelectedGpuTab(tab)

fun LynxViewModel.setSelectedThermalTab(tab: Int) {
    _uiState.update { it.copy(selectedThermalTab = tab) }
    val snap = _uiState.value
    if (tab == 0 && snap.isThermalHydrated && snap.thermalCapabilities != null) return
    if (tab != 0 && snap.thermalZones.isNotEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
        if (tab == 0) {
            refreshThermalCapabilities()
        } else {
            refreshThermalZones()
        }
    }
}

fun LynxViewModel.selectThermalTab(tab: Int) = setSelectedThermalTab(tab)

    fun LynxViewModel.setSelectedProfileTab(tab: Int) {
        _uiState.update { it.copy(selectedProfileTab = tab) }
    }

fun LynxViewModel.selectProfileTab(tab: Int) = setSelectedProfileTab(tab)

    fun LynxViewModel.setSelectedMemoryTab(tab: Int) {
        _uiState.update { it.copy(selectedMemoryTab = tab) }
        val snap = _uiState.value
        if (tab == 2 && (!snap.isStorageHydrated || snap.ioDevices.isEmpty())) {
            refreshMountXStorageInfo()
            refreshIoDevices(forceRefresh = true)
        }
    }

    fun LynxViewModel.selectMemoryTab(tab: Int) = setSelectedMemoryTab(tab)

    fun LynxViewModel.setSelectedNetworkTab(tab: Int) {
        val clamped = tab.coerceIn(0, 2)
        _uiState.update { it.copy(selectedNetworkTab = clamped) }
        val snap = _uiState.value
        if (!snap.isNetworkHydrated) {
            refreshNetworkEngineAll(runPing = false)
        }
        if (clamped == 2 && snap.adbStatus.isBlank()) {
            refreshAdbConfig()
        }
    }

fun LynxViewModel.selectNetworkTab(tab: Int) = setSelectedNetworkTab(tab)

fun LynxViewModel.setSelectedAudioTab(tab: Int) {
    _uiState.update { it.copy(selectedAudioTab = tab.coerceIn(0, 3)) }
}

fun LynxViewModel.selectAudioTab(tab: Int) = setSelectedAudioTab(tab)

fun LynxViewModel.setSelectedSystemTab(tab: Int) {
    val clamped = tab.coerceIn(0, 3)
    _uiState.update { it.copy(selectedSystemTab = clamped) }
    val snap = _uiState.value
    when (clamped) {
        0 -> if (snap.systemFramework.androidVersion.isBlank()) refreshSystemFrameworkSummary(force = false)
        2 -> {
            if (snap.kernelSummary.kernelRelease.isBlank()) refreshKernelSummary()
            if (snap.dmesgState.logs.isEmpty() && !snap.dmesgState.isLoading) loadDmesgLog("")
        }
        3 -> if (!snap.devOptsState.isLoaded && !snap.isDevOptsLoading) refreshDevOptsStatus()
    }
}

fun LynxViewModel.selectSystemTab(tab: Int) = setSelectedSystemTab(tab)


    fun LynxViewModel.setSelectedCpuTab(tab: Int) {
        _uiState.update { it.copy(selectedCpuTab = tab) }
        if (tab == 2 && _uiState.value.currentTab == 1 && isForeground) {
            startCpuMonitorStream()
        } else {
            stopCpuMonitorStream()
        }
        viewModelScope.launch(Dispatchers.IO) {
            when (tab) {
                0 -> {
                    val freshClusters = LynxRepository.readClusters()
                    if (freshClusters.isNotEmpty()) {
                        val merged = mergeClustersWithActiveIntents(freshClusters)
                        _uiState.update { it.copy(clusters = merged) }
                    }
                }
                2 -> {
                    if (_uiState.value.siliconTopologyDetails.isaArchitecture.isBlank()) {
                        val freshSilicon = LynxRepository.readCpuSiliconTopologyDetails(_uiState.value.clusters)
                        _uiState.update { current ->
                            current.copy(siliconTopologyDetails = freshSilicon)
                        }
                    }
                }
            }
        }
    }

fun LynxViewModel.selectCpuTab(tab: Int) = setSelectedCpuTab(tab)


    fun LynxViewModel.dismissCpuRecommendation() {
        _uiState.update { it.copy(isCpuRecommendationDismissed = true, cpuRecommendation = null) }
    }


    fun LynxViewModel.setSelinuxMode(enforcing: Boolean) {
        recordStateMutation()
        _uiState.update { it.copy(selinuxMode = if (enforcing) "Enforcing" else "Permissive") }
        viewModelScope.launch(Dispatchers.IO) {
            val ok = LynxRepository.setSelinuxMode(enforcing)
            if (ok) {
                val mode = LynxRepository.readSelinuxMode()
                _uiState.update { it.copy(selinuxMode = mode, successMessage = "SELinux diubah ke $mode") }
            } else {
                _uiState.update { it.copy(errorMessage = "Gagal mengubah mode SELinux.") }
            }
        }
    }


    fun LynxViewModel.setPrintkSilent(silent: Boolean) {
        recordStateMutation()
        _uiState.update { it.copy(isPrintkSilent = silent) }
        viewModelScope.launch(Dispatchers.IO) {
            val ok = LynxRepository.setPrintkSilent(silent)
            if (ok) {
                _uiState.update { it.copy(successMessage = if (silent) "Log Konsol Kernel Dinonaktifkan (Printk)" else "Kernel Printk diaktifkan (Verbose)") }
            }
        }
    }

    fun LynxViewModel.refreshSystemFrameworkSummary(force: Boolean = true) {
        val cur = _uiState.value
        if (!force && cur.systemFramework.androidVersion.isNotBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            if (cur.systemFramework.androidVersion.isBlank() || force) {
                _uiState.update { it.copy(systemFramework = it.systemFramework.copy(isLoading = true)) }
            }
            val summary = LynxRepository.readSystemFrameworkSummary()
            val devOpts = if (!force && cur.devOptsState.isLoaded) cur.devOptsState else com.noir.lynx.data.LynxDevOptsRepository.readStatus()
            val navbar = LynxRepository.readQemuMainkeys()
            _uiState.update {
                it.copy(
                    isSystemHydrated = true,
                    systemFramework = summary,
                    devOptsState = devOpts,
                    animationScale = devOpts.animatorDurationScale,
                    disableWindowBlurs = devOpts.disableWindowBlurs,
                    disablePhantomProcesses = devOpts.disablePhantomProcs,
                    forceShowNavbar = navbar
                )
            }
        }
    }

    fun LynxViewModel.setAnimationScale(scale: Float) {
        setDevOpt("all_animation_scales", scale.toString())
    }

    fun LynxViewModel.setDisableWindowBlurs(disabled: Boolean) {
        setDevOpt("blurs_mode", if (disabled) "off" else "oem")
    }

    fun LynxViewModel.setDisablePhantomProcesses(disabled: Boolean) {
        setDevOpt("disable_phantom_procs", if (disabled) "1" else "0")
    }

    fun LynxViewModel.setForceShowNavbar(showNavbar: Boolean) {
        _uiState.update { it.copy(forceShowNavbar = showNavbar) }
        viewModelScope.launch(Dispatchers.IO) {
            val ok = LynxRepository.applyQemuMainkeys(showNavbar)
            if (ok) {
                _uiState.update {
                    it.copy(successMessage = if (showNavbar) "Bilah navigasi 3-tombol dipaksa aktif (Reboot mungkin diperlukan)" else "Bilah navigasi 3-tombol dimatikan")
                }
            }
        }
    }

    fun LynxViewModel.runArtSpeedProfileDexopt() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isDexoptRunning = true, lastDexoptOutput = null) }
            val (ok, msg) = LynxRepository.executeArtSpeedProfileDexopt()
            _uiState.update {
                it.copy(
                    isDexoptRunning = false,
                    lastDexoptOutput = msg,
                    successMessage = if (ok) msg else null,
                    errorMessage = if (!ok) msg else null
                )
            }
        }
    }

    fun LynxViewModel.clearDexoptOutput() {
        _uiState.update { it.copy(lastDexoptOutput = null) }
    }

    fun LynxViewModel.triggerDozeDeepSleep() {
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, msg) = LynxRepository.triggerDozeDeepSleep()
            _uiState.update {
                it.copy(
                    successMessage = if (ok) msg else null,
                    errorMessage = if (!ok) msg else null
                )
            }
        }
    }

    fun LynxViewModel.restoreDozeTimer() {
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, msg) = LynxRepository.restoreDozeTimer()
            _uiState.update {
                it.copy(
                    successMessage = if (ok) msg else null,
                    errorMessage = if (!ok) msg else null
                )
            }
        }
    }
