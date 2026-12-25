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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import org.json.JSONObject
import java.util.Locale

class DeviceInfoViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(DeviceInfoUiState())
    val uiState: StateFlow<DeviceInfoUiState> = _uiState.asStateFlow()

    private var sensorManager: SensorManager? = null
    private var activeSensorListener: SensorEventListener? = null
    private var activeTriggerListener: TriggerEventListener? = null
    private var activeTriggerSensor: Sensor? = null
    private var prefetchJob: Job? = null
    private var fastPrefetchJob: Job? = null

    /**
     * Silently warms all remaining hardware tabs in two lanes:
     * - Fast non-root lane (Display/Media, Battery, Camera/Sensors/Conn, Apps) runs immediately in parallel.
     * - Root lane (System, SoC/GPU, Memory, Partitions, Drivers) yields to whichever tab the user selects next.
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
                    if (tab in snap.loadedTabs || tab in snap.loadingTabs) continue
                    loadTabSync(appCtx, tab)
                    yield()
                }
            }
        }
        if (prefetchJob?.isActive != true) {
            prefetchJob = viewModelScope.launch(Dispatchers.IO) {
                delay(180L)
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
                        active in rootOrder && active !in snap.loadedTabs && active !in snap.loadingTabs -> active
                        else -> rootOrder.firstOrNull { it !in snap.loadedTabs && it !in snap.loadingTabs }
                    } ?: break
                    loadTabSync(appCtx, nextTab)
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

    fun ensureTabLoaded(context: Context, tab: DeviceInfoTab, force: Boolean = false) {
        val snap = _uiState.value
        if (!force && (tab in snap.loadedTabs || tab in snap.loadingTabs)) return

        _uiState.update { it.copy(loadingTabs = it.loadingTabs + tab) }
        val appCtx = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            loadTabSync(appCtx, tab)
        }
    }

    private fun loadTabSync(appCtx: Context, tab: DeviceInfoTab) {
        _uiState.update { it.copy(loadingTabs = it.loadingTabs + tab) }
        try {
            when (tab) {
                DeviceInfoTab.IDENTITY -> {
                    val id = SocAndMemoryProbe.loadIdentity(appCtx)
                    _uiState.update { it.copy(identity = id) }
                }
                DeviceInfoTab.SYSTEM -> {
                    val sys = SocAndMemoryProbe.loadSystem(appCtx)
                    _uiState.update { it.copy(system = sys) }
                }
                DeviceInfoTab.SOC_GPU -> {
                    val sg = SocAndMemoryProbe.loadSocGpu(appCtx)
                    _uiState.update { it.copy(socGpu = sg) }
                }
                DeviceInfoTab.MEMORY -> {
                    val mem = SocAndMemoryProbe.loadMemory(appCtx)
                    _uiState.update { it.copy(memory = mem) }
                }
                DeviceInfoTab.PARTITIONS -> {
                    val pm = HardwareAndMediaProbe.loadPartitionsMounts()
                    _uiState.update { it.copy(partitionsMounts = pm) }
                }
                DeviceInfoTab.DRIVERS -> {
                    val drv = HardwareAndMediaProbe.loadDriversHardware(appCtx)
                    _uiState.update { it.copy(driversHardware = drv) }
                }
                DeviceInfoTab.DISPLAY_MEDIA -> {
                    val dm = HardwareAndMediaProbe.loadDisplayMedia(appCtx)
                    _uiState.update { it.copy(displayMedia = dm) }
                }
                DeviceInfoTab.BATTERY -> {
                    val bat = HardwareAndMediaProbe.loadBattery(appCtx)
                    _uiState.update { it.copy(battery = bat) }
                }
                DeviceInfoTab.CAMERA_NET -> {
                    val csc = HardwareAndMediaProbe.loadCameraSensorsConn(appCtx)
                    _uiState.update { it.copy(cameraSensorsConn = csc) }
                }
                DeviceInfoTab.APPS -> {
                    val apps = AppInspectorProbe.loadAllApps(appCtx)
                    _uiState.update { it.copy(installedApps = apps) }
                }
            }
        } finally {
            _uiState.update {
                it.copy(
                    loadingTabs = it.loadingTabs - tab,
                    loadedTabs = it.loadedTabs + tab
                )
            }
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
                val report = KeyAttestationProbe.runAudit(appCtx)
                _uiState.update { it.copy(playIntegrity = report) }
            } finally {
                _uiState.update { it.copy(isIntegrityChecking = false) }
            }
        }
    }

    fun refreshBatteryLive(context: Context) {
        val cur = _uiState.value
        if (DeviceInfoTab.BATTERY !in cur.loadedTabs) return
        val updated = HardwareAndMediaProbe.refreshBatteryLiveSnapshot(context.applicationContext, cur.battery)
        _uiState.update { it.copy(battery = updated) }
    }

    fun fetchPublicIpOnDemand() {
        if (_uiState.value.isPublicIpLoading) return
        _uiState.update { it.copy(isPublicIpLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val res = DeepForensicsProbe.fetchPublicIpOnDemand()
                _uiState.update { it.copy(identity = it.identity.copy(publicIpInfo = res)) }
            } finally {
                _uiState.update { it.copy(isPublicIpLoading = false) }
            }
        }
    }

    fun openAppDetail(context: Context, app: AppEntrySummary) {
        val appCtx = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            val detail = AppInspectorProbe.loadAppDetail(appCtx, app)
            _uiState.update { it.copy(activeAppDetail = detail) }
        }
    }

    fun closeAppDetail() {
        _uiState.update { it.copy(activeAppDetail = null) }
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
            // Hydrate core tabs lazily when searching across device info
            DeviceInfoTab.values().forEach { tab ->
                ensureTabLoaded(context, tab, force = false)
            }
        }
    }

    fun togglePrivacyShield() {
        _uiState.update { it.copy(privacyShield = !it.privacyShield) }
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
        val parts = sensorKey.split("|")
        val targetType = parts.getOrNull(0)?.toIntOrNull() ?: return
        val targetName = parts.getOrNull(1).orEmpty()
        val targetWakeUp = parts.getOrNull(2)?.toBooleanStrictOrNull()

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

        // Handle ONE_SHOT sensors properly via TriggerEventListener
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
        _uiState.update { it.copy(activeLiveSensorKey = null, activeLiveSensorReading = "") }
    }

    fun ensureAllTabsLoadedForExport(context: Context, includeApps: Boolean, includeKernelDump: Boolean) {
        val appCtx = context.applicationContext
        DeviceInfoTab.values().forEach { tab ->
            if (tab == DeviceInfoTab.APPS && !includeApps) return@forEach
            ensureTabLoaded(appCtx, tab, force = false)
        }
        if (includeKernelDump) {
            val snap = _uiState.value
            if (snap.kernelTuningDump.isEmpty() && !snap.isKernelDumpLoading) {
                _uiState.update { it.copy(isKernelDumpLoading = true) }
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        val dump = KernelTuningDumpProbe.probeAll()
                        _uiState.update { it.copy(kernelTuningDump = dump) }
                    } finally {
                        _uiState.update { it.copy(isKernelDumpLoading = false) }
                    }
                }
            }
        }
    }

    fun buildExportReport(options: DeviceExportOptions): String {
        return DeviceInfoExporter.build(_uiState.value, options)
    }

    override fun onCleared() {
        stopLiveSensor()
        super.onCleared()
    }
}
