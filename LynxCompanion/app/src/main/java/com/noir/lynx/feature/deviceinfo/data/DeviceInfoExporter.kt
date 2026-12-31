package com.noir.lynx.feature.deviceinfo.data

import com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoUiState
import com.noir.lynx.feature.deviceinfo.model.PlayIntegrityReport
import com.noir.lynx.feature.deviceinfo.model.SectionLoadStatus
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceExportOptions(
    val asJson: Boolean = false,
    val includeSensitive: Boolean = false,
    val includeApps: Boolean = false,
    val includeKernelTuningDump: Boolean = true,
    val english: Boolean = false
)

/**
 * Exhaustive, hardware-accurate 10-tab Device Passport exporter (Markdown & JSON, schema v2)
 * aligned 1:1 with the 10-tab UI order, with explicit opt-in control for sensitive personal
 * and device identifiers and consistent redaction.
 */
object DeviceInfoExporter {

    private const val SCHEMA_VERSION = 2
    private const val REDACTED_ID = "[DISENSOR]"
    private const val REDACTED_EN = "[REDACTED]"

    private val SENSITIVE_CMDLINE_REGEX = Regex(
        """\b(androidboot\.serialno|androidboot\.boot_serialno|androidboot\.ap_serial|androidboot\.unique_id|androidboot\.em\.did|androidboot\.chipid|androidboot\.die_id|androidboot\.soc_id|androidboot\.wifimac|androidboot\.wifi_mac|androidboot\.btmac|androidboot\.bt_mac|androidboot\.ethaddr|androidboot\.vbmeta\.digest|androidboot\.vbmeta\.public_key_digest|androidboot\.imei\d*|androidboot\.imsi\d*|androidboot\.iccid\d*|androidboot\.meid\d*|androidboot\.barcode|serialno|boot_serialno|ap_serial|chip_?id|die_?id|soc_?id|unique_?id|macaddr|btaddr|wifiaddr|ethaddr|imei\d*|imsi\d*|iccid\d*|meid\d*|barcode|token|auth)=([^\s]+)""",
        RegexOption.IGNORE_CASE
    )
    private val SENSITIVE_KEY_REGEX = Regex(
        """(serial|imei|imsi|iccid|msisdn|meid|gsf|mac|android_id|bssid|ssid|uuid|keybox|auth_token|token|secret|private_key|public_key|attest_key|vbmeta|digest|em\.did|chip_?id|die_?id|soc_?id|unique_?id|barcode|qrcode|plmn|operator|ipv4|ipv6|dns|gateway|(_|^)ip_|(_|^)sn$)""",
        RegexOption.IGNORE_CASE
    )
    private val SENSITIVE_FORENSIC_LABEL_REGEX = Regex(
        """(serial|sha-256|verified boot key|vbmeta|root ca|ekosistem root|modul|keybox|crl|diblokir|diagnosis)""",
        RegexOption.IGNORE_CASE
    )
    private val VALUE_MAC_REGEX = Regex("""\b([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}\b""")
    private val VALUE_IPV4_REGEX = Regex("""\b(?!127\.0\.0\.1\b|0\.0\.0\.0\b)(?:\d{1,3}\.){3}\d{1,3}\b""")
    private val VALUE_IPV6_REGEX = Regex("""\b(?:[0-9a-fA-F]{1,4}:){2,7}[0-9a-fA-F]{1,4}\b""")
    private val VALUE_IMEI_REGEX = Regex("""\b\d{15}\b""")
    private val VALUE_SERIAL_KV_REGEX = Regex("""\b(serialno|boot_serialno|androidboot\.serialno|androidboot\.vbmeta\.digest)=([^\s,;]+)""", RegexOption.IGNORE_CASE)

    private fun scrubSensitiveValue(raw: String, opt: DeviceExportOptions, redacted: String): String {
        if (opt.includeSensitive || raw.isBlank() || raw == "—" || raw == redacted) return raw
        var out = VALUE_SERIAL_KV_REGEX.replace(raw) { m -> "${m.groupValues[1]}=$redacted" }
        out = VALUE_MAC_REGEX.replace(out, redacted)
        out = VALUE_IPV4_REGEX.replace(out, redacted)
        out = VALUE_IPV6_REGEX.replace(out, redacted)
        out = VALUE_IMEI_REGEX.replace(out, redacted)
        return out
    }

    private fun safeTechnicalDiagnosis(ig: PlayIntegrityReport, en: Boolean, redacted: String): String {
        val parts = mutableListOf<String>()
        parts += "Keybox=${ig.keyboxState} (${ig.keyboxLabel})"
        parts += "RootOfTrust=${ig.rootOfTrustState} (${ig.rootOfTrustLabel}, locked=${ig.deviceLocked ?: "—"}, vb=${ig.verifiedBootState})"
        parts += "SecurityLevel=${ig.securityLevel}"
        parts += when {
            ig.crlRevoked -> if (en) "CRL=REVOKED (serial $redacted)" else "CRL=DICABUT (serial $redacted)"
            ig.crlStatus.contains("SUSPEND", ignoreCase = true) -> if (en) "CRL=SUSPENDED (serial $redacted)" else "CRL=DITANGGUHKAN (serial $redacted)"
            ig.crlChecked -> "CRL=CLEAN"
            else -> if (en) "CRL=UNCHECKED" else "CRL=BELUM DICEK"
        }
        parts += if (en) "Personal serial/CA/module details redacted" else "Detail serial/CA/modul pribadi disensor ($redacted)"
        return parts.joinToString(" · ")
    }

    private fun sanitizeInlineText(raw: String): String =
        raw.replace('\r', ' ').replace('\n', ' ').trim()

    private fun longestBacktickRun(s: String): Int {
        var maxRun = 0
        var cur = 0
        for (ch in s) {
            if (ch == '`') {
                cur++
                if (cur > maxRun) maxRun = cur
            } else {
                cur = 0
            }
        }
        return maxRun
    }

    private fun codeSafe(v: String, redacted: String): String {
        val cleaned = sanitizeInlineText(v)
        if (cleaned.isEmpty() || cleaned == "—" || cleaned == redacted) return cleaned
        val fence = "`".repeat(longestBacktickRun(cleaned) + 1)
        val pad = cleaned.startsWith('`') || cleaned.endsWith('`')
        return if (pad) "$fence $cleaned $fence" else "$fence$cleaned$fence"
    }

    private fun String.takeIfValid(): String? {
        val cleaned = sanitizeInlineText(this)
        return cleaned.takeIf { it.isNotEmpty() && it != "—" }
    }

    private fun extractPsi(raw: String, vararg prefixes: String): String {
        val cleaned = sanitizeInlineText(raw)
        if (cleaned.isEmpty() || cleaned == "—") return ""
        val parts = cleaned.split("·").map { it.trim() }.filter { it.isNotEmpty() }
        val matched = parts.filter { part ->
            prefixes.any { p -> part.startsWith(p, ignoreCase = true) }
        }
        return matched.joinToString(" · ")
    }

    private fun sanitizeCmdline(raw: String, opt: DeviceExportOptions, redacted: String): String {
        if (raw.isBlank() || raw == "—") return raw
        return if (opt.includeSensitive) raw else SENSITIVE_CMDLINE_REGEX.replace(raw) { m -> "${m.groupValues[1]}=$redacted" }
    }

    private fun isPublicIpValid(raw: String): Boolean {
        val t = raw.trim()
        return t.isNotBlank() && t != "—" &&
            !t.startsWith("Offline", ignoreCase = true) &&
            !t.startsWith("Gagal", ignoreCase = true) &&
            !t.startsWith("Failed", ignoreCase = true)
    }

    private fun sanitizeSimSlotEntry(entry: String, opt: DeviceExportOptions, redacted: String): String {
        if (opt.includeSensitive || entry.isBlank()) return entry
        val colon = entry.indexOf(':')
        return if (colon > 0) {
            val slotPrefix = entry.substring(0, colon + 1)
            val rest = entry.substring(colon + 1).trim()
            if (rest.contains("Kosong", true) || rest.contains("Absent", true) || rest == "—") entry
            else "$slotPrefix $redacted"
        } else {
            redacted
        }
    }

    private fun isSensitiveKv(key: String): Boolean = SENSITIVE_KEY_REGEX.containsMatchIn(key)

    fun build(
        state: DeviceInfoUiState,
        options: DeviceExportOptions,
        warnings: List<String> = emptyList()
    ): String {
        val redacted = if (options.english) REDACTED_EN else REDACTED_ID
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        val sens: (String) -> String = { v ->
            val trimmed = v.trim()
            when {
                trimmed.isEmpty() || trimmed == "—" -> "—"
                options.includeSensitive -> trimmed
                else -> redacted
            }
        }
        return if (options.asJson) buildJson(state, options, ts, redacted, sens, warnings)
        else buildMarkdown(state, options, ts, redacted, sens, warnings)
    }

