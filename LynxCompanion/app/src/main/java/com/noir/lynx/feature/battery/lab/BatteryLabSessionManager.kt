package com.noir.lynx.feature.battery.lab

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.data.BatteryDetails
import com.noir.lynx.data.BatteryHealthStats
import com.noir.lynx.data.ChargingConfig
import com.noir.lynx.feature.settings.data.LynxFeedbackClient
import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.ceil

data class ChargingMilestone(
    val level: Int,
    val elapsedSeconds: Long,
    val watt: Float,
    val currentMa: Int,
    val voltageMv: Int,
    val tempC: Float,
    val stage: String
)

data class BatteryMinuteBucket(
    val minute: Int,
    val timestampMs: Long,
    val elapsedSeconds: Long,
    val screenOn: Boolean = true,
    val uiSoc: Int = 0,
    val fgSoc: Float? = null,
    val capacityCenti: Int = -1,
    val vbatMv: Int = 0,
    val ibatMa: Int = 0,
    val watt: Float = 0f,
    val vbusMv: Int = 0,
    val ibusMa: Int = 0,
    val adapterWatt: Float = 0f,
    val efficiencyPct: Int = 0,
    val tempBatC: Float = 0f,
    val tempIcC: Float? = null,
    val tempUsbC: Float? = null,
    val limiterFlags: String = "",
    val gameGuardLayer: String = "none",
    val gameGuardMa: Int = 0
)

data class GroupedMinuteBar(
    val minuteStart: Int,
    val minuteEnd: Int,
    val avgWatt: Float,
    val avgMa: Int,
    val maxTempC: Float,
    val levelStart: Int,
    val levelEnd: Int
)

data class BatteryLabEvent(
    val elapsedSeconds: Long,
    val timestampMs: Long,
    val message: String,
    val severity: String = "",
    val kind: String = "info"
)

data class SavedBatteryLabSession(
    val id: String,
    val sessionNumber: Int,
    val timestampMs: Long,
    val startTimestampMs: Long = timestampMs,
    val dateFormatted: String,
    val durationSeconds: Long,
    val startLevel: Int,
    val endLevel: Int,
    val startVoltageMv: Int,
    val endVoltageMv: Int,
    val peakWatt: Float,
    val peakCurrentMa: Int,
    val peakTempC: Float,
    val absorbedMah: Int,
    val activeStageName: String,
    val stopReason: String = "Manual",
    val milestones: List<ChargingMilestone> = emptyList(),
    val buckets: List<BatteryMinuteBucket> = emptyList(),
    val events: List<BatteryLabEvent> = emptyList(),
    val unavailableFields: List<String> = emptyList(),
    val summary: String
)

enum class BatteryLabPhase {
    IDLE,
    STARTING,
    RECORDING,
    STOPPING
}

data class BatteryLabSessionState(
    val isRunning: Boolean = false,
    val phase: BatteryLabPhase = BatteryLabPhase.IDLE,
    val startTimestampMs: Long = 0L,
    val elapsedSeconds: Long = 0L,
    val startLevel: Int = 0,
    val currentLevel: Int = 0,
    val startVoltageMv: Int = 0,
    val currentVoltageMv: Int = 0,
    val liveCurrentMa: Int = 0,
    val liveWatt: Float = 0f,
    val liveTempC: Float = 0f,
    val liveIsCharging: Boolean = false,
    val liveIsPlugged: Boolean = false,
    val liveStatus: String = "",
    val peakCurrentMa: Int = 0,
    val peakWatt: Float = 0f,
    val peakTempC: Float = 0f,
    val initialChargeCounterMah: Int = 0,
    val currentChargeCounterMah: Int = 0,
    val absorbedMah: Int = 0,
    val activeStageName: String = "Siaga",
    val activeStageDetail: String = "Sambungkan pengisi daya untuk mulai merekam.",
    val milestones: List<ChargingMilestone> = emptyList(),
    val liveCurrentSamples: List<Float> = emptyList(),
    val liveBuckets: List<BatteryMinuteBucket> = emptyList(),
    val liveEvents: List<BatteryLabEvent> = emptyList(),
    val lastCompletedSessionSummary: String? = null
)

data class BatteryZipExportResult(
    val cacheFile: File,
    val displayLocation: String,
    val sizeBytes: Long,
    val entryCount: Int,
    val savedToDownloads: Boolean
)

object BatteryLabSessionManager {

    private val _sessionState = MutableStateFlow(BatteryLabSessionState())
    val sessionState: StateFlow<BatteryLabSessionState> = _sessionState.asStateFlow()

    private val _savedSessions = MutableStateFlow<List<SavedBatteryLabSession>>(emptyList())
    val savedSessions: StateFlow<List<SavedBatteryLabSession>> = _savedSessions.asStateFlow()

    private val _sessionsLoaded = MutableStateFlow(false)
    val sessionsLoaded: StateFlow<Boolean> = _sessionsLoaded.asStateFlow()

    @Volatile
    private var lastKnownEnglish: Boolean = false

    private const val SESSIONS_FILE_NAME = "battery_lab_sessions.json"
    private const val LOGS_ROOT_DIR = "battery_lab_logs"
    const val ACTIVE_DIR_NAME = "battery_lab_active"
    private const val MAX_SAVED_SESSIONS = 20
    private const val MAX_EVENTS_PER_SESSION = 200
    private const val MAX_BUCKETS_PER_SESSION = 360
    private const val MAX_DMESG_BYTES = 1_048_576L
    private const val MAX_EVENTS_FILE_BYTES = 1_572_864L
    private const val MAX_LIVE_SAMPLES = 48
    private const val META_PERSIST_INTERVAL_MS = 15_000L

    private val DMESG_TS_REGEX = Regex("""^\[\s*(\d+(?:\.\d+)?)]""")

    @Volatile
    private var lastLoaded = false
    @Volatile
    private var lastMetaPersistMs = 0L
    @Volatile
    private var lastMetaAbsorbedMah = 0
    @Volatile
    private var pendingSeedSamples: List<Float> = emptyList()

    /** Toybox/POSIX ERE safe dmesg filter (NO \b word-boundary escapes, which fail on Android Toybox grep). */
    fun buildChargingDmesgCommand(): String =
        "dmesg 2>/dev/null | grep -iE '(^|[^a-zA-Z0-9_])(battery|charger|chg_|fuel_?gauge|pmic|vbus|ibus|jeita|thermal|typec|tcpc|usb_pd|usbpd|direct_chg|pca_dv2)([^a-zA-Z0-9_]|$)|pps_?chg|qcom_batt|bms' | tail -n 120"

    fun markStarting(
        seedSamples: List<Float> = emptyList(),
        level: Int = 0,
        voltageMv: Int = 0,
        currentMa: Int = 0,
        tempC: Float = 0f,
        watt: Float = 0f,
        isPlugged: Boolean = false,
        isCharging: Boolean = false,
        status: String = ""
    ) {
        val current = _sessionState.value
        if (current.phase == BatteryLabPhase.RECORDING || current.phase == BatteryLabPhase.STOPPING) return
        val seeds = seedSamples.takeLast(MAX_LIVE_SAMPLES)
        pendingSeedSamples = seeds
        _sessionState.update {
            it.copy(
                isRunning = false,
                phase = BatteryLabPhase.STARTING,
                currentLevel = if (level > 0) level else it.currentLevel,
                currentVoltageMv = if (voltageMv > 0) voltageMv else it.currentVoltageMv,
                liveCurrentMa = if (currentMa != 0 || it.liveCurrentMa == 0) currentMa else it.liveCurrentMa,
                liveTempC = if (tempC > 0f) tempC else it.liveTempC,
                liveWatt = if (watt > 0f) watt else it.liveWatt,
                liveIsPlugged = isPlugged,
                liveIsCharging = isCharging,
                liveStatus = status.ifBlank { it.liveStatus },
                liveCurrentSamples = if (seeds.isNotEmpty()) seeds else it.liveCurrentSamples,
                lastCompletedSessionSummary = null
            )
        }
    }

    fun markStopping() {
        _sessionState.update { cur ->
            if (cur.phase == BatteryLabPhase.IDLE && !cur.isRunning) cur
            else cur.copy(phase = BatteryLabPhase.STOPPING)
        }
    }

    fun resetToIdle(summary: String? = null) {
        pendingSeedSamples = emptyList()
        _sessionState.update {
            it.copy(
                isRunning = false,
                phase = BatteryLabPhase.IDLE,
                lastCompletedSessionSummary = summary ?: it.lastCompletedSessionSummary
            )
        }
    }

    fun consumePendingSeedSamples(): List<Float> {
        val out = pendingSeedSamples
        pendingSeedSamples = emptyList()
        return out
    }

