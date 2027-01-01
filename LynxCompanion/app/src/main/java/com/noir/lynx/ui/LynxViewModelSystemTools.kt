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

fun LynxViewModel.refreshDisplayRefreshRate(): kotlinx.coroutines.Job {
    return viewModelScope.launch(Dispatchers.IO) {
        try {
            val raw = LynxRepository.readDisplayRefreshRate()
            val isAuto = LynxRepository.readIsAutoRefreshRate()
            val supported = LynxRepository.readSupportedRefreshRates()
            val hz = mergeRefreshRateWithIntent(raw)
            _uiState.update {
                it.copy(
                    displayRefreshRate = hz,
                    isAutoRefreshRate = isAuto,
                    supportedRefreshRates = if (supported.isNotEmpty()) supported else it.supportedRefreshRates
                )
            }
        } catch (_: Exception) {}
    }
}

fun LynxViewModel.updateLiveRefreshRate(hz: Int) {
    if (hz <= 0) return
    val effectiveHz = mergeRefreshRateWithIntent(hz)
    val current = _uiState.value.displayRefreshRate
    if (current != effectiveHz) {
        _uiState.update { it.copy(displayRefreshRate = effectiveHz) }
    }
}

fun LynxViewModel.setDisplayRefreshRate(hz: Int, isAuto: Boolean = false) {
    recordStateMutation()
    recordProfileOverride(com.noir.lynx.profiles.ProfileDomain.DISPLAY, if (isAuto) "auto" else hz.toString())
    activeRefreshRateIntent = Pair(hz, System.currentTimeMillis())
    _uiState.update { it.copy(displayRefreshRate = hz, isAutoRefreshRate = isAuto) }
    viewModelScope.launch(Dispatchers.IO) {
        val ok = LynxRepository.setDisplayRefreshRate(hz, isAuto)
        if (ok) {
            kotlinx.coroutines.delay(120L)
            val rawFreshHz = LynxRepository.readDisplayRefreshRate()
            val freshHz = mergeRefreshRateWithIntent(rawFreshHz)
            val freshAuto = LynxRepository.readIsAutoRefreshRate()
            val supported = LynxRepository.readSupportedRefreshRates()
            _uiState.update {
                it.copy(
                    displayRefreshRate = if (freshHz > 0) freshHz else hz,
                    isAutoRefreshRate = freshAuto,
                    supportedRefreshRates = if (supported.isNotEmpty()) supported else it.supportedRefreshRates,
                    successMessage = if (isAuto) "Mode Refresh Rate Auto Dinamis diaktifkan" else "Refresh rate diatur ke ${hz}Hz"
                )
            }
        } else {
            activeRefreshRateIntent = null
            _uiState.update { it.copy(errorMessage = "Gagal mengatur refresh rate layar") }
        }
    }
}

fun LynxViewModel.setForcedFpsUnlocker(hz: Int) {
    recordStateMutation()
    val prevHz = _uiState.value.forcedFpsUnlockerHz
    viewModelScope.launch(Dispatchers.IO) {
        val ok = LynxRepository.setForcedFpsUnlocker(hz)
        if (ok) {
            _uiState.update {
                it.copy(
                    forcedFpsUnlockerHz = hz,
                    successMessage = if (hz > 0) "Batas FPS global disetel ke $hz Hz (snapshot asli tersimpan)"
                                     else "Dikembalikan ke nilai awal ROM (snapshot dipulihkan)"
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    forcedFpsUnlockerHz = prevHz,
                    errorMessage = if (hz > 0) "$hz Hz melebihi batas fisik layar atau gagal diterapkan"
                                   else "Gagal memulihkan batas FPS bawaan ROM"
                )
            }
        }
    }
}

fun LynxViewModel.setSocOverride(soc: String) {
    recordStateMutation()
    _uiState.update { it.copy(socOverride = soc) }
    viewModelScope.launch(Dispatchers.IO) {
        LynxRepository.setSocOverride(soc)
        val gpu = LynxRepository.readGpuInfo()
        _uiState.update { it.copy(gpuInfo = gpu, successMessage = "Engine SoC diubah ke: $soc") }
    }
}

fun LynxViewModel.scanKernelCapabilities() {
    viewModelScope.launch(Dispatchers.IO) {
        val report = LynxRepository.scanKernelCapabilities()
        _uiState.update { it.copy(capabilityReport = report) }
    }
}

// ----------------------------------------------------------------
//  Action Commands
// ----------------------------------------------------------------

fun LynxViewModel.dismissError() {
    _uiState.update { it.copy(errorMessage = null) }
}

fun LynxViewModel.dismissSuccess() {
    _uiState.update { it.copy(successMessage = null) }
}

// ----------------------------------------------------------------
//  Navigation & Kernel Flasher Controls
// ----------------------------------------------------------------