    private fun buildJson(
        s: DeviceInfoUiState,
        opt: DeviceExportOptions,
        ts: String,
        redacted: String,
        sens: (String) -> String,
        warnings: List<String>
    ): String {
        val id = s.identity
        val sy = s.system
        val sg = s.socGpu
        val m = s.memory
        val pm = s.partitionsMounts
        val dr = s.driversHardware
        val dm = s.displayMedia
        val b = s.battery
        val csc = s.cameraSensorsConn
        val cn = csc.connectivity

        val memPsi = extractPsi(m.psiSummary, "MEMORY", "CPU").ifBlank { m.psiSummary }
        val ioPsi = extractPsi(m.psiSummary, "IO")

        return JSONObject().apply {
            put("meta", JSONObject().apply {
                put("generator", "Lynx Device Passport (Full 10-Tab Audit)")
                put("schemaVersion", SCHEMA_VERSION)
                put("exportedAt", ts)
                put("language", if (opt.english) "en" else "id")
                put("redactionMode", if (opt.includeSensitive) "full_sensitive" else "redacted_safe")
                put("includeSensitive", opt.includeSensitive)
                put("includeApps", opt.includeApps)
                put("includeKernelTuningDump", opt.includeKernelTuningDump)
                put("loadedTabs", JSONArray(s.loadedTabs.map { it.name }))
                put("completeness", JSONObject().apply {
                    val statuses = JSONObject()
                    DeviceInfoTab.values().forEach { tab ->
                        val st = s.sectionStatuses[tab] ?: if (tab in s.loadedTabs) SectionLoadStatus.OK else SectionLoadStatus.IDLE
                        statuses.put(tab.name, st.name)
                    }
                    statuses.put("KERNEL_TUNING_DUMP", if (!opt.includeKernelTuningDump) SectionLoadStatus.SKIPPED.name else s.kernelDumpStatus.name)
                    statuses.put("PLAY_INTEGRITY", if (s.playIntegrity.isChecked) SectionLoadStatus.OK.name else SectionLoadStatus.NOT_RUN.name)
                    statuses.put("PUBLIC_IP_WAN", if (isPublicIpValid(s.identity.publicIpInfo)) SectionLoadStatus.OK.name else SectionLoadStatus.NOT_RUN.name)
                    put("sectionStatuses", statuses)
                    put("warnings", JSONArray(warnings))
                })
            })

            // §1 Ringkasan (Identity + Hero + Anti-Spoof)
            put("identity", JSONObject().apply {
                put("manufacturer", id.manufacturer)
                put("brand", id.brand)
                put("model", id.model)
                put("codename", id.deviceCodename)
                put("product", id.product)
                put("board", id.board)
                put("hardware", id.hardware)
                put("kernelVersion", id.kernelVersion)
                put("socMarketing", id.socMarketing)
                put("socGroundTruth", id.socGroundTruth)
                put("socGroundTruthNode", id.socGroundTruthPath)
                put("socReportedProp", id.socReportedProp)
                put("isSpoofed", id.isSpoofed)
                if (id.isSpoofed) {
                    put("spoofReason", id.spoofReason)
                    put("spoofSuspectModules", if (opt.includeSensitive) id.spoofSuspectModules else redacted)
                }
                put("initialAndroidRelease", id.firstApiLevel)
                put("rootEnvironment", if (opt.includeSensitive) id.rootEnvironment else redacted)
                put("selinuxMode", id.selinuxMode)
                put("buildFingerprint", id.buildFingerprint)
                put("sensitive", JSONObject().apply {
                    put("imei1", sens(id.imei1))
                    put("imei2", sens(id.imei2))
                    put("imsi", sens(id.imsi))
                    put("iccid", sens(id.iccid))
                    put("msisdn", sens(id.phoneNumber))
                    put("androidIdSsaid", sens(id.androidIdSsaid))
                    put("gsfId", sens(id.gsfIdReal))
                    put("hardwareSerial", sens(id.hardwareSerial))
                    put("chipDieId", sens(id.chipDieId))
                    put("bluetoothMac", sens(id.bluetoothMac))
                    put("widevineUniqueId", sens(id.widevineDeviceId))
                    if (isPublicIpValid(id.publicIpInfo)) put("publicIpWan", sens(id.publicIpInfo))
                })
            })

            // §2 Sistem & Keamanan (OS/Firmware + Key Attestation/CRL + Security/Boot + Kernel + Runtime + Overrides/Config)
            put("system", JSONObject().apply {
                put("androidVersion", sy.androidVersion)
                put("apiLevel", sy.apiLevel)
                put("securityPatch", sy.securityPatch)
                put("buildId", sy.buildId)
                put("buildType", sy.buildType)
                put("buildTags", sy.buildTags)
                put("buildIncremental", sy.buildIncremental)
                put("buildDate", sy.buildDate)
                put("baseband", sy.baseband)
                put("bootloader", sy.bootloader)
                put("activeSlot", sy.activeSlot)
                put("dynamicPartitions", sy.dynamicPartitions)
                put("trebleVndk", sy.trebleVndk)
                put("trebleGsiRecommendation", sy.trebleGsiRecommendation)
                put("encryptionState", sy.encryptionState)
                put("languageTimezone", sy.languageTimezone)
                if (s.playIntegrity.isChecked) {
                    val ig = s.playIntegrity
                    put("keyAttestation", JSONObject().apply {
                        put("securityLevel", ig.securityLevel)
                        put("keybox", if (opt.includeSensitive) "${ig.keyboxState}: ${ig.keyboxLabel}" else "${ig.keyboxState}: $redacted")
                        put("crlStatus", ig.crlStatus)
                        if (ig.crlRevokedSerial.isNotBlank()) put("crlRevokedSerial", sens(ig.crlRevokedSerial))
                        put("rootOfTrust", "${ig.rootOfTrustState}: ${ig.rootOfTrustLabel}")
                        put("deviceLocked", ig.deviceLocked ?: "—")
                        put("verifiedBootState", ig.verifiedBootState)
                        put("environment", "${ig.environmentState}: ${ig.environmentLabel}")
                        put("environmentSignals", JSONArray(if (opt.includeSensitive) ig.environmentSignals else emptyList<String>()))
                        put(
                            "diagnosis",
                            if (opt.includeSensitive) ig.diagnosis
                            else safeTechnicalDiagnosis(ig, opt.english, redacted)
                        )
                        put("forensics", JSONArray().apply {
                            ig.forensicItems.forEach { fi ->
                                val outVal = if (!opt.includeSensitive && (fi.sensitive || SENSITIVE_FORENSIC_LABEL_REGEX.containsMatchIn(fi.label))) {
                                    redacted
                                } else {
                                    scrubSensitiveValue(fi.value, opt, redacted)
                                }
                                put(JSONObject().put("label", fi.label).put("value", outVal).put("tag", fi.tag))
                            }
                        })
                    })
                }
                put("kernelVersion", sy.kernelVersionFull)
                put("selinuxMode", sy.selinuxMode)
                put("verifiedBootState", sy.verifiedBootState)
                put("dmVerityMode", sy.dmVerityMode)
                put("vbmetaDigest", sens(sy.vbmetaDigest))
                put("bootloaderFrpStatus", sy.bootloaderFrpStatus)
                put("debuggingRisk", sy.debuggingRiskSummary)
                put("gkiKmiStatus", sy.gkiKmiStatus)
                put("kernelPageSize", sy.kernelPageSize)
                put("kernelMitigations", sy.kernelMitigations)
                put("schedulerAndTcp", sy.schedulerAndTcp)
                put("rootEnvironment", if (opt.includeSensitive) sy.rootEnvironment else redacted)
                put("busybox", sy.busyboxInfo)
                put("javaVm", sy.javaVm)
                put("gmsVersion", sy.gmsVersion)
                put("webviewVersion", sy.webviewVersion)
                put("mainlineAndApex", sy.mainlineAndApex)
                put("sslProvider", sy.sslVersion)
                put("caCertificates", sy.caCertificatesSummary)
                put("uptimeAndDeepSleep", sy.uptimeAndDeepSleep)
                put("tzdataAndFonts", sy.tzdataAndFonts)
                put("kernelCmdline", sanitizeCmdline(sy.kernelCmdline, opt, redacted))
                put("systemFeaturesCount", sy.systemFeatures.size)
                put("systemPropertiesCount", sy.systemProperties.size)
                put("kernelConfigHighlights", JSONArray().apply {
                    sy.kernelConfigItems.forEach { put(JSONObject().put("key", it.label).put("value", it.value)) }
                })
                put("modulePropOverridesCount", sy.modulePropOverrides.size)
                put("modulePropOverrides", JSONArray().apply {
                    if (opt.includeSensitive) {
                        sy.modulePropOverrides.forEach { put(JSONObject().put("prop", it.label).put("value", it.value).put("module", it.tag)) }
                    }
                })
            })

            // §3 SoC & GPU
            put("socGpu", JSONObject().apply {
                put("socName", sg.socName)
                put("socVendor", sg.socVendor)
                put("boardPlatform", sg.boardPlatform)
                put("cpuCoresTotal", sg.cpuCoresTotal)
                put("supportedAbis", JSONArray(sg.supportedAbis))
                put("isaExtensions", JSONArray(sg.isaExtensions))
                put("cpuClusters", JSONArray().apply {
                    sg.clusters.forEach { cl ->
                        put(JSONObject().apply {
                            put("name", cl.name)
                            put("policyId", cl.policyId)
                            put("architecture", cl.coreArchitecture)
                            put("affectedCpus", cl.affectedCpus)
                            put("minMhz", cl.minMhz)
                            put("maxMhz", cl.maxMhz)
                            put("governor", cl.governor)
                            put("cacheSummary", cl.cacheSummary)
                            put("voltageSource", cl.voltageSource)
                            put("oppSteps", JSONArray().apply {
                                cl.steps.forEach { st ->
                                    put(JSONObject().apply {
                                        put("freqMhz", st.freqMhz)
                                        put("voltageMv", st.voltageMv)
                                        put("timeInState", st.timeInStateFormatted)
                                        put("percent", st.percent)
                                    })
                                }
                            })
                        })
                    }
                })
                if (sg.cciSteps.isNotEmpty()) {
                    put("cciOppSteps", JSONArray().apply {
                        sg.cciSteps.forEach { put(JSONObject().put("freqMhz", it.freqMhz).put("voltageMv", it.voltageMv)) }
                    })
                }
                put("gpu", JSONObject().apply {
                    put("renderer", sg.openGl.renderer)
                    put("vendor", sg.openGl.vendor)
                    put("driverPlatform", sg.gpuPlatform)
                    put("driverNode", sg.gpuDriverNode)
                    put("openGlVersion", sg.openGl.version)
                    put("glslVersion", sg.openGl.glslVersion)
                    put("eglVersion", sg.openGl.eglVersion)
                    put("eglVendor", sg.openGl.eglVendor)
                    put("maxTextureSize", sg.openGl.maxTextureSize)
                    put("max3dTextureSize", sg.openGl.max3dTextureSize)
                    put("maxViewportDims", sg.openGl.maxViewportDims)
                    put("maxVertexAttribs", sg.openGl.maxVertexAttribs)
                    put("maxTextureUnits", sg.openGl.maxTextureUnits)
                    put("capabilities", JSONArray(sg.openGl.capabilities))
                    put("extensionsCount", sg.openGl.extensions.size)
                    put("oppSteps", JSONArray().apply {
                        sg.gpuOppSteps.forEach { g ->
                            put(JSONObject().put("opp", g.oppIndex).put("freqMhz", g.freqMhz).put("voltageMv", g.voltageMv).put("extra", g.extraInfo))
                        }
                    })
                    put("vulkan", JSONObject().apply {
                        put("apiVersion", sg.vulkan.apiVersion)
                        put("hardwareLevel", sg.vulkan.hardwareLevel)
                        put("deqpLevel", sg.vulkan.deqpLevel)
                        put("driverHints", JSONArray().apply {
                            sg.vulkan.driverHints.forEach { put(JSONObject().put("label", it.label).put("value", it.value)) }
                        })
                    })
                })
                put("pmicSummary", sg.pmicSummary)
                put("npuDspHardware", sg.npuDspHardware)
                put("nnapiAndOpenCl", sg.nnapiAndOpenCl)
                put("cpuIdleStates", sg.cpuIdleSummary)
                put("bogomipsAndRev", sg.bogomipsAndRev)
                put("regulatorsCount", sg.regulators.size)
            })

            // §4 RAM & Memori
            put("memory", JSONObject().apply {
                put("totalRamKernel", m.totalRamReadable)
                put("usableRamOs", m.usableRamReadable)
                put("availableRam", m.availableRamReadable)
                put("dramChipInfo", m.dramTypeInfo)
                put("dramProbeNode", m.dramProbeNode)
                put("zramDisksize", m.zramDisksize)
                put("zramAlgorithm", m.zramAlgorithm)
                put("zramCompressionRatio", m.zramCompressionRatio)
                put("swappiness", m.swappiness)
                put("vmTuningSummary", m.vmTuningSummary)
                put("memoryPsi", memPsi)
            })

            // §5 Penyimpanan (Internal Flash + Health + MicroSD + super + Partisi Blok + Mount Points + I/O PSI)
            put("storage", JSONObject().apply {
                put("storageTotal", m.storageTotalReadable)
                put("storageUsed", m.storageUsedReadable)
                put("storageFree", m.storageFreeReadable)
                put("flashInterface", m.flashInterface)
                put("flashVendorModel", m.flashVendorModel)
                put("flashId", m.flashId)
                put("scsiInfo", m.scsiInfo)
                put("ioScheduler", m.ioScheduler)
                put("readAheadKb", m.readAheadKb)
                put("storageLifeA", m.storageLifeA)
                put("storageLifeB", m.storageLifeB)
                put("storagePreEol", m.storagePreEol)
                put("ioPsi", ioPsi)
                put("storageEncryptionDetail", m.storageEncryptionDetail)
                put("dataInodesSummary", m.dataInodesSummary)
                put("externalSdCard", m.externalSdCard)
                put("blockPartitionsCount", pm.partitions.size)
                put("mountsCount", pm.mounts.size)
                put("superBreakdown", JSONArray().apply {
                    pm.superBreakdown.forEach { put(JSONObject().put("name", it.label).put("detail", it.value).put("tag", it.tag)) }
                })
                put("partitions", JSONArray().apply {
                    pm.partitions.forEach { pt ->
                        put(JSONObject().put("name", pt.name).put("size", pt.sizeReadable).put("blockDevice", pt.blockDevice).put("byName", pt.byNamePath))
                    }
                })
                val primaryMounts = pm.mounts.filter {
                    it.isPhysical && !it.mountPoint.contains("/data_mirror/") &&
                        !it.mountPoint.endsWith(".so") && !it.mountPoint.endsWith(".jar") &&
                        !it.mountPoint.endsWith(".apk") && !it.mountPoint.endsWith(".odex") &&
                        !it.mountPoint.startsWith("/system/lib") && !it.mountPoint.startsWith("/vendor/lib")
                }.distinctBy { it.mountPoint }
                put("overlayBindMountsSkipped", (pm.mounts.count { it.isPhysical } - primaryMounts.size).coerceAtLeast(0))
                put("physicalMounts", JSONArray().apply {
                    primaryMounts.forEach { mt ->
                        put(JSONObject().put("mountPoint", mt.mountPoint).put("fsType", mt.fsType).put("access", mt.accessMode).put("source", mt.source).put("flags", mt.flags))
                    }
                })
            })

            // §6 Baterai & Termal (Battery live + Health + Power Supply + Wakelocks + Thermal Zones & Cooling Devices)
            put("batteryThermal", JSONObject().apply {
                put("levelPercent", b.levelPercent)
                put("status", b.status)
                put("healthApi", b.health)
                put("tempC", b.tempC)
                put("voltageMv", b.voltageMv)
                put("currentMa", b.currentMa)
                put("livePowerWatts", b.livePowerWatts)
                put("chargeSource", b.chargeSource)
                put("fastChargeProtocol", b.fastChargeProtocol)
                put("vbusIbusReading", b.vbusIbusReading)
                put("designCapacityKernel", b.designCapacityKernel)
                put("powerProfileCapacity", b.powerProfileCapacity)
                put("actualFullCapacity", b.actualFullCapacity)
                put("estimatedHealthPct", b.estimatedHealthPct)
                put("cycleCount", b.cycleCount)
                put("technology", b.technology)
                put("powerSupplyNodes", JSONArray().apply {
                    b.powerSupplyNodes.forEach { n ->
                        put(JSONObject().put("name", n.name).put("attributesCount", n.attributes.size))
                    }
                })
                put("topWakelocks", JSONArray().apply {
                    b.topWakelocks.forEach { w -> put(JSONObject().put("name", w.label).put("detail", w.value).put("tag", w.tag)) }
                })
                put("thermalZones", JSONArray().apply {
                    csc.thermalZones.forEach { tz -> put(JSONObject().put("zone", tz.label).put("temp", tz.value)) }
                })
                put("coolingDevicesCount", sg.coolingDevices.size)
                put("coolingDevices", JSONArray().apply {
                    sg.coolingDevices.forEach { cd ->
                        put(JSONObject().put("name", cd.label).put("state", cd.value).put("tag", cd.tag))
                    }
                })
            })

            // §7 Layar, Audio & Media
            put("displayMedia", JSONObject().apply {
                put("panelName", dm.panelName)
                put("panelNode", dm.panelNode)
                put("resolutionPx", dm.resolutionPx)
                put("resolutionDp", dm.resolutionDp)
                put("diagonalAndMm", dm.diagonalAndMm)
                put("density", dm.densityInfo)
                put("aspectRatio", dm.aspectRatio)
                put("currentRefreshHz", dm.currentRefreshHz)
                put("supportedRefreshRates", JSONArray(dm.supportedRefreshChips))
                put("hdrAndWideColor", JSONArray(dm.hdrAndColorChips))
                put("cutout", dm.cutoutInfo)
                put("luminanceHdr", dm.luminanceRange)
                put("backlightNode", dm.backlightAndColorMode)
                put("displayPipelineHwc", dm.displayPipelineHwc)
                put("soundCardAlsa", dm.soundCard)
                put("audioHardwareLatency", dm.audioHardwareLatency)
                put("audioOutputRoutes", JSONArray(dm.audioOutputRoutes))
                put("audioCapabilities", JSONArray(dm.audioCapabilities))
                put("widevineLevel", dm.widevineLevel)
                put("widevineVendorVersion", dm.widevineVendorVersion)
                put("widevineHdcp", dm.widevineHdcp)
                put("widevineSystemId", sens(dm.widevineSystemId))
                put("clearKey", dm.clearKeySupported)
                put("extraDrm", dm.extraDrmSupport)
                put("videoDecodeMatrix", JSONArray(dm.videoDecodeMatrix))
                put("codecsTotal", dm.codecs.size)
                put("hardwareCodecs", JSONArray().apply {
                    dm.codecs.filter { it.isHardware }.forEach { c ->
                        put("${c.name} [${if (c.isEncoder) "ENC" else "DEC"}]: ${c.mimeTypes}")
                    }
                })
            })

            // §8 Kamera & Sensor MEMS
            put("cameraSensors", JSONObject().apply {
                put("cameras", JSONArray().apply {
                    csc.cameras.forEach { cam ->
                        put(JSONObject().apply {
                            put("title", cam.title)
                            put("kernelSensorIc", cam.kernelSensorIc)
                            put("aperture", cam.aperture)
                            put("focalLength", cam.focalLength)
                            put("focal35mm", cam.focal35mm)
                            put("fovDegrees", cam.fovDegrees)
                            put("opticalFormat", cam.opticalFormat)
                            put("sensorSizeMm", cam.sensorSizeMm)
                            put("pixelArray", cam.pixelArray)
                            put("pixelPitchUm", cam.pixelPitchUm)
                            put("cropFactor", cam.cropFactor)
                            put("maxDigitalZoom", cam.maxDigitalZoom)
                            put("colorFilter", cam.colorFilter)
                            put("hardwareLevel", cam.hardwareLevel)
                            put("isoRange", cam.isoRange)
                            put("exposureRange", cam.exposureRange)
                            put("videoStabilization", cam.videoStabilization)
                            put("maxVideoResolution", cam.maxVideoResolution)
                            put("fpsRanges", cam.fpsRanges)
                            put("afModes", JSONArray(cam.afModes))
                            put("capabilities", JSONArray(cam.capabilities))
                        })
                    }
                })
                put("sensors", JSONArray().apply {
                    csc.sensors.forEach { sn ->
                        put(JSONObject().apply {
                            put("name", sn.name)
                            put("vendor", sn.vendor)
                            put("reportingMode", sn.reportingMode)
                            put("isWakeUp", sn.isWakeUp)
                            put("powerMa", sn.powerMa)
                            put("resolution", sn.resolution)
                            put("maxRange", sn.maxRange)
                            put("delayRange", sn.delayRange)
                        })
                    }
                })
            })

            // §9 Konektivitas & Hardware (Wi-Fi + Cellular/SIM + BT + GNSS + NFC + Net Interfaces + Drivers/Chips/Buses/Modules)
            put("connectivityHardware", JSONObject().apply {
                put("wifi", JSONObject().apply {
                    put("status", cn.wifiStatus)
                    put("ssid", sens(cn.wifiSsid))
                    put("bssid", sens(cn.wifiBssid))
                    put("standard", cn.wifiStandard)
                    put("linkSpeed", cn.wifiLinkSpeed)
                    put("channelDetail", cn.wifiChannelDetail)
                    put("rssi", cn.wifiRssi)
                    put("ipv4", sens(cn.wifiIpV4))
                    put("ipv6", sens(cn.wifiIpV6))
                    put("gateway", sens(cn.wifiGateway))
                    put("dns", sens(cn.wifiDns))
                    put("mac", sens(cn.wifiMac))
                    put("vpnStatus", cn.wifiVpnStatus)
                    put("features", JSONArray(cn.wifiFeatures))
                })
                put("cellular", JSONObject().apply {
                    put("simSummary", cn.simSummary)
                    put("operator", sens(cn.cellOperator))
                    put("countryIso", cn.cellCountryIso)
                    put("networkType", cn.cellNetworkType)
                    put("radioDetail", cn.cellRadioDetail)
                    put("volteVowifi", cn.volteVowifiStatus)
                    put("signalStrength", cn.cellSignalStrength)
                    put("simSlots", JSONArray(cn.simSlotsDetail.map { sanitizeSimSlotEntry(it, opt, redacted) }))
                })
                put("bluetooth", JSONObject().apply {
                    put("state", cn.bluetoothState)
                    put("features", JSONArray(cn.bluetoothFeatures))
                    put("audioCodecs", JSONArray(cn.bluetoothAudioCodecs))
                })
                put("gnssFeatures", JSONArray(cn.gnssFeatures))
                put("nfcCapabilities", JSONArray(cn.nfcCapabilities))
                put("networkInterfaces", JSONArray().apply {
                    cn.networkInterfaces.forEach { ni -> put(JSONObject().put("iface", ni.label).put("stats", ni.value).put("state", ni.tag)) }
                })
                put("hardware", JSONObject().apply {
                    put("touchChip", dr.touchChip)
                    put("touchNode", dr.touchNode)
                    put("audioSoundCard", dr.audioSoundCard)
                    put("audioAmpChip", dr.audioAmpChip)
                    put("fingerprintChip", dr.fingerprintChip)
                    put("rtcChip", dr.rtcChip)
                    put("hapticChip", dr.hapticChip)
                    put("wlanBtChip", dr.wlanBtChip)
                    put("nfcChip", dr.nfcChip)
                    put("hasUwb", dr.hasUwb)
                    put("hasIrBlaster", dr.hasIrBlaster)
                    put("securityHal", dr.securityHalSummary)
                    put("biometricDetail", dr.biometricDetail)
                    put("usbTypeCPort", dr.usbTypeCPortInfo)
                    put("externalPeripherals", dr.externalPeripherals)
                    put("oemProjectInfo", sens(dr.oemProjectInfo))
                    put("pmicChip", dr.pmicChip)
                    put("chargerChip", dr.chargerChip)
                    put("fuelGaugeChip", dr.fuelGaugeChip)
                    put("usbSummary", dr.usbSummary)
                    put("i2cDevices", JSONArray().apply { dr.i2cDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                    put("spiDevices", JSONArray().apply { dr.spiDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                    put("iioDevices", JSONArray().apply { dr.iioDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                    put("inputDevices", JSONArray().apply { dr.inputDevices.forEach { put("${it.name} (${scrubSensitiveValue(it.detail, opt, redacted)})") } })
                    put("usbConnectedDevices", JSONArray().apply { dr.usbConnectedDevices.forEach { put("${it.name} (${it.detail})") } })
                    put("pcieSdioDevices", JSONArray().apply { dr.pcieSdioDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                    put("platformDriversCount", dr.platformDrivers.size)
                    put("kernelModules", JSONArray().apply { dr.kernelModules.forEach { put("${it.name} (${it.detail})") } })
                })
            })

            // §10 Aplikasi Terpasang
            put("apps", JSONObject().apply {
                val appsLoaded = s.sectionStatuses[DeviceInfoTab.APPS] in setOf(SectionLoadStatus.OK, SectionLoadStatus.EMPTY) || DeviceInfoTab.APPS in s.loadedTabs
                put("status", (s.sectionStatuses[DeviceInfoTab.APPS] ?: if (appsLoaded) SectionLoadStatus.OK else SectionLoadStatus.IDLE).name)
                if (appsLoaded) {
                    val userCnt = s.installedApps.count { !it.isSystem }
                    put("total", s.installedApps.size)
                    put("userApps", userCnt)
                    put("systemApps", s.installedApps.size - userCnt)
                }
                if (opt.includeApps && appsLoaded) {
                    put("list", JSONArray().apply {
                        s.installedApps.forEach { a ->
                            put(JSONObject().apply {
                                put("name", a.appName)
                                put("package", a.packageName)
                                put("version", a.versionName)
                                put("targetSdk", a.targetSdk)
                                put("abi", a.primaryAbi)
                                put("size", a.apkSizeReadable)
                                put("isSystem", a.isSystem)
                                put("isEnabled", a.isEnabled)
                            })
                        }
                    })
                }
            })

            // §11 Lampiran Teknis: Data Kernel & Sysfs Dump
            if (opt.includeKernelTuningDump && s.kernelTuningDump.isNotEmpty()) {
                put("kernelTuningDump", JSONObject().apply {
                    s.kernelTuningDump.forEach { sec ->
                        if (!opt.includeSensitive && sec.key.equals("active_root_modules", ignoreCase = true)) {
                            put(sec.key, JSONObject().put("title", sec.title).put("redacted", true).put("nodes", JSONArray()))
                            return@forEach
                        }
                        put(sec.key, JSONObject().apply {
                            put("title", sec.title)
                            put("nodes", JSONArray().apply {
                                sec.entries.forEach { e ->
                                    val outVal = if (!opt.includeSensitive && isSensitiveKv(e.path)) redacted else scrubSensitiveValue(e.value, opt, redacted)
                                    put(JSONObject().put("path", e.path).put("mode", e.mode).put("value", outVal))
                                }
                            })
                        })
                    }
                })
            }
        }.toString(2)
    }

    private fun buildMarkdown(
        s: DeviceInfoUiState,
        opt: DeviceExportOptions,
        ts: String,
        redacted: String,
        sens: (String) -> String,
        warnings: List<String>
    ): String = buildString(16384) {
        val en = opt.english
        fun t(idText: String, enText: String) = if (en) enText else idText
        fun code(v: String): String = codeSafe(v, redacted)

        val id = s.identity
        val sy = s.system
        val sg = s.socGpu
        val m = s.memory
        val pm = s.partitionsMounts
        val dr = s.driversHardware
        val dm = s.displayMedia
        val b = s.battery
        val csc = s.cameraSensorsConn
        val cn = csc.connectivity

        val memPsi = extractPsi(m.psiSummary, "MEMORY", "CPU").ifBlank { m.psiSummary }
        val ioPsi = extractPsi(m.psiSummary, "IO")

        fun kv(label: String, value: String, mono: Boolean = false) {
            val v = sanitizeInlineText(value)
            if (v.isEmpty()) return
            append("- **").append(label).append("**: ")
            if (mono) append(code(v)) else append(v)
            append('\n')
        }

        appendLine(t("# Lynx Device Passport (Audit Lengkap 10-Tab)", "# Lynx Device Passport (Full 10-Tab Audit)"))
        val modeLbl = if (opt.includeSensitive) t("DISERTAKAN (LENGKAP)", "INCLUDED (FULL)") else t("DISENSOR (AMAN)", "REDACTED (SAFE)")
        appendLine("> ${t("Diekspor", "Exported")}: ${code(ts)} · ${t("Skema", "Schema")}: `v$SCHEMA_VERSION` · ${t("Data Sensitif", "Sensitive Data")}: **$modeLbl**")
        if (warnings.isNotEmpty()) {
            appendLine("> ${t("Catatan Kelengkapan", "Completeness Notes")}: " + warnings.joinToString(" | ") { sanitizeInlineText(it) })
        }

        // Ringkasan Eksekutif (TL;DR)
        val tldrModel = listOf(id.brand.takeIfValid(), id.model.takeIfValid()).filterNotNull().joinToString(" ").ifBlank { "—" }
        val tldrCodename = id.deviceCodename.takeIfValid()?.let { " (${code(it)})" }.orEmpty()
        val tldrOs = if (sy.androidVersion.isNotBlank()) {
            val verLabel = if (sy.androidVersion.startsWith("Android", ignoreCase = true)) sy.androidVersion else "Android ${sy.androidVersion}"
            val apiLabel = if (sy.apiLevel.startsWith("API", ignoreCase = true)) sy.apiLevel else "API ${sy.apiLevel}"
            "$verLabel ($apiLabel) · Patch ${sy.securityPatch.ifBlank { "—" }}"
        } else "—"
        val tldrSoc = id.socGroundTruth.takeIfValid() ?: sg.socName.takeIfValid() ?: "—"
        val tldrRamStorage = "${m.totalRamReadable.ifBlank { "—" }} / ${m.storageTotalReadable.ifBlank { "—" }}"
        val tldrBattery = if (b.levelPercent > 0 || b.estimatedHealthPct.isNotBlank() || b.health.isNotBlank()) {
            "${b.levelPercent}% · ${b.estimatedHealthPct.takeIfValid() ?: b.health.takeIfValid() ?: "—"}"
        } else "—"
        val tldrSpoof = if (id.isSpoofed) t("SPOOF TERDETEKSI", "SPOOF DETECTED") else t("Asli / Bersih", "Genuine / Clean")
        val tldrRoot = if (opt.includeSensitive) id.rootEnvironment.ifBlank { "—" } else redacted

        appendLine(t("\n## Ringkasan Eksekutif (TL;DR)", "\n## Executive Summary (TL;DR)"))
        kv(t("Model", "Model"), "$tldrModel$tldrCodename")
        kv(t("Sistem Operasi", "Operating System"), tldrOs)
        kv("SoC", tldrSoc, mono = true)
        kv(t("RAM / Penyimpanan", "RAM / Storage"), tldrRamStorage)
        kv(t("Kesehatan Baterai", "Battery Health"), tldrBattery)
        kv(t("Status Spoof / Root", "Spoof / Root Status"), "$tldrSpoof · Root: $tldrRoot")

        // Daftar Isi (1:1 with 10-tab UI order + Appendix)
        val hasSys = sy.androidVersion.isNotBlank() || s.playIntegrity.isChecked
        val hasSoc = sg.socName.isNotBlank() || sg.clusters.isNotEmpty()
        val hasMem = m.totalRamReadable.isNotBlank()
        val hasStorage = m.storageTotalReadable.isNotBlank() || pm.partitions.isNotEmpty() || pm.mounts.isNotEmpty()
        val hasBat = b.status.isNotBlank() || b.levelPercent > 0 || b.powerSupplyNodes.isNotEmpty() || csc.thermalZones.isNotEmpty() || sg.coolingDevices.isNotEmpty()
        val hasDisplay = dm.panelName.isNotBlank() || dm.resolutionPx.isNotBlank() || dm.codecs.isNotEmpty()
        val hasCam = csc.cameras.isNotEmpty() || csc.sensors.isNotEmpty()
        val hasConn = cn.wifiStatus.isNotBlank() || cn.simSummary.isNotBlank() || cn.bluetoothState.isNotBlank() || cn.gnssFeatures.isNotEmpty() || cn.nfcCapabilities.isNotEmpty() || cn.networkInterfaces.isNotEmpty()
        val hasDrivers = dr.touchChip.isNotBlank() || dr.i2cDevices.isNotEmpty() || dr.spiDevices.isNotEmpty() || dr.platformDrivers.isNotEmpty() || dr.kernelModules.isNotEmpty()
        val hasConnHw = hasConn || hasDrivers
        val hasKernelDump = opt.includeKernelTuningDump && s.kernelTuningDump.isNotEmpty()

        appendLine(t("\n## Daftar Isi", "\n## Table of Contents"))
        appendLine("- §1 ${t("Ringkasan", "Summary")}")
        if (hasSys) appendLine("- §2 ${t("Sistem & Keamanan", "System & Security")}")
        if (hasSoc) appendLine("- §3 SoC & GPU")
        if (hasMem) appendLine("- §4 ${t("RAM & Memori", "RAM & Memory")}")
        if (hasStorage) appendLine("- §5 ${t("Penyimpanan", "Storage")}")
        if (hasBat) appendLine("- §6 ${t("Baterai & Termal", "Battery & Thermal")}")
        if (hasDisplay) appendLine("- §7 ${t("Layar, Audio & Media", "Display, Audio & Media")}")
        if (hasCam) appendLine("- §8 ${t("Kamera & Sensor MEMS", "Cameras & MEMS Sensors")}")
        if (hasConnHw) appendLine("- §9 ${t("Konektivitas & Hardware", "Connectivity & Hardware")}")
        appendLine("- §10 ${t("Aplikasi Terpasang", "Installed Apps")}")
        if (hasKernelDump) appendLine("- §11 ${t("Lampiran Teknis: Data Kernel & Sysfs Dump", "Technical Appendix: Kernel & Sysfs Dump")}")

        // §1 RINGKASAN
        appendLine(t("\n## 1. Ringkasan", "\n## 1. Summary"))
        kv(t("Pabrikan / Merek", "Manufacturer / Brand"), "${id.manufacturer} / ${id.brand}")
        kv(t("Model & Kode Perangkat", "Model & Codename"), "${sanitizeInlineText(id.model)} (${code(id.deviceCodename)} · ${code(id.product)})")
        kv(t("Board / Perangkat Keras", "Board / Hardware"), "${id.board} / ${id.hardware}")
        kv(t("Versi Kernel", "Kernel Version"), id.kernelVersion, mono = true)
        kv("SoC Ground Truth", "${id.socGroundTruth}${if (id.isSpoofed) t(" — SPOOF TERDETEKSI", " — SPOOF DETECTED") else ""}", mono = true)
        kv(t("Node Verifikasi Kernel", "Kernel Verification Node"), id.socGroundTruthPath, mono = true)
        kv(t("SoC Properti Sistem", "System Prop SoC"), id.socReportedProp)
        if (id.isSpoofed) {
            kv(t("Alasan Spoof", "Spoof Reason"), id.spoofReason)
            kv(t("Modul Terduga", "Suspect Modules"), if (opt.includeSensitive) id.spoofSuspectModules else redacted)
        }
        kv(t("Rilis Android Awal", "Initial Android Release"), id.firstApiLevel)
        kv(t("Lingkungan Root", "Root Environment"), if (opt.includeSensitive) id.rootEnvironment else redacted)
        kv("SELinux", id.selinuxMode)
        kv(t("Sidik Jari Build", "Build Fingerprint"), id.buildFingerprint, mono = true)

        appendLine(t("\n### Identitas Pribadi & Telekomunikasi", "\n### Personal & Telecom Identifiers"))
        kv("IMEI 1", sens(id.imei1), mono = true)
        kv("IMEI 2", sens(id.imei2), mono = true)
        kv("IMSI", sens(id.imsi), mono = true)
        kv(t("ICCID (Serial SIM)", "ICCID (SIM Serial)"), sens(id.iccid), mono = true)
        kv(t("Nomor Telepon (MSISDN)", "Phone Number (MSISDN)"), sens(id.phoneNumber), mono = true)
        kv("Android ID (SSAID)", sens(id.androidIdSsaid), mono = true)
        kv("GSF ID", sens(id.gsfIdReal), mono = true)
        kv(t("Serial Perangkat Keras", "Hardware Serial"), sens(id.hardwareSerial), mono = true)
        kv(t("ID Die Chip SoC", "SoC Chip Die ID"), sens(id.chipDieId), mono = true)
        kv("Bluetooth MAC", sens(id.bluetoothMac), mono = true)
        kv(t("ID Unik Widevine", "Widevine Unique ID"), sens(id.widevineDeviceId), mono = true)
        if (isPublicIpValid(id.publicIpInfo)) kv(t("IP Publik (WAN) & ISP", "Public IP (WAN) & ISP"), sens(id.publicIpInfo), mono = true)

        // §2 SISTEM & KEAMANAN (OS/Firmware + Key Attestation/CRL + Security/Boot + Kernel + Runtime + Overrides/Config)
        if (hasSys) {
            appendLine(t("\n## 2. Sistem & Keamanan", "\n## 2. System & Security"))
            if (sy.androidVersion.isNotBlank()) {
                appendLine(t("\n### Sistem Operasi & Firmware", "\n### OS & Firmware"))
                kv("Android / API", "${sy.androidVersion} (${sy.apiLevel})")
                kv(t("Patch Keamanan", "Security Patch"), sy.securityPatch)
                kv("Build", "${sy.buildId} · ${sy.buildType} · ${sy.buildTags} · ${sy.buildIncremental} (${sy.buildDate})")
                kv("Baseband / Modem", sy.baseband, mono = true)
                kv("Bootloader", sy.bootloader, mono = true)
                kv(t("Slot Aktif & Partisi Dinamis", "Active Slot & Dynamic Partitions"), "${sy.activeSlot} · ${sy.dynamicPartitions}")
                kv("Project Treble / GSI", "${sy.trebleVndk} · ${sy.trebleGsiRecommendation}")
                kv(t("Enkripsi Penyimpanan", "Storage Encryption"), sy.encryptionState)
                kv(t("Bahasa & Zona Waktu", "Language & Timezone"), sy.languageTimezone)
            }

            appendLine(t("\n### Atestasi Kunci & CRL Google", "\n### Key Attestation & Google CRL"))
            if (s.playIntegrity.isChecked) {
                val ig = s.playIntegrity
                kv(t("Tingkat Keamanan", "Security Level"), ig.securityLevel)
                kv("Keybox / CRL", "${ig.keyboxState} (${if (opt.includeSensitive) ig.keyboxLabel else redacted}) · ${ig.crlStatus}")
                if (ig.crlRevokedSerial.isNotBlank()) kv(t("Serial CRL Dicabut", "Revoked CRL Serial"), sens(ig.crlRevokedSerial), mono = true)
                kv(t("Akar Kepercayaan", "Root of Trust"), "${ig.rootOfTrustState} (${ig.rootOfTrustLabel}) · locked=${ig.deviceLocked ?: "—"} · ${ig.verifiedBootState}")
                kv(t("Lingkungan", "Environment"), "${ig.environmentState} (${ig.environmentLabel})")
                if (opt.includeSensitive && ig.environmentSignals.isNotEmpty()) kv(t("Sinyal Stealth", "Stealth Signals"), ig.environmentSignals.joinToString(", "))
                kv(
                    t("Diagnosis", "Diagnosis"),
                    if (opt.includeSensitive) ig.diagnosis
                    else safeTechnicalDiagnosis(ig, en, redacted)
                )
                if (ig.forensicItems.isNotEmpty()) {
                    appendLine(t("\n#### Detail Forensik Atestasi Kunci", "\n#### Key Attestation Forensic Details"))
                    ig.forensicItems.forEach { fi ->
                        val outVal = if (!opt.includeSensitive && (fi.sensitive || SENSITIVE_FORENSIC_LABEL_REGEX.containsMatchIn(fi.label))) {
                            redacted
                        } else {
                            scrubSensitiveValue(fi.value, opt, redacted)
                        }
                        kv(fi.label, outVal)
                    }
                }
            } else {
                kv("Status", t("Belum dijalankan (on-demand)", "Not run yet (on-demand)"))
            }

            if (sy.androidVersion.isNotBlank()) {
                appendLine(t("\n### Keamanan, Kernel & Runtime", "\n### Security, Kernel & Runtime"))
                kv("Kernel Linux", sy.kernelVersionFull, mono = true)
                kv("Verified Boot / DM-Verity", "${sy.verifiedBootState} · ${sy.dmVerityMode}")
                kv(t("Digest VBMeta AVB", "AVB VBMeta Digest"), sens(sy.vbmetaDigest), mono = true)
                kv("Bootloader & FRP", sy.bootloaderFrpStatus, mono = true)
                kv(t("Lingkungan Root", "Root Environment"), if (opt.includeSensitive) sy.rootEnvironment else redacted)
                kv(t("Audit Debugging", "Debugging Audit"), sy.debuggingRiskSummary)
                kv(t("GKI / KMI & Ukuran Halaman", "GKI / KMI & Page Size"), "${sy.gkiKmiStatus} · ${sy.kernelPageSize}")
                kv(t("Mitigasi Kernel", "Kernel Mitigations"), sy.kernelMitigations, mono = true)
                kv(t("Penjadwal & TCP", "Scheduler & TCP"), sy.schedulerAndTcp, mono = true)
                kv("BusyBox / Java VM", "${sy.busyboxInfo} · ${sy.javaVm}")
                kv("GMS / WebView", "${sy.gmsVersion} · ${sy.webviewVersion}")
                kv("Mainline & APEX", sy.mainlineAndApex)
                kv(t("SSL / Sertifikat CA", "SSL / CA Certs"), "${sy.sslVersion} · ${sy.caCertificatesSummary}")
                kv(t("Uptime & Deep Sleep", "Uptime & Deep Sleep"), sy.uptimeAndDeepSleep)
                kv(t("tzdata & Font Sistem", "tzdata & System Fonts"), sy.tzdataAndFonts)
                kv(t("Baris Perintah Kernel", "Kernel Command Line"), sanitizeCmdline(sy.kernelCmdline, opt, redacted), mono = true)

                if (sy.modulePropOverrides.isNotEmpty()) {
                    if (opt.includeSensitive) {
                        appendLine(t("\n### Override system.prop Modul Root (${sy.modulePropOverrides.size})", "\n### Root Module system.prop Overrides (${sy.modulePropOverrides.size})"))
                        sy.modulePropOverrides.forEach {
                            appendLine("- ${code("[${it.tag}]")} ${code("${it.label}=${it.value}")}")
                        }
                    } else {
                        kv(t("Override system.prop Modul Root", "Root Module system.prop Overrides"), "${sy.modulePropOverrides.size} ($redacted)")
                    }
                }
                if (sy.kernelConfigItems.isNotEmpty()) {
                    appendLine(t("\n### Sorotan Konfigurasi Kernel (${sy.kernelConfigItems.size})", "\n### Kernel Config Highlights (${sy.kernelConfigItems.size})"))
                    sy.kernelConfigItems.forEach { appendLine("- ${code("${it.label}=${it.value}")}") }
                }
            }
        }

        // §3 SoC & GPU
        if (hasSoc) {
            appendLine("\n## 3. SoC & GPU")
            kv(t("Chipset / Vendor / Board", "Chipset / Vendor / Board"), "${sg.socName} · ${sg.socVendor} · ${sg.boardPlatform}")
            kv(t("Total Core & ABI", "Total Cores & ABIs"), "${sg.cpuCoresTotal} Core · ${sg.supportedAbis.joinToString(", ")}")
            if (sg.isaExtensions.isNotEmpty()) kv(t("Ekstensi ISA", "ISA Extensions"), sg.isaExtensions.joinToString(", "), mono = true)
            sg.clusters.forEach { cl ->
                appendLine("\n### ${sanitizeInlineText(cl.name)} (${sanitizeInlineText(cl.coreArchitecture)} · Core ${sanitizeInlineText(cl.affectedCpus)})")
                kv(t("Rentang & Governor", "Range & Governor"), "${cl.minMhz}–${cl.maxMhz} MHz · Gov ${code(cl.governor)} · Cache: ${cl.cacheSummary}")
                kv(t("Sumber Voltase", "Voltage Source"), cl.voltageSource, mono = true)
                if (cl.steps.isNotEmpty()) {
                    appendLine(t("- **Langkah OPP**: ", "- **OPP Steps**: ") + cl.steps.joinToString(" | ") { st ->
                        val v = if (st.voltageMv != "—") " @ ${st.voltageMv}" else ""
                        "${st.freqMhz}MHz$v (${st.percent})"
                    })
                }
            }
            if (sg.cciSteps.isNotEmpty()) {
                kv(t("OPP Interkoneksi CCI", "CCI Interconnect OPP"), sg.cciSteps.joinToString(" | ") { "${it.freqMhz}MHz @ ${it.voltageMv}" }, mono = true)
            }
            appendLine(t("\n### GPU & Grafis", "\n### GPU & Graphics"))
            kv(t("Renderer & Vendor GPU", "GPU Renderer & Vendor"), "${sg.openGl.renderer} (${sg.openGl.vendor}) · Platform: ${sg.gpuPlatform}")
            kv("OpenGL ES / GLSL / EGL", "${sg.openGl.version} · ${sg.openGl.glslVersion} · ${sg.openGl.eglVersion}")
            kv(t("Batas OpenGL", "GL Limits"), "MaxTex=${sg.openGl.maxTextureSize} · 3D=${sg.openGl.max3dTextureSize} · Viewport=${sg.openGl.maxViewportDims} · Ext=${sg.openGl.extensions.size}")
            if (sg.gpuOppSteps.isNotEmpty()) {
                kv(t("Langkah OPP GPU (${sg.gpuDriverNode})", "GPU OPP Steps (${sg.gpuDriverNode})"), sg.gpuOppSteps.joinToString(" | ") { "${it.freqMhz}MHz @ ${it.voltageMv}" }, mono = true)
            }
            kv("Vulkan", "${sg.vulkan.apiVersion} · ${sg.vulkan.hardwareLevel} · dEQP ${sg.vulkan.deqpLevel}")
            kv("PMIC / NPU / AI", "PMIC: ${sg.pmicSummary} · NPU/DSP: ${sg.npuDspHardware} · AI: ${sg.nnapiAndOpenCl}")
            kv("CPUIdle & BogoMIPS", "${sg.cpuIdleSummary} · ${sg.bogomipsAndRev}", mono = true)
            kv(t("Rel Regulator", "Regulator Rails"), "${sg.regulators.size} ${t("rel regulator", "regulator rails")}")
        }

        // §4 RAM & MEMORI (DRAM + ZRAM + Swappiness + VM/Memory PSI)
        if (hasMem) {
            appendLine(t("\n## 4. RAM & Memori", "\n## 4. RAM & Memory"))
            kv("RAM", "Kernel ${m.totalRamReadable} · Usable ${m.usableRamReadable} · ${t("Tersedia", "Available")} ${m.availableRamReadable}")
            kv(t("Chip DRAM", "DRAM Chip"), "${m.dramTypeInfo} (${m.dramProbeNode})")
            kv("ZRAM & Swappiness", "${m.zramDisksize} · Algo ${m.zramAlgorithm} · ${t("Rasio", "Ratio")} ${m.zramCompressionRatio} · swappiness=${m.swappiness}")
            kv(t("Tuning VM", "VM Tuning"), m.vmTuningSummary, mono = true)
            if (memPsi.isNotBlank()) kv(t("PSI Memori / CPU", "Memory / CPU PSI"), memPsi, mono = true)
        }

        // §5 PENYIMPANAN (Internal Flash + Health + MicroSD + super + Partisi Blok + Mount Points + I/O PSI)
        if (hasStorage) {
            appendLine(t("\n## 5. Penyimpanan", "\n## 5. Storage"))
            if (m.storageTotalReadable.isNotBlank()) {
                kv(t("Penyimpanan Internal (/data)", "Internal Storage (/data)"), "Total ${m.storageTotalReadable} · ${t("Terpakai", "Used")} ${m.storageUsedReadable} · ${t("Bebas", "Free")} ${m.storageFreeReadable}")
                kv(t("IC Flash & Antarmuka", "Flash IC & Interface"), "${m.flashInterface} · ${m.flashVendorModel} · Flash ID: ${m.flashId}")
                kv(t("Info SCSI", "SCSI Info"), m.scsiInfo)
                kv(t("Penjadwal I/O & Read-Ahead", "I/O Scheduler & Read-Ahead"), "${m.ioScheduler} · Read-Ahead ${m.readAheadKb}")
                kv(t("Kesehatan UFS/eMMC", "UFS/eMMC Health"), "LifeTime A: ${m.storageLifeA} · LifeTime B: ${m.storageLifeB} · Pre-EOL: ${m.storagePreEol}")
                if (ioPsi.isNotBlank()) kv(t("PSI I/O", "I/O PSI"), ioPsi, mono = true)
                kv(t("Enkripsi / TRIM / Inodes", "Encryption / TRIM / Inodes"), "${m.storageEncryptionDetail} · ${m.dataInodesSummary}")
                kv(t("Kartu MicroSD Eksternal", "External MicroSD Card"), m.externalSdCard)
            }
            if (pm.partitions.isNotEmpty() || pm.mounts.isNotEmpty()) {
                kv(t("Ringkasan Partisi", "Partition Summary"), "${pm.partitions.size} ${t("partisi blok", "block partitions")} · ${pm.mounts.size} ${t("titik mount", "mount points")}")
                if (pm.superBreakdown.isNotEmpty()) {
                    appendLine(t("\n### Rincian Partisi Dinamis (super)", "\n### Dynamic super Breakdown"))
                    pm.superBreakdown.forEach { appendLine("- ${code(it.label)}: ${sanitizeInlineText(it.value)} (${sanitizeInlineText(it.tag)})") }
                }
                if (pm.partitions.isNotEmpty()) {
                    appendLine(t("\n### Partisi Blok (${pm.partitions.size})", "\n### Block Partitions (${pm.partitions.size})"))
                    pm.partitions.forEach { pt ->
                        appendLine("- ${code(pt.name)} (${pt.sizeReadable}) · ${code(pt.blockDevice)} → ${code(pt.byNamePath)}")
                    }
                }
                val allPhys = pm.mounts.filter { it.isPhysical }
                val primaryMounts = allPhys.filter {
                    !it.mountPoint.contains("/data_mirror/") &&
                        !it.mountPoint.endsWith(".so") && !it.mountPoint.endsWith(".jar") &&
                        !it.mountPoint.endsWith(".apk") && !it.mountPoint.endsWith(".odex") &&
                        !it.mountPoint.startsWith("/system/lib") && !it.mountPoint.startsWith("/vendor/lib")
                }.distinctBy { it.mountPoint }
                if (primaryMounts.isNotEmpty()) {
                    val extraOverlay = (allPhys.size - primaryMounts.size).coerceAtLeast(0)
                    val suffix = if (extraOverlay > 0) " · +$extraOverlay ${t("mount bind/overlay pustaka", "bind/overlay library mounts")}" else ""
                    appendLine(t("\n### Titik Mount Fisik (${primaryMounts.size}$suffix)", "\n### Physical Mount Points (${primaryMounts.size}$suffix)"))
                    primaryMounts.forEach { mt ->
                        appendLine("- ${code(mt.mountPoint)} (${mt.fsType.uppercase(Locale.ROOT)}, ${mt.accessMode}) ← ${code(mt.source)}")
                    }
                }
            }
        }

        // §6 BATERAI & TERMAL (Battery live + Health + Power Supply + Wakelocks + Thermal Zones & Cooling Devices)
        if (hasBat) {
            appendLine(t("\n## 6. Baterai & Termal", "\n## 6. Battery & Thermal"))
            if (b.status.isNotBlank() || b.levelPercent > 0 || b.powerSupplyNodes.isNotEmpty()) {
                kv(t("Status & Level", "Level & Status"), "${b.levelPercent}% · ${b.status} · ${t("Kesehatan API", "API Health")}: ${b.health}")
                kv(t("Telemetri Live", "Live Telemetry"), "${t("Suhu", "Temp")} ${b.tempC} · ${t("Tegangan", "Voltage")} ${b.voltageMv} · ${t("Arus", "Current")} ${b.currentMa} · ${t("Daya", "Power")} ${b.livePowerWatts}")
                kv(t("Pengisian & VBUS", "Charging & VBUS"), "${t("Sumber", "Source")}: ${b.chargeSource} · ${t("Protokol", "Protocol")}: ${b.fastChargeProtocol} · VBUS/IBUS: ${code(b.vbusIbusReading)}")
                kv(t("Kapasitas", "Capacity"), "${t("Desain Kernel", "Kernel Design")} ${b.designCapacityKernel} · PowerProfile ${b.powerProfileCapacity} · ${t("Penuh Aktual", "Actual Full")} ${b.actualFullCapacity} · ${t("Est. Kesehatan", "Est. Health")} ${b.estimatedHealthPct}")
                kv(t("Siklus & Teknologi", "Cycles & Technology"), "${b.cycleCount} · ${b.technology}")
                if (b.powerSupplyNodes.isNotEmpty()) {
                    kv(t("Node Power Supply", "Power Supply Nodes"), b.powerSupplyNodes.joinToString(", ") { "${it.name}(${it.attributes.size})" }, mono = true)
                }
                if (b.topWakelocks.isNotEmpty()) {
                    appendLine(t("\n### Wakelock Kernel Teratas (${b.topWakelocks.size})", "\n### Top Kernel Wakelocks (${b.topWakelocks.size})"))
                    b.topWakelocks.forEach { appendLine("- ${code(it.label)}: ${sanitizeInlineText(it.value)}") }
                }
            }
            if (csc.thermalZones.isNotEmpty()) {
                appendLine(t("\n### Zona Termal (${csc.thermalZones.size} zona)", "\n### Thermal Zones (${csc.thermalZones.size} zones)"))
                csc.thermalZones.forEach { tz ->
                    appendLine("- ${code(tz.label)}: ${sanitizeInlineText(tz.value)}")
                }
            }
            if (sg.coolingDevices.isNotEmpty()) {
                appendLine(t("\n### Perangkat Pendingin (${sg.coolingDevices.size} perangkat)", "\n### Cooling Devices (${sg.coolingDevices.size} devices)"))
                sg.coolingDevices.forEach { cd ->
                    val tagPart = cd.tag.takeIfValid()?.let { " ($it)" }.orEmpty()
                    appendLine("- ${code(cd.label)}$tagPart: ${sanitizeInlineText(cd.value)}")
                }
            }
        }

        // §7 LAYAR, AUDIO & MEDIA
        if (hasDisplay) {
            appendLine(t("\n## 7. Layar, Audio & Media", "\n## 7. Display, Audio & Media"))
            kv(t("Panel Layar (LCM)", "Display Panel (LCM)"), "${sanitizeInlineText(dm.panelName)} (${code(dm.panelNode)})")
            kv(t("Resolusi & Dimensi", "Resolution & Dimensions"), "${dm.resolutionPx} (${dm.resolutionDp}) · ${dm.diagonalAndMm} · ${dm.densityInfo} · ${dm.aspectRatio}")
            kv(t("Laju Penyegaran", "Refresh Rate"), "${dm.currentRefreshHz} · ${t("Didukung", "Supported")}: ${dm.supportedRefreshChips.joinToString(", ")}")
            kv(t("HDR & Gamut Warna", "HDR & Color Gamut"), "${dm.hdrAndColorChips.joinToString(", ")} · Luminansi: ${dm.luminanceRange}")
            kv(t("Cutout / Lampu Latar / HWC", "Cutout / Backlight / HWC"), "${sanitizeInlineText(dm.cutoutInfo)} · ${code(dm.backlightAndColorMode)} · ${sanitizeInlineText(dm.displayPipelineHwc)}")
            kv(t("Audio ALSA & Latensi", "Audio ALSA & Latency"), "${dm.soundCard} · ${dm.audioHardwareLatency}")
            if (dm.audioOutputRoutes.isNotEmpty()) kv(t("Rute Output Audio", "Audio Output Routes"), dm.audioOutputRoutes.joinToString(", "))
            if (dm.audioCapabilities.isNotEmpty()) kv(t("Kapabilitas Audio", "Audio Capabilities"), dm.audioCapabilities.joinToString(", "))
            kv("Widevine DRM", "${dm.widevineLevel} · ${dm.widevineVendorVersion} · HDCP ${dm.widevineHdcp} · SysID ${code(sens(dm.widevineSystemId))}")
            kv(t("ClearKey & DRM Lain", "ClearKey & Other DRM"), "${dm.clearKeySupported} · ${dm.extraDrmSupport}")
            if (dm.videoDecodeMatrix.isNotEmpty()) kv(t("Matriks Dekode Perangkat Keras", "Hardware Decode Matrix"), dm.videoDecodeMatrix.joinToString(", "))
            val hwCodecs = dm.codecs.filter { it.isHardware }
            kv(t("Total Codec Media", "Total MediaCodecs"), "${dm.codecs.size} total (${hwCodecs.size} ${t("Akselerasi Perangkat Keras", "Hardware Accelerated")})")
            if (hwCodecs.isNotEmpty()) {
                appendLine(t("\n### Codec Media Perangkat Keras (${hwCodecs.size})", "\n### Hardware Media Codecs (${hwCodecs.size})"))
                hwCodecs.forEach { c ->
                    appendLine("- ${code(c.name)} [${if (c.isEncoder) "ENC" else "DEC"}]: ${sanitizeInlineText(c.mimeTypes)}")
                }
            }
        }

        // §8 KAMERA & SENSOR MEMS
        if (hasCam) {
            appendLine(t("\n## 8. Kamera & Sensor MEMS", "\n## 8. Cameras & MEMS Sensors"))
            if (csc.cameras.isNotEmpty()) {
                appendLine(t("\n### Kamera (${csc.cameras.size} modul)", "\n### Cameras (${csc.cameras.size} modules)"))
                csc.cameras.forEach { cam ->
                    val icPart = cam.kernelSensorIc.takeIfValid()?.let { " (${code(it)})" }.orEmpty()
                    appendLine("- **${sanitizeInlineText(cam.title)}**$icPart")
                    val optics = listOfNotNull(
                        cam.aperture.takeIfValid(),
                        cam.focalLength.takeIfValid()?.let { fl ->
                            val eq = cam.focal35mm.takeIfValid()
                            if (eq != null) "$fl ($eq)" else fl
                        },
                        cam.fovDegrees.takeIfValid()?.let { "FOV $it" },
                        cam.opticalFormat.takeIfValid()?.let { fmt ->
                            val sz = cam.sensorSizeMm.takeIfValid()
                            if (sz != null) "$fmt ($sz)" else fmt
                        }
                    )
                    if (optics.isNotEmpty()) appendLine("  - ${t("Optik", "Optics")}: ${optics.joinToString(", ")}")
                    val sensorMeta = listOfNotNull(
                        cam.pixelArray.takeIfValid()?.let { arr ->
                            val pitch = cam.pixelPitchUm.takeIfValid()
                            if (pitch != null) "$arr ($pitch)" else arr
                        },
                        cam.hardwareLevel.takeIfValid(),
                        cam.isoRange.takeIfValid()?.let { "ISO $it" },
                        cam.maxVideoResolution.takeIfValid()?.let { "${t("Video Maks", "Max Video")} $it" }
                    )
                    if (sensorMeta.isNotEmpty()) appendLine("  - Sensor: ${sensorMeta.joinToString(", ")}")
                }
            }
            if (csc.sensors.isNotEmpty()) {
                appendLine(t("\n### Sensor MEMS (${csc.sensors.size} sensor)", "\n### MEMS Sensors (${csc.sensors.size} sensors)"))
                csc.sensors.forEach { sn ->
                    val bits = listOfNotNull(
                        sn.reportingMode.takeIfValid(),
                        if (sn.isWakeUp) "Wake-up" else null,
                        sn.powerMa.takeIfValid(),
                        sn.maxRange.takeIfValid()?.let { "${t("Maks", "Max")} $it" }
                    )
                    appendLine("- **${sanitizeInlineText(sn.name)}** (${sanitizeInlineText(sn.vendor)})" + if (bits.isNotEmpty()) " · ${bits.joinToString(" · ")}" else "")
                }
            }
        }

        // §9 KONEKTIVITAS & HARDWARE
        if (hasConnHw) {
            appendLine(t("\n## 9. Konektivitas & Hardware", "\n## 9. Connectivity & Hardware"))
            if (hasConn) {
                appendLine("\n### Wi-Fi")
                val wifiLink = listOfNotNull(
                    cn.wifiStatus.takeIfValid(),
                    cn.wifiStandard.takeIfValid(),
                    cn.wifiLinkSpeed.takeIfValid(),
                    cn.wifiChannelDetail.takeIfValid(),
                    cn.wifiRssi.takeIfValid()
                ).joinToString(" · ")
                kv(t("Status & Koneksi", "Status & Link"), wifiLink)
                kv("VPN", cn.wifiVpnStatus)
                kv("SSID", sens(cn.wifiSsid), mono = true)
                kv("BSSID", sens(cn.wifiBssid), mono = true)
                kv("IPv4", sens(cn.wifiIpV4), mono = true)
                kv("IPv6", sens(cn.wifiIpV6), mono = true)
                kv("Gateway", sens(cn.wifiGateway), mono = true)
                kv("DNS", sens(cn.wifiDns), mono = true)
                kv("MAC", sens(cn.wifiMac), mono = true)
                if (cn.wifiFeatures.isNotEmpty()) kv(t("Fitur Wi-Fi", "Wi-Fi Features"), cn.wifiFeatures.joinToString(", "))

                appendLine(t("\n### Seluler & SIM", "\n### Cellular & SIM"))
                kv(t("Ringkasan SIM", "SIM Summary"), cn.simSummary)
                kv("Operator", sens(cn.cellOperator))
                kv(t("Kode Negara (ISO)", "Country ISO"), cn.cellCountryIso)
                kv(t("Tipe Jaringan", "Network Type"), cn.cellNetworkType)
                kv("Radio", cn.cellRadioDetail)
                kv("VoLTE / VoWiFi", cn.volteVowifiStatus)
                kv(t("Kekuatan Sinyal", "Signal Strength"), cn.cellSignalStrength)
                if (cn.simSlotsDetail.isNotEmpty()) {
                    appendLine(t("- **Slot SIM**:", "- **SIM Slots**:"))
                    cn.simSlotsDetail.forEach { slot ->
                        appendLine("  - ${sanitizeInlineText(sanitizeSimSlotEntry(slot, opt, redacted))}")
                    }
                }

                appendLine("\n### Bluetooth")
                kv("Status", cn.bluetoothState)
                if (cn.bluetoothFeatures.isNotEmpty()) kv(t("Fitur", "Features"), cn.bluetoothFeatures.joinToString(", "))
                if (cn.bluetoothAudioCodecs.isNotEmpty()) kv(t("Codec Audio", "Audio Codecs"), cn.bluetoothAudioCodecs.joinToString(", "))

                if (cn.gnssFeatures.isNotEmpty()) {
                    appendLine(t("\n### GNSS / Lokasi", "\n### GNSS / Location"))
                    kv(t("Fitur GNSS", "GNSS Features"), cn.gnssFeatures.joinToString(", "))
                }
                if (cn.nfcCapabilities.isNotEmpty()) {
                    appendLine("\n### NFC")
                    kv(t("Kapabilitas NFC", "NFC Capabilities"), cn.nfcCapabilities.joinToString(", "))
                }
                if (cn.networkInterfaces.isNotEmpty()) {
                    appendLine(t("\n### Antarmuka Jaringan (${cn.networkInterfaces.size})", "\n### Network Interfaces (${cn.networkInterfaces.size})"))
                    cn.networkInterfaces.forEach { ni ->
                        val tagPart = ni.tag.takeIfValid()?.let { " ($it)" }.orEmpty()
                        appendLine("- ${code(ni.label)}$tagPart: ${code(ni.value)}")
                    }
                }
            }

            if (hasDrivers) {
                appendLine(t("\n### Driver & Chip Perangkat Keras", "\n### Hardware Drivers & Chips"))
                kv(t("IC Layar Sentuh", "Touchscreen IC"), "${dr.touchChip} (${dr.touchNode})")
                kv(t("Kartu Audio & Smart Amp", "Audio Card & Smart Amp"), "${dr.audioSoundCard} · ${dr.audioAmpChip}")
                kv(t("Sidik Jari / Haptik / RTC", "Fingerprint / Haptic / RTC"), "${dr.fingerprintChip} · ${dr.hapticChip} · ${dr.rtcChip}")
                val yesNo = { v: Boolean -> if (v) t("Ya", "Yes") else t("Tidak", "No") }
                kv("WLAN / BT / NFC / UWB / IR", "${dr.wlanBtChip} · NFC: ${dr.nfcChip} · UWB: ${yesNo(dr.hasUwb)} · IR: ${yesNo(dr.hasIrBlaster)}")
                kv(t("HAL Keamanan & Biometrik", "Security HAL & Biometrics"), "${dr.securityHalSummary} · ${dr.biometricDetail}")
                kv("USB-C & HID", "${dr.usbTypeCPortInfo} · ${dr.externalPeripherals} · OEM: ${sens(dr.oemProjectInfo)}")
                kv("PMIC & Sub-PMIC", dr.pmicChip)
                kv("Charger / Charge Pump / PD", dr.chargerChip)
                kv("Fuel Gauge & USB", "${dr.fuelGaugeChip} · ${dr.usbSummary}")
                kv(t("Ringkasan Bus", "Bus Summary"), "I2C=${dr.i2cDevices.size} · SPI=${dr.spiDevices.size} · IIO=${dr.iioDevices.size} · Platform=${dr.platformDrivers.size} · Input=${dr.inputDevices.size} · USB=${dr.usbConnectedDevices.size} · PCIe/SDIO=${dr.pcieSdioDevices.size} · ${t("Modul", "Modules")}=${dr.kernelModules.size}")
                if (dr.i2cDevices.isNotEmpty()) {
                    appendLine(t("\n#### Perangkat Bus I2C (${dr.i2cDevices.size})", "\n#### I2C Bus Devices (${dr.i2cDevices.size})"))
                    dr.i2cDevices.forEach { appendLine("- ${code(it.busAddress)} **${sanitizeInlineText(it.name)}** — ${sanitizeInlineText(it.detail)}") }
                }
                if (dr.spiDevices.isNotEmpty()) {
                    appendLine(t("\n#### Perangkat Bus SPI (${dr.spiDevices.size})", "\n#### SPI Bus Devices (${dr.spiDevices.size})"))
                    dr.spiDevices.forEach { appendLine("- ${code(it.busAddress)} **${sanitizeInlineText(it.name)}** — ${sanitizeInlineText(it.detail)}") }
                }
                if (dr.iioDevices.isNotEmpty()) {
                    appendLine(t("\n#### Perangkat Sensor IIO & ADC (${dr.iioDevices.size})", "\n#### IIO Sensor & ADC Devices (${dr.iioDevices.size})"))
                    dr.iioDevices.forEach { appendLine("- ${code(it.busAddress)} **${sanitizeInlineText(it.name)}** — ${sanitizeInlineText(it.detail)}") }
                }
                if (dr.inputDevices.isNotEmpty()) {
                    appendLine(t("\n#### Perangkat Input (${dr.inputDevices.size})", "\n#### Input Devices (${dr.inputDevices.size})"))
                    dr.inputDevices.forEach { appendLine("- **${sanitizeInlineText(it.name)}** — ${sanitizeInlineText(scrubSensitiveValue(it.detail, opt, redacted))}") }
                }
                if (dr.usbConnectedDevices.isNotEmpty()) {
                    appendLine(t("\n#### Perangkat USB Tersambung (${dr.usbConnectedDevices.size})", "\n#### Connected USB Devices (${dr.usbConnectedDevices.size})"))
                    dr.usbConnectedDevices.forEach { appendLine("- **${sanitizeInlineText(it.name)}** — ${sanitizeInlineText(it.detail)}") }
                }
                if (dr.pcieSdioDevices.isNotEmpty()) {
                    appendLine(t("\n#### Perangkat PCIe & SDIO (${dr.pcieSdioDevices.size})", "\n#### PCIe & SDIO Devices (${dr.pcieSdioDevices.size})"))
                    dr.pcieSdioDevices.forEach { appendLine("- ${code(it.busAddress)} **${sanitizeInlineText(it.name)}** — ${sanitizeInlineText(it.detail)}") }
                }
                if (dr.kernelModules.isNotEmpty()) {
                    appendLine(t("\n#### Modul Kernel Dimuat (${dr.kernelModules.size})", "\n#### Loaded Kernel Modules (${dr.kernelModules.size})"))
                    dr.kernelModules.forEach { appendLine("- ${code(it.name)} (${sanitizeInlineText(it.detail)})") }
                }
            }
        }

        // §10 APLIKASI TERPASANG
        val appsLoaded = s.sectionStatuses[DeviceInfoTab.APPS] in setOf(SectionLoadStatus.OK, SectionLoadStatus.EMPTY) || DeviceInfoTab.APPS in s.loadedTabs
        appendLine(t("\n## 10. Aplikasi Terpasang", "\n## 10. Installed Apps"))
        if (appsLoaded) {
            val userCnt = s.installedApps.count { !it.isSystem }
            kv(t("Ringkasan Paket", "Package Summary"), "${s.installedApps.size} total ($userCnt ${t("Pengguna", "User")} · ${s.installedApps.size - userCnt} ${t("Sistem", "System")})")
            if (opt.includeApps && s.installedApps.isNotEmpty()) {
                s.installedApps.forEach { a ->
                    val kind = if (a.isSystem) "SYS" else "USR"
                    appendLine("- [$kind] **${sanitizeInlineText(a.appName)}** (${code(a.packageName)}) · v${sanitizeInlineText(a.versionName)} · API ${a.targetSdk} · ${a.primaryAbi} · ${a.apkSizeReadable}")
                }
            }
        } else {
            kv(t("Ringkasan Paket", "Package Summary"), t("Belum dimuat / gagal dipindai", "Not loaded / scan failed"))
        }

        // §11 LAMPIRAN TEKNIS: DATA KERNEL & SYSFS DUMP
        if (hasKernelDump) {
            val totalNodes = s.kernelTuningDump.sumOf { it.entries.size }
            appendLine(t("\n## 11. Lampiran Teknis: Data Kernel & Sysfs Dump ($totalNodes node aktif)", "\n## 11. Technical Appendix: Kernel & Sysfs Dump ($totalNodes active nodes)"))
            s.kernelTuningDump.forEach { sec ->
                if (!opt.includeSensitive && sec.key.equals("active_root_modules", ignoreCase = true)) {
                    appendLine("\n### ${sanitizeInlineText(sec.title)} (${t("$redacted pada mode aman", "$redacted in safe mode")})")
                    return@forEach
                }
                appendLine("\n### ${sanitizeInlineText(sec.title)} (${sec.entries.size})")
                sec.entries.forEach { e ->
                    val outVal = if (!opt.includeSensitive && isSensitiveKv(e.path)) redacted else scrubSensitiveValue(e.value, opt, redacted)
                    appendLine("- ${code("[${e.mode}]")} ${code(e.path)} = ${code(outVal)}")
                }
            }
        }
    }
}
