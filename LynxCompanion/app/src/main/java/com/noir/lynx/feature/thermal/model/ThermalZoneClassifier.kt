package com.noir.lynx.feature.thermal.model

import com.noir.lynx.data.ThermalZoneInfo
import java.util.Locale

enum class ThermalDomain(
    val heroLabel: String,
    val compactLabel: String,
    val categoryTag: String,
    val warnTempC: Float,
    val dangerTempC: Float,
    val scaleMinC: Float,
    val scaleMaxC: Float
) {
    CPU(
        heroLabel = "Prosesor (CPU)",
        compactLabel = "CPU",
        categoryTag = "Silikon",
        warnTempC = 65f,
        dangerTempC = 80f,
        scaleMinC = 25f,
        scaleMaxC = 95f
    ),
    GPU(
        heroLabel = "Grafis (GPU)",
        compactLabel = "GPU",
        categoryTag = "Silikon",
        warnTempC = 65f,
        dangerTempC = 80f,
        scaleMinC = 25f,
        scaleMaxC = 95f
    ),
    SOC(
        heroLabel = "Chipset (SoC)",
        compactLabel = "AP / SoC",
        categoryTag = "Silikon",
        warnTempC = 62f,
        dangerTempC = 78f,
        scaleMinC = 25f,
        scaleMaxC = 92f
    ),
    AI_NPU(
        heroLabel = "NPU / DSP",
        compactLabel = "NPU / DSP",
        categoryTag = "Akselerator",
        warnTempC = 62f,
        dangerTempC = 78f,
        scaleMinC = 25f,
        scaleMaxC = 92f
    ),
    MEMORY(
        heroLabel = "Memori (DDR)",
        compactLabel = "DDR / RAM",
        categoryTag = "Memori",
        warnTempC = 55f,
        dangerTempC = 70f,
        scaleMinC = 25f,
        scaleMaxC = 85f
    ),
    PMIC(
        heroLabel = "IC Daya (PMIC)",
        compactLabel = "PMIC",
        categoryTag = "Daya",
        warnTempC = 50f,
        dangerTempC = 65f,
        scaleMinC = 22f,
        scaleMaxC = 80f
    ),
    CHARGER(
        heroLabel = "IC Charger",
        compactLabel = "Charger",
        categoryTag = "Pengisian",
        warnTempC = 46f,
        dangerTempC = 58f,
        scaleMinC = 22f,
        scaleMaxC = 75f
    ),
    RF_PA(
        heroLabel = "Modem / PA",
        compactLabel = "RF / PA",
        categoryTag = "Modem / RF",
        warnTempC = 50f,
        dangerTempC = 65f,
        scaleMinC = 22f,
        scaleMaxC = 80f
    ),
    CONNECTIVITY(
        heroLabel = "Wi-Fi / WMT",
        compactLabel = "Wi-Fi / WMT",
        categoryTag = "Nirkabel",
        warnTempC = 48f,
        dangerTempC = 60f,
        scaleMinC = 22f,
        scaleMaxC = 75f
    ),
    DISPLAY_CAM(
        heroLabel = "Kamera / Layar",
        compactLabel = "ISP / Layar",
        categoryTag = "Optik / Layar",
        warnTempC = 48f,
        dangerTempC = 60f,
        scaleMinC = 22f,
        scaleMaxC = 75f
    ),
    USB(
        heroLabel = "Port USB",
        compactLabel = "Port USB",
        categoryTag = "Konektor",
        warnTempC = 45f,
        dangerTempC = 58f,
        scaleMinC = 22f,
        scaleMaxC = 75f
    ),
    BATTERY(
        heroLabel = "Baterai / Sel",
        compactLabel = "Baterai",
        categoryTag = "Li-ion",
        warnTempC = 40f,
        dangerTempC = 45f,
        scaleMinC = 20f,
        scaleMaxC = 55f
    ),
    SKIN(
        heroLabel = "Bodi / PCB",
        compactLabel = "Bodi",
        categoryTag = "Termistor",
        warnTempC = 40f,
        dangerTempC = 45f,
        scaleMinC = 20f,
        scaleMaxC = 55f
    ),
    OTHER(
        heroLabel = "Sensor Lain",
        compactLabel = "Sensor",
        categoryTag = "Kernel",
        warnTempC = 50f,
        dangerTempC = 65f,
        scaleMinC = 22f,
        scaleMaxC = 85f
    )
}