    fun activeDir(context: Context): File =
        File(context.filesDir, ACTIVE_DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun sessionLogDir(context: Context, sessionId: String): File =
        File(File(context.filesDir, LOGS_ROOT_DIR), sessionId)

    private fun activeDateLocale(context: Context): Locale =
        if (AppLocale.isEnglish(context)) {
            AppLocale.wrap(context).resources.configuration.locales[0] ?: Locale.ENGLISH
        } else {
            Locale.forLanguageTag("id-ID")
        }

    fun loadSessions(context: Context) {
        val en = AppLocale.isEnglish(context)
        lastKnownEnglish = en
        if (!lastLoaded) {
            recoverOrphanActiveSession(context)
        }
        try {
            runCatching {
                val file = File(context.filesDir, SESSIONS_FILE_NAME)
                if (!file.exists()) {
                    _savedSessions.value = emptyList()
                    lastLoaded = true
                    return
                }
                val content = file.readText()
                if (content.isBlank()) {
                    _savedSessions.value = emptyList()
                    lastLoaded = true
                    return
                }
                val jsonArray = JSONArray(content)
                val list = mutableListOf<SavedBatteryLabSession>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val milestonesList = mutableListOf<ChargingMilestone>()
                    obj.optJSONArray("milestones")?.let { mArr ->
                        for (j in 0 until mArr.length()) {
                            val mObj = mArr.getJSONObject(j)
                            milestonesList.add(
                                ChargingMilestone(
                                    level = mObj.optInt("level", 0),
                                    elapsedSeconds = mObj.optLong("elapsedSeconds", 0L),
                                    watt = mObj.optDouble("watt", 0.0).toFloat(),
                                    currentMa = mObj.optInt("currentMa", 0),
                                    voltageMv = mObj.optInt("voltageMv", 0),
                                    tempC = mObj.optDouble("tempC", 0.0).toFloat(),
                                    stage = mObj.optString("stage", "")
                                )
                            )
                        }
                    }
                    val bucketsList = mutableListOf<BatteryMinuteBucket>()
                    obj.optJSONArray("buckets")?.let { bArr ->
                        for (j in 0 until bArr.length()) {
                            bucketsList.add(parseBucketJson(bArr.getJSONObject(j)))
                        }
                    }
                    val eventsList = mutableListOf<BatteryLabEvent>()
                    obj.optJSONArray("events")?.let { eArr ->
                        for (j in 0 until eArr.length()) {
                            eventsList.add(parseEventJson(eArr.getJSONObject(j)))
                        }
                    }
                    val unavailList = mutableListOf<String>()
                    obj.optJSONArray("unavailableFields")?.let { uArr ->
                        for (j in 0 until uArr.length()) {
                            uArr.optString(j).takeIf { it.isNotBlank() }?.let { unavailList.add(it) }
                        }
                    }
                    val ts = obj.optLong("timestampMs", System.currentTimeMillis())
                    list.add(
                        SavedBatteryLabSession(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            sessionNumber = obj.optInt("sessionNumber", i + 1),
                            timestampMs = ts,
                            startTimestampMs = obj.optLong("startTimestampMs", ts),
                            dateFormatted = obj.optString("dateFormatted", "-"),
                            durationSeconds = obj.optLong("durationSeconds", 0L),
                            startLevel = obj.optInt("startLevel", 0),
                            endLevel = obj.optInt("endLevel", 0),
                            startVoltageMv = obj.optInt("startVoltageMv", 0),
                            endVoltageMv = obj.optInt("endVoltageMv", 0),
                            peakWatt = obj.optDouble("peakWatt", 0.0).toFloat(),
                            peakCurrentMa = obj.optInt("peakCurrentMa", 0),
                            peakTempC = obj.optDouble("peakTempC", 0.0).toFloat(),
                            absorbedMah = obj.optInt("absorbedMah", 0),
                            activeStageName = obj.optString("activeStageName", if (en) "Done" else "Selesai"),
                            stopReason = obj.optString("stopReason", "Manual"),
                            milestones = milestonesList,
                            buckets = bucketsList,
                            events = eventsList,
                            unavailableFields = unavailList,
                            summary = obj.optString("summary", "")
                        )
                    )
                }
                _savedSessions.value = list
                lastLoaded = true
            }
        } finally {
            _sessionsLoaded.value = true
        }
    }

    private fun parseBucketJson(o: JSONObject): BatteryMinuteBucket = BatteryMinuteBucket(
        minute = o.optInt("m", 0),
        timestampMs = o.optLong("ts", 0L),
        elapsedSeconds = o.optLong("el", 0L),
        screenOn = o.optBoolean("scr", true),
        uiSoc = o.optInt("ui", 0),
        fgSoc = if (o.has("fg") && !o.isNull("fg")) o.optDouble("fg").toFloat() else null,
        capacityCenti = o.optInt("cc", -1),
        vbatMv = o.optInt("vb", 0),
        ibatMa = o.optInt("ib", 0),
        watt = o.optDouble("w", 0.0).toFloat(),
        vbusMv = o.optInt("vbus", 0),
        ibusMa = o.optInt("ibus", 0),
        adapterWatt = o.optDouble("aw", 0.0).toFloat(),
        efficiencyPct = o.optInt("eff", 0),
        tempBatC = o.optDouble("tb", 0.0).toFloat(),
        tempIcC = if (o.has("tic") && !o.isNull("tic")) o.optDouble("tic").toFloat() else null,
        tempUsbC = if (o.has("tusb") && !o.isNull("tusb")) o.optDouble("tusb").toFloat() else null,
        limiterFlags = o.optString("lim", ""),
        gameGuardLayer = o.optString("ggl", "none"),
        gameGuardMa = o.optInt("ggm", 0)
    )

    private fun bucketToJson(b: BatteryMinuteBucket): JSONObject = JSONObject().apply {
        put("m", b.minute)
        put("ts", b.timestampMs)
        put("el", b.elapsedSeconds)
        put("scr", b.screenOn)
        put("ui", b.uiSoc)
        if (b.fgSoc != null) put("fg", b.fgSoc.toDouble()) else put("fg", JSONObject.NULL)
        put("cc", b.capacityCenti)
        put("vb", b.vbatMv)
        put("ib", b.ibatMa)
        put("w", kotlin.math.round(b.watt.toDouble() * 100.0) / 100.0)
        put("vbus", b.vbusMv)
        put("ibus", b.ibusMa)
        put("aw", kotlin.math.round(b.adapterWatt.toDouble() * 100.0) / 100.0)
        put("eff", b.efficiencyPct)
        put("tb", kotlin.math.round(b.tempBatC.toDouble() * 10.0) / 10.0)
        if (b.tempIcC != null) put("tic", kotlin.math.round(b.tempIcC.toDouble() * 10.0) / 10.0) else put("tic", JSONObject.NULL)
        if (b.tempUsbC != null) put("tusb", kotlin.math.round(b.tempUsbC.toDouble() * 10.0) / 10.0) else put("tusb", JSONObject.NULL)
        put("lim", b.limiterFlags)
        put("ggl", b.gameGuardLayer)
        put("ggm", b.gameGuardMa)
    }

    private fun parseEventJson(o: JSONObject): BatteryLabEvent = BatteryLabEvent(
        elapsedSeconds = o.optLong("el", 0L),
        timestampMs = o.optLong("ts", 0L),
        message = o.optString("msg", ""),
        severity = o.optString("sev", ""),
        kind = o.optString("kind", "info")
    )

    private fun eventToJson(e: BatteryLabEvent): JSONObject = JSONObject().apply {
        put("el", e.elapsedSeconds)
        put("ts", e.timestampMs)
        put("msg", e.message)
        put("sev", e.severity)
        put("kind", e.kind)
    }

    private fun persistSessions(context: Context) {
        runCatching {
            val pruned = _savedSessions.value.take(MAX_SAVED_SESSIONS)
            val keptIds = pruned.map { it.id }.toSet()
            val logsRoot = File(context.filesDir, LOGS_ROOT_DIR)
            if (logsRoot.isDirectory) {
                logsRoot.listFiles()?.forEach { dir ->
                    if (dir.isDirectory && dir.name !in keptIds) dir.deleteRecursively()
                }
            }
            val file = File(context.filesDir, SESSIONS_FILE_NAME)
            val jsonArray = JSONArray()
            for (s in pruned) {
                val obj = JSONObject().apply {
                    put("id", s.id)
                    put("sessionNumber", s.sessionNumber)
                    put("timestampMs", s.timestampMs)
                    put("startTimestampMs", s.startTimestampMs)
                    put("dateFormatted", s.dateFormatted)
                    put("durationSeconds", s.durationSeconds)
                    put("startLevel", s.startLevel)
                    put("endLevel", s.endLevel)
                    put("startVoltageMv", s.startVoltageMv)
                    put("endVoltageMv", s.endVoltageMv)
                    put("peakWatt", s.peakWatt.toDouble())
                    put("peakCurrentMa", s.peakCurrentMa)
                    put("peakTempC", s.peakTempC.toDouble())
                    put("absorbedMah", s.absorbedMah)
                    put("activeStageName", s.activeStageName)
                    put("stopReason", s.stopReason)
                    put("summary", s.summary)

                    put("milestones", JSONArray().apply {
                        for (m in s.milestones) {
                            put(JSONObject().apply {
                                put("level", m.level)
                                put("elapsedSeconds", m.elapsedSeconds)
                                put("watt", m.watt.toDouble())
                                put("currentMa", m.currentMa)
                                put("voltageMv", m.voltageMv)
                                put("tempC", m.tempC.toDouble())
                                put("stage", m.stage)
                            })
                        }
                    })
                    put("buckets", JSONArray().apply {
                        for (b in s.buckets.takeLast(MAX_BUCKETS_PER_SESSION)) put(bucketToJson(b))
                    })
                    put("events", JSONArray().apply {
                        for (e in s.events.takeLast(MAX_EVENTS_PER_SESSION)) put(eventToJson(e))
                    })
                    put("unavailableFields", JSONArray().apply {
                        for (u in s.unavailableFields) put(u)
                    })
                }
                jsonArray.put(obj)
            }
            file.writeText(jsonArray.toString())
        }
    }

