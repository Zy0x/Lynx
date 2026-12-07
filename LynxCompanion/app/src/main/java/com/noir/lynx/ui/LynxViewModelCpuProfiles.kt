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
import com.noir.lynx.profiles.CpuProfileBoostPolicies
import com.noir.lynx.profiles.ProfileDomain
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

fun LynxViewModel.applyComprehensiveCpuProfile(
    profile: String,
    context: Context? = null,
    asMasterProfile: Boolean = false,
    recordDomainOverride: Boolean = !asMasterProfile,
    skipRootApply: Boolean = false,
) {
    val rawLower = profile.lowercase().trim()
    val normalized = mapModuleProfileToCpuProfile(rawLower)
    if (asMasterProfile) {
        recordStateMutation()
        profileOverrideSaveJob?.cancel()
    } else if (recordDomainOverride) {
        recordStateMutation(ProfileDomain.CPU, normalized)
    } else {
        recordStateMutation()
    }

    // 1. Cancel any active in-flight profile transition job to prevent race conditions & IO choke
    cpuProfileJob?.cancel()

    val clusters = _uiState.value.clusters
    val (schedPreset, schedHystUp, schedHystDown) = when (normalized) {
        "battery" -> Triple("battery", 95, 75)
        "performance" -> Triple("gaming", 70, 50)
        "extreme" -> Triple("extreme", 50, 30)
        else -> Triple("balanced", 85, 65)
    }
    val cpuSetPreset = when (normalized) {
        "battery" -> "battery"
        "performance", "extreme" -> "gaming"
        else -> "standard"
    }
    val idlePreset = when (normalized) {
        "battery" -> "battery"
        "performance", "extreme" -> "gaming"
        else -> "balanced"
    }
    val parkingMode = when (normalized) {
        "battery" -> "park_big"
        "extreme" -> "unpark_all"
        else -> "dynamic"
    }
    val boostPolicy = CpuProfileBoostPolicies.forProfile(normalized)
    val targetBoostPct = boostPolicy.topAppMinPercent
    val companionModuleProfile = if (rawLower == "auto") {
        "auto"
    } else {
        when (normalized) {
            "battery" -> "powersave"
            "performance" -> "performance"
            "extreme" -> "extreme"
            else -> "balance"
        }
    }
    val successMsg = when {
        rawLower == "auto" -> "Mode AI Otomatis aktif: sistem menyesuaikan profil secara dinamis."
        normalized == "battery" -> "Mode Efisiensi diterapkan: hemat daya maksimal."
        normalized == "performance" -> "Mode Performa diterapkan: responsivitas tinggi & gaming stabil."
        normalized == "extreme" -> "Mode Ekstrem diterapkan: frekuensi puncak terkunci tanpa batas."
        else -> "Mode Seimbang diterapkan: boost latar dikurangi, akselerasi dinamis tetap tersedia saat dibutuhkan."
    }

    // Calculate targets for each cluster
    val clusterTargets = computeClusterTargetsForProfile(clusters, normalized)

    // Register active intents immediately so any concurrent read telemetry maintains target values
    val now = System.currentTimeMillis()
    if (normalized != "extreme") {
        activeClusterIntents.clear()
    }
    clusterTargets.forEach { (cid, tgt) ->
        activeClusterIntents[cid] = LynxViewModel.ClusterIntent(
            minFreq = tgt.minFreq,
            maxFreq = tgt.maxFreq,
            gov = tgt.gov,
            isLocked = tgt.isLocked,
            timestamp = now
        )
    }

    // 2. Synchronous Optimistic UI State Update (Zero Latency / 0ms touch responsiveness)
    _uiState.update { current ->
        val updatedClusters = current.clusters.map { c ->
            val tgt = clusterTargets[c.id]
            if (tgt != null) {
                c.copy(curMin = tgt.minFreq, curMax = tgt.maxFreq, curGov = tgt.gov, isLocked = tgt.isLocked)
            } else c
        }
        val updatedCores = current.cpuCores.map { core ->
            val parent = updatedClusters.find { it.containsCore(core.coreId) }
            if (parent != null) {
                core.copy(minFreqKhz = parent.curMin, maxFreqKhz = parent.curMax, isLocked = parent.isLocked)
            } else core
        }
        current.copy(
            cpuComprehensiveProfile = normalized,
            isCpuModified = recordDomainOverride && !asMasterProfile,
            clusters = updatedClusters,
            cpuCores = updatedCores,
            schedulerInfo = current.schedulerInfo.let { s ->
                val isPerfOrExtreme = (normalized == "performance" || normalized == "extreme")
                val isEffOrBal = (normalized == "battery" || normalized == "balanced")
                s.copy(
                    activePreset = schedPreset,
                    uclampMin = targetBoostPct,
                    topAppSchedtuneBoost = targetBoostPct,
                    schedUpmigrate = schedHystUp,
                    schedDownmigrate = schedHystDown,
                    workqueuePowerEfficient = isEffOrBal,
                    mtkCciPerfMode = if (asMasterProfile && s.isMtkCciSupported) isPerfOrExtreme else s.mtkCciPerfMode,
                    mtkDvfsrcBoostEnabled = if (asMasterProfile && s.isMtkCciSupported) isPerfOrExtreme else s.mtkDvfsrcBoostEnabled,
                    busBandwidthProfile = if (asMasterProfile) when (normalized) {
                        "battery" -> "eco"
                        "performance", "extreme" -> "max"
                        else -> "auto"
                    } else s.busBandwidthProfile,
                    mtkCpuPowerMode = if (asMasterProfile && s.isMtkPowerModeSupported) when (normalized) {
                        "battery" -> 1
                        "performance", "extreme" -> 3
                        else -> 0
                    } else s.mtkCpuPowerMode,
                    universalTouchBoostEnabled = if (asMasterProfile && s.universalTouchBoostSupported) isPerfOrExtreme else s.universalTouchBoostEnabled,
                    antiThrottlingGuardEnabled = if (asMasterProfile) isPerfOrExtreme else s.antiThrottlingGuardEnabled,
                    ppmDlptBypassEnabled = if (asMasterProfile && s.isPpmSupported) isPerfOrExtreme else s.ppmDlptBypassEnabled,
                    ppmPwrThrottlingEnabled = if (asMasterProfile && s.isPpmSupported) isEffOrBal else s.ppmPwrThrottlingEnabled,
                    ppmThermalThrottlingEnabled = if (asMasterProfile && s.isPpmSupported) (normalized != "extreme") else s.ppmThermalThrottlingEnabled,
                    ppmSysBoostEnabled = if (asMasterProfile && s.isPpmSupported) isPerfOrExtreme else s.ppmSysBoostEnabled,
                    qcomDevfreqBusBoostEnabled = if (asMasterProfile && s.isQcomDevfreqBusSupported) isPerfOrExtreme else s.qcomDevfreqBusBoostEnabled
                )
            },
            cpuSets = current.cpuSets.copy(activePreset = cpuSetPreset),
            cpuIdle = current.cpuIdle.copy(
                activePreset = idlePreset,
                coreParkingMode = parkingMode
            ),
            state = current.state.copy(
                activeProfile = if (asMasterProfile) companionModuleProfile else current.state.activeProfile,
                profileOverrides = when {
                    asMasterProfile -> emptyMap()
                    recordDomainOverride -> current.state.profileOverrides + (ProfileDomain.CPU to normalized)
                    else -> current.state.profileOverrides - ProfileDomain.CPU
                }
            )
        )
    }

    // 3. Batched Atomic Single-Pass Background Root Execution (<100ms, zero lag, zero revert)
    cpuProfileJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            var effectiveClusterTargets = clusterTargets
            if (effectiveClusterTargets.isEmpty()) {
                val fallbackClusters = LynxRepository.readClusters()
                effectiveClusterTargets = computeClusterTargetsForProfile(fallbackClusters, normalized)
            }
            val totalCores = _uiState.value.cpuSets.totalCoresCount.coerceAtLeast(8)
            val params = CpuBatchProfileParams(
                companionProfile = companionModuleProfile,
                clusterTargets = effectiveClusterTargets,
                schedPreset = schedPreset,
                schedHystUp = schedHystUp,
                schedHystDown = schedHystDown,
                cpuSetPreset = cpuSetPreset,
                idlePreset = idlePreset,
                parkingMode = parkingMode,
                totalCores = totalCores,
                updateMasterProfile = asMasterProfile
            )

            ensureActive()
            if (asMasterProfile) clearProfileOverridesForMasterSelection()
            val ok = if (skipRootApply && LynxRepository.isModuleInstalled()) {
                true // Already applied natively by lynxd profile apply with eMMC & low-end bounds
            } else {
                LynxRepository.applyCpuBatchProfile(params, context)
            }
            if (ok) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(successMessage = successMsg) }
                }
                if (companionModuleProfile == "auto") {
                    context?.let { LynxRepository.startAppAutomation(it) }
                } else {
                    context?.let { LynxAppAutomationService.updateBaselineProfile(it, companionModuleProfile) }
                }
            }

            // Fast-path hardware OPP synchronization (avoids swamping root shell with 471-line scheduler probe)
            delay(100L)
            ensureActive()
            val freshClusters = LynxRepository.readClusters()

            withContext(Dispatchers.Main) {
                _uiState.update { current ->
                    val finalClusters = if (freshClusters.isNotEmpty()) mergeClustersWithActiveIntents(freshClusters) else current.clusters
                    val syncedCores = current.cpuCores.map { core ->
                        val parent = finalClusters.find { it.containsCore(core.coreId) }
                        if (parent != null) {
                            core.copy(minFreqKhz = parent.curMin, maxFreqKhz = parent.curMax, isLocked = parent.isLocked)
                        } else core
                    }
                    current.copy(
                        clusters = finalClusters,
                        cpuCores = syncedCores,
                        isCpuModified = current.state.profileOverrides.containsKey(ProfileDomain.CPU),
                        successMessage = successMsg
                    )
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Preempted by a newer profile selection; clean exit without fighting
        } catch (e: Exception) {
            Log.e("LynxViewModel", "Error applying CPU profile: ${e.message}")
        }
    }
}