enum class ThermalSeverity(val label: String) {
    SAFE("Aman"),
    WARN("Hangat"),
    DANGER("Panas")
}

data class ClassifiedThermalSensor(
    val zone: ThermalZoneInfo,
    val domain: ThermalDomain,
    val heroLabel: String,
    val compactLabel: String,
    val kernelTag: String,
    val severity: ThermalSeverity,
    val gaugeFraction: Float
)

data class ThermalDashboardPresentation(
    val heroes: List<ClassifiedThermalSensor>,
    val minis: List<ClassifiedThermalSensor>,
    val peak: ClassifiedThermalSensor?,
    val activeSensorCount: Int
)

object ThermalZoneClassifier {
    private val TOKEN_AP_REGEX = Regex("(?:^|[_-])ap(?:$|[_-]|\\d)")
    private val TOKEN_SOC_REGEX = Regex("(?:^|[_-])(soc|msm)[0-9]*(?:$|[_-])")
    private val TOKEN_PA_RF_REGEX = Regex("(?:^|[_-])(pa|rf|q6)[0-9]*(?:$|[_-])")
    private val TOKEN_CLUSTER_REGEX = Regex("(?:^|[_-])(big|mid|little|prime|gold|silver|a55|a76|a78|a510|a710|a715|a720|x1|x2|x3|x4|x925)(?:$|[_-]|\\d)")
    private val TOKEN_DSP_REGEX = Regex("(?:^|[_-])(dsp|isp)[0-9]*(?:$|[_-])")
    private val TOKEN_CHG_REGEX = Regex("(?:^|[_-])chg(?:$|[_-]|\\d)")
    private val TOKEN_BAT_REGEX = Regex("(?:^|[_-])batt?(?:$|[_-]|\\d)")
    private val TOKEN_USB_REGEX = Regex("(?:^|[_-])(usb|vbus|typec|type_c)(?:$|[_-]|\\d)")
    private val TOKEN_BT_WIFI_REGEX = Regex("(?:^|[_-])(bt|wifi|wlan|wmt|wcn|cnss|connsys)(?:$|[_-]|\\d)")

    private val MINI_DOMAIN_PRIORITY = listOf(
        ThermalDomain.GPU,
        ThermalDomain.SOC,
        ThermalDomain.PMIC,
        ThermalDomain.RF_PA,
        ThermalDomain.SKIN,
        ThermalDomain.CHARGER,
        ThermalDomain.CONNECTIVITY,
        ThermalDomain.MEMORY,
        ThermalDomain.AI_NPU,
        ThermalDomain.USB,
        ThermalDomain.DISPLAY_CAM,
        ThermalDomain.OTHER
    )

    private val COMPACT_GRID_PRIORITY = listOf(
        ThermalDomain.CPU,
        ThermalDomain.GPU,
        ThermalDomain.SOC,
        ThermalDomain.PMIC,
        ThermalDomain.RF_PA,
        ThermalDomain.BATTERY,
        ThermalDomain.SKIN,
        ThermalDomain.CHARGER,
        ThermalDomain.CONNECTIVITY,
        ThermalDomain.MEMORY,
        ThermalDomain.AI_NPU,
        ThermalDomain.USB,
        ThermalDomain.DISPLAY_CAM,
        ThermalDomain.OTHER
    )

