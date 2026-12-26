package com.noir.lynx.hardware

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DetailedTripPoint(
    val index: Int,
    val path: String,
    val tempMilliC: Long,
    val isWritable: Boolean
)

data class DetailedThermalZone(
    val id: Int,
    val type: String,
    val tempC: Float,
    val mode: String,
    val isModeWritable: Boolean,
    val policy: String,
    val isPolicyWritable: Boolean,
    val tripPoints: List<DetailedTripPoint>
) {
    val hasWritableTripPoints: Boolean get() = tripPoints.any { it.isWritable }
    val isAnyWritable: Boolean get() = isModeWritable || isPolicyWritable || hasWritableTripPoints
}

data class ThermalCapabilities(
    val socVendor: String = "generic",         // "mediatek", "qcom", "generic"
    val totalZones: Int = 0,
    val writableZonesCount: Int = 0,
    val totalTripPointsCount: Int = 0,
    val writableTripPointsCount: Int = 0,
    val hasPpm: Boolean = false,
    val hasEara: Boolean = false,
    val hasClatm: Boolean = false,
    val hasMsmThermal: Boolean = false,
    val hasBcl: Boolean = false,
    val hasSconfig: Boolean = false,
    val hasJoyose: Boolean = false,
    val hasGos: Boolean = false,
    val supportedModes: List<String> = listOf("default", "stable"),
    val zones: List<DetailedThermalZone> = emptyList(),
    val rawReport: String = ""
)

/**
 * ThermalCapabilityDetector — Non-destructive hardware discovery phase.
 * Scans kernel thermal architecture, driver nodes, and write permissions
 * without making premature assumptions about universal sysfs availability.
 */
object ThermalCapabilityDetector {

    @Volatile
    private var cachedCaps: ThermalCapabilities? = null

