package com.noir.lynx.feature.deviceinfo.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.noir.lynx.feature.deviceinfo.data.HardwareAndMediaProbe
import com.noir.lynx.feature.deviceinfo.data.KeyAttestationProbe
import com.noir.lynx.feature.deviceinfo.data.SocAndMemoryProbe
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
    private var prefetchJob: Job? = null

    /**
     * Silently warms all remaining hardware tabs in the background after the active tab renders,
     * so switching tabs feels instantaneous (0ms, zero loading spinner).
     * NEVER touches Play Integrity / KeyStore Attestation (strictly on-demand!).
     */
    fun startBackgroundPrefetch(context: Context) {
        if (prefetchJob?.isActive == true) return
        val appCtx = context.applicationContext
        prefetchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(180L)
            val order = listOf(
                DeviceInfoTab.SYSTEM,
                DeviceInfoTab.SOC_GPU,
                DeviceInfoTab.MEMORY,
                DeviceInfoTab.PARTITIONS,
                DeviceInfoTab.DRIVERS,
                DeviceInfoTab.DISPLAY_MEDIA,
                DeviceInfoTab.BATTERY,
                DeviceInfoTab.CAMERA_NET
            )
            for (tab in order) {
                val snap = _uiState.value
                if (tab in snap.loadedTabs || tab in snap.loadingTabs) continue
                loadTabSync(appCtx, tab)
                yield()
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
                    val id = SocAndMemoryProbe.loadIdentity()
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

    fun toggleLiveSensor(context: Context, sensorType: Int) {
        if (_uiState.value.activeLiveSensorType == sensorType) {
            stopLiveSensor()
            return
        }
        stopLiveSensor()
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(sensorType) ?: return
        sensorManager = sm
        val listener = object : SensorEventListener {
            private var lastUpdate = 0L
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastUpdate < 200L) return
                lastUpdate = now
                val formatted = event.values.take(3).mapIndexed { i, v ->
                    val axis = when (i) {
                        0 -> if (event.values.size == 1) "Val" else "X"
                        1 -> "Y"
                        else -> "Z"
                    }
                    String.format(Locale.US, "%s: %.2f", axis, v)
                }.joinToString("  ")
                _uiState.update { it.copy(activeLiveSensorReading = formatted) }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        activeSensorListener = listener
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        _uiState.update { it.copy(activeLiveSensorType = sensorType, activeLiveSensorReading = "Membaca sensor...") }
    }

    fun stopLiveSensor() {
        activeSensorListener?.let { l ->
            try {
                sensorManager?.unregisterListener(l)
            } catch (_: Throwable) {
            }
        }
        activeSensorListener = null
        _uiState.update { it.copy(activeLiveSensorType = null, activeLiveSensorReading = "") }
    }

    fun buildExportReport(asJson: Boolean): String {
        val s = _uiState.value
        val redact: (String) -> String = { v -> if (s.privacyShield) "[REDACTED]" else v }
        return if (asJson) {
            JSONObject().apply {
                put("model", s.identity.model)
                put("codename", s.identity.deviceCodename)
                put("socGroundTruth", s.identity.socGroundTruth)
                put("socSpoofed", s.identity.isSpoofed)
                put("fingerprint", s.identity.buildFingerprint)
                if (s.playIntegrity.isChecked) {
                    put("keyAttestation", JSONObject().apply {
                        put("keybox", "${s.playIntegrity.keyboxState}: ${s.playIntegrity.keyboxLabel}")
                        put("crlStatus", s.playIntegrity.crlStatus)
                        put("rootOfTrust", "${s.playIntegrity.rootOfTrustState}: ${s.playIntegrity.rootOfTrustLabel}")
                        put("environment", "${s.playIntegrity.environmentState}: ${s.playIntegrity.environmentLabel}")
                        put("securityLevel", s.playIntegrity.securityLevel)
                    })
                }
                put("gpu", s.socGpu.openGl.renderer)
                put("ramTotal", s.memory.totalRamReadable)
                put("storage", "${s.memory.storageTotalReadable} (${s.memory.flashInterface} ${s.memory.flashVendorModel})")
                put("panel", s.displayMedia.panelName)
                put("widevine", s.displayMedia.widevineLevel)
                put("battery", "${s.battery.levelPercent}% · Design ${s.battery.designCapacityKernel} · Actual ${s.battery.actualFullCapacity}")
                put("wifiSsid", redact(s.cameraSensorsConn.connectivity.wifiSsid))
                put("wifiIp", redact(s.cameraSensorsConn.connectivity.wifiIpV4))
            }.toString(2)
        } else {
            buildString {
                appendLine("# Lynx Device Passport")
                appendLine("- **Model**: ${s.identity.model} (`${s.identity.deviceCodename}`)")
                appendLine("- **SoC Ground Truth**: `${s.identity.socGroundTruth}`" + if (s.identity.isSpoofed) " (SPOOFED)" else "")
                appendLine("- **Fingerprint**: `${s.identity.buildFingerprint}`")
                if (s.playIntegrity.isChecked) {
                    appendLine("- **Key Attestation & CRL**: Keybox=${s.playIntegrity.keyboxLabel} (${s.playIntegrity.crlStatus}), RoT=${s.playIntegrity.rootOfTrustLabel}, Env=${s.playIntegrity.environmentLabel} (${s.playIntegrity.securityLevel})")
                }
                if (s.socGpu.openGl.renderer.isNotBlank()) {
                    appendLine("- **GPU**: ${s.socGpu.openGl.renderer} (${s.socGpu.openGl.version})")
                }
                if (s.memory.totalRamReadable.isNotBlank()) {
                    appendLine("- **RAM / Storage**: ${s.memory.totalRamReadable} | ${s.memory.storageTotalReadable} (${s.memory.flashInterface} ${s.memory.flashVendorModel})")
                }
                if (s.displayMedia.panelName.isNotBlank()) {
                    appendLine("- **Panel / Widevine**: ${s.displayMedia.panelName} | ${s.displayMedia.widevineLevel}")
                }
                if (s.cameraSensorsConn.connectivity.wifiSsid.isNotBlank()) {
                    appendLine("- **Wi-Fi**: `${redact(s.cameraSensorsConn.connectivity.wifiSsid)}` · IP `${redact(s.cameraSensorsConn.connectivity.wifiIpV4)}`")
                }
            }
        }
    }

    override fun onCleared() {
        stopLiveSensor()
        super.onCleared()
    }
}