    fun classifyDomain(rawType: String): ThermalDomain {
        val n = rawType.trim().lowercase(Locale.US)
        if (n.isEmpty()) return ThermalDomain.OTHER

        // 1. Charger & USB connectors (check before battery/board to avoid misrouting chg_batt/usb_ntc)
        if (n.contains("charger") || n.contains("chg_therm") || n.contains("chg-therm") ||
            n.contains("flash_chg") || n.contains("flash-chg") || n.contains("pump_chg") ||
            n.contains("bq25") || n.contains("ln80") || n.contains("sc85") ||
            n.contains("smb") || TOKEN_CHG_REGEX.containsMatchIn(n)
        ) {
            return ThermalDomain.CHARGER
        }
        if (TOKEN_USB_REGEX.containsMatchIn(n) || n.contains("usb") || n.contains("typec") || n.contains("conn_therm")) {
            return ThermalDomain.USB
        }

        // 2. MediaTek / OEM board thermistors (bts*, *_ntc, shell*, quiet_therm, xo-therm, skin*)
        if (n.contains("bts") || n.contains("skin") || n.contains("nskin") ||
            n.contains("shell") || n.contains("quiet_therm") || n.contains("quiet-therm") ||
            n.contains("xo_therm") || n.contains("xo-therm") || n.contains("board") ||
            n.contains("sys_therm") || n.contains("sys-therm") || n.contains("case_therm") ||
            n.contains("rear_therm") || n.contains("front_therm") || n.contains("ambient") ||
            n.contains("ntc")
        ) {
            return ThermalDomain.SKIN
        }

        // 3. Wireless / Connectivity (MediaTek WMT, Qualcomm CNSS/WCN, Wi-Fi)
        if (n.contains("wmt") || n.contains("wifi") || n.contains("wlan") ||
            n.contains("cnss") || n.contains("connsys") || TOKEN_BT_WIFI_REGEX.containsMatchIn(n)
        ) {
            return ThermalDomain.CONNECTIVITY
        }

        // 4. Battery cell / BMS / Fuel gauge
        if (n.contains("battery") || n.contains("bms") || n.contains("bat_therm") ||
            n.contains("batt_therm") || n.contains("batt-therm") || n.contains("bat-therm") ||
            n.contains("fuelgauge") || n.contains("max170") || TOKEN_BAT_REGEX.containsMatchIn(n)
        ) {
            return ThermalDomain.BATTERY
        }

        // 5. PMIC / Power regulators (Qualcomm PM/PMI/QPNP, MediaTek MT63*, Samsung S2MPS)
        if (n.contains("pmic") || n.contains("qpnp") || n.contains("s2mp") ||
            n.contains("pm8") || n.contains("pm7") || n.contains("pm6") ||
            n.contains("pmi8") || n.contains("pmi6") || n.contains("pmr") ||
            n.contains("pmk") || n.contains("mt63")
        ) {
            return ThermalDomain.PMIC
        }

        // 6. GPU (Adreno, Mali, Exynos G3D, Qualcomm gpuss)
        if (n.contains("gpu") || n.contains("gpuss") || n.contains("g3d") ||
            n.contains("mali") || n.contains("adreno") || n.contains("kgsl")
        ) {
            return ThermalDomain.GPU
        }

        // 7. Accelerators: NPU / TPU / APU / DSP
        if (n.contains("npu") || n.contains("tpu") || n.contains("apu") ||
            n.contains("mdla") || n.contains("cdsp") || n.contains("adsp") ||
            n.contains("qdsp") || TOKEN_DSP_REGEX.containsMatchIn(n)
        ) {
            return ThermalDomain.AI_NPU
        }

        // 8. DRAM / Memory
        if (n.contains("ddr") || n.contains("lpddr") || n.contains("dram") || n.contains("mem_therm")) {
            return ThermalDomain.MEMORY
        }

        // 9. Display / Camera optics
        if (n.contains("tzimgs") || n.contains("cam") || n.contains("ois") ||
            n.contains("oled") || n.contains("amoled") || n.contains("panel") ||
            n.contains("disp") || n.contains("ddic") || n.contains("lcm")
        ) {
            return ThermalDomain.DISPLAY_CAM
        }

        // 10. RF Power Amplifier & Cellular Modem
        if (n.contains("mtktspa") || n.contains("pa_therm") || n.contains("pa-therm") ||
            n.contains("nr_pa") || n.contains("nrpa") || n.contains("sub6") ||
            n.contains("mmw") || n.contains("modem") || n.contains("mdm") ||
            n.contains("sdr") || TOKEN_PA_RF_REGEX.containsMatchIn(n)
        ) {
            return ThermalDomain.RF_PA
        }

        // 11. CPU cores & clusters
        if (n.contains("cpu") || n.contains("cpuss") || n.contains("tsmcu") ||
            n.contains("cortex") || TOKEN_CLUSTER_REGEX.containsMatchIn(n)
        ) {
            return ThermalDomain.CPU
        }

        // 12. SoC / Application Processor package / TSENS
        if (n.contains("mtktsap") || n.contains("mtkts_ap") || n.contains("soc_max") ||
            n.contains("soc-max") || n.contains("socd") || n.contains("tsens") ||
            TOKEN_AP_REGEX.containsMatchIn(n) || TOKEN_SOC_REGEX.containsMatchIn(n)
        ) {
            return ThermalDomain.SOC
        }

        return ThermalDomain.OTHER
    }