    suspend fun detect(forceRefresh: Boolean = false): ThermalCapabilities = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedCaps != null) {
            return@withContext cachedCaps!!
        }
        try {
            val lynxdPath = com.noir.lynx.data.LynxRepository.getLynxdPath()
            val canExec = com.noir.lynx.data.LynxRepository.isLynxdAvailable()
            if (canExec) {
                val res = Shell.cmd("'$lynxdPath' thermal status 2>/dev/null").exec()
                if (res.isSuccess && res.out.isNotEmpty()) {
                    val raw = res.out.joinToString("\n").trim()
                    if (raw.startsWith("{")) {
                        val root = org.json.JSONObject(raw)
                        val zonesJson = root.optJSONArray("thermal_zones")
                            ?: root.optJSONArray("zones")
                            ?: org.json.JSONArray()
                        val writabilityMap = probeZoneWritabilityAndPolicies()
                        val zonesList = mutableListOf<DetailedThermalZone>()
                        var totalTripPoints = 0
                        var writableTripPoints = 0

                        for (i in 0 until zonesJson.length()) {
                            val z = zonesJson.optJSONObject(i) ?: continue
                            val id = z.optInt("id", i)
                            val type = z.optString("type", "unknown")
                            val tempC = z.optDouble("temp_c", 0.0).toFloat()
                            val mode = z.optString("mode", "enabled")
                            val tripPointsJson = z.optJSONArray("trip_points") ?: org.json.JSONArray()
                            val tripList = mutableListOf<DetailedTripPoint>()

                            for (j in 0 until tripPointsJson.length()) {
                                val tp = tripPointsJson.optJSONObject(j) ?: continue
                                val tpId = tp.optInt("id", j)
                                val tpTemp = tp.optLong("temp", 0L)
                                val tpPath = "/sys/class/thermal/thermal_zone$id/trip_point_${tpId}_temp"
                                val tpWritable = writabilityMap.writablePaths.contains(tpPath)
                                tripList.add(
                                    DetailedTripPoint(
                                        index = tpId,
                                        path = tpPath,
                                        tempMilliC = tpTemp,
                                        isWritable = tpWritable
                                    )
                                )
                                totalTripPoints++
                                if (tpWritable) writableTripPoints++
                            }

                            val modePath = "/sys/class/thermal/thermal_zone$id/mode"
                            val policyPath = "/sys/class/thermal/thermal_zone$id/policy"
                            zonesList.add(
                                DetailedThermalZone(
                                    id = id,
                                    type = type,
                                    tempC = tempC,
                                    mode = mode,
                                    isModeWritable = writabilityMap.writablePaths.contains(modePath),
                                    policy = writabilityMap.policies[id] ?: "unknown",
                                    isPolicyWritable = writabilityMap.writablePaths.contains(policyPath),
                                    tripPoints = tripList
                                )
                            )
                        }

                        val vendor = com.noir.lynx.data.LynxRepository.getSocPlatformName().lowercase()
                        val capFlags = probeThermalPlatformFlags()
                        val hasPpm = capFlags.contains("ppm=1")
                        val hasEara = capFlags.contains("eara=1")
                        val hasClatm = capFlags.contains("clatm=1")
                        val hasMsm = capFlags.contains("msm=1")
                        val hasBcl = capFlags.contains("bcl=1")
                        val hasSconfig = capFlags.contains("sconfig=1")
                        val hasJoyose = capFlags.contains("joyose=1")
                        val hasGos = capFlags.contains("gos=1")

                        val writableZones = zonesList.count { it.isAnyWritable }
                        val modes = mutableListOf("default", "stable")
                        if (writableZones > 0 || hasPpm || hasMsm || hasJoyose || hasGos) {
                            modes.add("performance")
                            modes.add("hardware_safety_dominant")
                        }

                        val caps = ThermalCapabilities(
                            socVendor = vendor,
                            totalZones = zonesList.size,
                            writableZonesCount = writableZones,
                            totalTripPointsCount = totalTripPoints,
                            writableTripPointsCount = writableTripPoints,
                            hasPpm = hasPpm,
                            hasEara = hasEara,
                            hasClatm = hasClatm,
                            hasMsmThermal = hasMsm,
                            hasBcl = hasBcl,
                            hasSconfig = hasSconfig,
                            hasJoyose = hasJoyose,
                            hasGos = hasGos,
                            supportedModes = modes,
                            zones = zonesList,
                            rawReport = "Native lynxd | Vendor: $vendor | Zones: ${zonesList.size} ($writableZones RW) | TripPoints: $totalTripPoints ($writableTripPoints RW)"
                        )
                        cachedCaps = caps
                        return@withContext caps
                    }
                }
            }

            // Fallback: POSIX fast shell scan with parameter expansion (no sed/basename fork loops)
            val vendor = com.noir.lynx.data.LynxRepository.getSocPlatformName().lowercase()
            val capFlags = probeThermalPlatformFlags()
            val hasPpm = capFlags.contains("ppm=1")
            val hasEara = capFlags.contains("eara=1")
            val hasClatm = capFlags.contains("clatm=1")
            val hasMsm = capFlags.contains("msm=1")
            val hasBcl = capFlags.contains("bcl=1")
            val hasSconfig = capFlags.contains("sconfig=1")
            val hasJoyose = capFlags.contains("joyose=1")
            val hasGos = capFlags.contains("gos=1")
            var totalTripPoints = 0
            var writableTripPoints = 0

            val script = """
                for tz in /sys/class/thermal/thermal_zone*; do
                    [ -d "${'$'}tz" ] || continue
                    id=${'$'}{tz##*/thermal_zone}
                    type=${'$'}(cat "${'$'}tz/type" 2>/dev/null || echo "unknown")
                    temp=${'$'}(cat "${'$'}tz/temp" 2>/dev/null || echo "0")
                    mode=${'$'}(cat "${'$'}tz/mode" 2>/dev/null || echo "unknown")
                    mode_w=0; [ -w "${'$'}tz/mode" ] && mode_w=1
                    pol=${'$'}(cat "${'$'}tz/policy" 2>/dev/null || echo "unknown")
                    pol_w=0; [ -w "${'$'}tz/policy" ] && pol_w=1
                    echo "TZ|${'$'}id|${'$'}type|${'$'}temp|${'$'}mode|${'$'}mode_w|${'$'}pol|${'$'}pol_w"
                    for tp in "${'$'}tz"/trip_point_*_temp; do
                        [ -f "${'$'}tp" ] || continue
                        tpid=${'$'}{tp##*trip_point_}; tpid=${'$'}{tpid%_temp}
                        tpt=${'$'}(cat "${'$'}tp" 2>/dev/null || echo "0")
                        tpw=0; [ -w "${'$'}tp" ] && tpw=1
                        echo "TP|${'$'}id|${'$'}tpid|${'$'}tp|${'$'}tpt|${'$'}tpw"
                    done
                done
            """.trimIndent()

            val lines = Shell.cmd(script).exec().out
            val tripPointsByZone = mutableMapOf<Int, MutableList<DetailedTripPoint>>()
            for (line in lines) {
                val parts = line.split("|")
                if (parts[0] == "TP" && parts.size >= 6) {
                    val zId = parts[1].toIntOrNull() ?: continue
                    val tpId = parts[2].toIntOrNull() ?: continue
                    val tpPath = parts[3].trim()
                    val tpTemp = parts[4].trim().toLongOrNull() ?: 0L
                    val tpWritable = parts[5].trim() == "1"
                    tripPointsByZone.getOrPut(zId) { mutableListOf() }.add(
                        DetailedTripPoint(
                            index = tpId,
                            path = tpPath,
                            tempMilliC = tpTemp,
                            isWritable = tpWritable
                        )
                    )
                    totalTripPoints++
                    if (tpWritable) writableTripPoints++
                }
            }
            val zonesList = mutableListOf<DetailedThermalZone>()
            for (line in lines) {
                val parts = line.split("|")
                if (parts[0] == "TZ" && parts.size >= 6) {
                    val id = parts[1].toIntOrNull() ?: 0
                    val type = parts[2].trim()
                    val rawTemp = parts[3].toFloatOrNull() ?: 0f
                    val tempC = if (kotlin.math.abs(rawTemp) > 1000f) rawTemp / 1000f else rawTemp
                    val mode = parts[4].trim()
                    val modeW = parts[5] == "1"
                    val policy = parts.getOrNull(6)?.trim()?.ifBlank { "unknown" } ?: "unknown"
                    val policyW = parts.getOrNull(7)?.trim() == "1"
                    zonesList.add(
                        DetailedThermalZone(
                            id = id,
                            type = type,
                            tempC = tempC,
                            mode = mode,
                            isModeWritable = modeW,
                            policy = policy,
                            isPolicyWritable = policyW,
                            tripPoints = tripPointsByZone[id] ?: emptyList()
                        )
                    )
                }
            }

            val writableZones = zonesList.count { it.isAnyWritable }
            val modes = mutableListOf("default", "stable")
            if (writableZones > 0 || hasPpm || hasMsm || hasJoyose) {
                modes.add("performance")
                modes.add("hardware_safety_dominant")
            }

            val caps = ThermalCapabilities(
                socVendor = vendor,
                totalZones = zonesList.size,
                writableZonesCount = writableZones,
                totalTripPointsCount = totalTripPoints,
                writableTripPointsCount = writableTripPoints,
                hasPpm = hasPpm,
                hasEara = hasEara,
                hasClatm = hasClatm,
                hasMsmThermal = hasMsm,
                hasBcl = hasBcl,
                hasSconfig = hasSconfig,
                hasJoyose = hasJoyose,
                hasGos = hasGos,
                supportedModes = modes,
                zones = zonesList,
                rawReport = "Vendor: $vendor | Zones: ${zonesList.size} ($writableZones RW) | TripPoints: $totalTripPoints ($writableTripPoints RW)"
            )
            cachedCaps = caps
            caps
        } catch (e: Exception) {
            ThermalCapabilities(
                socVendor = "error",
                rawReport = "Discovery error: ${e.message}"
            )
        }
    }

    private data class ZoneProbeData(
        val writablePaths: Set<String> = emptySet(),
        val policies: Map<Int, String> = emptyMap()
    )

    private fun probeZoneWritabilityAndPolicies(): ZoneProbeData {
        if (Shell.isAppGrantedRoot() == false) return ZoneProbeData()
        return runCatching {
            val out = Shell.cmd(
                """
                for tz in /sys/class/thermal/thermal_zone*; do
                    [ -d "${'$'}tz" ] || continue
                    id=${'$'}{tz##*/thermal_zone}
                    [ -w "${'$'}tz/mode" ] && echo "W|${'$'}tz/mode"
                    if [ -f "${'$'}tz/policy" ]; then
                        p=${'$'}(cat "${'$'}tz/policy" 2>/dev/null || echo "unknown")
                        echo "P|${'$'}id|${'$'}p"
                        [ -w "${'$'}tz/policy" ] && echo "W|${'$'}tz/policy"
                    fi
                    for tp in "${'$'}tz"/trip_point_*_temp; do
                        [ -w "${'$'}tp" ] && echo "W|${'$'}tp"
                    done
                done
                """.trimIndent()
            ).exec().out
            val writable = HashSet<String>()
            val policies = HashMap<Int, String>()
            for (line in out) {
                if (line.startsWith("W|")) {
                    writable.add(line.removePrefix("W|").trim())
                } else if (line.startsWith("P|")) {
                    val parts = line.split("|", limit = 3)
                    val id = parts.getOrNull(1)?.toIntOrNull()
                    val pol = parts.getOrNull(2)?.trim()
                    if (id != null && !pol.isNullOrEmpty()) policies[id] = pol
                }
            }
            ZoneProbeData(writablePaths = writable, policies = policies)
        }.getOrDefault(ZoneProbeData())
    }

    @Volatile
    private var cachedPlatformFlags: String? = null

    private fun probeThermalPlatformFlags(): String {
        cachedPlatformFlags?.let { return it }
        val flags = if (com.topjohnwu.superuser.Shell.isAppGrantedRoot() != false) {
            runCatching {
                com.topjohnwu.superuser.Shell.cmd(
                    "[ -d /proc/ppm ] && echo ppm=1; " +
                        "[ -d /sys/kernel/eara_thermal ] && echo eara=1; " +
                        "[ -e /proc/driver/thermal/clatm_gpu_threshold ] && echo clatm=1; " +
                        "[ -d /sys/module/msm_thermal ] && echo msm=1; " +
                        "{ [ -d /sys/devices/soc/soc:qcom,bcl ] || [ -d /sys/devices/virtual/qcom-bcl ]; } && echo bcl=1; " +
                        "{ [ -e /sys/class/thermal/thermal_message/sconfig ] || [ -e /sys/devices/virtual/thermal/thermal_message/sconfig ]; } && echo sconfig=1; " +
                        "{ pidof com.xiaomi.joyose >/dev/null 2>&1 || pm path com.xiaomi.joyose >/dev/null 2>&1; } && echo joyose=1; " +
                        "{ pidof com.samsung.android.game.gos >/dev/null 2>&1 || pm path com.samsung.android.game.gos >/dev/null 2>&1; } && echo gos=1"
                ).exec().out.joinToString(" ")
            }.getOrDefault("")
        } else {
            ""
        }
        cachedPlatformFlags = flags
        return flags
    }
}
