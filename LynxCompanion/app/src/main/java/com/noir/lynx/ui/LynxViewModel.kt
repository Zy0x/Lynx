package com.noir.lynx.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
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
import com.noir.lynx.profiles.ProfileDomain
import com.noir.lynx.safety.ProtectedTaskManager
import com.noir.lynx.service.LynxAppAutomationService
import com.noir.lynx.sync.StateFileObserver
import android.util.Log
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.supervisorScope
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
@Stable
class LynxViewModel : ViewModel() {

    internal val _uiState = MutableStateFlow(LynxUiState())
    val uiState: StateFlow<LynxUiState> = _uiState.asStateFlow()
    internal val _batteryInformationUiState = MutableStateFlow(BatteryInformationUiState())
    val batteryInformationUiState: StateFlow<BatteryInformationUiState> = _batteryInformationUiState.asStateFlow()

    private var fileObserver: StateFileObserver? = null
    private var observedConfigPath: String? = null
    private var initJob: Job? = null
    private var periodicSyncJob: Job? = null
    internal var telemetryPollingJob: Job? = null
    internal var speedtestJob: Job? = null
    private var observersStarted: Boolean = false
    private var hudPrefListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null
    @Volatile private var lastRootRetryMs: Long = 0L

    init {
        restorePersistedAccent()
        restoreCachedHardwareLabels()
        initializeApp()
    }