    fun evaluateSeverity(domain: ThermalDomain, tempC: Float): ThermalSeverity = when {
        tempC >= domain.dangerTempC -> ThermalSeverity.DANGER
        tempC >= domain.warnTempC -> ThermalSeverity.WARN
        else -> ThermalSeverity.SAFE
    }

    fun computeGaugeFraction(domain: ThermalDomain, tempC: Float): Float {
        val span = (domain.scaleMaxC - domain.scaleMinC).coerceAtLeast(10f)
        return ((tempC - domain.scaleMinC) / span).coerceIn(0.05f, 1f)
    }

    fun formatKernelTag(rawType: String): String {
        val cleaned = rawType.trim()
        if (cleaned.isEmpty()) return "tz"
        val lower = cleaned.lowercase(Locale.US)
        val shortened = when {
            lower.startsWith("mtkts_") -> cleaned.substring(6)
            lower.startsWith("mtkts") && cleaned.length > 5 -> cleaned.substring(5)
            lower.startsWith("tsens_tz_sensor") -> "tsens" + cleaned.substring(15)
            else -> cleaned
                .removeSuffix("-usr")
                .removeSuffix("_usr")
                .removeSuffix("-tz")
                .removeSuffix("_tz")
        }
        return shortened.ifBlank { cleaned }.take(11)
    }

    fun formatTempC(tempC: Float): String = String.format(Locale.US, "%.1f", tempC)

    private data class ThermalClassificationBucket(
        val classified: List<ClassifiedThermalSensor>,
        val bestByDomain: Map<ThermalDomain, ClassifiedThermalSensor>
    )