fun LynxViewModel.resetCpuToActiveProfile(context: Context) {
    val masterCpuProfile = mapModuleProfileToCpuProfile(masterDomainPreset(ProfileDomain.CPU))
    profileOverrideSaveJob?.cancel()
    _uiState.update { current ->
        current.copy(
            cpuComprehensiveProfile = masterCpuProfile,
            isCpuModified = false,
            state = current.state.copy(profileOverrides = current.state.profileOverrides - ProfileDomain.CPU)
        )
    }
    viewModelScope.launch {
        LynxRepository.writeStateKey("profile_overrides", com.noir.lynx.profiles.ProfileOverridesCodec.encode(_uiState.value.state.profileOverrides), "str")
    }
    applyComprehensiveCpuProfile(masterCpuProfile, context, recordDomainOverride = false)
}

/**
 * Atomic single-coroutine preset transition for Tab 1 (Sistem & Penjadwal Inti):
 * Synchronizes Scheduler, CPU Idle & Core Parking, and CPU Sets without parallel root race conditions.
 */
fun LynxViewModel.applyUnifiedSystemPreset(preset: String, context: Context? = null) {
    val norm = when (preset.lowercase().trim()) {
        "battery", "powersave", "eco" -> "battery"
        "gaming", "performance" -> "gaming"
        "extreme", "max" -> "extreme"
        else -> "balanced"
    }
    val schedTarget = norm
    val idleTarget = if (norm == "extreme") "gaming" else norm
    val cpuSetTarget = when (norm) {
        "battery" -> "battery"
        "gaming", "extreme" -> "gaming"
        else -> "standard"
    }
    val parkingTarget = when (norm) {
        "battery" -> "park_big"
        "gaming", "extreme" -> "unpark_all"
        else -> "dynamic"
    }
    val boostPct = when (norm) {
        "battery" -> 0
        "gaming" -> 50
        "extreme" -> 80
        else -> 20
    }
    val label = when (norm) {
        "battery" -> "Hemat Daya"
        "gaming" -> "Responsif"
        "extreme" -> "Maksimal"
        else -> "Seimbang"
    }
    val totalCores = _uiState.value.cpuSets.totalCoresCount.coerceAtLeast(8)

    recordStateMutation(ProfileDomain.CPU)
    activeSchedulerIntent = LynxViewModel.SchedulerIntent(uclampMin = boostPct, topAppSchedtuneBoost = boostPct)
    activeCpuIdleIntent = LynxViewModel.CpuIdleIntent(activePreset = idleTarget, coreParkingMode = parkingTarget)

    _uiState.update { current ->
        current.copy(
            schedulerInfo = current.schedulerInfo.copy(
                activePreset = schedTarget,
                uclampMin = boostPct,
                topAppSchedtuneBoost = boostPct
            ),
            cpuIdle = current.cpuIdle.copy(
                activePreset = idleTarget,
                coreParkingMode = parkingTarget
            ),
            cpuSets = current.cpuSets.copy(
                activePreset = cpuSetTarget
            ),
            isCpuModified = true
        )
    }

    cpuProfileJob?.cancel()
    cpuProfileJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            val okSched = LynxRepository.applySchedulerPreset(schedTarget, context)
            val okIdle = LynxRepository.applyCpuIdlePreset(idleTarget, context)
            val okSets = LynxRepository.applyCpuSetPreset(cpuSetTarget, totalCores, context)
            ensureActive()
            if (okSched) {
                LynxSchedulerInfoRepository.updateCache {
                    it.copy(activePreset = schedTarget, uclampMin = boostPct, topAppSchedtuneBoost = boostPct)
                }
            }
            val msg = if (okSched || okIdle || okSets) {
                "Preset sistem \"$label\" diterapkan ke penjadwal, C-States, dan CPU Sets"
            } else {
                null
            }
            withContext(Dispatchers.Main) {
                _uiState.update {
                    if (msg != null) it.copy(successMessage = msg)
                    else it.copy(errorMessage = "Gagal menerapkan preset sistem \"$label\"")
                }
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
            // Superseded by newer action
        } catch (e: Exception) {
            Log.e("LynxViewModel", "applyUnifiedSystemPreset failed: ${e.message}")
        }
    }
}

