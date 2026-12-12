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
import com.noir.lynx.feature.deviceinfo.data.HardwareAndMediaProbe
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

    fun buildExportReport(asJson: Boolean): String {
        val s = _uiState.value
        val redact: (String) -> String = { v -> if (s.privacyShield) "[REDACTED]" else v }
        val cn = s.cameraSensorsConn.connectivity
        val dr = s.driversHardware
        val sy = s.system
        return if (asJson) {
            JSONObject().apply {
                put("identity", JSONObject().apply {
                    put("model", s.identity.model)
                    put("codename", s.identity.deviceCodename)
                    put("socGroundTruth", s.identity.socGroundTruth)
                    put("socSpoofed", s.identity.isSpoofed)
                    put("fingerprint", s.identity.buildFingerprint)
                })
                if (s.playIntegrity.isChecked) {
                    put("keyAttestation", JSONObject().apply {
                        put("keybox", "${s.playIntegrity.keyboxState}: ${s.playIntegrity.keyboxLabel}")
                        put("crlStatus", s.playIntegrity.crlStatus)
                        put("rootOfTrust", "${s.playIntegrity.rootOfTrustState}: ${s.playIntegrity.rootOfTrustLabel}")
                        put("environment", "${s.playIntegrity.environmentState}: ${s.playIntegrity.environmentLabel}")
                        put("securityLevel", s.playIntegrity.securityLevel)
                    })
                }
                put("system", JSONObject().apply {
                    put("android", "${sy.androidVersion} (${sy.apiLevel})")
                    put("securityPatch", sy.securityPatch)
                    put("kernel", sy.kernelVersionFull)
                    put("selinux", sy.selinuxMode)
                    put("dmVerity", sy.dmVerityMode)
                    put("root", sy.rootEnvironment)
                })
                put("socGpu", JSONObject().apply {
                    put("soc", s.socGpu.socName)
                    put("clusters", s.socGpu.clusters.joinToString("; ") { "${it.name}: ${it.coreArchitecture} (${it.minMhz}-${it.maxMhz} MHz, ${it.governor})" })
                    put("gpuRenderer", s.socGpu.openGl.renderer)
                    put("openGl", s.socGpu.openGl.version)
                    put("vulkan", s.socGpu.vulkan.apiVersion)
                })
                put("memory", JSONObject().apply {
                    put("ramTotal", s.memory.totalRamReadable)
                    put("zram", "${s.memory.zramDisksize} (${s.memory.zramAlgorithm})")
                    put("storage", "${s.memory.storageTotalReadable} (${s.memory.flashInterface} ${s.memory.flashVendorModel})")
                    put("scsi", s.memory.scsiInfo)
                    put("ioScheduler", "${s.memory.ioScheduler} · RA ${s.memory.readAheadKb}")
                })
                put("partitions", JSONObject().apply {
                    put("blockPartitions", s.partitionsMounts.partitions.size)
                    put("mounts", s.partitionsMounts.mounts.size)
                })
                put("drivers", JSONObject().apply {
                    put("touch", dr.touchChip)
                    put("audioCard", dr.audioSoundCard)
                    put("audioAmp", dr.audioAmpChip)
                    put("fingerprint", dr.fingerprintChip)
                    put("pmic", dr.pmicChip)
                    put("charger", dr.chargerChip)
                    put("haptic", dr.hapticChip)
                    put("nfc", dr.nfcChip)
                    put("i2cCount", dr.i2cDevices.size)
                    put("spiCount", dr.spiDevices.size)
                })
                put("displayMedia", JSONObject().apply {
                    put("panel", s.displayMedia.panelName)
                    put("resolution", "${s.displayMedia.resolutionPx} @ ${s.displayMedia.currentRefreshHz}")
                    put("widevine", s.displayMedia.widevineLevel)
                    put("codecs", s.displayMedia.codecs.size)
                })
                put("battery", JSONObject().apply {
                    put("level", "${s.battery.levelPercent}% (${s.battery.status})")
                    put("tempVoltageCurrent", "${s.battery.tempC} · ${s.battery.voltageMv} · ${s.battery.currentMa}")
                    put("capacity", "Design ${s.battery.designCapacityKernel} / Actual ${s.battery.actualFullCapacity}")
                })
                put("connectivity", JSONObject().apply {
                    put("wifiSsid", redact(cn.wifiSsid))
                    put("wifiIp", redact(cn.wifiIpV4))
                    put("sim", cn.simSlotsDetail.joinToString("; "))
                    put("signal", cn.cellSignalStrength)
                    put("cameras", s.cameraSensorsConn.cameras.size)
                    put("sensors", s.cameraSensorsConn.sensors.size)
                })
            }.toString(2)
        } else {
            buildString {
                appendLine("# Lynx Device Passport (Full 9-Tab Audit)")
                appendLine("## 1. Identitas & Integritas")
                appendLine("- **Model**: ${s.identity.model} (`${s.identity.deviceCodename}`)")
                appendLine("- **SoC Ground Truth**: `${s.identity.socGroundTruth}`" + if (s.identity.isSpoofed) " (SPOOFED)" else "")
                appendLine("- **Fingerprint**: `${s.identity.buildFingerprint}`")
                if (s.playIntegrity.isChecked) {
                    appendLine("- **Key Attestation & CRL**: Keybox=${s.playIntegrity.keyboxLabel} (${s.playIntegrity.crlStatus}), RoT=${s.playIntegrity.rootOfTrustLabel}, Env=${s.playIntegrity.environmentLabel} (${s.playIntegrity.securityLevel})")
                }
                if (sy.androidVersion.isNotBlank()) {
                    appendLine("\n## 2. Sistem")
                    appendLine("- **OS**: ${sy.androidVersion} (${sy.apiLevel}) · Patch ${sy.securityPatch}")
                    appendLine("- **Kernel**: `${sy.kernelVersionFull}`")
                    appendLine("- **Security**: SELinux=${sy.selinuxMode} · DM-Verity=${sy.dmVerityMode} · Root=${sy.rootEnvironment}")
                }
                if (s.socGpu.openGl.renderer.isNotBlank() || s.socGpu.clusters.isNotEmpty()) {
                    appendLine("\n## 3. SoC & GPU")
                    s.socGpu.clusters.forEach { c ->
                        appendLine("- **${c.name}**: ${c.coreArchitecture} · ${c.minMhz}–${c.maxMhz} MHz · Gov `${c.governor}`")
                    }
                    appendLine("- **GPU**: ${s.socGpu.openGl.renderer} (${s.socGpu.openGl.version}) · Vulkan ${s.socGpu.vulkan.apiVersion}")
                }
                if (s.memory.totalRamReadable.isNotBlank()) {
                    appendLine("\n## 4. Memori & Storage")
                    appendLine("- **RAM**: ${s.memory.totalRamReadable} · ZRAM ${s.memory.zramDisksize} (${s.memory.zramAlgorithm})")
                    appendLine("- **Flash**: ${s.memory.storageTotalReadable} (${s.memory.flashInterface} ${s.memory.flashVendorModel}) · SCSI: ${s.memory.scsiInfo}")
                    appendLine("- **I/O**: `${s.memory.ioScheduler}` · Read-Ahead ${s.memory.readAheadKb}")
                }
                if (s.partitionsMounts.partitions.isNotEmpty()) {
                    appendLine("\n## 5. Partisi & Mount")
                    appendLine("- **Partisi Blok**: ${s.partitionsMounts.partitions.size} · **Mount Points**: ${s.partitionsMounts.mounts.size}")
                }
                if (dr.touchChip.isNotBlank()) {
                    appendLine("\n## 6. Drivers & Chip")
                    appendLine("- **Touch**: ${dr.touchChip} · **Fingerprint**: ${dr.fingerprintChip}")
                    appendLine("- **Audio**: ${dr.audioSoundCard} · **Amp**: ${dr.audioAmpChip}")
                    appendLine("- **Power/IO**: PMIC `${dr.pmicChip}` · Charger `${dr.chargerChip}` · Haptic `${dr.hapticChip}` · NFC `${dr.nfcChip}`")
                    appendLine("- **Bus**: I2C=${dr.i2cDevices.size}, SPI=${dr.spiDevices.size}, IIO=${dr.iioDevices.size}, Modules=${dr.kernelModules.size}")
                }
                if (s.displayMedia.panelName.isNotBlank()) {
                    appendLine("\n## 7. Layar & Media")
                    appendLine("- **Panel**: ${s.displayMedia.panelName} (${s.displayMedia.resolutionPx} @ ${s.displayMedia.currentRefreshHz})")
                    appendLine("- **DRM / Codecs**: Widevine ${s.displayMedia.widevineLevel} · ${s.displayMedia.codecs.size} codecs")
                }
                if (s.battery.status.isNotBlank()) {
                    appendLine("\n## 8. Baterai")
                    appendLine("- **Status**: ${s.battery.levelPercent}% (${s.battery.status}) · ${s.battery.tempC} · ${s.battery.voltageMv} · ${s.battery.currentMa}")
                    appendLine("- **Kapasitas**: Design ${s.battery.designCapacityKernel} / Actual ${s.battery.actualFullCapacity}")
                }
                if (cn.wifiSsid.isNotBlank() || s.cameraSensorsConn.cameras.isNotEmpty()) {
                    appendLine("\n## 9. Kamera & Koneksi")
                    appendLine("- **Kamera**: ${s.cameraSensorsConn.cameras.size} lensa · **Sensor MEMS**: ${s.cameraSensorsConn.sensors.size} · **Thermal**: ${s.cameraSensorsConn.thermalZones.size} zona")
                    appendLine("- **Wi-Fi**: `${redact(cn.wifiSsid)}` · IP `${redact(cn.wifiIpV4)}`")
                    if (cn.simSlotsDetail.isNotEmpty()) {
                        appendLine("- **SIM**: ${redact(cn.simSlotsDetail.joinToString(" | "))} · Sinyal ${cn.cellSignalStrength}")
                    }
                }
            }
        }
    }

    override fun onCleared() {
        stopLiveSensor()
        super.onCleared()
    }
}
