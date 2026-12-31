package com.noir.lynx.feature.deviceinfo.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.noir.lynx.feature.deviceinfo.data.AppInspectorProbe
import com.noir.lynx.feature.deviceinfo.data.DeepForensicsProbe
import com.noir.lynx.feature.deviceinfo.data.DeviceExportOptions
import com.noir.lynx.feature.deviceinfo.data.DeviceInfoExporter
import com.noir.lynx.feature.deviceinfo.data.HardwareAndMediaProbe
import com.noir.lynx.feature.deviceinfo.data.KernelTuningDumpProbe
import com.noir.lynx.feature.deviceinfo.data.KeyAttestationProbe
import com.noir.lynx.feature.deviceinfo.data.SocAndMemoryProbe
import com.noir.lynx.feature.deviceinfo.model.AppEntrySummary
import com.noir.lynx.feature.deviceinfo.model.DetailSheetPayload
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoUiState
import com.noir.lynx.feature.deviceinfo.model.ExportPhase
import com.noir.lynx.feature.deviceinfo.model.ExportPrepState
import com.noir.lynx.feature.deviceinfo.model.PreparedDeviceExport
import com.noir.lynx.feature.deviceinfo.model.SectionLoadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class DeviceInfoViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(DeviceInfoUiState())
    val uiState: StateFlow<DeviceInfoUiState> = _uiState.asStateFlow()

    private var sensorManager: SensorManager? = null
    private var activeSensorListener: SensorEventListener? = null
    private var activeTriggerListener: TriggerEventListener? = null
    private var activeTriggerSensor: Sensor? = null

    private var prefetchJob: Job? = null
    private var fastPrefetchJob: Job? = null
    private var appDetailJob: Job? = null
    private var exportJob: Job? = null
    private var lastExportEnglish: Boolean = false
    @Volatile
    private var sensitiveUnlockedAtMs: Long = 0L
    private val tabJobs = ConcurrentHashMap<DeviceInfoTab, Job>()
    private val tabGenerations = ConcurrentHashMap<DeviceInfoTab, Long>()
    private val rootShellMutex = Mutex()

    private companion object {
        const val TAB_TIMEOUT_MS = 15_000L
        const val KERNEL_DUMP_TIMEOUT_MS = 25_000L
        const val VOLATILE_TTL_MS = 30_000L
        const val KERNEL_DUMP_TTL_MS = 60_000L
        const val EXPORT_PREVIEW_CHARS = 16_000

        val ROOT_TABS = setOf(
            DeviceInfoTab.IDENTITY,
            DeviceInfoTab.SYSTEM,
            DeviceInfoTab.SOC_GPU,
            DeviceInfoTab.MEMORY,
            DeviceInfoTab.PARTITIONS,
            DeviceInfoTab.DRIVERS
        )

        val VOLATILE_TABS = setOf(
            DeviceInfoTab.BATTERY,
            DeviceInfoTab.CAMERA_NET,
            DeviceInfoTab.MEMORY,
            DeviceInfoTab.SYSTEM
        )
    }

    /**
     * Silently warms all remaining hardware tabs in two lanes:
     * - Fast non-root lane (Display/Media, Battery, Camera/Sensors/Conn, Apps) runs immediately.
     * - Root lane (System, SoC/GPU, Memory, Partitions, Drivers) yields to user-selected tabs.
     * NEVER touches Play Integrity / KeyStore Attestation (strictly on-demand!).
     */
    fun startBackgroundPrefetch(context: Context) {
        val appCtx = context.applicationContext
        if (fastPrefetchJob?.isActive != true) {
            fastPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
                delay(120L)
                val fastOrder = listOf(
                    DeviceInfoTab.DISPLAY_MEDIA,
                    DeviceInfoTab.BATTERY,
                    DeviceInfoTab.CAMERA_NET,
                    DeviceInfoTab.APPS
                )
                for (tab in fastOrder) {
                    val snap = _uiState.value
                    if (snap.sectionStatuses[tab] == SectionLoadStatus.OK || tab in snap.loadingTabs) continue
                    loadTabSuspend(appCtx, tab, force = false)
                    yield()
                }
            }
        }
        if (prefetchJob?.isActive != true) {
            prefetchJob = viewModelScope.launch(Dispatchers.IO) {
                delay(900L)
                val rootOrder = listOf(
                    DeviceInfoTab.SYSTEM,
                    DeviceInfoTab.SOC_GPU,
                    DeviceInfoTab.MEMORY,
                    DeviceInfoTab.PARTITIONS,
                    DeviceInfoTab.DRIVERS
                )
                while (true) {
                    val snap = _uiState.value
                    val active = snap.selectedTab
                    val nextTab = when {
                        active in rootOrder && snap.sectionStatuses[active] != SectionLoadStatus.OK && active !in snap.loadingTabs -> active
                        else -> rootOrder.firstOrNull { snap.sectionStatuses[it] != SectionLoadStatus.OK && it !in snap.loadingTabs }
                    } ?: break
                    loadTabSuspend(appCtx, nextTab, force = false)
                    yield()
                }
            }
        }
    }

    fun selectTab(context: Context, tab: DeviceInfoTab) {
        if (tab != DeviceInfoTab.CAMERA_NET) {
            stopLiveSensor()
        }
        _uiState.update { it.copy(selectedTab = tab) }
        ensureTabLoaded(context, tab, force = false)
    }

    private fun tabDependencies(tab: DeviceInfoTab): List<DeviceInfoTab> = when (tab) {
        DeviceInfoTab.IDENTITY -> listOf(
            DeviceInfoTab.IDENTITY,
            DeviceInfoTab.BATTERY,
            DeviceInfoTab.MEMORY,
            DeviceInfoTab.SYSTEM
        )
        DeviceInfoTab.SYSTEM -> listOf(
            DeviceInfoTab.SYSTEM,
            DeviceInfoTab.DRIVERS
        )
        DeviceInfoTab.SOC_GPU -> listOf(
            DeviceInfoTab.SOC_GPU,
            DeviceInfoTab.IDENTITY,
            DeviceInfoTab.MEMORY
        )
        DeviceInfoTab.MEMORY -> listOf(DeviceInfoTab.MEMORY)
        DeviceInfoTab.PARTITIONS -> listOf(
            DeviceInfoTab.PARTITIONS,
            DeviceInfoTab.MEMORY
        )
        DeviceInfoTab.BATTERY -> listOf(
            DeviceInfoTab.BATTERY,
            DeviceInfoTab.DRIVERS,
            DeviceInfoTab.SOC_GPU,
            DeviceInfoTab.CAMERA_NET,
            DeviceInfoTab.SYSTEM
        )
        DeviceInfoTab.DISPLAY_MEDIA -> listOf(
            DeviceInfoTab.DISPLAY_MEDIA,
            DeviceInfoTab.DRIVERS,
            DeviceInfoTab.CAMERA_NET,
            DeviceInfoTab.IDENTITY
        )
        DeviceInfoTab.CAMERA_NET -> listOf(DeviceInfoTab.CAMERA_NET)
        DeviceInfoTab.DRIVERS -> listOf(
            DeviceInfoTab.DRIVERS,
            DeviceInfoTab.CAMERA_NET,
            DeviceInfoTab.SYSTEM,
            DeviceInfoTab.IDENTITY
        )
        DeviceInfoTab.APPS -> listOf(DeviceInfoTab.APPS)
    }

    fun ensureTabLoaded(context: Context, tab: DeviceInfoTab, force: Boolean = false) {
        val appCtx = context.applicationContext
        val targets = tabDependencies(tab).distinct()
        for (target in targets) {
            val snap = _uiState.value
            val curStatus = snap.sectionStatuses[target] ?: SectionLoadStatus.IDLE
            if (!force) {
                if (target == tab) {
                    if (curStatus == SectionLoadStatus.OK || target in snap.loadingTabs) continue
                } else {
                    if (curStatus != SectionLoadStatus.IDLE || target in snap.loadingTabs) continue
                }
            }

            if (force) {
                tabJobs[target]?.cancel()
            } else if (tabJobs[target]?.isActive == true) {
                continue
            }

            val job = viewModelScope.launch(Dispatchers.IO) {
                loadTabSuspend(appCtx, target, force = force)
            }
            tabJobs[target] = job
        }
    }

    private suspend fun loadTabSuspend(appCtx: Context, tab: DeviceInfoTab, force: Boolean): SectionLoadStatus {
        val cur = _uiState.value
        if (!force && cur.sectionStatuses[tab] == SectionLoadStatus.OK) return SectionLoadStatus.OK

        val gen = tabGenerations.compute(tab) { _, prev -> (prev ?: 0L) + 1L } ?: 1L
        _uiState.update {
            it.copy(
                loadingTabs = it.loadingTabs + tab,
                sectionStatuses = it.sectionStatuses + (tab to SectionLoadStatus.LOADING),
                sectionErrors = it.sectionErrors - tab
            )
        }

        val executeProbe: suspend () -> Result<Any> = {
            try {
                val res = withTimeoutOrNull(TAB_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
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
                    }
                }
                if (res == null) {
                    Result.failure(IllegalStateException("Timeout ${TAB_TIMEOUT_MS / 1000}s"))
                } else {
                    Result.success(res)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

        val outcome = try {
            if (tab in ROOT_TABS) {
                rootShellMutex.withLock { executeProbe() }
            } else {
                executeProbe()
            }
        } catch (ce: CancellationException) {
            if (tabGenerations[tab] == gen) {
                _uiState.update { st ->
                    val fallback = if (tab in st.loadedTabs) SectionLoadStatus.OK else SectionLoadStatus.IDLE
                    st.copy(
                        loadingTabs = st.loadingTabs - tab,
                        sectionStatuses = st.sectionStatuses + (tab to fallback)
                    )
                }
            }
            throw ce
        }

        // Discard stale result if a newer forced load superseded this generation
        if (tabGenerations[tab] != gen) {
            return _uiState.value.sectionStatuses[tab] ?: SectionLoadStatus.IDLE
        }

        val now = System.currentTimeMillis()
        var finalStatus = SectionLoadStatus.FAILED
        outcome.onSuccess { payload ->
            finalStatus = classifyPayloadStatus(tab, payload)
            _uiState.update { st ->
                val base = when (tab) {
                    DeviceInfoTab.IDENTITY -> st.copy(identity = payload as com.noir.lynx.feature.deviceinfo.model.IdentityInfo)
                    DeviceInfoTab.SYSTEM -> st.copy(system = payload as com.noir.lynx.feature.deviceinfo.model.SystemDetailInfo)
                    DeviceInfoTab.SOC_GPU -> st.copy(socGpu = payload as com.noir.lynx.feature.deviceinfo.model.SocGpuDetailInfo)
                    DeviceInfoTab.MEMORY -> st.copy(memory = payload as com.noir.lynx.feature.deviceinfo.model.MemoryDetailInfo)
                    DeviceInfoTab.PARTITIONS -> st.copy(partitionsMounts = payload as com.noir.lynx.feature.deviceinfo.model.PartitionsMountsInfo)
                    DeviceInfoTab.DRIVERS -> st.copy(driversHardware = payload as com.noir.lynx.feature.deviceinfo.model.DriversHardwareInfo)
                    DeviceInfoTab.DISPLAY_MEDIA -> st.copy(displayMedia = payload as com.noir.lynx.feature.deviceinfo.model.DisplayMediaInfo)
                    DeviceInfoTab.BATTERY -> st.copy(battery = payload as com.noir.lynx.feature.deviceinfo.model.BatteryHardwareDetail)
                    DeviceInfoTab.CAMERA_NET -> st.copy(cameraSensorsConn = payload as com.noir.lynx.feature.deviceinfo.model.CameraSensorsConnInfo)
                    @Suppress("UNCHECKED_CAST")
                    DeviceInfoTab.APPS -> st.copy(installedApps = payload as List<AppEntrySummary>)
                }
                base.copy(
                    loadingTabs = base.loadingTabs - tab,
                    loadedTabs = if (finalStatus == SectionLoadStatus.OK || finalStatus == SectionLoadStatus.EMPTY) base.loadedTabs + tab else base.loadedTabs,
                    sectionStatuses = base.sectionStatuses + (tab to finalStatus),
                    sectionErrors = base.sectionErrors - tab,
                    sectionLoadedAtMs = base.sectionLoadedAtMs + (tab to now)
                )
            }
        }.onFailure { err ->
            val msg = err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName
            finalStatus = SectionLoadStatus.FAILED
            _uiState.update { st ->
                st.copy(
                    loadingTabs = st.loadingTabs - tab,
                    sectionStatuses = st.sectionStatuses + (tab to SectionLoadStatus.FAILED),
                    sectionErrors = st.sectionErrors + (tab to msg)
                )
            }
        }
        return finalStatus
    }

    private fun classifyPayloadStatus(tab: DeviceInfoTab, payload: Any): SectionLoadStatus = when (tab) {
        DeviceInfoTab.IDENTITY -> {
            val id = payload as com.noir.lynx.feature.deviceinfo.model.IdentityInfo
            if (id.model.isBlank() && id.manufacturer.isBlank()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.SYSTEM -> {
            val sy = payload as com.noir.lynx.feature.deviceinfo.model.SystemDetailInfo
            if (sy.androidVersion.isBlank()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.SOC_GPU -> {
            val sg = payload as com.noir.lynx.feature.deviceinfo.model.SocGpuDetailInfo
            if (sg.socName.isBlank() && sg.clusters.isEmpty()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.MEMORY -> {
            val m = payload as com.noir.lynx.feature.deviceinfo.model.MemoryDetailInfo
            if (m.totalRamReadable.isBlank()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.PARTITIONS -> {
            val pm = payload as com.noir.lynx.feature.deviceinfo.model.PartitionsMountsInfo
            if (pm.partitions.isEmpty() && pm.mounts.isEmpty()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.DRIVERS -> {
            val dr = payload as com.noir.lynx.feature.deviceinfo.model.DriversHardwareInfo
            if (dr.touchChip.isBlank() && dr.i2cDevices.isEmpty() && dr.platformDrivers.isEmpty()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.DISPLAY_MEDIA -> {
            val dm = payload as com.noir.lynx.feature.deviceinfo.model.DisplayMediaInfo
            if (dm.resolutionPx.isBlank() && dm.panelName.isBlank()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.BATTERY -> {
            val b = payload as com.noir.lynx.feature.deviceinfo.model.BatteryHardwareDetail
            if (b.status.isBlank() && b.levelPercent <= 0) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.CAMERA_NET -> {
            val csc = payload as com.noir.lynx.feature.deviceinfo.model.CameraSensorsConnInfo
            if (csc.cameras.isEmpty() && csc.sensors.isEmpty() && csc.connectivity.wifiStatus.isBlank()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
        DeviceInfoTab.APPS -> {
            @Suppress("UNCHECKED_CAST")
            val apps = payload as List<AppEntrySummary>
            if (apps.isEmpty()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
        }
    }

    /**
     * Strictly on-demand Play Integrity & Hardware KeyStore Attestation check.
     * Never triggered automatically to avoid attestation/Play Integrity rate limits.
     */
    fun runPlayIntegrityCheck(context: Context) {
        if (_uiState.value.isIntegrityChecking) return
        _uiState.update { it.copy(isIntegrityChecking = true) }
        val appCtx = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val report = withTimeoutOrNull(20_000L) {
                    KeyAttestationProbe.runAudit(appCtx)
                }
                if (report != null) {
                    _uiState.update { it.copy(playIntegrity = report) }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            } finally {
                _uiState.update { it.copy(isIntegrityChecking = false) }
            }
        }
    }

    fun refreshBatteryLive(context: Context) {
        val cur = _uiState.value
        if (DeviceInfoTab.BATTERY !in cur.loadedTabs) return
        val appCtx = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val base = _uiState.value.battery
                val updated = HardwareAndMediaProbe.refreshBatteryLiveSnapshot(appCtx, base)
                _uiState.update { it.copy(battery = updated) }
            }
        }
    }

    fun fetchPublicIpOnDemand() {
        if (_uiState.value.isPublicIpLoading) return
        _uiState.update { it.copy(isPublicIpLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val res = withTimeoutOrNull(12_000L) {
                    DeepForensicsProbe.fetchPublicIpOnDemand()
                }
                if (res != null) {
                    _uiState.update { it.copy(identity = it.identity.copy(publicIpInfo = res)) }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            } finally {
                _uiState.update { it.copy(isPublicIpLoading = false) }
            }
        }
    }

    fun openAppDetail(context: Context, app: AppEntrySummary) {
        appDetailJob?.cancel()
        val appCtx = context.applicationContext
        _uiState.update { it.copy(isAppDetailLoading = true) }
        appDetailJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val detail = AppInspectorProbe.loadAppDetail(appCtx, app)
                _uiState.update { it.copy(activeAppDetail = detail, isAppDetailLoading = false) }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isAppDetailLoading = false) }
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isAppDetailLoading = false) }
            }
        }
    }

    fun closeAppDetail() {
        appDetailJob?.cancel()
        _uiState.update { it.copy(activeAppDetail = null, isAppDetailLoading = false) }
    }

    fun toggleSearch() {
        _uiState.update {
            val nextOpen = !it.isSearchOpen
            it.copy(isSearchOpen = nextOpen, searchQuery = if (!nextOpen) "" else it.searchQuery)
        }
    }

    fun setSearchQuery(query: String, context: Context) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.isNotBlank()) {
            DeviceInfoTab.values().forEach { tab ->
                ensureTabLoaded(context, tab, force = false)
            }
        }
    }

    fun unlockPrivacyShield(nowMs: Long = System.currentTimeMillis()) {
        sensitiveUnlockedAtMs = nowMs
        _uiState.update { it.copy(privacyShield = false) }
    }

    fun lockPrivacyShield() {
        sensitiveUnlockedAtMs = 0L
        _uiState.update { if (it.privacyShield) it else it.copy(privacyShield = true) }
    }

    fun recordSensitiveAuthSuccess(nowMs: Long = System.currentTimeMillis()) {
        sensitiveUnlockedAtMs = nowMs
    }

    fun isUnlockSessionFresh(nowMs: Long = System.currentTimeMillis()): Boolean =
        com.noir.lynx.core.security.DeviceCredentialGuard.isUnlockSessionFresh(
            unlockedAtMs = sensitiveUnlockedAtMs,
            nowMs = nowMs
        )

    fun togglePrivacyShield() {
        if (_uiState.value.privacyShield) unlockPrivacyShield() else lockPrivacyShield()
    }

    fun openSheet(payload: DetailSheetPayload) {
        _uiState.update { it.copy(activeSheet = payload) }
    }

    fun closeSheet() {
        _uiState.update { it.copy(activeSheet = null) }
    }

    fun toggleLiveSensor(context: Context, sensorKey: String) {
        if (_uiState.value.activeLiveSensorKey == sensorKey) {
            stopLiveSensor()
            return
        }
        stopLiveSensor()
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val parsedKey = parseSensorKey(sensorKey) ?: return
        val (targetType, targetName, targetWakeUp) = parsedKey

        val allSensors = sm.getSensorList(Sensor.TYPE_ALL)
        val sensor = allSensors.firstOrNull {
            it.type == targetType && it.name == targetName && (targetWakeUp == null || it.isWakeUpSensor == targetWakeUp)
        } ?: allSensors.firstOrNull { it.type == targetType && it.name == targetName }
            ?: sm.getDefaultSensor(targetType)
            ?: run {
                _uiState.update {
                    it.copy(
                        activeLiveSensorKey = sensorKey,
                        activeLiveSensorReading = "Sensor tidak ditemukan pada SensorManager"
                    )
                }
                return
            }

        sensorManager = sm

        if (sensor.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT) {
            val trigListener = object : TriggerEventListener() {
                override fun onTrigger(event: TriggerEvent) {
                    val vals = event.values.joinToString(", ") { String.format(Locale.US, "%.2f", it) }
                    _uiState.update {
                        it.copy(activeLiveSensorReading = "Terpicu! [$vals] (One-Shot)")
                    }
                    activeTriggerListener = null
                    activeTriggerSensor = null
                }
            }
            val ok = try {
                sm.requestTriggerSensor(trigListener, sensor)
            } catch (_: Throwable) { false }
            if (ok) {
                activeTriggerListener = trigListener
                activeTriggerSensor = sensor
                _uiState.update {
                    it.copy(
                        activeLiveSensorKey = sensorKey,
                        activeLiveSensorReading = "Menunggu pemicu gerakan (One-Shot)..."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        activeLiveSensorKey = sensorKey,
                        activeLiveSensorReading = "One-Shot tidak dapat didaftarkan (terkunci sistem/HAL)"
                    )
                }
            }
            return
        }

        val listener = object : SensorEventListener {
            private var lastUpdate = 0L
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastUpdate < 120L) return
                lastUpdate = now
                val formatted = formatSensorValues(event.sensor, event.values)
                _uiState.update { it.copy(activeLiveSensorReading = formatted) }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registered = try {
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        } catch (_: Throwable) { false }

        if (registered) {
            activeSensorListener = listener
            val waitingMsg = if (sensor.reportingMode == Sensor.REPORTING_MODE_ON_CHANGE) {
                "Menunggu perubahan (tutup/gerakkan sensor)..."
            } else {
                "Membaca sensor..."
            }
            _uiState.update { it.copy(activeLiveSensorKey = sensorKey, activeLiveSensorReading = waitingMsg) }
        } else {
            _uiState.update {
                it.copy(
                    activeLiveSensorKey = sensorKey,
                    activeLiveSensorReading = "Gagal mendaftar (butuh izin sistem / terkunci HAL)"
                )
            }
        }
    }

    private fun parseSensorKey(sensorKey: String): Triple<Int, String, Boolean?>? {
        val firstPipe = sensorKey.indexOf('|')
        if (firstPipe <= 0) {
            val typeOnly = sensorKey.toIntOrNull() ?: return null
            return Triple(typeOnly, "", null)
        }
        val targetType = sensorKey.substring(0, firstPipe).toIntOrNull() ?: return null
        val rest = sensorKey.substring(firstPipe + 1)
        val lastPipe = rest.lastIndexOf('|')
        if (lastPipe < 0) {
            return Triple(targetType, rest, null)
        }
        val tail = rest.substring(lastPipe + 1)
        // Format from probe: "${type}|${name}|${isWakeUp}|${idx}" (name may safely contain '|')
        if (tail.toIntOrNull() != null) {
            val beforeIdx = rest.substring(0, lastPipe)
            val wakePipe = beforeIdx.lastIndexOf('|')
            if (wakePipe >= 0) {
                val wakeFlag = beforeIdx.substring(wakePipe + 1).toBooleanStrictOrNull()
                if (wakeFlag != null) {
                    return Triple(targetType, beforeIdx.substring(0, wakePipe), wakeFlag)
                }
            }
            return Triple(targetType, beforeIdx, null)
        }
        val wakeFlag = tail.toBooleanStrictOrNull()
        return if (wakeFlag != null) {
            Triple(targetType, rest.substring(0, lastPipe), wakeFlag)
        } else {
            Triple(targetType, rest, null)
        }
    }

    private fun formatSensorValues(sensor: Sensor, values: FloatArray): String {
        if (values.isEmpty()) return "—"
        return when (sensor.type) {
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_LINEAR_ACCELERATION,
            Sensor.TYPE_GRAVITY -> String.format(
                Locale.US, "X: %.2f  Y: %.2f  Z: %.2f m/s²",
                values.getOrElse(0) { 0f }, values.getOrElse(1) { 0f }, values.getOrElse(2) { 0f }
            )
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_GYROSCOPE_UNCALIBRATED -> String.format(
                Locale.US, "X: %.3f  Y: %.3f  Z: %.3f rad/s",
                values.getOrElse(0) { 0f }, values.getOrElse(1) { 0f }, values.getOrElse(2) { 0f }
            )
            Sensor.TYPE_MAGNETIC_FIELD,
            Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED -> String.format(
                Locale.US, "X: %.1f  Y: %.1f  Z: %.1f µT",
                values.getOrElse(0) { 0f }, values.getOrElse(1) { 0f }, values.getOrElse(2) { 0f }
            )
            Sensor.TYPE_LIGHT -> String.format(Locale.US, "%.1f lux", values[0])
            Sensor.TYPE_PROXIMITY -> {
                val dist = values[0]
                val stateLbl = if (dist < sensor.maximumRange && dist <= 1.0f) "Dekat" else "Jauh"
                String.format(Locale.US, "%.1f cm (%s)", dist, stateLbl)
            }
            Sensor.TYPE_PRESSURE -> String.format(Locale.US, "%.2f hPa", values[0])
            Sensor.TYPE_AMBIENT_TEMPERATURE -> String.format(Locale.US, "%.1f °C", values[0])
            Sensor.TYPE_RELATIVE_HUMIDITY -> String.format(Locale.US, "%.1f %%", values[0])
            Sensor.TYPE_STEP_COUNTER -> String.format(Locale.US, "%.0f langkah", values[0])
            Sensor.TYPE_STEP_DETECTOR -> "Langkah terdeteksi (1)"
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                val count = values.size.coerceAtMost(4)
                val labels = arrayOf("X", "Y", "Z", "W")
                (0 until count).joinToString("  ") { i ->
                    String.format(Locale.US, "%s: %.3f", labels[i], values[i])
                }
            }
            @Suppress("DEPRECATION")
            Sensor.TYPE_ORIENTATION -> String.format(
                Locale.US, "Az: %.1f°  Pitch: %.1f°  Roll: %.1f°",
                values.getOrElse(0) { 0f }, values.getOrElse(1) { 0f }, values.getOrElse(2) { 0f }
            )
            else -> {
                val count = values.size.coerceAtMost(3)
                if (count == 1) {
                    String.format(Locale.US, "%.2f", values[0])
                } else {
                    val labels = arrayOf("X", "Y", "Z")
                    (0 until count).joinToString("  ") { i ->
                        String.format(Locale.US, "%s: %.2f", labels[i], values[i])
                    }
                }
            }
        }
    }

    fun stopLiveSensor() {
        activeSensorListener?.let { l ->
            try {
                sensorManager?.unregisterListener(l)
            } catch (_: Throwable) {
            }
        }
        val trigL = activeTriggerListener
        val trigS = activeTriggerSensor
        if (trigL != null && trigS != null) {
            try {
                sensorManager?.cancelTriggerSensor(trigL, trigS)
            } catch (_: Throwable) {
            }
        }
        activeSensorListener = null
        activeTriggerListener = null
        activeTriggerSensor = null
        sensorManager = null
        _uiState.update { it.copy(activeLiveSensorKey = null, activeLiveSensorReading = "") }
    }

    /**
     * Immediately flips Export Sheet into PROBING state before LaunchedEffect runs
     * so frame 1 can never expose stale or partially loaded export buttons.
     */
    fun beginExportSheetOpen() {
        val total = DeviceInfoTab.values().size
        _uiState.update {
            it.copy(
                exportPrep = ExportPrepState(
                    phase = ExportPhase.PROBING,
                    completedCount = 0,
                    totalCount = total,
                    currentLabel = "Menyiapkan pemindaian lengkap..."
                )
            )
        }
    }

    fun cancelExportPreparation() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { st ->
            st.copy(
                isKernelDumpLoading = false,
                exportPrep = st.exportPrep.copy(
                    phase = ExportPhase.IDLE,
                    currentLabel = "Dibatalkan"
                )
            )
        }
    }

    /**
     * Guarantees all 10 tabs (+ optional Kernel Tuning Dump) are loaded/refreshed cleanly
     * with per-section timeout guards, serialized root probing, and off-thread serialization.
     * Format-only toggles (MD ↔ JSON) bypass hardware probing when all required data is fresh.
     */
    fun prepareFullExport(
        context: Context,
        options: DeviceExportOptions,
        forceRefresh: Boolean = false
    ) {
        exportJob?.cancel()
        val appCtx = context.applicationContext
        val allTabs = DeviceInfoTab.values().toList()
        val totalSteps = allTabs.size + if (options.includeKernelTuningDump) 1 else 0

        val prevState = _uiState.value
        val prevExport = prevState.exportPrep
        val prevPrepared = prevExport.prepared
        val nowCheck = System.currentTimeMillis()
        val allTabsReadyAndFresh = allTabs.all { t ->
            val st = prevState.sectionStatuses[t] ?: SectionLoadStatus.IDLE
            val loadedAt = prevState.sectionLoadedAtMs[t] ?: 0L
            val isStale = t in VOLATILE_TABS && (nowCheck - loadedAt > VOLATILE_TTL_MS)
            (st == SectionLoadStatus.OK || st == SectionLoadStatus.EMPTY) && !isStale
        }
        val dumpReadyAndFresh = if (options.includeKernelTuningDump) {
            val st = prevState.kernelDumpStatus
            val dumpStale = (nowCheck - prevState.kernelDumpLoadedAtMs > KERNEL_DUMP_TTL_MS)
            (st == SectionLoadStatus.OK || st == SectionLoadStatus.EMPTY) &&
                !dumpStale &&
                (st != SectionLoadStatus.OK || prevState.kernelTuningDump.isNotEmpty())
        } else {
            true
        }
        val isFormatOnlyToggle = !forceRefresh &&
            allTabsReadyAndFresh &&
            dumpReadyAndFresh &&
            prevPrepared != null &&
            (prevPrepared.asJson != options.asJson ||
                prevPrepared.includeSensitive != options.includeSensitive ||
                prevPrepared.includeApps != options.includeApps ||
                prevPrepared.includeKernelTuningDump != options.includeKernelTuningDump ||
                lastExportEnglish != options.english)

        if (isFormatOnlyToggle) {
            val keptWarnings = prevExport.warnings
            val keptFailedTabs = prevExport.failedTabs
            val keptKernelFailed = prevExport.kernelDumpFailed
            _uiState.update { st ->
                st.copy(
                    exportPrep = prevExport.copy(
                        phase = ExportPhase.SERIALIZING,
                        completedCount = totalSteps,
                        totalCount = totalSteps,
                        currentLabel = "Menyusun ulang format..."
                    )
                )
            }
            exportJob = viewModelScope.launch(Dispatchers.Default) {
                try {
                    val prepared = buildPreparedExport(prevState, options, keptWarnings)
                    val hasHardWarning = keptFailedTabs.isNotEmpty() || keptKernelFailed || keptWarnings.any {
                        it.contains("kosong", ignoreCase = true) || it.contains("Timeout", ignoreCase = true)
                    }
                    lastExportEnglish = options.english
                    _uiState.update { st ->
                        st.copy(
                            exportPrep = ExportPrepState(
                                phase = if (hasHardWarning) ExportPhase.READY_WITH_WARNINGS else ExportPhase.READY,
                                completedCount = totalSteps,
                                totalCount = totalSteps,
                                currentLabel = if (hasHardWarning) "Siap dengan catatan" else "Laporan lengkap siap",
                                warnings = keptWarnings,
                                failedTabs = keptFailedTabs,
                                kernelDumpFailed = keptKernelFailed,
                                prepared = prepared
                            )
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    _uiState.update { st ->
                        st.copy(
                            exportPrep = st.exportPrep.copy(
                                phase = ExportPhase.FAILED,
                                currentLabel = t.message ?: t.javaClass.simpleName,
                                prepared = null
                            )
                        )
                    }
                }
            }
            return
        }

        _uiState.update {
            it.copy(
                exportPrep = ExportPrepState(
                    phase = ExportPhase.PROBING,
                    completedCount = 0,
                    totalCount = totalSteps,
                    currentLabel = "Memulai pemindaian...",
                    prepared = null
                )
            )
        }

        exportJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                // Cancel competing background prefetch jobs so root shell lane isn't contended
                fastPrefetchJob?.cancel()
                prefetchJob?.cancel()

                val warnings = mutableListOf<String>()
                val failedTabs = mutableSetOf<DeviceInfoTab>()
                var kernelFailed = false
                var completed = 0
                val nowStart = System.currentTimeMillis()

                for (tab in allTabs) {
                    val snap = _uiState.value
                    val curStatus = snap.sectionStatuses[tab] ?: SectionLoadStatus.IDLE
                    val loadedAt = snap.sectionLoadedAtMs[tab] ?: 0L
                    val isVolatileStale = tab in VOLATILE_TABS && (nowStart - loadedAt > VOLATILE_TTL_MS)
                    val needsLoad = forceRefresh ||
                        curStatus == SectionLoadStatus.IDLE ||
                        curStatus == SectionLoadStatus.LOADING ||
                        curStatus == SectionLoadStatus.FAILED ||
                        isVolatileStale

                    _uiState.update { st ->
                        st.copy(
                            exportPrep = st.exportPrep.copy(
                                phase = ExportPhase.PROBING,
                                completedCount = completed,
                                totalCount = totalSteps,
                                currentLabel = tab.label
                            )
                        )
                    }

                    val status = if (needsLoad) {
                        loadTabSuspend(appCtx, tab, force = true)
                    } else {
                        curStatus
                    }

                    when (status) {
                        SectionLoadStatus.FAILED -> {
                            failedTabs += tab
                            val err = _uiState.value.sectionErrors[tab] ?: "Gagal memuat"
                            warnings += "${tab.label}: $err"
                        }
                        SectionLoadStatus.EMPTY -> {
                            warnings += "${tab.label}: data kosong / tidak diekspos perangkat"
                        }
                        else -> Unit
                    }

                    completed += 1
                    _uiState.update { st ->
                        st.copy(
                            exportPrep = st.exportPrep.copy(
                                phase = ExportPhase.PROBING,
                                completedCount = completed,
                                totalCount = totalSteps,
                                currentLabel = tab.label,
                                warnings = warnings.toList(),
                                failedTabs = failedTabs.toSet()
                            )
                        )
                    }
                }

                if (options.includeKernelTuningDump) {
                    val snap = _uiState.value
                    val dumpStale = (nowStart - snap.kernelDumpLoadedAtMs > KERNEL_DUMP_TTL_MS)
                    val needDump = forceRefresh ||
                        snap.kernelTuningDump.isEmpty() ||
                        snap.kernelDumpStatus != SectionLoadStatus.OK ||
                        dumpStale

                    _uiState.update { st ->
                        st.copy(
                            isKernelDumpLoading = needDump,
                            kernelDumpStatus = if (needDump) SectionLoadStatus.LOADING else st.kernelDumpStatus,
                            exportPrep = st.exportPrep.copy(
                                phase = ExportPhase.PROBING,
                                completedCount = completed,
                                totalCount = totalSteps,
                                currentLabel = "Kernel Tuning Dump"
                            )
                        )
                    }

                    if (needDump) {
                        val dumpOutcome = try {
                            rootShellMutex.withLock {
                                val res = withTimeoutOrNull(KERNEL_DUMP_TIMEOUT_MS) {
                                    KernelTuningDumpProbe.probeAll()
                                }
                                if (res == null) {
                                    Result.failure(IllegalStateException("Timeout ${KERNEL_DUMP_TIMEOUT_MS / 1000}s"))
                                } else {
                                    Result.success(res)
                                }
                            }
                        } catch (ce: CancellationException) {
                            _uiState.update { it.copy(isKernelDumpLoading = false) }
                            throw ce
                        } catch (t: Throwable) {
                            Result.failure(t)
                        }

                        val dumpNow = System.currentTimeMillis()
                        dumpOutcome.onSuccess { dump ->
                            val stVal = if (dump.isEmpty()) SectionLoadStatus.EMPTY else SectionLoadStatus.OK
                            if (stVal == SectionLoadStatus.EMPTY) {
                                warnings += "Kernel Tuning Dump: kosong (butuh akses root atau tidak diekspos)"
                            }
                            _uiState.update { st ->
                                st.copy(
                                    kernelTuningDump = dump,
                                    isKernelDumpLoading = false,
                                    kernelDumpStatus = stVal,
                                    kernelDumpError = null,
                                    kernelDumpLoadedAtMs = dumpNow
                                )
                            }
                        }.onFailure { err ->
                            kernelFailed = true
                            val msg = err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName
                            warnings += "Kernel Tuning Dump: $msg"
                            _uiState.update { st ->
                                st.copy(
                                    isKernelDumpLoading = false,
                                    kernelDumpStatus = SectionLoadStatus.FAILED,
                                    kernelDumpError = msg
                                )
                            }
                        }
                    }

                    completed += 1
                } else {
                    _uiState.update { st ->
                        st.copy(
                            kernelDumpStatus = if (st.kernelTuningDump.isNotEmpty()) SectionLoadStatus.OK else SectionLoadStatus.SKIPPED
                        )
                    }
                }

                // Surface on-demand sections explicitly without auto-running them
                val finalSnap = _uiState.value
                if (!finalSnap.playIntegrity.isChecked) {
                    warnings += "Key Attestation & Play Integrity: belum dijalankan (on-demand)"
                }
                if (finalSnap.identity.publicIpInfo.isBlank() ||
                    finalSnap.identity.publicIpInfo.startsWith("Offline", ignoreCase = true) ||
                    finalSnap.identity.publicIpInfo.startsWith("Gagal", ignoreCase = true) ||
                    finalSnap.identity.publicIpInfo.startsWith("Failed", ignoreCase = true)
                ) {
                    warnings += "IP Publik (WAN): belum dijalankan / offline (on-demand)"
                }

                _uiState.update { st ->
                    st.copy(
                        exportPrep = st.exportPrep.copy(
                            phase = ExportPhase.SERIALIZING,
                            completedCount = totalSteps,
                            totalCount = totalSteps,
                            currentLabel = "Menyusun laporan...",
                            warnings = warnings.toList(),
                            failedTabs = failedTabs.toSet(),
                            kernelDumpFailed = kernelFailed
                        )
                    )
                }

                val prepared = withContext(Dispatchers.Default) {
                    buildPreparedExport(finalSnap, options, warnings)
                }

                val hasHardWarning = failedTabs.isNotEmpty() || kernelFailed || warnings.any {
                    it.contains("kosong", ignoreCase = true) || it.contains("Timeout", ignoreCase = true)
                }
                lastExportEnglish = options.english

                _uiState.update { st ->
                    st.copy(
                        exportPrep = ExportPrepState(
                            phase = if (hasHardWarning) ExportPhase.READY_WITH_WARNINGS else ExportPhase.READY,
                            completedCount = totalSteps,
                            totalCount = totalSteps,
                            currentLabel = if (hasHardWarning) "Siap dengan catatan" else "Laporan lengkap siap",
                            warnings = warnings.toList(),
                            failedTabs = failedTabs.toSet(),
                            kernelDumpFailed = kernelFailed,
                            prepared = prepared
                        )
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { st ->
                    st.copy(
                        isKernelDumpLoading = false,
                        exportPrep = st.exportPrep.copy(
                            phase = ExportPhase.FAILED,
                            currentLabel = t.message ?: t.javaClass.simpleName,
                            prepared = null
                        )
                    )
                }
            }
        }
    }

    private fun buildPreparedExport(
        state: DeviceInfoUiState,
        options: DeviceExportOptions,
        warnings: List<String>
    ): PreparedDeviceExport {
        val reportText = DeviceInfoExporter.build(state, options, warnings)
        val bytes = reportText.toByteArray(Charsets.UTF_8).size
        val lines = reportText.count { it == '\n' } + 1
        val preview = if (reportText.length > EXPORT_PREVIEW_CHARS) {
            reportText.take(EXPORT_PREVIEW_CHARS) +
                "\n\n... (Pratinjau ${EXPORT_PREVIEW_CHARS} karakter pertama — Salin/Bagikan File/Simpan mengekspor 100% isi penuh)"
        } else {
            reportText
        }
        return PreparedDeviceExport(
            content = reportText,
            previewText = preview,
            byteSize = bytes,
            lineCount = lines,
            asJson = options.asJson,
            includeSensitive = options.includeSensitive,
            includeApps = options.includeApps,
            includeKernelTuningDump = options.includeKernelTuningDump,
            generatedAtMs = System.currentTimeMillis(),
            warnings = warnings.toList()
        )
    }

    override fun onCleared() {
        exportJob?.cancel()
        appDetailJob?.cancel()
        stopLiveSensor()
        super.onCleared()
    }
}