    private fun buildClassifiedAndBest(
        zones: List<ThermalZoneInfo>,
        fallbackBatteryTempC: Float?
    ): ThermalClassificationBucket? {
        val valid = zones.filter { it.tempC in 10f..115f }
        if (valid.isEmpty() && (fallbackBatteryTempC == null || fallbackBatteryTempC !in 10f..95f)) {
            return null
        }

        val classified = valid.map { z ->
            val domain = classifyDomain(z.type)
            ClassifiedThermalSensor(
                zone = z,
                domain = domain,
                heroLabel = domain.heroLabel,
                compactLabel = domain.compactLabel,
                kernelTag = formatKernelTag(z.type),
                severity = evaluateSeverity(domain, z.tempC),
                gaugeFraction = computeGaugeFraction(domain, z.tempC)
            )
        }.toMutableList()

        // Synthesize battery cell sensor from power_supply telemetry if thermal_zone omitted it
        if (classified.none { it.domain == ThermalDomain.BATTERY } &&
            fallbackBatteryTempC != null &&
            fallbackBatteryTempC in 10f..95f
        ) {
            val synthZone = ThermalZoneInfo(id = -1, type = "battery", tempC = fallbackBatteryTempC)
            classified.add(
                ClassifiedThermalSensor(
                    zone = synthZone,
                    domain = ThermalDomain.BATTERY,
                    heroLabel = ThermalDomain.BATTERY.heroLabel,
                    compactLabel = ThermalDomain.BATTERY.compactLabel,
                    kernelTag = "power_sup",
                    severity = evaluateSeverity(ThermalDomain.BATTERY, fallbackBatteryTempC),
                    gaugeFraction = computeGaugeFraction(ThermalDomain.BATTERY, fallbackBatteryTempC)
                )
            )
        }

        if (classified.isEmpty()) return null

        // Deduplicate per domain, picking the most representative / hottest sensor per subsystem
        val bestByDomain = mutableMapOf<ThermalDomain, ClassifiedThermalSensor>()
        for (domain in ThermalDomain.entries) {
            val candidates = classified.filter { it.domain == domain }
            if (candidates.isEmpty()) continue
            bestByDomain[domain] = when (domain) {
                ThermalDomain.BATTERY -> {
                    // Prefer physical OEM thermistor (mtktsbattery / bms) over generic 'battery' alias if within 2°C
                    val maxT = candidates.maxOf { it.zone.tempC }
                    candidates.sortedWith(
                        compareByDescending<ClassifiedThermalSensor> {
                            val l = it.zone.type.lowercase(Locale.US)
                            when {
                                l.contains("mtkts") || l.contains("bms") || l.contains("therm") -> 2
                                l == "battery" -> 1
                                else -> 0
                            }
                        }.thenByDescending { it.zone.tempC }
                    ).firstOrNull { kotlin.math.abs(it.zone.tempC - maxT) <= 2f } ?: candidates.maxBy { it.zone.tempC }
                }
                else -> candidates.maxBy { it.zone.tempC }
            }
        }

        return ThermalClassificationBucket(classified, bestByDomain)
    }

    fun selectDashboardPresentation(
        zones: List<ThermalZoneInfo>,
        fallbackBatteryTempC: Float? = null
    ): ThermalDashboardPresentation {
        val bucket = buildClassifiedAndBest(zones, fallbackBatteryTempC)
            ?: return ThermalDashboardPresentation(emptyList(), emptyList(), null, 0)
        val classified = bucket.classified
        val bestByDomain = bucket.bestByDomain

        val usedDomains = mutableSetOf<ThermalDomain>()
        val usedZoneKeys = mutableSetOf<String>()

        fun markUsed(sensor: ClassifiedThermalSensor) {
            usedDomains.add(sensor.domain)
            usedZoneKeys.add("${sensor.zone.id}:${sensor.zone.type}")
        }

        // Pick Hero #1: CPU -> SOC -> GPU -> hottest available
        val hero1 = bestByDomain[ThermalDomain.CPU]
            ?: bestByDomain[ThermalDomain.SOC]
            ?: bestByDomain[ThermalDomain.GPU]
            ?: classified.maxBy { it.zone.tempC }
        markUsed(hero1)

        // Pick Hero #2: BATTERY -> GPU -> SOC -> PMIC -> hottest remaining distinct domain
        val hero2 = listOfNotNull(
            bestByDomain[ThermalDomain.BATTERY],
            bestByDomain[ThermalDomain.GPU],
            bestByDomain[ThermalDomain.SOC],
            bestByDomain[ThermalDomain.PMIC]
        ).firstOrNull { it.domain !in usedDomains }
            ?: classified.filter { it.domain !in usedDomains }.maxByOrNull { it.zone.tempC }
            ?: classified.firstOrNull { "${it.zone.id}:${it.zone.type}" !in usedZoneKeys }

        val heroes = buildList {
            add(hero1)
            if (hero2 != null) {
                markUsed(hero2)
                add(hero2)
            }
        }

        // Pick up to 4 Mini tiles from remaining distinct hardware domains
        val minis = mutableListOf<ClassifiedThermalSensor>()
        for (domain in MINI_DOMAIN_PRIORITY) {
            if (minis.size >= 4) break
            if (domain in usedDomains) continue
            val candidate = bestByDomain[domain] ?: continue
            markUsed(candidate)
            minis.add(candidate)
        }

        // Smart Backfill if device exposes < 6 distinct domains (excluding duplicate battery aliases)
        if (minis.size < 4) {
            val extras = classified.filter { sensor ->
                val key = "${sensor.zone.id}:${sensor.zone.type}"
                key !in usedZoneKeys && sensor.domain != ThermalDomain.BATTERY
            }.sortedByDescending { it.zone.tempC }

            for (extra in extras) {
                if (minis.size >= 4) break
                markUsed(extra)
                minis.add(extra.copy(compactLabel = disambiguateCompactLabel(extra)))
            }
        }

        val batteryCount = classified.count { it.domain == ThermalDomain.BATTERY }
        val effectiveActiveCount = (classified.size - (batteryCount - 1).coerceAtLeast(0)).coerceAtLeast(1)
        val peak = bestByDomain.values.maxByOrNull { it.zone.tempC } ?: classified.maxByOrNull { it.zone.tempC }

        return ThermalDashboardPresentation(
            heroes = heroes,
            minis = minis,
            peak = peak,
            activeSensorCount = effectiveActiveCount
        )
    }