    fun deleteSession(context: Context, sessionId: String) {
        _savedSessions.update { list -> list.filterNot { it.id == sessionId } }
        runCatching { sessionLogDir(context, sessionId).deleteRecursively() }
        persistSessions(context)
        Toast.makeText(
            context,
            if (AppLocale.isEnglish(context)) "Session deleted" else "Sesi dihapus",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun clearAllSessions(context: Context) {
        _savedSessions.value = emptyList()
        runCatching { File(context.filesDir, SESSIONS_FILE_NAME).delete() }
        runCatching { File(context.filesDir, LOGS_ROOT_DIR).deleteRecursively() }
        Toast.makeText(
            context,
            if (AppLocale.isEnglish(context)) "History cleared" else "Riwayat dibersihkan",
            Toast.LENGTH_SHORT
        ).show()
    }

    /** Called when app restarts after an unexpected kill while a recording journal existed. */
    private fun recoverOrphanActiveSession(context: Context) {
        if (_sessionState.value.isRunning) return
        runCatching {
            val dir = File(context.filesDir, ACTIVE_DIR_NAME)
            val metaFile = File(dir, "meta.json")
            if (!metaFile.exists()) return
            val meta = JSONObject(metaFile.readText())
            val startMs = meta.optLong("startTimestampMs", 0L)
            if (startMs <= 0L) {
                dir.deleteRecursively()
                return
            }
            val minutesFile = File(dir, "minutes.jsonl")
            val eventsFile = File(dir, "events.jsonl")
            val buckets = if (minutesFile.exists()) {
                minutesFile.readLines().mapNotNull { line ->
                    runCatching { parseBucketJson(JSONObject(line)) }.getOrNull()
                }
            } else emptyList()
            val events = if (eventsFile.exists()) {
                eventsFile.readLines().mapNotNull { line ->
                    runCatching { parseEventJson(JSONObject(line)) }.getOrNull()
                }
            } else emptyList()

            val lastBucket = buckets.lastOrNull()
            val endLevel = lastBucket?.uiSoc ?: meta.optInt("startLevel", 0)
            val startLevel = meta.optInt("startLevel", endLevel)
            val dur = lastBucket?.elapsedSeconds ?: events.lastOrNull()?.elapsedSeconds ?: 1L
            val peakW = buckets.maxOfOrNull { it.watt } ?: 0f
            val peakMa = buckets.maxOfOrNull { abs(it.ibatMa) } ?: 0
            val peakT = buckets.maxOfOrNull { it.tempBatC } ?: 0f
            val id = UUID.randomUUID().toString()
            val targetLogDir = sessionLogDir(context, id).apply { mkdirs() }
            dir.listFiles()?.forEach { f ->
                if (f.isFile) runCatching { f.copyTo(File(targetLogDir, f.name), overwrite = true) }
            }
            dir.deleteRecursively()

            val existing = _savedSessions.value
            val nextNum = (existing.maxOfOrNull { it.sessionNumber } ?: 0) + 1
            val en = AppLocale.isEnglish(context)
            val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", activeDateLocale(context))
            val recovered = SavedBatteryLabSession(
                id = id,
                sessionNumber = nextNum,
                timestampMs = startMs + dur * 1000L,
                startTimestampMs = startMs,
                dateFormatted = fmt.format(Date(startMs)),
                durationSeconds = dur,
                startLevel = startLevel,
                endLevel = endLevel,
                startVoltageMv = meta.optInt("startVoltageMv", 0),
                endVoltageMv = lastBucket?.vbatMv ?: meta.optInt("startVoltageMv", 0),
                peakWatt = peakW,
                peakCurrentMa = peakMa,
                peakTempC = peakT,
                absorbedMah = meta.optInt("lastAbsorbedMah", 0),
                activeStageName = if (en) "Recovered" else "Dipulihkan",
                stopReason = if (en) "Interrupted / recovered" else "Terputus / dipulihkan",
                buckets = buckets,
                events = events,
                summary = if (en) {
                    "Auto-recovered: $startLevel% → $endLevel% (${formatDuration(dur)})"
                } else {
                    "Dipulihkan otomatis: $startLevel% → $endLevel% (${formatDuration(dur)})"
                }
            )
            _savedSessions.update { listOf(recovered) + it }
            persistSessions(context)
        }
    }

    fun beginSession(
        context: Context,
        details: BatteryDetails?,
        health: BatteryHealthStats,
        sysfsStartSnapshot: String = "",
        seedSamples: List<Float> = emptyList()
    ) {
        val now = System.currentTimeMillis()
        val curLevel = details?.level ?: 0
        val curVolt = details?.voltageMv ?: 0
        val curMa = details?.currentMa ?: 0
        val curWatt = computeWatt(details, curVolt, curMa)
        val curTemp = details?.tempC ?: 0f
        val counterMah = details?.chargeCounterMah ?: 0
        val startEv = BatteryLabEvent(
            elapsedSeconds = 0L,
            timestampMs = now,
            message = if (details?.isPlugged == true) {
                val vbus = if (details.adapterVoltageMv > 0) String.format(Locale.US, " · %.2f V", details.adapterVoltageMv / 1000f) else ""
                if (AppLocale.isEnglish(context)) "Recording started · adapter connected$vbus"
                else "Rekaman dimulai · adaptor tersambung$vbus"
            } else {
                if (AppLocale.isEnglish(context)) "Recording started · on battery"
                else "Rekaman dimulai · menggunakan baterai"
            },
            severity = "ok",
            kind = "start"
        )

        val en = AppLocale.isEnglish(context)
        lastKnownEnglish = en
        lastMetaPersistMs = now
        lastMetaAbsorbedMah = 0
        val initialSamples = (seedSamples + curMa.toFloat()).takeLast(MAX_LIVE_SAMPLES)
        pendingSeedSamples = emptyList()

        // Flip state to RECORDING BEFORE disk I/O so the UI switches instantly.
        _sessionState.value = BatteryLabSessionState(
            isRunning = true,
            phase = BatteryLabPhase.RECORDING,
            startTimestampMs = now,
            elapsedSeconds = 0L,
            startLevel = curLevel,
            currentLevel = curLevel,
            startVoltageMv = curVolt,
            currentVoltageMv = curVolt,
            liveCurrentMa = curMa,
            liveWatt = curWatt,
            liveTempC = curTemp,
            liveIsCharging = details?.isCharging == true || curMa > 50,
            liveIsPlugged = details?.isPlugged == true,
            liveStatus = details?.status.orEmpty(),
            peakCurrentMa = abs(curMa),
            peakWatt = curWatt,
            peakTempC = curTemp,
            initialChargeCounterMah = counterMah,
            currentChargeCounterMah = counterMah,
            absorbedMah = 0,
            activeStageName = resolveStageName(curLevel, curMa, details?.isPlugged == true, en),
            activeStageDetail = resolveStageDetail(curLevel, curMa, details?.isPlugged == true, en),
            milestones = emptyList(),
            liveCurrentSamples = initialSamples,
            liveBuckets = emptyList(),
            liveEvents = listOf(startEv),
            lastCompletedSessionSummary = null
        )

        val dir = activeDir(context)
        runCatching {
            dir.listFiles()?.forEach { it.delete() }
            val meta = JSONObject().apply {
                put("startTimestampMs", now)
                put("startLevel", curLevel)
                put("startVoltageMv", curVolt)
                put("initialChargeCounterMah", counterMah)
                put("lastAbsorbedMah", 0)
                put("appVersion", BuildConfig.VERSION_NAME)
                put("moduleVersion", BuildConfig.MODULE_VERSION_NAME)
                put("hardwarePlatform", details?.hardwarePlatform.orEmpty())
                put("isPropsSpoofed", details?.isPropsSpoofed == true)
                put("spoofDetails", details?.spoofDetails.orEmpty())
                put("portType", details?.portType.orEmpty())
                put("isLaptopPort", details?.isLaptopPort == true)
                put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                put("androidRelease", Build.VERSION.RELEASE)
                put("kernel", System.getProperty("os.version").orEmpty())
            }
            File(dir, "meta.json").writeText(meta.toString(2))
            if (sysfsStartSnapshot.isNotBlank()) {
                File(dir, "sysfs_start.txt").writeText(sysfsStartSnapshot)
            }
            File(dir, "events.jsonl").writeText(eventToJson(startEv).toString() + "\n")
        }
    }

    /** Writes start snapshot & enriches metadata asynchronously after RECORDING is already active. */
    fun saveStartSnapshot(
        context: Context,
        details: BatteryDetails?,
        sysfsStartSnapshot: String
    ) {
        val dir = activeDir(context)
        runCatching {
            if (sysfsStartSnapshot.isNotBlank()) {
                File(dir, "sysfs_start.txt").writeText(sysfsStartSnapshot)
            }
            val metaFile = File(dir, "meta.json")
            if (metaFile.exists() && details != null) {
                val meta = JSONObject(metaFile.readText())
                if (meta.optString("hardwarePlatform").isBlank()) {
                    meta.put("hardwarePlatform", details.hardwarePlatform)
                }
                meta.put("isPropsSpoofed", details.isPropsSpoofed)
                meta.put("spoofDetails", details.spoofDetails)
                meta.put("portType", details.portType)
                meta.put("isLaptopPort", details.isLaptopPort)
                metaFile.writeText(meta.toString(2))
            }
        }
    }

    /** Fast 1 Hz in-memory update keeping sparkline & 2x2 tiles genuinely live without disk thrashing. */
    fun updateFastSample(
        context: Context? = null,
        level: Int,
        voltageMv: Int,
        currentMa: Int,
        tempC: Float,
        chargeCounterMah: Int,
        isPlugged: Boolean,
        isCharging: Boolean,
        status: String
    ) {
        val current = _sessionState.value
        if (current.phase != BatteryLabPhase.RECORDING && !current.isRunning) return

        val now = System.currentTimeMillis()
        val elapsed = if (current.startTimestampMs > 0L) ((now - current.startTimestampMs) / 1000L).coerceAtLeast(0L) else current.elapsedSeconds + 1L
        val watt = if (voltageMv > 0 && currentMa != 0) abs((currentMa.toFloat() * voltageMv.toFloat()) / 1_000_000f) else 0f
        val peakMa = maxOf(current.peakCurrentMa, abs(currentMa))
        val peakW = maxOf(current.peakWatt, watt)
        val peakT = maxOf(current.peakTempC, tempC)
        val absorbed = if (current.initialChargeCounterMah > 0 && chargeCounterMah >= current.initialChargeCounterMah) {
            chargeCounterMah - current.initialChargeCounterMah
        } else {
            val avgMa = if (peakMa > 0) (peakMa + abs(currentMa)) / 2 else abs(currentMa)
            if (currentMa > 0) ((avgMa.toDouble() * elapsed.toDouble()) / 3600.0).toInt() else current.absorbedMah
        }
        val en = context?.let { AppLocale.isEnglish(it) } ?: lastKnownEnglish
        if (context != null) lastKnownEnglish = en
        val stageName = resolveStageName(level, currentMa, isPlugged, en)
        val stageDetail = resolveStageDetail(level, currentMa, isPlugged, en)

        val standardMilestones = listOf(20, 30, 40, 50, 60, 70, 75, 80, 85, 90, 95, 100)
        val existingLevels = current.milestones.map { it.level }.toSet()
        val newMilestones = current.milestones.toMutableList()
        for (m in standardMilestones) {
            if (level >= m && m > current.startLevel && m !in existingLevels) {
                newMilestones.add(ChargingMilestone(m, elapsed, watt, currentMa, voltageMv, tempC, stageName))
            }
        }

        _sessionState.update {
            it.copy(
                elapsedSeconds = elapsed,
                currentLevel = level,
                currentVoltageMv = voltageMv,
                liveCurrentMa = currentMa,
                liveWatt = watt,
                liveTempC = tempC,
                liveIsCharging = isCharging,
                liveIsPlugged = isPlugged,
                liveStatus = status,
                peakCurrentMa = peakMa,
                peakWatt = peakW,
                peakTempC = peakT,
                currentChargeCounterMah = if (chargeCounterMah > 0) chargeCounterMah else it.currentChargeCounterMah,
                absorbedMah = absorbed,
                activeStageName = stageName,
                activeStageDetail = stageDetail,
                milestones = newMilestones,
                liveCurrentSamples = (it.liveCurrentSamples + currentMa.toFloat()).takeLast(MAX_LIVE_SAMPLES)
            )
        }
    }

    fun appendEvent(context: Context, message: String, severity: String = "", kind: String = "change") {
        val current = _sessionState.value
        if (!current.isRunning) return
        val now = System.currentTimeMillis()
        val elapsed = if (current.startTimestampMs > 0L) ((now - current.startTimestampMs) / 1000L).coerceAtLeast(0L) else current.elapsedSeconds
        val ev = BatteryLabEvent(elapsed, now, message, severity, kind)
        _sessionState.update { it.copy(liveEvents = (it.liveEvents + ev).takeLast(MAX_EVENTS_PER_SESSION)) }
        appendJsonLine(File(activeDir(context), "events.jsonl"), eventToJson(ev).toString(), MAX_EVENTS_FILE_BYTES)
    }

    fun appendMinuteBucket(context: Context, bucket: BatteryMinuteBucket) {
        val current = _sessionState.value
        if (!current.isRunning) return
        _sessionState.update { it.copy(liveBuckets = (it.liveBuckets + bucket).takeLast(MAX_BUCKETS_PER_SESSION)) }
        appendJsonLine(File(activeDir(context), "minutes.jsonl"), bucketToJson(bucket).toString(), MAX_EVENTS_FILE_BYTES)
    }

    fun appendDmesgLines(context: Context, lines: List<String>) {
        if (lines.isEmpty()) return
        runCatching {
            val file = File(activeDir(context), "dmesg_charging.log")
            if (file.exists() && file.length() >= MAX_DMESG_BYTES) return
            file.appendText(lines.joinToString("\n") + "\n")
        }
    }

    private fun appendJsonLine(file: File, line: String, capBytes: Long) {
        runCatching {
            if (file.exists() && file.length() >= capBytes) return
            file.appendText(line + "\n")
        }
    }

    fun updateTelemetry(
        context: Context? = null,
        details: BatteryDetails?,
        health: BatteryHealthStats
    ) {
        val current = _sessionState.value
        if (!current.isRunning || details == null) return

        val now = System.currentTimeMillis()
        val elapsed = if (current.startTimestampMs > 0) ((now - current.startTimestampMs) / 1000L).coerceAtLeast(0L) else current.elapsedSeconds + 1L
        val curLevel = details.level
        val curVolt = details.voltageMv
        val curMa = details.currentMa
        val curWatt = computeWatt(details, curVolt, curMa)
        val curTemp = details.tempC
        val curCounter = details.chargeCounterMah

        val peakMa = maxOf(current.peakCurrentMa, abs(curMa))
        val peakW = maxOf(current.peakWatt, curWatt)
        val peakT = maxOf(current.peakTempC, curTemp)

        val absorbed = if (current.initialChargeCounterMah > 0 && curCounter >= current.initialChargeCounterMah) {
            curCounter - current.initialChargeCounterMah
        } else {
            val avgMa = if (peakMa > 0) (peakMa + abs(curMa)) / 2 else abs(curMa)
            if (curMa > 0) ((avgMa.toDouble() * elapsed.toDouble()) / 3600.0).toInt() else current.absorbedMah
        }

        val en = context?.let { AppLocale.isEnglish(it) } ?: lastKnownEnglish
        if (context != null) lastKnownEnglish = en
        val stageName = resolveStageName(curLevel, curMa, details.isPlugged, en)
        val stageDetail = resolveStageDetail(curLevel, curMa, details.isPlugged, en)

        val standardMilestones = listOf(20, 30, 40, 50, 60, 70, 75, 80, 85, 90, 95, 100)
        val existingLevels = current.milestones.map { it.level }.toSet()
        val newMilestones = current.milestones.toMutableList()
        for (m in standardMilestones) {
            if (curLevel >= m && m > current.startLevel && m !in existingLevels) {
                newMilestones.add(ChargingMilestone(m, elapsed, curWatt, curMa, curVolt, curTemp, stageName))
            }
        }

        _sessionState.update {
            it.copy(
                elapsedSeconds = elapsed,
                currentLevel = curLevel,
                currentVoltageMv = curVolt,
                liveCurrentMa = curMa,
                liveWatt = curWatt,
                liveTempC = curTemp,
                liveIsCharging = details.isCharging || curMa > 50,
                liveIsPlugged = details.isPlugged,
                liveStatus = details.status,
                peakCurrentMa = peakMa,
                peakWatt = peakW,
                peakTempC = peakT,
                currentChargeCounterMah = curCounter,
                absorbedMah = absorbed,
                activeStageName = stageName,
                activeStageDetail = stageDetail,
                milestones = newMilestones,
                liveCurrentSamples = (it.liveCurrentSamples + curMa.toFloat()).takeLast(MAX_LIVE_SAMPLES)
            )
        }
        if (context != null && (now - lastMetaPersistMs >= META_PERSIST_INTERVAL_MS || abs(absorbed - lastMetaAbsorbedMah) >= 5)) {
            lastMetaPersistMs = now
            lastMetaAbsorbedMah = absorbed
            runCatching {
                val metaFile = File(activeDir(context), "meta.json")
                if (metaFile.exists()) {
                    val m = JSONObject(metaFile.readText())
                    m.put("lastAbsorbedMah", absorbed)
                    metaFile.writeText(m.toString(2))
                }
            }
        }
    }

    fun finishSession(
        context: Context,
        details: BatteryDetails?,
        health: BatteryHealthStats,
        stopReason: String = "Manual",
        sysfsEndSnapshot: String = ""
    ): String? {
        val current = _sessionState.value
        if (!current.isRunning) return null

        val now = System.currentTimeMillis()
        val totalSec = if (current.startTimestampMs > 0) ((now - current.startTimestampMs) / 1000L).coerceAtLeast(1L) else current.elapsedSeconds.coerceAtLeast(1L)
        val endLevel = details?.level ?: current.currentLevel
        val deltaLevel = endLevel - current.startLevel
        val stopMsg = if (AppLocale.isEnglish(context)) {
            "Recording stopped & saved ($stopReason)"
        } else {
            "Rekaman dihentikan & disimpan ($stopReason)"
        }
        val finalEvents = (current.liveEvents + BatteryLabEvent(totalSec, now, stopMsg, "ok", "stop"))
            .takeLast(MAX_EVENTS_PER_SESSION)
        val finalBuckets = current.liveBuckets.ifEmpty {
            listOf(
                buildMinuteBucket(
                    minute = 1,
                    timestampMs = now,
                    elapsedSeconds = totalSec,
                    screenOn = true,
                    details = details,
                    fgSoc = extractFgSoc(details)
                )
            )
        }

        val unavail = mutableListOf<String>()
        if (health.designedCapacityMah <= 0) unavail.add("designed_capacity_mah")
        if (health.actualCapacityMah <= 0) unavail.add("actual_capacity_mah")
        if (health.cycleCount < 0 && (details?.cycleCount ?: -1) < 0) unavail.add("cycle_count")
        if (details == null || details.capacityCenti < 0) unavail.add("fg_soc_centi")
        if (details == null || details.cableResistanceMohm <= 0) unavail.add("cable_resistance_mohm")
        if (details == null || details.activeICName.isBlank()) unavail.add("charger_device_ic")

        val english = AppLocale.isEnglish(context)
        lastKnownEnglish = english
        val summary = if (english) {
            "Saved: ${current.startLevel}% → $endLevel% (${if (deltaLevel >= 0) "+$deltaLevel" else "$deltaLevel"}%) in ${formatDuration(totalSec)} · Peak ${String.format(Locale.US, "%.1f", current.peakTempC)}°C"
        } else {
            "Tersimpan: ${current.startLevel}% → $endLevel% (${if (deltaLevel >= 0) "+$deltaLevel" else "$deltaLevel"}%) dalam ${formatDuration(totalSec)} · Suhu tertinggi ${String.format(Locale.US, "%.1f", current.peakTempC)}°C"
        }

        val id = UUID.randomUUID().toString()
        val active = activeDir(context)
        val targetLogDir = sessionLogDir(context, id).apply { mkdirs() }
        runCatching {
            appendJsonLine(File(active, "events.jsonl"), eventToJson(finalEvents.last()).toString(), MAX_EVENTS_FILE_BYTES)
            if (sysfsEndSnapshot.isNotBlank()) {
                File(active, "sysfs_end.txt").writeText(sysfsEndSnapshot)
            }
            active.listFiles()?.forEach { f ->
                if (f.isFile) runCatching { f.copyTo(File(targetLogDir, f.name), overwrite = true) }
            }
            active.deleteRecursively()
        }

        val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", activeDateLocale(context))
        val startMs = if (current.startTimestampMs > 0L) current.startTimestampMs else now - totalSec * 1000L
        val nextNumber = (_savedSessions.value.maxOfOrNull { it.sessionNumber } ?: 0) + 1

        val saved = SavedBatteryLabSession(
            id = id,
            sessionNumber = nextNumber,
            timestampMs = now,
            startTimestampMs = startMs,
            dateFormatted = dateFormat.format(Date(startMs)),
            durationSeconds = totalSec,
            startLevel = current.startLevel,
            endLevel = endLevel,
            startVoltageMv = current.startVoltageMv,
            endVoltageMv = details?.voltageMv ?: current.currentVoltageMv,
            peakWatt = current.peakWatt,
            peakCurrentMa = current.peakCurrentMa,
            peakTempC = current.peakTempC,
            absorbedMah = current.absorbedMah,
            activeStageName = current.activeStageName,
            stopReason = stopReason,
            milestones = current.milestones,
            buckets = finalBuckets,
            events = finalEvents,
            unavailableFields = unavail,
            summary = summary
        )

        _savedSessions.update { listOf(saved) + it }
        persistSessions(context)
        _sessionState.update {
            it.copy(
                isRunning = false,
                phase = BatteryLabPhase.IDLE,
                elapsedSeconds = totalSec,
                liveEvents = finalEvents,
                liveBuckets = finalBuckets,
                lastCompletedSessionSummary = summary
            )
        }
        return id
    }

    /** Appends end snapshot & final dmesg lines directly into the finalized session folder without blocking Stop UI. */
    fun saveEndArtifacts(
        context: Context,
        sessionId: String,
        sysfsEndSnapshot: String,
        dmesgLines: List<String> = emptyList()
    ) {
        runCatching {
            val targetLogDir = sessionLogDir(context, sessionId).apply { mkdirs() }
            if (sysfsEndSnapshot.isNotBlank()) {
                File(targetLogDir, "sysfs_end.txt").writeText(sysfsEndSnapshot)
            }
            if (dmesgLines.isNotEmpty()) {
                val dmesgFile = File(targetLogDir, "dmesg_charging.log")
                if (!dmesgFile.exists() || dmesgFile.length() < MAX_DMESG_BYTES) {
                    dmesgFile.appendText(dmesgLines.joinToString("\n") + "\n")
                }
            }
        }
    }

    fun resetSession() {
        _sessionState.value = BatteryLabSessionState()
    }

    fun computeWatt(details: BatteryDetails?, voltMv: Int, curMa: Int): Float {
        if (details != null && details.chargerWatt > 0f) return details.chargerWatt
        val raw = (voltMv.toLong() * curMa.toLong()) / 1_000_000f
        return abs(raw)
    }

    fun extractFgSoc(details: BatteryDetails?): Float? {
        val c = details?.capacityCenti ?: -1
        return if (c in 0..10_000) c / 100f else null
    }

    fun buildLimiterFlags(details: BatteryDetails?): String {
        if (details == null) return ""
        val flags = mutableListOf<String>()
        if (details.isEmergencyGuardActive) flags += "emergency_guard"
        if (details.isSmartLimitLatched) flags += "smart_limit"
        if (details.isOvernightBypassLatched) flags += "overnight_bypass"
        if (details.isBypassActive) flags += "bypass"
        if (details.isSmartTaperingActive) flags += "smart_tapering"
        if (details.isNightGentleActive) flags += "night_gentle"
        if (details.kernelRfcFastTa) flags += "fast_ta"
        if (details.gameChargeGuardLayer.isNotBlank() && details.gameChargeGuardLayer != "none") {
            flags += "game_guard:${details.gameChargeGuardLayer}"
        }
        return flags.joinToString("|")
    }

    fun buildMinuteBucket(
        minute: Int,
        timestampMs: Long,
        elapsedSeconds: Long,
        screenOn: Boolean,
        details: BatteryDetails?,
        fgSoc: Float?
    ): BatteryMinuteBucket {
        val tempIc = details?.thermalZoneMatrix?.firstOrNull {
            val k = it.first.lowercase(Locale.ROOT)
            k.contains("pmic") || k.contains("charger") || k.contains("chg")
        }?.second
        val tempUsb = details?.thermalZoneMatrix?.firstOrNull {
            val k = it.first.lowercase(Locale.ROOT)
            k.contains("usb") || k.contains("board") || k.contains("skin") || k.contains("ap")
        }?.second
        val vbat = details?.voltageMv ?: 0
        val ibat = details?.currentMa ?: 0
        return BatteryMinuteBucket(
            minute = minute,
            timestampMs = timestampMs,
            elapsedSeconds = elapsedSeconds,
            screenOn = screenOn,
            uiSoc = details?.level ?: 0,
            fgSoc = fgSoc,
            capacityCenti = details?.capacityCenti ?: -1,
            vbatMv = vbat,
            ibatMa = ibat,
            watt = computeWatt(details, vbat, ibat),
            vbusMv = details?.adapterVoltageMv ?: 0,
            ibusMa = details?.adapterCurrentMa ?: 0,
            adapterWatt = details?.adapterWatt ?: 0f,
            efficiencyPct = details?.chargingEfficiencyPercent ?: 0,
            tempBatC = details?.tempC ?: 0f,
            tempIcC = tempIc,
            tempUsbC = tempUsb,
            limiterFlags = buildLimiterFlags(details),
            gameGuardLayer = details?.gameChargeGuardLayer ?: "none",
            gameGuardMa = details?.gameChargeGuardMa ?: 0
        )
    }

    /** Zero hardcoded charger IC names — purely behavioral stages. */
    @JvmOverloads
    fun resolveStageName(level: Int, currentMa: Int, isPlugged: Boolean, english: Boolean = false): String = when {
        level >= 100 && (!isPlugged || currentMa < 200) -> if (english) "Auto stop" else "Berhenti otomatis"
        !isPlugged -> if (english) "Standby" else "Siaga"
        level >= 92 -> if (english) "Gentle top-off" else "Pengisian halus"
        level >= 85 -> if (english) "Thermal adjust" else "Penyesuaian suhu"
        else -> if (english) "Fast charge" else "Isi cepat"
    }

    @JvmOverloads
    fun resolveStageDetail(level: Int, currentMa: Int, isPlugged: Boolean, english: Boolean = false): String = when {
        level >= 100 && (!isPlugged || currentMa < 200) -> if (english) {
            "Power is cut off when full so the battery stays cool."
        } else {
            "Arus diputus saat penuh agar baterai tidak panas."
        }
        !isPlugged -> if (english) {
            "Connect a charger to start measuring power."
        } else {
            "Sambungkan pengisi daya untuk mulai mengukur daya."
        }
        level >= 92 -> if (english) {
            "Slows down near full to help protect battery lifespan."
        } else {
            "Melambat mendekati penuh untuk menjaga umur baterai."
        }
        level >= 85 -> if (english) {
            "Power steps down gently to keep temperature comfortable."
        } else {
            "Daya diturunkan pelan agar suhu tetap nyaman."
        }
        else -> if (english) {
            "Higher power while the battery stays cool."
        } else {
            "Daya tinggi selama baterai masih sejuk."
        }
    }

    fun friendlyStageName(raw: String, english: Boolean): String {
        val low = raw.lowercase(Locale.ROOT)
        return when {
            low.contains("autocut") || low.contains("berhenti") || low.contains("auto stop") || low.contains("saturation") ->
                if (english) "Auto stop" else "Berhenti otomatis"
            low.contains("tapering") || low.contains("penjenuhan") || low.contains("halus") || low.contains("gentle") ->
                if (english) "Gentle top-off" else "Pengisian halus"
            low.contains("balanced") || low.contains("buck") || low.contains("adaptif") || low.contains("suhu") || low.contains("thermal") ->
                if (english) "Thermal adjust" else "Penyesuaian suhu"
            low.contains("rapid") || low.contains("direct") || low.contains("high-rate") || low.contains("cepat") || low.contains("fast") ->
                if (english) "Fast charge" else "Isi cepat"
            low.contains("dipulihkan") || low.contains("recovered") ->
                if (english) "Recovered" else "Dipulihkan"
            low.contains("standby") || low.contains("siaga") ->
                if (english) "Standby" else "Siaga"
            else -> raw.ifBlank { if (english) "Done" else "Selesai" }
        }
    }

    private fun humanizeLimiterFlags(raw: String, english: Boolean): String {
        if (raw.isBlank()) return if (english) "None" else "Tidak aktif"
        val labels = raw.split('|').mapNotNull { token ->
            val t = token.trim()
            if (t.isBlank()) return@mapNotNull null
            when {
                t == "emergency_guard" -> if (english) "Thermal safety guard" else "Pengaman suhu darurat"
                t == "smart_limit" -> if (english) "Charge limit reached" else "Batas isi tercapai"
                t == "overnight_bypass" -> if (english) "Overnight bypass" else "Bypass semalaman"
                t == "bypass" -> if (english) "Bypass charging" else "Bypass daya"
                t == "smart_tapering" -> if (english) "Gentle taper" else "Pelambatan halus"
                t == "night_gentle" -> if (english) "Night gentle mode" else "Mode lembut malam"
                t == "fast_ta" -> if (english) "Fast adapter mode" else "Mode adaptor cepat"
                t.startsWith("game_guard:") -> if (english) "Game heat guard" else "Pengaman suhu game"
                else -> t.replace('_', ' ').replace(':', ' ')
            }
        }
        return labels.distinct().joinToString(", ").ifBlank { if (english) "None" else "Tidak aktif" }
    }

    private fun localizeStopReason(raw: String, english: Boolean): String {
        val low = raw.lowercase(Locale.ROOT)
        return when {
            low.contains("terputus") || low.contains("interrupted") || low.contains("recovered") || low.contains("dipulihkan") ->
                if (english) "Interrupted / recovered" else "Terputus / dipulihkan"
            low == "manual" -> "Manual"
            else -> raw.ifBlank { "Manual" }
        }
    }

    fun formatDuration(totalSec: Long): String {
        val safe = totalSec.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /** Pure helper: keeps <=12 bars on >16-min sessions while preserving peak temp spikes. */
    fun groupMinuteBuckets(buckets: List<BatteryMinuteBucket>, maxBars: Int = 12): Pair<List<GroupedMinuteBar>, Int> {
        if (buckets.isEmpty()) return emptyList<GroupedMinuteBar>() to 1
        if (buckets.size <= 16) {
            return buckets.map {
                GroupedMinuteBar(
                    minuteStart = it.minute,
                    minuteEnd = it.minute,
                    avgWatt = it.watt,
                    avgMa = abs(it.ibatMa),
                    maxTempC = it.tempBatC,
                    levelStart = it.uiSoc,
                    levelEnd = it.uiSoc
                )
            } to 1
        }
        val step = ceil(buckets.size.toDouble() / maxBars.coerceAtLeast(1)).toInt()
        val grouped = buckets.chunked(step).map { slice ->
            GroupedMinuteBar(
                minuteStart = slice.first().minute,
                minuteEnd = slice.last().minute,
                avgWatt = slice.map { it.watt }.average().toFloat(),
                avgMa = slice.map { abs(it.ibatMa) }.average().toInt(),
                maxTempC = slice.maxOf { it.tempBatC },
                levelStart = slice.first().uiSoc,
                levelEnd = slice.last().uiSoc
            )
        }
        return grouped to step
    }

    /** Pure helper: deduplicates incremental kernel dmesg lines using [seconds.micros] cursor. */
    fun filterNewChargingDmesgLines(rawLines: List<String>, lastCursorSec: Double): Pair<List<String>, Double> {
        var maxTs = lastCursorSec
        val out = mutableListOf<String>()
        for (line in rawLines) {
            val trimmed = line.trimEnd()
            if (trimmed.isBlank()) continue
            val ts = DMESG_TS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (ts != null) {
                if (ts <= lastCursorSec) continue
                if (ts > maxTs) maxTs = ts
            } else if (lastCursorSec >= 0.0) {
                continue
            }
            out += trimmed
        }
        return out to maxTs
    }

    fun buildMinutesCsv(buckets: List<BatteryMinuteBucket>): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("minute,timestamp,elapsed_s,screen_on,ui_soc,fg_soc,capacity_centi,vbat_mv,ibat_ma,watt,vbus_mv,ibus_ma,adapter_watt,efficiency_pct,temp_bat_c,temp_ic_c,temp_usb_c,limiter_flags,game_guard_layer,game_guard_ma")
        for (b in buckets) {
            val ts = if (b.timestampMs > 0L) iso.format(Date(b.timestampMs)) else ""
            val fg = b.fgSoc?.let { String.format(Locale.US, "%.2f", it) } ?: ""
            val tIc = b.tempIcC?.let { String.format(Locale.US, "%.1f", it) } ?: ""
            val tUsb = b.tempUsbC?.let { String.format(Locale.US, "%.1f", it) } ?: ""
            val flags = b.limiterFlags.replace(",", ";")
            sb.appendLine(
                listOf(
                    b.minute, ts, b.elapsedSeconds, b.screenOn, b.uiSoc, fg, b.capacityCenti,
                    b.vbatMv, b.ibatMa, String.format(Locale.US, "%.2f", b.watt),
                    b.vbusMv, b.ibusMa, String.format(Locale.US, "%.2f", b.adapterWatt),
                    b.efficiencyPct, String.format(Locale.US, "%.1f", b.tempBatC),
                    tIc, tUsb, flags, b.gameGuardLayer, b.gameGuardMa
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun buildBatteryReportText(
        session: SavedBatteryLabSession,
        health: BatteryHealthStats,
        details: BatteryDetails?,
        chargingConfig: ChargingConfig?,
        english: Boolean
    ): String {
        val unavail = if (english) "Unavailable" else "Tidak tersedia"
        val hasDesign = health.designedCapacityMah > 0
        val hasActual = health.actualCapacityMah > 0
        val capDesign = if (hasDesign) "${health.designedCapacityMah} mAh" else unavail
        val capActual = if (hasActual) "${health.actualCapacityMah} mAh" else unavail
        val ratio = if (hasDesign && hasActual) "${((health.actualCapacityMah.toFloat() / health.designedCapacityMah) * 100f).toInt().coerceIn(1, 100)}%" else "—"
        val cycles = when {
            health.cycleCount >= 0 -> health.cycleCount.toString()
            details != null && details.cycleCount >= 0 -> details.cycleCount.toString()
            else -> unavail
        }
        val lastBucket = session.buckets.lastOrNull()
        val uiSoc = lastBucket?.uiSoc ?: session.endLevel
        val fgSocStr = lastBucket?.fgSoc?.let { String.format(Locale.US, "%.2f%%", it) } ?: unavail
        val deltaSoc = lastBucket?.fgSoc?.let {
            val d = uiSoc - it
            String.format(Locale.US, "%+.2f%%", d)
        } ?: "—"
        val centiStr = lastBucket?.capacityCenti?.takeIf { it >= 0 }?.let { String.format(Locale.US, "%.2f%%", it / 100f) } ?: unavail
        val chargerIc = details?.activeICName?.takeIf { it.isNotBlank() } ?: unavail
        val protocol = details?.fastChargeProtocol?.takeIf { it.isNotBlank() } ?: unavail
        val vbusStr = lastBucket?.vbusMv?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.2f V", it / 1000f) } ?: unavail
        val ibusStr = lastBucket?.ibusMa?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.2f A (%.1f W)", it / 1000f, lastBucket.adapterWatt) } ?: unavail
        val effStr = lastBucket?.efficiencyPct?.takeIf { it > 0 }?.let { "$it%" } ?: "—"
        val cableR = details?.cableResistanceMohm?.takeIf { it > 0 }?.let { raw ->
            val mohm = if (raw > 10_000) raw / 1000 else raw
            "$mohm mΩ"
        } ?: unavail
        val maxLimit = chargingConfig?.maxBatteryPercent ?: 100
        val modeLbl = when {
            chargingConfig?.bypassEnabled == true -> if (english) "Bypass" else "Bypass"
            chargingConfig?.extremeChargingEnabled == true -> if (english) "Extreme" else "Ekstrem"
            else -> if (english) "Auto" else "Otomatis"
        }
        val activeLimits = humanizeLimiterFlags(lastBucket?.limiterFlags.orEmpty(), english)
        val stopReasonLbl = localizeStopReason(session.stopReason, english)
        val tempIcStr = lastBucket?.tempIcC?.let { String.format(Locale.US, "%.1f °C", it) } ?: unavail
        val tempUsbStr = lastBucket?.tempUsbC?.let { String.format(Locale.US, "%.1f °C", it) } ?: unavail
        val minUnit = if (english) "m" else "mnt"

        val sampleBuckets = if (session.buckets.size > 6) {
            listOf(
                session.buckets.first(),
                session.buckets[(session.buckets.size * 0.35).toInt()],
                session.buckets[(session.buckets.size * 0.70).toInt()],
                session.buckets.last()
            )
        } else session.buckets.takeLast(4)

        val sb = StringBuilder()
        sb.appendLine(if (english) "Lynx Charging Report — Session #${session.sessionNumber}" else "Laporan Pengisian Lynx — Sesi #${session.sessionNumber}")
        sb.appendLine("${session.dateFormatted} · ${session.startLevel}% → ${session.endLevel}% (${formatDuration(session.durationSeconds)})")
        sb.appendLine()
        sb.appendLine(if (english) "1. Battery percentage" else "1. Persentase baterai")
        sb.appendLine("  ${if (english) "Displayed level" else "Persentase layar"}: $uiSoc%")
        sb.appendLine("  ${if (english) "Sensor reading" else "Pembacaan sensor"}: $fgSocStr (${if (english) "level drift" else "selisih persen"} $deltaSoc)")
        sb.appendLine("  ${if (english) "Fine reading" else "Pembacaan halus"}: $centiStr")
        sb.appendLine("  ${if (english) "Reading source" else "Sumber pembacaan"}: ${details?.preciseSocSource?.takeIf { it.isNotBlank() }?.replace('_', ' ') ?: unavail}")
        sb.appendLine()
        sb.appendLine(if (english) "2. Adapter, power & cable" else "2. Adaptor, daya & kabel")
        sb.appendLine("  ${if (english) "Charger device" else "Perangkat pengisi"}: $chargerIc")
        sb.appendLine("  ${if (english) "Protocol" else "Protokol"}: $protocol")
        sb.appendLine("  ${if (english) "Adapter input" else "Masukan adaptor"}: $vbusStr / $ibusStr")
        sb.appendLine("  ${if (english) "Peak battery power" else "Daya tertinggi"}: ${String.format(Locale.US, "%.1f W", session.peakWatt)} · ${session.peakCurrentMa} mA (${if (english) "efficiency" else "efisiensi"} $effStr)")
        sb.appendLine("  ${if (english) "Cable resistance" else "Hambatan kabel"}: $cableR")
        sb.appendLine()
        sb.appendLine(if (english) "3. Active power limits" else "3. Pembatas daya aktif")
        sb.appendLine("  ${if (english) "Charge limit" else "Batas isi daya"}: $maxLimit%")
        sb.appendLine("  Mode: $modeLbl")
        sb.appendLine("  ${if (english) "Active limits" else "Pembatas aktif"}: $activeLimits")
        sb.appendLine("  ${if (english) "Stop reason" else "Alasan berhenti"}: $stopReasonLbl")
        sb.appendLine()
        sb.appendLine(if (english) "4. Temperatures & sensors" else "4. Suhu & sensor")
        sb.appendLine("  ${if (english) "Peak battery" else "Baterai tertinggi"}: ${String.format(Locale.US, "%.1f °C", session.peakTempC)}")
        sb.appendLine("  ${if (english) "Charging chip" else "Chip pengisi"}: $tempIcStr")
        sb.appendLine("  ${if (english) "USB port / Board" else "Port USB / papan"}: $tempUsbStr")
        sb.appendLine()
        sb.appendLine(if (english) "5. Per-minute samples" else "5. Ringkasan per menit")
        if (sampleBuckets.isEmpty()) {
            sb.appendLine("  $unavail")
        } else {
            for (b in sampleBuckets) {
                sb.appendLine(String.format(Locale.US, "  %3d %s  %4.1f W  %+5d mA  %4.1f°C  %3d%%", b.minute, minUnit, b.watt, b.ibatMa, b.tempBatC, b.uiSoc))
            }
        }
        sb.appendLine()
        sb.appendLine(if (english) "6. Key events (between minutes)" else "6. Kejadian penting (antar menit)")
        if (session.events.isEmpty()) {
            sb.appendLine("  $unavail")
        } else {
            for (e in session.events.takeLast(40)) {
                sb.appendLine("  ${formatDuration(e.elapsedSeconds)}  ${e.message}")
            }
        }
        sb.appendLine()
        sb.appendLine(if (english) "7. Capacity & cycles" else "7. Kapasitas & siklus")
        sb.appendLine("  ${if (english) "Original" else "Awal (pabrik)"}: $capDesign")
        sb.appendLine("  ${if (english) "Current" else "Sekarang"}: $capActual ($ratio)")
        sb.appendLine("  ${if (english) "Charge cycles" else "Siklus isi daya"}: $cycles")
        sb.appendLine()
        sb.appendLine(if (english) "8. Complete .zip archive" else "8. Isi arsip lengkap (.zip)")
        sb.appendLine(
            if (english) {
                "  Includes 9 files: summary report, session info, per-minute log, event timeline, kernel charging log, daemon charging log, start/end sensor snapshots, and charging settings."
            } else {
                "  Berisi 9 berkas: ringkasan laporan, info sesi, catatan per menit, daftar kejadian penting, log pengisian sistem, log layanan, kondisi awal/akhir sensor, dan pengaturan isi daya."
            }
        )
        return sb.toString().trimEnd()
    }

    fun copyReportToClipboard(
        context: Context,
        session: SavedBatteryLabSession,
        health: BatteryHealthStats,
        details: BatteryDetails?,
        chargingConfig: ChargingConfig?
    ): Boolean {
        val en = AppLocale.isEnglish(context)
        val text = buildBatteryReportText(session, health, details, chargingConfig, en)
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val label = if (en) "Lynx Battery Report #${session.sessionNumber}" else "Laporan Baterai Lynx #${session.sessionNumber}"
        cb.setPrimaryClip(ClipData.newPlainText(label, text))
        return true
    }

    suspend fun exportSessionZip(
        context: Context,
        session: SavedBatteryLabSession,
        health: BatteryHealthStats,
        details: BatteryDetails?,
        chargingConfig: ChargingConfig?
    ): BatteryZipExportResult? = withContext(Dispatchers.IO) {
        runCatching {
            val english = AppLocale.isEnglish(context)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(session.timestampMs))
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Retention cap: keep only 3 latest ZIPs in cacheDir/exports/
            exportDir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("Lynx_Battery_") && it.name.endsWith(".zip") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(2)
                ?.forEach { it.delete() }
            val baseName = "Lynx_Battery_S${session.sessionNumber}_$stamp"
            var zipFile = File(exportDir, "$baseName.zip")
            var suffix = 2
            while (zipFile.exists()) {
                zipFile = File(exportDir, "${baseName}_$suffix.zip")
                suffix++
            }

            val logDir = sessionLogDir(context, session.id)
            val metaJson = runCatching {
                val f = File(logDir, "meta.json")
                val base = if (f.exists()) JSONObject(f.readText()) else JSONObject()
                base.apply {
                    put("sessionNumber", session.sessionNumber)
                    put("startTimestampMs", session.startTimestampMs)
                    put("endTimestampMs", session.timestampMs)
                    put("dateFormatted", session.dateFormatted)
                    put("durationSeconds", session.durationSeconds)
                    put("startLevel", session.startLevel)
                    put("endLevel", session.endLevel)
                    put("stopReason", session.stopReason)
                    put("peakWatt", session.peakWatt.toDouble())
                    put("peakCurrentMa", session.peakCurrentMa)
                    put("peakTempC", session.peakTempC.toDouble())
                    put("absorbedMah", session.absorbedMah)
                    put("appVersion", BuildConfig.VERSION_NAME)
                    put("moduleVersion", BuildConfig.MODULE_VERSION_NAME)
                    if (!has("deviceModel")) put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    if (!has("androidRelease")) put("androidRelease", Build.VERSION.RELEASE)
                    if (!has("kernel")) put("kernel", System.getProperty("os.version").orEmpty())
                    if (!has("hardwarePlatform")) put("hardwarePlatform", details?.hardwarePlatform.orEmpty())
                    if (!has("isPropsSpoofed")) put("isPropsSpoofed", details?.isPropsSpoofed == true)
                    if (!has("spoofDetails")) put("spoofDetails", details?.spoofDetails.orEmpty())
                    if (!has("portType")) put("portType", details?.portType.orEmpty())
                    if (!has("isLaptopPort")) put("isLaptopPort", details?.isLaptopPort == true)
                }.toString(2)
            }.getOrDefault("{}")

            val sysfsStart = File(logDir, "sysfs_start.txt").takeIf { it.exists() }?.readText()
                ?: if (english) "[Start snapshot unavailable for this session]" else "[Snapshot awal tidak tersedia untuk sesi ini]"
            val sysfsEnd = File(logDir, "sysfs_end.txt").takeIf { it.exists() }?.readText()
                ?: if (english) "[End snapshot unavailable for this session]" else "[Snapshot akhir tidak tersedia untuk sesi ini]"
            val dmesgCharging = File(logDir, "dmesg_charging.log").takeIf { it.exists() }?.readText()
                ?.takeIf { it.isNotBlank() }
                ?: if (english) "[No kernel charging log captured]" else "[Tidak ada log kernel pengisian yang terekam]"

            // Extract charging-only slice from lynxd log (redacted of any secrets).
            val lynxdCharging = runCatching {
                val cand = LogDiagnosticsRepository.candidateDaemonLogPaths()
                    .firstOrNull { Shell.cmd("[ -s '$it' ]").exec().isSuccess }
                if (cand == null) {
                    if (english) "[Daemon log unavailable]" else "[Log daemon tidak tersedia]"
                } else {
                    val lines = Shell.cmd("tail -n 600 '$cand' 2>/dev/null").exec().out
                    val filtered = lines.filter {
                        it.contains("charg", ignoreCase = true) ||
                            it.contains("battery", ignoreCase = true) ||
                            it.contains("pengisian", ignoreCase = true) ||
                            it.contains("bypass", ignoreCase = true) ||
                            it.contains("thermal", ignoreCase = true) ||
                            it.contains("hyper", ignoreCase = true)
                    }
                    LynxFeedbackClient.redactSecrets(
                        filtered.ifEmpty { listOf(if (english) "[No charging entries in daemon log]" else "[Tidak ada entri pengisian di log daemon]") }
                            .joinToString("\n")
                    )
                }
            }.getOrDefault(if (english) "[Unavailable]" else "[Tidak tersedia]")

            val eventsJsonl = File(logDir, "events.jsonl").takeIf { it.exists() }?.readText()
                ?.takeIf { it.isNotBlank() }
                ?: session.events.joinToString("\n") { eventToJson(it).toString() }

            val settingsJson = JSONObject().apply {
                put("max_battery_percent", chargingConfig?.maxBatteryPercent ?: 100)
                put("high_current_target_percent", chargingConfig?.highCurrentTargetPercent ?: 100)
                put("charging_mode", chargingConfig?.chargingMode ?: "standard")
                put("bypass_enabled", chargingConfig?.bypassEnabled == true)
                put("extreme_charging_enabled", chargingConfig?.extremeChargingEnabled == true)
                put("smart_tapering_enabled", chargingConfig?.smartTaperingEnabled ?: true)
                put("emergency_temp_guard_enabled", chargingConfig?.emergencyTempGuardEnabled ?: true)
                put("temp_cutoff_c", chargingConfig?.tempCutoffC ?: 45)
                put("limit_current_ma", chargingConfig?.limitCurrentMa ?: 6000)
                put("designed_capacity_mah", if (health.designedCapacityMah > 0) health.designedCapacityMah else JSONObject.NULL)
                put("actual_capacity_mah", if (health.actualCapacityMah > 0) health.actualCapacityMah else JSONObject.NULL)
                put("cycle_count", when {
                    health.cycleCount >= 0 -> health.cycleCount
                    details != null && details.cycleCount >= 0 -> details.cycleCount
                    else -> JSONObject.NULL
                })
                put("unavailable_fields", JSONArray(session.unavailableFields))
            }.toString(2)

            val reportText = buildBatteryReportText(session, health, details, chargingConfig, english)
            val minutesCsv = buildMinutesCsv(session.buckets)

            var count = 0
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                fun put(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(LynxFeedbackClient.redactSecrets(content).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    count++
                }
                put("report.txt", reportText)
                put("metadata.json", metaJson)
                put("minutes.csv", minutesCsv)
                put("events.jsonl", eventsJsonl)
                put("dmesg_charging.log", dmesgCharging)
                put("lynxd_charging.log", lynxdCharging)
                put("sysfs_start.txt", sysfsStart)
                put("sysfs_end.txt", sysfsEnd)
                put("settings.json", settingsJson)
            }

            val dlPath = saveCopyToDownloads(context, zipFile)
            BatteryZipExportResult(
                cacheFile = zipFile,
                displayLocation = dlPath ?: zipFile.name,
                sizeBytes = zipFile.length(),
                entryCount = count,
                savedToDownloads = dlPath != null
            )
        }.getOrNull()
    }

    private fun saveCopyToDownloads(context: Context, sourceZip: File): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sourceZip.name)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                sourceZip.inputStream().use { input -> input.copyTo(out) }
            } ?: return null
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Download/${sourceZip.name}"
        } else {
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dl.exists()) dl.mkdirs()
            sourceZip.copyTo(File(dl, sourceZip.name), overwrite = true)
            "Download/${sourceZip.name}"
        }
    }.getOrNull()

    fun shareZipFile(context: Context, file: File) {
        runCatching {
            val english = AppLocale.isEnglish(context)
            val subject = if (english) "Lynx Battery Report" else "Laporan Baterai Lynx"
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                clipData = ClipData.newRawUri(subject, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(
                Intent.createChooser(
                    intent,
                    if (english) "Share battery report" else "Bagikan laporan baterai"
                ).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }
}