    private fun restoreCachedHardwareLabels() {
        val ctx = runCatching { LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance }.getOrNull() ?: return
        val cache = runCatching {
            ctx.getSharedPreferences("lynx_hw_cache", Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        val cachedModel = cache.getString("gpu_model", null)?.trim().orEmpty()
        val cachedVendor = cache.getString("gpu_vendor", null)?.trim().orEmpty()
        if (cachedModel.isNotBlank() && !cachedModel.equals("Generic GPU", ignoreCase = true)) {
            _uiState.update { state ->
                state.copy(
                    graphicsCapabilities = state.graphicsCapabilities.copy(
                        gpuVendor = cachedVendor.ifBlank { state.graphicsCapabilities.gpuVendor },
                        gpuModel = cachedModel,
                        groundTruthGpu = state.graphicsCapabilities.groundTruthGpu.ifBlank { cachedModel }
                    )
                )
            }
        }
    }

    private fun persistCachedGpuModel(vendor: String, model: String) {
        if (model.isBlank() || model.equals("Generic GPU", ignoreCase = true)) return
        val ctx = runCatching { LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance }.getOrNull() ?: return
        runCatching {
            ctx.getSharedPreferences("lynx_hw_cache", Context.MODE_PRIVATE).edit().apply {
                putString("gpu_model", model)
                if (vendor.isNotBlank() && !vendor.equals("Unknown", ignoreCase = true)) {
                    putString("gpu_vendor", vendor)
                }
            }.apply()
        }
    }

    private fun restorePersistedAccent() {
        val ctx = runCatching { LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance }.getOrNull() ?: return
        val prefs = runCatching {
            ctx.getSharedPreferences("lynx_app_preferences", Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        val savedAccent = prefs.getString("selected_accent", null)
        val savedMode = prefs.getString("theme_mode", "system")?.lowercase()?.takeIf {
            it in setOf("system", "light", "dark")
        } ?: "system"
        val savedIconStyle = prefs.getString("icon_style", "neutral")?.lowercase()?.takeIf {
            it in setOf("neutral", "tonal")
        } ?: "neutral"
        val savedSeed = prefs.getString("custom_seed_hex", "#0061A4")
            ?.let { com.noir.lynx.designsystem.theme.normalizeSeedHex(it) }
            ?: "#0061A4"
        val resolvedAccent = if (!savedAccent.isNullOrBlank()) {
            com.noir.lynx.designsystem.theme.normalizePaletteKey(savedAccent)
        } else {
            "baseline-purple"
        }
        _uiState.update {
            it.copy(
                selectedAccent = resolvedAccent,
                themeMode = savedMode,
                iconStyle = savedIconStyle,
                customSeedHex = savedSeed
            )
        }
    }

    // ----------------------------------------------------------------
    //  Initialization
    // ----------------------------------------------------------------

    private suspend inline fun <T> safeInitStep(fallback: T, crossinline block: suspend () -> T): T {
        return try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("LynxViewModel", "Non-fatal Stage 1 step failure: ${t.message}")
            fallback
        }
    }

    private fun ensureRootObserversStarted() {
        // Start background observers once (single-flight guard prevents duplicate collector/polling jobs)
        startFileObserver()
        if (!observersStarted) {
            observersStarted = true
            startProfileSyncReceiver()
            startHudPrefListener()
            viewModelScope.launch {
                com.noir.lynx.core.sync.LynxProfileSyncBus.profileEvents.collect { (profile, _) ->
                    syncProfileFromExternal(profile)
                }
            }
            viewModelScope.launch {
                com.noir.lynx.service.LynxFloatingHudService.isRunningFlow.collect { running ->
                    _uiState.update { it.copy(isGameHudActive = running) }
                }
            }
        }
        startPeriodicSync()
        startTelemetryPolling()
    }

    private fun initializeApp(force: Boolean = false) {
        if (!force && initJob?.isActive == true) return
        initJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoading = true, thermalZones = LynxRepository.getLastKnownThermalZones().ifEmpty { it.thermalZones }) }

            val rootAvailable = LynxRepository.isRootAvailable() || com.noir.lynx.BuildConfig.DEBUG
            val moduleInstalled = if (rootAvailable) LynxRepository.isModuleInstalled() else false

            if (rootAvailable) {
                try {
                    // Fast Frame-1 GPU identity probe (parallels Stage 1 without waiting on Stage 2)
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching {
                            val (fastVendor, fastModel) = com.noir.lynx.hardware.GpuCapabilityDetector.detectFastGpuModel()
                            if (fastModel.isNotBlank()) {
                                persistCachedGpuModel(fastVendor, fastModel)
                                _uiState.update { state ->
                                    val cur = state.graphicsCapabilities
                                    val resolvedVendor = fastVendor.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
                                        ?: cur.gpuVendor
                                    state.copy(
                                        graphicsCapabilities = cur.copy(
                                            gpuVendor = resolvedVendor,
                                            gpuModel = if (cur.gpuModel.isBlank() || cur.gpuModel.equals("Generic GPU", ignoreCase = true)) fastModel else cur.gpuModel,
                                            groundTruthGpu = cur.groundTruthGpu.ifBlank { fastModel }
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Phase 1A (Critical Monitor Fast-Lane): fetch telemetry, state, and /proc/stat first
                    // without contending against daemon verification or heavy subsystem probes on libsu's single shell.
                    // Each lane writes directly to _uiState on completion so slow jobs NEVER discard fast results.
                    val statJob = viewModelScope.launch(Dispatchers.IO) {
                        val statLoads = safeInitStep(0 to emptyMap<Int, Int>()) { LynxRepository.readCpuStatLoads() }
                        _uiState.update { cur ->
                            cur.copy(
                                totalCpuLoadPercent = statLoads.first,
                                cpuLoadHistory = if (cur.cpuLoadHistory.isEmpty()) listOf(statLoads.first) else cur.cpuLoadHistory
                            )
                        }
                    }
                    val stateJob = viewModelScope.launch(Dispatchers.IO) {
                        val state = safeInitStep(LynxState()) { LynxRepository.readState() }
                        _uiState.update { cur ->
                            cur.copy(
                                isRootAvailable = true,
                                isModuleInstalled = moduleInstalled,
                                state = state,
                                cpuComprehensiveProfile = resolveCpuProfileForState(state, cur.kernelProfileCatalog),
                                isCpuModified = state.profileOverrides.containsKey(ProfileDomain.CPU),
                                lastSyncedAt = System.currentTimeMillis()
                            )
                        }
                    }
                    val telJob = viewModelScope.launch(Dispatchers.IO) {
                        val tel = safeInitStep<TelemetryData?>(null) { LynxRepository.readTelemetry() }
                        if (tel != null) {
                            _uiState.update { cur ->
                                val mappedCores = if (tel.cpu.isNotEmpty()) {
                                    LynxRepository.mapTelemetryToCpuCores(
                                        tel = tel,
                                        currentClusters = cur.clusters,
                                        existingCores = cur.cpuCores,
                                        perCoreLoads = LynxRepository.latestPerCoreLoads
                                    )
                                } else cur.cpuCores
                                val mappedBatt = LynxRepository.mapTelemetryToBatteryDetails(tel, cur.batteryDetails)
                                val mappedGpu = LynxRepository.mapTelemetryToGpuInfo(tel, cur.gpuInfo)
                                val mappedTherm = tel.thermalZones.filter { it.tempC in 10f..120f }.ifEmpty { cur.thermalZones }
                                cur.copy(
                                    isLoading = false,
                                    isRootAvailable = true,
                                    isModuleInstalled = moduleInstalled,
                                    telemetry = tel,
                                    cpuCores = mappedCores,
                                    batteryDetails = mappedBatt,
                                    gpuInfo = mappedGpu,
                                    thermalZones = mappedTherm,
                                    socTopology = if (mappedCores.isNotEmpty()) LynxRepository.getSocTopology(cur.clusters, mappedCores.size.coerceAtLeast(8)) else cur.socTopology,
                                    lastSyncedAt = System.currentTimeMillis()
                                )
                            }
                        }
                    }

                    // Release LoadingScreen as soon as Phase 1A completes or after 1200ms (zero result discard!).
                    withTimeoutOrNull(1200L) {
                        statJob.join()
                        telJob.join()
                        stateJob.join()
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRootAvailable = true,
                            isModuleInstalled = moduleInstalled,
                            isAppRulesLoading = true,
                            lastSyncedAt = System.currentTimeMillis()
                        )
                    }
                    ensureRootObserversStarted()

                    // Daemon verification & KGSL permissions run after Phase 1A releases the root shell
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            LynxRepository.ensureDaemonRunning()
                            LynxRepository.ensureKgslPermissions()
                        } catch (_: Exception) {}
                    }

                    // Phase 1B (Monitor Detail Hydration): independent concurrent updates, never all-or-nothing
                    viewModelScope.launch(Dispatchers.IO) {
                        supervisorScope {
                            launch {
                                val clusters = safeInitStep(emptyList()) { LynxRepository.readClusters() }
                                if (clusters.isNotEmpty()) {
                                    _uiState.update { cur ->
                                        cur.copy(
                                            clusters = clusters,
                                            socTopology = LynxRepository.getSocTopology(clusters, cur.cpuCores.size.coerceAtLeast(8))
                                        )
                                    }
                                }
                            }
                            launch {
                                val cpuCores = safeInitStep(emptyList()) { LynxRepository.readCpuCores() }
                                if (cpuCores.isNotEmpty()) {
                                    _uiState.update { cur ->
                                        cur.copy(
                                            cpuCores = cpuCores,
                                            socTopology = LynxRepository.getSocTopology(cur.clusters, cpuCores.size.coerceAtLeast(8))
                                        )
                                    }
                                }
                            }
                            launch {
                                val gpuInfo = safeInitStep(GpuInfo()) { LynxRepository.readGpuInfo() }
                                _uiState.update { cur ->
                                    val merged = gpuInfo.copy(
                                        curFreqMhz = if (gpuInfo.curFreqMhz > 0) gpuInfo.curFreqMhz else cur.gpuInfo.curFreqMhz,
                                        gpuLoadPercent = if (gpuInfo.gpuLoadPercent > 0) gpuInfo.gpuLoadPercent else cur.gpuInfo.gpuLoadPercent,
                                        gpuTempC = if (gpuInfo.gpuTempC > 0f) gpuInfo.gpuTempC else cur.gpuInfo.gpuTempC,
                                        gpuLoadHistory = gpuInfo.gpuLoadHistory.ifEmpty { cur.gpuInfo.gpuLoadHistory }
                                    )
                                    cur.copy(gpuInfo = merged)
                                }
                            }
                            launch {
                                val batteryDetails = safeInitStep<BatteryDetails?>(null) { LynxRepository.readBatteryDetails() }
                                if (batteryDetails != null) {
                                    _uiState.update { cur ->
                                        val existingSamples = cur.batteryDetails?.currentHistorySamples.orEmpty()
                                        cur.copy(
                                            batteryDetails = batteryDetails.copy(
                                                currentHistorySamples = batteryDetails.currentHistorySamples.ifEmpty { existingSamples }
                                            )
                                        )
                                    }
                                }
                            }
                            launch {
                                val thermalZones = safeInitStep(emptyList()) { LynxRepository.readThermalZones() }
                                if (thermalZones.isNotEmpty()) {
                                    _uiState.update { cur -> cur.copy(thermalZones = thermalZones) }
                                }
                            }
                            launch {
                                val nativeStatus = safeInitStep<NativeEngineStatus?>(null) { LynxRepository.readNativeStatus() }
                                if (nativeStatus != null) {
                                    _uiState.update { cur -> cur.copy(nativeStatus = nativeStatus) }
                                }
                            }
                            launch {
                                val socPlatformName = safeInitStep("Unknown") { LynxRepository.getSocPlatformName() }
                                if (socPlatformName != "Unknown" && socPlatformName.isNotBlank()) {
                                    _uiState.update { cur -> cur.copy(socPlatformName = socPlatformName) }
                                }
                            }
                            launch {
                                val kernelProfiles = safeInitStep(com.noir.lynx.profiles.KernelProfileCatalog()) { LynxRepository.readKernelProfileCatalog() }
                                _uiState.update { cur ->
                                    cur.copy(
                                        kernelProfileCatalog = kernelProfiles,
                                        cpuComprehensiveProfile = resolveCpuProfileForState(cur.state, kernelProfiles)
                                    )
                                }
                            }
                        }
                    }

                    // Phase 1C (Deferred Heavy Metadata): never delays Dashboard Monitor or libsu startup lane
                    viewModelScope.launch(Dispatchers.IO) {
                        supervisorScope {
                            launch {
                                val chargingCaps = safeInitStep<com.noir.lynx.hardware.ChargingCapabilities?>(null) {
                                    com.noir.lynx.hardware.ChargingCapabilityDetector.detect()
                                }
                                if (chargingCaps != null) {
                                    _uiState.update { cur -> cur.copy(chargingCapabilities = chargingCaps) }
                                }
                            }
                            launch {
                                val cachedTunables = safeInitStep(emptyList()) { LynxRepository.loadCachedDeepTunables() }
                                if (cachedTunables.isNotEmpty()) {
                                    _uiState.update { cur -> cur.copy(deepTunables = cachedTunables) }
                                }
                            }
                        }
                    }

                    // Concurrently load app automation profile rules immediately (<30ms, zero lag)
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val appRules = LynxRepository.readAppProfileRules()
                            val sorted = appRules.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { r -> r.appName.ifBlank { r.packageName } })
                            _uiState.update {
                                it.copy(
                                    appProfileRules = sorted,
                                    isAppRulesLoading = false
                                )
                            }
                        } catch (_: Exception) {
                            _uiState.update { it.copy(isAppRulesLoading = false) }
                        }
                    }

                    // Stage 2: Staged background hydration of secondary subsystem metadata (Zero-Jank Dispatchers.IO)
                    // Run Memory/Storage, Network, Audio, Thermal, CPU & GPU pre-hydration concurrently without 1000ms sleeps
                    viewModelScope.launch(Dispatchers.IO) {
                        supervisorScope {
                            launch { fetchMemorySubsystemSnapshot(forceRefresh = false) }
                            launch { refreshNetworkEngineAll(runPing = false) }
                            launch { refreshAudioSubsystem() }
                            launch { refreshThermalCapabilities() }
                            launch { refreshAdbConfig() }
                        }
                    }
                    viewModelScope.launch(Dispatchers.IO) {
                        // Startup hydration is observational; profile changes require a user action.
                        val appContext = LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance
                        val isAutoRunning = LynxRepository.isAppAutomationRunning()
                        if (isAutoRunning && !com.noir.lynx.service.LynxAppAutomationService.isRunning) {
                            try {
                                LynxRepository.startAppAutomation(appContext)
                            } catch (_: Exception) {}
                        }
                        val isHudRunning = com.noir.lynx.service.LynxFloatingHudService.isRunning
                        val hudPrefs = appContext.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
                        if (hudPrefs.getBoolean("hud_user_enabled", false) && !isHudRunning) {
                            try {
                                toggleGameHud(appContext, true)
                            } catch (_: Exception) {}
                        }

                        delay(60L)
                        CpuPolicyManager.initialize(appContext)
                        val recoveryInfo = RecoveryManager.getRecoveryInfo(appContext)
                        val protectedTasks = ProtectedTaskManager.getDefaultProtectedTasks()
                        val cpusetBackend = CpuSetBackendFactory.detect()
                        val schedBackend = SchedulerBackendFactory.detect()
                        val clusterIdle = CpuIdleDetector.detectClusterIdle(_uiState.value.cpuCores.size.coerceAtLeast(8))
                        val schedInfo = LynxRepository.readSchedulerInfo()
                        val cpuSets = LynxRepository.readCpuSetsInfo()
                        val cpuIdle = LynxRepository.readCpuIdleInfo()

                        _uiState.update {
                            it.copy(
                                isGameHudActive = isHudRunning,
                                isAppAutomationActive = isAutoRunning,
                                schedulerInfo = schedInfo,
                                cpuSets = cpuSets,
                                cpuIdle = cpuIdle,
                                isCpusetSupported = cpusetBackend.isSupported(),
                                schedulerBackendType = schedBackend.displayName,
                                clusterIdleInfo = clusterIdle,
                                recoveryInfo = recoveryInfo,
                                protectedTasks = protectedTasks,
                                isCpuHydrated = true,
                                isCpuMasterOverride = CpuPolicyManager.isMasterOverride,
                                activeCpuControlProfile = CpuPolicyManager.activeProfile,
                            )
                        }

                        delay(60L)
                        val graphicsCaps = LynxRepository.readGraphicsCapabilities()
                        if (graphicsCaps.gpuModel.isNotBlank() && !graphicsCaps.gpuModel.equals("Generic GPU", ignoreCase = true)) {
                            persistCachedGpuModel(graphicsCaps.gpuVendor, graphicsCaps.gpuModel)
                        }
                        val graphicsHwui = LynxRepository.readGraphicsHwuiInfo()
                        val displayCal = LynxRepository.readDisplayCalibration()
                        LynxGpuSiliconRepository.refreshSiliconInfo()
                        val gpuSiliconInfo = LynxGpuSiliconRepository.siliconState.value
                        val displayPipe = LynxRepository.readDisplayPipeline()
                        val refreshRate = LynxRepository.readDisplayRefreshRate()
                        val supportedRates = LynxRepository.readSupportedRefreshRates()
                        val forcedFps = LynxRepository.readForcedFpsUnlocker()
                        val perAppGfxRules = LynxRepository.readPerAppGraphicsRules(appContext)
                        val savedSessions = LynxRepository.listLabSessions(appContext)

                        _uiState.update {
                            val resolvedGraphicsCaps = if (
                                graphicsCaps.gpuModel.isBlank() ||
                                graphicsCaps.gpuModel.equals("Generic GPU", ignoreCase = true)
                            ) {
                                val existing = it.graphicsCapabilities
                                if (existing.gpuModel.isNotBlank() && !existing.gpuModel.equals("Generic GPU", ignoreCase = true)) {
                                    graphicsCaps.copy(
                                        gpuVendor = graphicsCaps.gpuVendor.takeIf { v -> v.isNotBlank() && !v.equals("Unknown", ignoreCase = true) }
                                            ?: existing.gpuVendor,
                                        gpuModel = existing.gpuModel,
                                        groundTruthGpu = graphicsCaps.groundTruthGpu.ifBlank { existing.groundTruthGpu }
                                    )
                                } else {
                                    graphicsCaps
                                }
                            } else {
                                graphicsCaps
                            }
                            it.copy(
                                graphicsCapabilities = resolvedGraphicsCaps,
                                graphicsHwui = graphicsHwui,
                                displayCalibration = displayCal,
                                gpuSilicon = gpuSiliconInfo,
                                displayPipeline = displayPipe,
                                displayRefreshRate = refreshRate,
                                supportedRefreshRates = supportedRates,
                                forcedFpsUnlockerHz = forcedFps,
                                perAppGraphicsRules = perAppGfxRules,
                                savedLabSessions = savedSessions,
                                isGpuHydrated = true
                            )
                        }

                        delay(60L)
                        val selinux = LynxRepository.readSelinuxMode()
                        val printkSilent = LynxRepository.readPrintkSilent()
                        val dirtyRatio = LynxRepository.readDirtyRatio()
                        val vfsPressure = LynxRepository.readVfsCachePressure()
                        val capReport = LynxRepository.scanKernelCapabilities()
                        val adbConfig = LynxRepository.readAdbKeepAliveConfig()
                        val adbStatusJson = LynxRepository.getAdbStatus()
                        val isAdbListening = adbStatusJson.contains("\"is_listening\":true")
                        val panicDetails = com.noir.lynx.feature.system.data.LogDiagnosticsRepository.readKernelPanicDetails()
                        val devOpts = com.noir.lynx.data.LynxDevOptsRepository.readStatus()

                        _uiState.update {
                            it.copy(
                                isSystemHydrated = true,
                                selinuxMode = selinux,
                                isPrintkSilent = printkSilent,
                                dirtyRatio = dirtyRatio,
                                vfsCachePressure = vfsPressure,
                                capabilityReport = capReport,
                                adbKeepAliveEnabled = adbConfig.first,
                                isAdbListening = isAdbListening,
                                adbPort = adbConfig.second,
                                adbPortInput = adbConfig.second.toString(),
                                diagnosticHubState = it.diagnosticHubState.copy(
                                    kernelPanic = panicDetails,
                                    hasUnreadCrashAlert = panicDetails.isAbnormalReboot
                                ),
                                adbStatus = adbStatusJson,
                                devOptsState = devOpts,
                                animationScale = devOpts.animatorDurationScale,
                                disableWindowBlurs = devOpts.disableWindowBlurs,
                                disablePhantomProcesses = devOpts.disablePhantomProcs,
                            )
                        }

                        if (adbConfig.first && !isAdbListening) {
                            LynxRepository.setAdbKeepAlive(true, adbConfig.second)
                            val healedStatus = LynxRepository.getAdbStatus()
                            _uiState.update {
                                it.copy(
                                    isAdbListening = healedStatus.contains("\"is_listening\":true"),
                                    adbStatus = healedStatus
                                )
                            }
                        }
                    }

                    // Deep hardware tunables are pre-loaded from cache (<1ms).
                    // On-demand discovery is triggered only when user enters the SoC Tuner tab.

                // Asynchronously pre-cache installed apps in background without blocking startup (<25ms with persistent cache)
                viewModelScope.launch(Dispatchers.IO) {
                    delay(200L)
                    refreshInstalledApps()
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e("LynxViewModel", "Detailed initialization error: ${e.message}", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRootAvailable = true,
                        isModuleInstalled = moduleInstalled,
                        errorMessage = "Perhatian: Inisialisasi parsial (${e.message ?: "subsystem error"})"
                    )
                }
                ensureRootObserversStarted()
            }
        } else {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRootAvailable = false,
                        isModuleInstalled = false,
                        errorMessage = "Akses Root tidak tersedia. Pastikan Magisk, KernelSU, atau APatch terpasang untuk mengontrol parameter kernel."
                    )
                }
            }
        }
    }

    // ----------------------------------------------------------------
    //  Real-Time 2-Way Sync via inotify & High-Frequency Telemetry
    // ----------------------------------------------------------------

    internal var isForeground = true
    private var cpuMonitorStreamJob: Job? = null

    fun startCpuMonitorStream() {
        if (cpuMonitorStreamJob?.isActive == true) return
        val cached = LynxRepository.getCachedTopProcesses()
        if (cached.isNotEmpty() && _uiState.value.topCpuProcesses.isEmpty()) {
            _uiState.update { it.copy(topCpuProcesses = cached) }
        }
        // Background one-shot process fetch for immediate Live Monitor display (<70ms)
        viewModelScope.launch(Dispatchers.IO) {
            val procs = LynxRepository.readTopCpuProcesses()
            if (procs.isNotEmpty()) {
                _uiState.update { it.copy(topCpuProcesses = procs) }
            }
        }
        cpuMonitorStreamJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                LynxRepository.streamCpuMonitor().collect { snapshot ->
                    _uiState.update { current ->
                        val newHistory = if (current.cpuLoadHistory.isEmpty()) {
                            List(15) { snapshot.totalCpuLoadPercent }
                        } else {
                            (current.cpuLoadHistory + snapshot.totalCpuLoadPercent).takeLast(30)
                        }
                        val updatedCores = if (snapshot.perCoreLoads.isNotEmpty()) {
                            current.cpuCores.map { core ->
                                val l = snapshot.perCoreLoads[core.coreId]
                                if (l != null && core.isOnline) {
                                    core.copy(loadPercent = l.coerceIn(0, 100))
                                } else core
                            }
                        } else current.cpuCores

                        current.copy(
                            totalCpuLoadPercent = snapshot.totalCpuLoadPercent,
                            cpuLoadHistory = newHistory,
                            topCpuProcesses = snapshot.topProcesses.ifEmpty { current.topCpuProcesses },
                            cpuCores = updatedCores
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d("LynxCPU", "cpuMonitorStream ended: ${e.message}")
            }
        }
    }

    fun stopCpuMonitorStream() {
        cpuMonitorStreamJob?.cancel()
        cpuMonitorStreamJob = null
    }

    fun retryRootCheck() {
        if (initJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (now - lastRootRetryMs < 3000L) return
        lastRootRetryMs = now
        viewModelScope.launch(Dispatchers.IO) {
            if (!LynxRepository.isRootVerifiedFast()) {
                LynxRepository.forceResetRoot()
            }
            initializeApp(force = true)
        }
    }

    fun setAppForeground(foreground: Boolean) {
        isForeground = foreground
        if (foreground) {
            if (!_uiState.value.isRootAvailable) {
                if (initJob?.isActive == true) return
                val now = System.currentTimeMillis()
                if (now - lastRootRetryMs < 3000L) return
                lastRootRetryMs = now
                viewModelScope.launch(Dispatchers.IO) {
                    val rootNow = LynxRepository.isRootAvailable()
                    if (rootNow) {
                        initializeApp()
                    }
                }
                return
            }
            refreshState()
            refreshClusters()
            if (_uiState.value.adbKeepAliveEnabled) {
                refreshAdbConfig()
            }
            if (_uiState.value.currentTab == 1 && _uiState.value.selectedCpuTab == 2) {
                startCpuMonitorStream()
            }
        } else {
            stopCpuMonitorStream()
        }
    }

    // ----------------------------------------------------------------
    //  Mutation Intent Guard: Prevents background polling overwrite glitches
    // ----------------------------------------------------------------
    internal data class ClusterIntent(
        val minFreq: Long? = null,
        val maxFreq: Long? = null,
        val gov: String? = null,
        val isLocked: Boolean? = null,
        val timestamp: Long = System.currentTimeMillis()
    )

    internal val activeClusterIntents = java.util.concurrent.ConcurrentHashMap<Int, ClusterIntent>()
    internal val activeCoreIntents = java.util.concurrent.ConcurrentHashMap<Int, Pair<Boolean, Long>>() // coreId -> (isOnline, timestamp)

    internal data class GpuIntent(
        val adrenoBoost: Int? = null,
        val gedBoost: Int? = null,
        val minMhz: Int? = null,
        val maxMhz: Int? = null,
        val isLocked: Boolean? = null,
        val timestamp: Long = System.currentTimeMillis()
    )
    @Volatile internal var activeGpuIntent: GpuIntent? = null

    @Volatile internal var activeRefreshRateIntent: Pair<Int, Long>? = null // (hz, timestamp)

    internal val activeIoSchedulerIntents = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>() // dev -> (scheduler, timestamp)
    internal val activeReadAheadIntents = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Long>>() // dev -> (kb, timestamp)

    internal data class SchedulerIntent(
        val uclampMin: Int? = null,
        val topAppSchedtuneBoost: Int? = null,
        val schedtunePreferIdle: Boolean? = null,
        val architectureMode: String? = null,
        val ppmPwrThrottlingEnabled: Boolean? = null,
        val ppmThermalThrottlingEnabled: Boolean? = null,
        val ppmSysBoostEnabled: Boolean? = null,
        val ppmDlptBypassEnabled: Boolean? = null,
        val qcomTouchboostEnabled: Boolean? = null,
        val universalTouchBoostEnabled: Boolean? = null,
        val antiThrottlingGuardEnabled: Boolean? = null,
        val workqueuePowerEfficient: Boolean? = null,
        val mtkCciPerfMode: Boolean? = null,
        val mtkCpuPowerMode: Int? = null,
        val qcomDevfreqBusBoostEnabled: Boolean? = null,
        val timestamp: Long = System.currentTimeMillis()
    )
    @Volatile internal var activeSchedulerIntent: SchedulerIntent? = null

    internal data class CpuIdleIntent(
        val disabledStates: Map<Int, Boolean>? = null,
        val coreParkingMode: String? = null,
        val activePreset: String? = null,
        val timestamp: Long = System.currentTimeMillis()
    )
    @Volatile internal var activeCpuIdleIntent: CpuIdleIntent? = null

    internal data class CpuSetIntent(
        val topAppCpus: String? = null,
        val foregroundCpus: String? = null,
        val backgroundCpus: String? = null,
        val systemBackgroundCpus: String? = null,
        val restrictedCpus: String? = null,
        val timestamp: Long = System.currentTimeMillis()
    )
    @Volatile internal var activeCpuSetIntent: CpuSetIntent? = null

    internal val activeSettingIntents = java.util.concurrent.ConcurrentHashMap<String, Pair<Any, Long>>()

    fun recordSettingIntent(key: String, value: Any) {
        activeSettingIntents[key] = Pair(value, System.currentTimeMillis())
        lastStateMutationTime = System.currentTimeMillis()
    }

    internal fun mergeStateWithActiveIntents(rawState: LynxState): LynxState {
        val now = System.currentTimeMillis()
        val ttl = 4500L
        activeSettingIntents.entries.removeIf { now - it.value.second >= ttl }
        if (activeSettingIntents.isEmpty()) return rawState

        fun boolOf(key: String, def: Boolean): Boolean {
            val entry = activeSettingIntents[key] ?: return def
            return when (val v = entry.first) {
                is Boolean -> v
                is String -> v.equals("true", ignoreCase = true)
                else -> def
            }
        }

        fun intOf(key: String, def: Int): Int {
            val entry = activeSettingIntents[key] ?: return def
            return when (val v = entry.first) {
                is Number -> v.toInt()
                is String -> v.toIntOrNull() ?: def
                else -> def
            }
        }

        fun strOf(key: String, def: String): String {
            val entry = activeSettingIntents[key] ?: return def
            return entry.first.toString()
        }

        return rawState.copy(
            activeProfile = strOf("active_profile", rawState.activeProfile),
            charging = rawState.charging.copy(
                chargingMode = strOf("charging.charging_mode", rawState.charging.chargingMode),
                bypassEnabled = boolOf("charging.bypass_enabled", rawState.charging.bypassEnabled),
                extremeChargingEnabled = boolOf("charging.extreme_charging_enabled", rawState.charging.extremeChargingEnabled),
                limitCurrentMa = intOf("charging.limit_current_ma", rawState.charging.limitCurrentMa),
                customLimitCurrentMa = intOf("charging.custom_limit_current_ma", rawState.charging.customLimitCurrentMa),
                tempCutoffC = intOf("charging.temp_cutoff_c", rawState.charging.tempCutoffC),
                autoCutEnabled = boolOf("charging.auto_cut_enabled", rawState.charging.autoCutEnabled),
                maxBatteryPercent = intOf("charging.max_battery_percent", rawState.charging.maxBatteryPercent),
                highCurrentTargetPercent = intOf("charging.high_current_target_percent", rawState.charging.highCurrentTargetPercent),
                emergencyTempGuardEnabled = boolOf("charging.emergency_temp_guard_enabled", rawState.charging.emergencyTempGuardEnabled),
                thermalLockoutBypassEnabled = boolOf("charging.thermal_lockout_bypass_enabled", rawState.charging.thermalLockoutBypassEnabled),
                smartTaperingEnabled = boolOf("charging.smart_tapering_enabled", rawState.charging.smartTaperingEnabled),
                isUnconstrainedMaxHw = boolOf("charging.is_unconstrained_max_hw", rawState.charging.isUnconstrainedMaxHw),
                nightSleepGuardEnabled = boolOf("charging.night_sleep_guard_enabled", rawState.charging.nightSleepGuardEnabled),
                dualCellMultiplier = intOf("charging.dual_cell_multiplier", rawState.charging.dualCellMultiplier),
                gameAutoBypassEnabled = boolOf("charging.game_auto_bypass_enabled", rawState.charging.gameAutoBypassEnabled),
                gameAutoLimitEnabled = boolOf("charging.game_auto_limit_enabled", rawState.charging.gameAutoLimitEnabled),
                gameLimitCurrentMa = intOf("charging.game_limit_current_ma", rawState.charging.gameLimitCurrentMa),
            ),
            network = rawState.network.copy(
                wifiPingStabilizer = boolOf("network.wifi_ping_stabilizer", rawState.network.wifiPingStabilizer),
                tcpCongestion = strOf("network.tcp_congestion", rawState.network.tcpCongestion),
                fqCodelEnabled = boolOf("network.fq_codel_enabled", rawState.network.fqCodelEnabled),
                wifiPowerSaveInGame = boolOf("network.wifi_power_save_in_game", rawState.network.wifiPowerSaveInGame),
                tcpBuffers16m = boolOf("network.tcp_buffers_16m", rawState.network.tcpBuffers16m),
                tcpFastOpen = boolOf("network.tcp_fast_open", rawState.network.tcpFastOpen),
                antiJitterScan = boolOf("network.anti_jitter_scan", rawState.network.antiJitterScan),
                mtkHardwareAggregation = boolOf("network.mtk_hardware_aggregation", rawState.network.mtkHardwareAggregation),
                privateDnsMode = strOf("network.private_dns_mode", rawState.network.privateDnsMode),
                privateDnsSpecifier = strOf("network.private_dns_specifier", rawState.network.privateDnsSpecifier),
                wifiGameAutoTrigger = boolOf("network.wifi_game_auto_trigger", rawState.network.wifiGameAutoTrigger),
                activePreset = strOf("network.active_preset", rawState.network.activePreset),
                qdisc = strOf("network.qdisc", rawState.network.qdisc),
                ipv6Disabled = boolOf("network.ipv6_disabled", rawState.network.ipv6Disabled),
                cellularHotStandby = boolOf("network.cellular_hot_standby", rawState.network.cellularHotStandby),
            ),
            displayTouch = rawState.displayTouch.copy(
                touchboost = boolOf("display_touch.touchboost", rawState.displayTouch.touchboost),
                refreshRateLock = intOf("display_touch.refresh_rate_lock", rawState.displayTouch.refreshRateLock),
                surfaceFlingerOffsetNs = intOf("display_touch.surface_flinger_offset_ns", rawState.displayTouch.surfaceFlingerOffsetNs),
                skiaVulkanEnabled = boolOf("display_touch.skia_vulkan_enabled", rawState.displayTouch.skiaVulkanEnabled),
            ),
            thermal = rawState.thermal.copy(
                mode = strOf("thermal.mode", rawState.thermal.mode),
                fullBypass = boolOf("thermal.full_bypass", rawState.thermal.fullBypass),
                customTempLimitC = intOf("thermal.custom_temp_limit_c", rawState.thermal.customTempLimitC),
                tripPointOverrideC = intOf("thermal.trip_point_override_c", rawState.thermal.tripPointOverrideC),
                hardwareSafetyDominant = boolOf("thermal.hardware_safety_dominant", rawState.thermal.hardwareSafetyDominant),
                antiDimming = boolOf("thermal.anti_dimming", rawState.thermal.antiDimming),
            ),
            audio = rawState.audio.copy(
                lowLatencyMmap = boolOf("audio.low_latency_mmap", rawState.audio.lowLatencyMmap),
                fastTrackEnabled = boolOf("audio.fast_track_enabled", rawState.audio.fastTrackEnabled),
                btCrackleGuard = boolOf("audio.bt_crackle_guard", rawState.audio.btCrackleGuard),
                deepBufferBypass = boolOf("audio.deep_buffer_bypass", rawState.audio.deepBufferBypass),
                directDacOffload = boolOf("audio.direct_dac_offload", rawState.audio.directDacOffload),
            ),
            oemNeutralizer = rawState.oemNeutralizer.copy(
                joyoseNeutralize = boolOf("oem_neutralizer.joyose_neutralize", rawState.oemNeutralizer.joyoseNeutralize),
                gosNeutralize = boolOf("oem_neutralizer.gos_neutralize", rawState.oemNeutralizer.gosNeutralize),
            ),
            memory = rawState.memory.copy(
                zramSizeMb = intOf("memory.zram_size_mb", rawState.memory.zramSizeMb),
                swappiness = intOf("memory.swappiness", rawState.memory.swappiness),
                mglruEnabled = boolOf("memory.mglru_enabled", rawState.memory.mglruEnabled),
                compAlgorithm = strOf("memory.comp_algorithm", rawState.memory.compAlgorithm),
            )
        )
    }

    @Volatile internal var lastStateMutationTime = 0L
    internal var cpuProfileJob: Job? = null
    internal var gpuProfileJob: Job? = null
    internal var profileOverrideSaveJob: Job? = null

    fun recordStateMutation(domain: ProfileDomain? = null, overrideProfile: String = com.noir.lynx.profiles.KernelProfileSelection.CUSTOM_OVERRIDE) {
        lastStateMutationTime = System.currentTimeMillis()
        if (domain != null) recordProfileOverride(domain, overrideProfile)
    }

    internal fun mergeClustersWithActiveIntents(rawClusters: List<CpuClusterInfo>): List<CpuClusterInfo> {
        val now = System.currentTimeMillis()
        return rawClusters.map { c ->
            val intent = activeClusterIntents[c.id]
            if (intent != null && (now - intent.timestamp) < 3500L) {
                c.copy(
                    curMin = intent.minFreq ?: c.curMin,
                    curMax = intent.maxFreq ?: c.curMax,
                    curGov = intent.gov ?: c.curGov,
                    isLocked = intent.isLocked ?: c.isLocked
                )
            } else {
                if (intent != null && (now - intent.timestamp) >= 3500L) {
                    activeClusterIntents.remove(c.id)
                }
                c
            }
        }
    }

    internal fun mergeCoresWithActiveIntents(rawCores: List<CpuCoreInfo>): List<CpuCoreInfo> {
        val now = System.currentTimeMillis()
        return rawCores.map { core ->
            val intent = activeCoreIntents[core.coreId]
            if (intent != null && (now - intent.second) < 3500L) {
                core.copy(isOnline = intent.first)
            } else {
                if (intent != null && (now - intent.second) >= 3500L) {
                    activeCoreIntents.remove(core.coreId)
                }
                core
            }
        }
    }

    internal fun mergeGpuInfoWithIntent(rawGpu: GpuInfo): GpuInfo {
        val intent = activeGpuIntent ?: return rawGpu
        val now = System.currentTimeMillis()
        return if (now - intent.timestamp < 3500L) {
            val effMin = intent.minMhz ?: rawGpu.minFreqMhz
            val effMax = intent.maxMhz ?: rawGpu.maxFreqMhz
            val effLocked = intent.isLocked ?: (effMin > 0 && effMin == effMax)
            rawGpu.copy(
                adrenoBoostLevel = if (rawGpu.platform == "adreno" && intent.adrenoBoost != null) intent.adrenoBoost else rawGpu.adrenoBoostLevel,
                gedBoostLevel = if (rawGpu.platform == "mali_ged" && intent.gedBoost != null) intent.gedBoost else rawGpu.gedBoostLevel,
                minFreqMhz = effMin,
                maxFreqMhz = effMax,
                isLocked = effLocked
            )
        } else {
            activeGpuIntent = null
            rawGpu
        }
    }

    internal fun mergeRefreshRateWithIntent(rawHz: Int): Int {
        val intent = activeRefreshRateIntent ?: return rawHz
        val now = System.currentTimeMillis()
        return if (now - intent.second < 3500L) {
            intent.first
        } else {
            activeRefreshRateIntent = null
            rawHz
        }
    }

    internal fun mergeIoDevicesWithIntents(rawDevices: List<IoDeviceInfo>): List<IoDeviceInfo> {
        val now = System.currentTimeMillis()
        return rawDevices.map { dev ->
            val schedIntent = activeIoSchedulerIntents[dev.device]
            val raIntent = activeReadAheadIntents[dev.device]
            val effectiveSched = if (schedIntent != null && (now - schedIntent.second) < 3500L) schedIntent.first else dev.currentScheduler
            val effectiveRa = if (raIntent != null && (now - raIntent.second) < 3500L) raIntent.first else dev.readAheadKb
            dev.copy(currentScheduler = effectiveSched, readAheadKb = effectiveRa)
        }
    }

    internal fun mergeSchedulerWithIntent(rawSched: SchedulerInfo): SchedulerInfo {
        val intent = activeSchedulerIntent ?: return rawSched
        val now = System.currentTimeMillis()
        return if (now - intent.timestamp < 3500L) {
            rawSched.copy(
                uclampMin = intent.uclampMin ?: rawSched.uclampMin,
                topAppSchedtuneBoost = intent.topAppSchedtuneBoost ?: rawSched.topAppSchedtuneBoost,
                topAppPreferIdle = intent.schedtunePreferIdle ?: rawSched.topAppPreferIdle,
                activeArchitectureMode = intent.architectureMode ?: rawSched.activeArchitectureMode,
                ppmPwrThrottlingEnabled = intent.ppmPwrThrottlingEnabled ?: rawSched.ppmPwrThrottlingEnabled,
                ppmThermalThrottlingEnabled = intent.ppmThermalThrottlingEnabled ?: rawSched.ppmThermalThrottlingEnabled,
                ppmSysBoostEnabled = intent.ppmSysBoostEnabled ?: rawSched.ppmSysBoostEnabled,
                ppmDlptBypassEnabled = intent.ppmDlptBypassEnabled ?: rawSched.ppmDlptBypassEnabled,
                qcomTouchboostEnabled = intent.qcomTouchboostEnabled ?: rawSched.qcomTouchboostEnabled,
                universalTouchBoostEnabled = intent.universalTouchBoostEnabled ?: rawSched.universalTouchBoostEnabled,
                antiThrottlingGuardEnabled = intent.antiThrottlingGuardEnabled ?: rawSched.antiThrottlingGuardEnabled,
                workqueuePowerEfficient = intent.workqueuePowerEfficient ?: rawSched.workqueuePowerEfficient,
                mtkCciPerfMode = intent.mtkCciPerfMode ?: rawSched.mtkCciPerfMode,
                mtkCpuPowerMode = intent.mtkCpuPowerMode ?: rawSched.mtkCpuPowerMode,
                qcomDevfreqBusBoostEnabled = intent.qcomDevfreqBusBoostEnabled ?: rawSched.qcomDevfreqBusBoostEnabled
            )
        } else {
            activeSchedulerIntent = null
            rawSched
        }
    }

    internal suspend fun safeReadSchedulerInfo(context: Context? = null): SchedulerInfo {
        return mergeSchedulerWithIntent(LynxRepository.readSchedulerInfo(context))
    }

    internal fun mergeCpuIdleWithIntent(rawIdle: CpuIdleInfo): CpuIdleInfo {
        val intent = activeCpuIdleIntent ?: return rawIdle
        val now = System.currentTimeMillis()
        return if (now - intent.timestamp < 3500L) {
            val updatedStates = if (intent.disabledStates != null) {
                rawIdle.states.map { s ->
                    val override = intent.disabledStates[s.index]
                    if (override != null) s.copy(isDisabled = override) else s
                }
            } else rawIdle.states
            rawIdle.copy(
                states = updatedStates,
                coreParkingMode = intent.coreParkingMode ?: rawIdle.coreParkingMode,
                activePreset = intent.activePreset ?: rawIdle.activePreset
            )
        } else {
            activeCpuIdleIntent = null
            rawIdle
        }
    }

    internal suspend fun safeReadCpuIdleInfo(context: Context? = null): CpuIdleInfo {
        return mergeCpuIdleWithIntent(LynxRepository.readCpuIdleInfo(context))
    }

    internal fun mergeCpuSetsWithIntent(rawSets: CpuSetsInfo): CpuSetsInfo {
        val intent = activeCpuSetIntent ?: return rawSets
        val now = System.currentTimeMillis()
        return if (now - intent.timestamp < 3500L) {
            rawSets.copy(
                topAppCpus = intent.topAppCpus ?: rawSets.topAppCpus,
                foregroundCpus = intent.foregroundCpus ?: rawSets.foregroundCpus,
                backgroundCpus = intent.backgroundCpus ?: rawSets.backgroundCpus,
                systemBackgroundCpus = intent.systemBackgroundCpus ?: rawSets.systemBackgroundCpus,
                restrictedCpus = intent.restrictedCpus ?: rawSets.restrictedCpus
            )
        } else {
            activeCpuSetIntent = null
            rawSets
        }
    }

    internal suspend fun safeReadCpuSetsInfo(context: Context? = null): CpuSetsInfo {
        return mergeCpuSetsWithIntent(LynxRepository.readCpuSetsInfo(context))
    }

    internal fun startFileObserver() {
        val desiredConfigPath = if (_uiState.value.isModuleInstalled) {
            "/data/adb/modules/Lynx/config.json"
        } else {
            "/data/adb/lynx/config.json"
        }
        if (fileObserver != null && observedConfigPath == desiredConfigPath) return
        fileObserver?.stopWatching()
        observedConfigPath = desiredConfigPath
        fileObserver = StateFileObserver(configPath = desiredConfigPath) {
            viewModelScope.launch(Dispatchers.IO) {
                delay(300L)
                if (!isBatteryInformationScreenActive && System.currentTimeMillis() - lastStateMutationTime >= 4000L) {
                    LynxRepository.invalidateCurrentProfileCache()
                    refreshState()
                }
            }
        }
        fileObserver?.startWatching()
    }

    internal fun startPeriodicSync() {
        if (periodicSyncJob?.isActive == true) return
        periodicSyncJob = viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                delay(if (isForeground) 8000L else 30000L)
                if (isForeground) {
                    if (System.currentTimeMillis() - lastStateMutationTime >= 4000L) {
                        LynxRepository.invalidateCurrentProfileCache()
                        val installedNow = LynxRepository.isModuleInstalled()
                        if (installedNow != _uiState.value.isModuleInstalled) {
                            _uiState.update { it.copy(isModuleInstalled = installedNow) }
                            startFileObserver()
                        }
                    }
                    val liveProp = LynxRepository.readCurrentProfileFast()
                    if (liveProp.isNotBlank() && !liveProp.equals(_uiState.value.state.activeProfile, ignoreCase = true)) {
                        syncProfileFromExternal(liveProp)
                    }
                    if (!isBatteryInformationScreenActive && !isBatteryScreenActive && System.currentTimeMillis() - lastStateMutationTime >= 4000L) {
                        refreshState()
                        refreshClusters()
                    }
                }
            }
        }
    }

    internal val currentHistoryQueue = ArrayDeque<Float>(60)
    internal var chargeSessionStartTimeMs: Long = 0L
    internal var chargeSessionStartLevel: Int = -1
    internal var chargeSessionPeakMa: Int = 0
    internal var chargeSessionPeakWatt: Float = 0f
    internal var chargeSessionEnergyAccMah: Double = 0.0
    internal var chargeSessionLastTimestampMs: Long = 0L
    internal var lastChargingSessionSummaryCached: String = "Belum ada sesi pengisian tercatat"
    internal var wasPreviouslyCharging: Boolean = false
    @Volatile var isBatteryScreenActive: Boolean = false
    @Volatile var isBatteryInformationScreenActive: Boolean = false
    @Volatile var isUserScrolling: Boolean = false

    @Volatile internal var isRefreshingBattery: Boolean = false
    @Volatile internal var isRefreshingDeepBatteryStats: Boolean = false
    internal var lastDeepBatteryStatsTimeMs: Long = 0L

    //  FKM ADVANCED SUBSYSTEMS ACTIONS
    // ============================================================















    // ----------------------------------------------------------------
    //  Live Hardware Benchmark Studio
    // ----------------------------------------------------------------

    internal var benchmarkJob: kotlinx.coroutines.Job? = null






    // ----------------------------------------------------------------
    //  Unified CPU Control Center & Recovery Engine
    // ----------------------------------------------------------------











    // ----------------------------------------------------------------
    //  Ultra-Compact Toast HUD Feedback Architecture
    // ----------------------------------------------------------------

    internal var modeToastJob: Job? = null
    internal var feedbackStyleSaveJob: Job? = null

    fun triggerModeFeedback(modeId: String, modeLabel: String, accentColorHex: Long, iconType: String = "") {
        modeToastJob?.cancel()
        _uiState.update {
            it.copy(
                activeModeToast = ModeToastData(
                    modeId = modeId,
                    modeLabel = modeLabel,
                    accentColorHex = accentColorHex,
                    iconType = iconType,
                    statusTag = "AKTIF",
                    type = ToastType.MODE
                )
            )
        }
        modeToastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { it.copy(activeModeToast = null) }
        }
    }

    fun triggerUniversalToast(
        title: String,
        statusTag: String = "INFO",
        type: ToastType = ToastType.INFO,
        accentColorHex: Long = 0xFF00E5FF,
        iconType: String = "",
        durationMs: Long = 2200L
    ) {
        modeToastJob?.cancel()
        _uiState.update {
            it.copy(
                activeModeToast = ModeToastData(
                    modeId = iconType,
                    modeLabel = title,
                    accentColorHex = accentColorHex,
                    iconType = iconType,
                    statusTag = statusTag,
                    type = type
                )
            )
        }
        modeToastJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(activeModeToast = null) }
        }
    }

    fun dismissModeFeedback() {
        modeToastJob?.cancel()
        _uiState.update { it.copy(activeModeToast = null) }
    }

    // ----------------------------------------------------------------
    //  Two-Way Profile Synchronization (HUD <-> App <-> Config)
    // ----------------------------------------------------------------

    private var profileSyncReceiver: BroadcastReceiver? = null

    internal fun startProfileSyncReceiver() {
        val filter = IntentFilter().apply {
            addAction(com.noir.lynx.core.sync.LynxProfileSyncBus.ACTION_PROFILE_SYNCHRONIZED)
            addAction("com.noir.lynx.PROFILE_CHANGED")
        }
        profileSyncReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val newProfile = intent?.getStringExtra(com.noir.lynx.core.sync.LynxProfileSyncBus.EXTRA_PROFILE)
                    ?: intent?.getStringExtra("profile")
                    ?: return
                val sender = intent?.getStringExtra(com.noir.lynx.core.sync.LynxProfileSyncBus.EXTRA_SENDER) ?: "external"
                Log.i("LynxViewModel", "Profile sync received: $newProfile from $sender")
                syncProfileFromExternal(newProfile)
            }
        }
        try {
            val ctx = LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(profileSyncReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                ctx.registerReceiver(profileSyncReceiver, filter)
            }
        } catch (_: Exception) {}
    }

    internal fun syncProfileFromExternal(newProfile: String) {
        val norm = LynxRepository.normalizeProfileKey(newProfile)
        LynxRepository.lastActiveProfile = norm
        _uiState.update { current ->
            if (current.state.activeProfile.equals(norm, ignoreCase = true)) {
                current
            } else {
                // Preserve user-configured profileOverrides and custom kernelProfileId unless explicitly reset
                current.copy(
                    state = current.state.copy(activeProfile = norm),
                    kernelProfileCatalog = current.kernelProfileCatalog.copy(activeId = norm),
                    cpuComprehensiveProfile = mapModuleProfileToCpuProfile(norm)
                )
            }
        }
    }

    // ----------------------------------------------------------------
    //  Lifecycle
    // ----------------------------------------------------------------

    private fun startHudPrefListener() {
        val ctx = runCatching { LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance }.getOrNull() ?: return
        val hudPrefs = runCatching {
            ctx.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        runCatching {
            com.noir.lynx.feature.hud.data.HudPreferenceSync.connect(ctx, hudPrefs)
        }
        if (hudPrefListener != null) return
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            when (key) {
                "hud_mode" -> {
                    _uiState.update { if (it.hudMode == 0) it else it.copy(hudMode = 0) }
                }
                "hud_style" -> {
                    _uiState.update { if (it.hudStyle == 1) it else it.copy(hudStyle = 1) }
                }
                "pin_mini_fps" -> {
                    val pin = prefs.getBoolean("pin_mini_fps", false)
                    _uiState.update { if (it.hudPinMiniFps == pin) it else it.copy(hudPinMiniFps = pin) }
                }
            }
        }
        hudPrefListener = listener
        hudPrefs.registerOnSharedPreferenceChangeListener(listener)
    }

    override fun onCleared() {
        super.onCleared()
        stopCpuMonitorStream()
        fileObserver?.stopWatching()
        runCatching {
            val ctx = LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance
            hudPrefListener?.let { listener ->
                ctx.getSharedPreferences("lynx_hud_prefs", Context.MODE_PRIVATE)
                    .unregisterOnSharedPreferenceChangeListener(listener)
            }
            hudPrefListener = null
        }
        try {
            profileSyncReceiver?.let {
                val ctx = LynxRepository.appContext ?: com.noir.lynx.LynxApp.instance
                ctx.unregisterReceiver(it)
            }
        } catch (_: Exception) {}
    }
}