    /**
     * Selects up to [maxCount] distinct, accurately labeled sensors for the compact
     * 2x3 Dashboard thermal grid — deduplicating redundant battery aliases and keeping
     * representative hottest sensors across hardware domains on any OEM SoC.
     */
    fun selectCompactThermalTiles(
        zones: List<ThermalZoneInfo>,
        fallbackBatteryTempC: Float? = null,
        maxCount: Int = 6
    ): List<ClassifiedThermalSensor> {
        val bucket = buildClassifiedAndBest(zones, fallbackBatteryTempC) ?: return emptyList()
        val classified = bucket.classified
        val bestByDomain = bucket.bestByDomain

        val picked = mutableListOf<ClassifiedThermalSensor>()
        val usedZoneKeys = mutableSetOf<String>()

        for (domain in COMPACT_GRID_PRIORITY) {
            if (picked.size >= maxCount) break
            val winner = bestByDomain[domain] ?: continue
            picked.add(winner)
            usedZoneKeys.add("${winner.zone.id}:${winner.zone.type}")
        }

        // Backfill remaining slots only if < maxCount unique domains exist (skipping duplicate battery aliases)
        if (picked.size < maxCount) {
            val extras = classified.filter { sensor ->
                val key = "${sensor.zone.id}:${sensor.zone.type}"
                key !in usedZoneKeys && sensor.domain != ThermalDomain.BATTERY
            }.sortedByDescending { it.zone.tempC }

            for (extra in extras) {
                if (picked.size >= maxCount) break
                usedZoneKeys.add("${extra.zone.id}:${extra.zone.type}")
                picked.add(extra.copy(compactLabel = disambiguateCompactLabel(extra)))
            }
        }

        return picked
    }

    private fun disambiguateCompactLabel(sensor: ClassifiedThermalSensor): String {
        val raw = sensor.zone.type.lowercase(Locale.US)
        return when {
            sensor.domain == ThermalDomain.SKIN && raw.contains("front") -> "Bodi Depan"
            sensor.domain == ThermalDomain.SKIN && (raw.contains("back") || raw.contains("rear")) -> "Bodi Blkg"
            sensor.domain == ThermalDomain.SKIN && raw.contains("quiet") -> "Bodi (Quiet)"
            sensor.domain == ThermalDomain.SKIN && raw.contains("xo") -> "Bodi (XO)"
            else -> "${sensor.compactLabel} (${sensor.kernelTag})".take(18)
        }
    }
}
