package com.noir.lynx.feature.deviceinfo.data

import com.noir.lynx.feature.deviceinfo.model.DeviceInfoTab
import com.noir.lynx.feature.deviceinfo.model.DeviceInfoUiState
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
 * Exhaustive, hardware-accurate 10-tab Device Passport exporter (Markdown & JSON)
 * with explicit opt-in control for sensitive personal/device identifiers and consistent redaction.
 */
object DeviceInfoExporter {

    private const val REDACTED_ID = "[DISENSOR]"
    private const val REDACTED_EN = "[REDACTED]"

    private val SENSITIVE_CMDLINE_REGEX = Regex(
        """\b(androidboot\.serialno|androidboot\.em\.did|androidboot\.chipid|androidboot\.wifimac|androidboot\.btmac|serialno|chipid|macaddr|btaddr|wifiaddr|imei|imsi|iccid)=([^\s]+)""",
        RegexOption.IGNORE_CASE
    )
    private val SENSITIVE_KEY_REGEX = Regex(
        """(serial|imei|imsi|iccid|mac|android_id|bssid|ssid|uuid|keybox|auth_token|private_key|attest_key|em\.did|chipid)""",
        RegexOption.IGNORE_CASE
    )
    private val SENSITIVE_FORENSIC_LABEL_REGEX = Regex(
        """(serial|sha-256|verified boot key|vbmeta|root ca|ekosistem root|modul|keybox|crl|diblokir)""",
        RegexOption.IGNORE_CASE
    )

    private fun sanitizeCmdline(raw: String, opt: DeviceExportOptions, redacted: String): String {
        if (raw.isBlank() || raw == "—") return raw
        return if (opt.includeSensitive) raw else SENSITIVE_CMDLINE_REGEX.replace(raw) { m -> "${m.groupValues[1]}=$redacted" }
    }

    private fun isPublicIpValid(raw: String): Boolean {
        val t = raw.trim()
        return t.isNotBlank() && t != "—" &&
            !t.startsWith("Offline", ignoreCase = true) &&
            !t.startsWith("Gagal", ignoreCase = true)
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

        return JSONObject().apply {
            put("meta", JSONObject().apply {
                put("generator", "Lynx Device Passport (Full 10-Tab Audit)")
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

            if (s.playIntegrity.isChecked) {
                val ig = s.playIntegrity
                put("keyAttestation", JSONObject().apply {
                    put("securityLevel", ig.securityLevel)
                    put("keybox", "${ig.keyboxState}: ${ig.keyboxLabel}")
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
                        else if (opt.english) "Forensic summary hidden in safe mode ($redacted)."
                        else "Ringkasan forensik disembunyikan pada mode aman ($redacted)."
                    )
                    put("forensics", JSONArray().apply {
                        ig.forensicItems.forEach { fi ->
                            val outVal = if (!opt.includeSensitive && SENSITIVE_FORENSIC_LABEL_REGEX.containsMatchIn(fi.label)) redacted else fi.value
                            put(JSONObject().put("label", fi.label).put("value", outVal).put("tag", fi.tag))
                        }
                    })
                })
            }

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
                put("encryptionState", sy.encryptionState)
                put("languageTimezone", sy.languageTimezone)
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
                put("trebleGsiRecommendation", sy.trebleGsiRecommendation)
                put("kernelCmdline", sanitizeCmdline(sy.kernelCmdline, opt, redacted))
                put("systemFeaturesCount", sy.systemFeatures.size)
                put("systemPropertiesCount", sy.systemProperties.size)
                put("kernelConfigHighlights", JSONArray().apply {
                    sy.kernelConfigItems.forEach { put(JSONObject().put("key", it.label).put("value", it.value)) }
                })
                put("modulePropOverrides", JSONArray().apply {
                    if (opt.includeSensitive) {
                        sy.modulePropOverrides.forEach { put(JSONObject().put("prop", it.label).put("value", it.value).put("module", it.tag)) }
                    } else {
                        sy.modulePropOverrides.forEach {
                            val v = if (isSensitiveKv(it.label)) redacted else it.value
                            put(JSONObject().put("prop", it.label).put("value", v).put("module", redacted))
                        }
                    }
                })
            })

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
                put("coolingDevicesCount", sg.coolingDevices.size)
            })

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
                put("psiSummary", m.psiSummary)
                put("vmTuningSummary", m.vmTuningSummary)
                put("storageEncryptionDetail", m.storageEncryptionDetail)
                put("dataInodesSummary", m.dataInodesSummary)
                put("externalSdCard", m.externalSdCard)
            })

            put("partitionsMounts", JSONObject().apply {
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

            put("driversHardware", JSONObject().apply {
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
                put("oemProjectInfo", dr.oemProjectInfo)
                put("pmicChip", dr.pmicChip)
                put("chargerChip", dr.chargerChip)
                put("fuelGaugeChip", dr.fuelGaugeChip)
                put("usbSummary", dr.usbSummary)
                put("i2cDevices", JSONArray().apply { dr.i2cDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                put("spiDevices", JSONArray().apply { dr.spiDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                put("iioDevices", JSONArray().apply { dr.iioDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                put("inputDevices", JSONArray().apply { dr.inputDevices.forEach { put("${it.name} (${it.detail})") } })
                put("usbConnectedDevices", JSONArray().apply { dr.usbConnectedDevices.forEach { put("${it.name} (${it.detail})") } })
                put("pcieSdioDevices", JSONArray().apply { dr.pcieSdioDevices.forEach { put("${it.busAddress}: ${it.name} (${it.detail})") } })
                put("platformDriversCount", dr.platformDrivers.size)
                put("kernelModules", JSONArray().apply { dr.kernelModules.forEach { put("${it.name} (${it.detail})") } })
            })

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

            put("battery", JSONObject().apply {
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
            })

            put("cameraSensorsConnectivity", JSONObject().apply {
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
                put("thermalZones", JSONArray().apply {
                    csc.thermalZones.forEach { tz -> put(JSONObject().put("zone", tz.label).put("temp", tz.value)) }
                })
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
            })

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
                                    val outVal = if (!opt.includeSensitive && isSensitiveKv(e.path)) redacted else e.value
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
        fun codeSafe(v: String): String = if (v.isBlank() || v == "—" || v == redacted) v else "`$v`"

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

        fun kv(label: String, value: String, mono: Boolean = false) {
            val v = value.trim()
            if (v.isEmpty()) return
            append("- **").append(label).append("**: ")
            if (mono && v != "—" && v != redacted) append('`').append(v).append('`') else append(v)
            append('\n')
        }

        appendLine(t("# Lynx Device Passport (Audit Lengkap 10-Tab)", "# Lynx Device Passport (Full 10-Tab Audit)"))
        val modeLbl = if (opt.includeSensitive) t("DISERTAKAN (LENGKAP)", "INCLUDED (FULL)") else t("DISENSOR (AMAN)", "REDACTED (SAFE)")
        appendLine("> ${t("Diekspor", "Exported")}: `$ts` · ${t("Data Sensitif", "Sensitive Data")}: **$modeLbl**")
        if (warnings.isNotEmpty()) {
            appendLine("> ${t("Catatan Kelengkapan", "Completeness Notes")}: " + warnings.joinToString(" | "))
        }
        appendLine()

        // 1. IDENTITAS
        appendLine(t("## 1. Ringkasan & Identitas Perangkat", "## 1. Device Summary & Identity"))
        kv(t("Pabrikan / Merek", "Manufacturer / Brand"), "${id.manufacturer} / ${id.brand}")
        kv(t("Model & Kode Perangkat", "Model & Codename"), "${id.model} (`${id.deviceCodename}` · `${id.product}`)")
        kv("Board / Hardware", "${id.board} / ${id.hardware}")
        kv(t("Versi Kernel", "Kernel Version"), id.kernelVersion, mono = true)
        kv("SoC Ground Truth", "${id.socGroundTruth}${if (id.isSpoofed) t(" ⚠️ SPOOF TERDETEKSI", " ⚠️ SPOOF DETECTED") else ""}", mono = true)
        kv(t("Node Verifikasi Kernel", "Kernel Verification Node"), id.socGroundTruthPath, mono = true)
        kv(t("SoC Properti Sistem", "System Prop SoC"), id.socReportedProp)
        if (id.isSpoofed) {
            kv(t("Alasan Spoof", "Spoof Reason"), id.spoofReason)
            kv(t("Modul Terduga", "Suspect Modules"), if (opt.includeSensitive) id.spoofSuspectModules else redacted)
        }
        kv(t("Rilis Android Awal", "Initial Android Release"), id.firstApiLevel)
        kv(t("Lingkungan Root", "Root Environment"), if (opt.includeSensitive) id.rootEnvironment else redacted)
        kv("SELinux Mode", id.selinuxMode)
        kv("Build Fingerprint", id.buildFingerprint, mono = true)

        appendLine(t("\n### Identitas Pribadi & Telekomunikasi", "\n### Personal & Telecom Identifiers"))
        kv("IMEI 1", sens(id.imei1), mono = true)
        kv("IMEI 2", sens(id.imei2), mono = true)
        kv("IMSI", sens(id.imsi), mono = true)
        kv(t("ICCID (Serial SIM)", "ICCID (SIM Serial)"), sens(id.iccid), mono = true)
        kv(t("Nomor Telepon (MSISDN)", "Phone Number (MSISDN)"), sens(id.phoneNumber), mono = true)
        kv("Android ID (SSAID)", sens(id.androidIdSsaid), mono = true)
        kv("GSF ID", sens(id.gsfIdReal), mono = true)
        kv("Hardware Serial", sens(id.hardwareSerial), mono = true)
        kv("SoC Chip Die ID", sens(id.chipDieId), mono = true)
        kv("Bluetooth MAC", sens(id.bluetoothMac), mono = true)
        kv("Widevine Unique ID", sens(id.widevineDeviceId), mono = true)
        if (isPublicIpValid(id.publicIpInfo)) kv(t("IP Publik (WAN) & ISP", "Public IP (WAN) & ISP"), sens(id.publicIpInfo), mono = true)

        if (s.playIntegrity.isChecked) {
            val ig = s.playIntegrity
            appendLine("\n### Key Attestation & Google CRL")
            kv("Security Level", ig.securityLevel)
            kv("Keybox / CRL", "${ig.keyboxState} (${ig.keyboxLabel}) · ${ig.crlStatus}")
            if (ig.crlRevokedSerial.isNotBlank()) kv(t("Serial CRL Dicabut", "Revoked CRL Serial"), sens(ig.crlRevokedSerial), mono = true)
            kv("Root of Trust", "${ig.rootOfTrustState} (${ig.rootOfTrustLabel}) · locked=${ig.deviceLocked ?: "—"} · ${ig.verifiedBootState}")
            kv(t("Lingkungan", "Environment"), "${ig.environmentState} (${ig.environmentLabel})")
            if (opt.includeSensitive && ig.environmentSignals.isNotEmpty()) kv(t("Sinyal Stealth", "Stealth Signals"), ig.environmentSignals.joinToString(", "))
            kv(
                t("Diagnosis", "Diagnosis"),
                if (opt.includeSensitive) ig.diagnosis
                else t("Ringkasan forensik disembunyikan pada mode aman ($redacted).", "Forensic summary hidden in safe mode ($redacted).")
            )
            if (ig.forensicItems.isNotEmpty()) {
                appendLine(t("\n#### Detail Forensik Key Attestation", "\n#### Key Attestation Forensic Details"))
                ig.forensicItems.forEach { fi ->
                    val outVal = if (!opt.includeSensitive && SENSITIVE_FORENSIC_LABEL_REGEX.containsMatchIn(fi.label)) redacted else fi.value
                    kv(fi.label, outVal)
                }
            }
        } else {
            appendLine("\n### Key Attestation & Google CRL")
            kv("Status", t("Belum dijalankan (on-demand)", "Not run yet (on-demand)"))
        }

        // 2. SISTEM & KEAMANAN
        if (sy.androidVersion.isNotBlank()) {
            appendLine(t("\n## 2. Sistem Operasi, Keamanan & Kernel", "\n## 2. OS, Security & Kernel"))
            kv("Android / API", "${sy.androidVersion} (${sy.apiLevel})")
            kv("Security Patch", sy.securityPatch)
            kv("Build", "${sy.buildId} · ${sy.buildType} · ${sy.buildTags} · ${sy.buildIncremental} (${sy.buildDate})")
            kv("Baseband / Modem", sy.baseband, mono = true)
            kv("Bootloader", sy.bootloader, mono = true)
            kv("Active Slot & Dynamic Partitions", "${sy.activeSlot} · ${sy.dynamicPartitions}")
            kv("Project Treble / GSI", "${sy.trebleVndk} · ${sy.trebleGsiRecommendation}")
            kv(t("Enkripsi Storage", "Storage Encryption"), sy.encryptionState)
            kv(t("Bahasa & Zona Waktu", "Language & Timezone"), sy.languageTimezone)
            kv("Kernel Linux", sy.kernelVersionFull, mono = true)
            kv("Verified Boot / DM-Verity", "${sy.verifiedBootState} · ${sy.dmVerityMode}")
            kv("AVB VBMeta Digest", sens(sy.vbmetaDigest), mono = true)
            kv("Bootloader & FRP", sy.bootloaderFrpStatus, mono = true)
            kv(t("Audit Debugging", "Debugging Audit"), sy.debuggingRiskSummary)
            kv("GKI / KMI & Page Size", "${sy.gkiKmiStatus} · ${sy.kernelPageSize}")
            kv(t("Mitigasi Kernel", "Kernel Mitigations"), sy.kernelMitigations, mono = true)
            kv("Scheduler & TCP", sy.schedulerAndTcp, mono = true)
            kv("BusyBox / Java VM", "${sy.busyboxInfo} · ${sy.javaVm}")
            kv("GMS / WebView", "${sy.gmsVersion} · ${sy.webviewVersion}")
            kv("Mainline & APEX", sy.mainlineAndApex)
            kv("SSL / CA Certs", "${sy.sslVersion} · ${sy.caCertificatesSummary}")
            kv("Uptime & Deep Sleep", sy.uptimeAndDeepSleep)
            kv(t("tzdata & Font Sistem", "tzdata & System Fonts"), sy.tzdataAndFonts)
            kv("Kernel Command Line", sanitizeCmdline(sy.kernelCmdline, opt, redacted), mono = true)
            if (sy.modulePropOverrides.isNotEmpty()) {
                appendLine("\n### Root Module system.prop Overrides (${sy.modulePropOverrides.size})")
                sy.modulePropOverrides.forEach {
                    val v = if (!opt.includeSensitive && isSensitiveKv(it.label)) redacted else it.value
                    val mod = if (opt.includeSensitive) it.tag else redacted
                    appendLine("- `[$mod]` `${it.label}=$v`")
                }
            }
            if (sy.kernelConfigItems.isNotEmpty()) {
                appendLine("\n### Kernel Config Highlights (${sy.kernelConfigItems.size})")
                sy.kernelConfigItems.forEach { appendLine("- `${it.label}=${it.value}`") }
            }
        }

        // 3. SoC & GPU
        if (sg.socName.isNotBlank() || sg.clusters.isNotEmpty()) {
            appendLine(t("\n## 3. SoC, CPU OPP & GPU Stack", "\n## 3. SoC, CPU OPP & GPU Stack"))
            kv(t("Chipset / Vendor / Board", "Chipset / Vendor / Board"), "${sg.socName} · ${sg.socVendor} · ${sg.boardPlatform}")
            kv(t("Total Core & ABI", "Total Cores & ABIs"), "${sg.cpuCoresTotal} Core · ${sg.supportedAbis.joinToString(", ")}")
            if (sg.isaExtensions.isNotEmpty()) kv("ISA Extensions", sg.isaExtensions.joinToString(", "), mono = true)
            sg.clusters.forEach { cl ->
                appendLine("\n### ${cl.name} (${cl.coreArchitecture} · Core ${cl.affectedCpus})")
                kv(t("Rentang & Governor", "Range & Governor"), "${cl.minMhz}–${cl.maxMhz} MHz · Gov `${cl.governor}` · Cache: ${cl.cacheSummary}")
                kv(t("Sumber Voltase", "Voltage Source"), cl.voltageSource, mono = true)
                if (cl.steps.isNotEmpty()) {
                    appendLine("- **OPP Steps**: " + cl.steps.joinToString(" | ") { st ->
                        val v = if (st.voltageMv != "—") " @ ${st.voltageMv}" else ""
                        "${st.freqMhz}MHz$v (${st.percent})"
                    })
                }
            }
            if (sg.cciSteps.isNotEmpty()) {
                kv("CCI Interconnect OPP", sg.cciSteps.joinToString(" | ") { "${it.freqMhz}MHz @ ${it.voltageMv}" }, mono = true)
            }
            appendLine(t("\n### GPU & Grafis", "\n### GPU & Graphics"))
            kv("GPU Renderer & Vendor", "${sg.openGl.renderer} (${sg.openGl.vendor}) · Platform: ${sg.gpuPlatform}")
            kv("OpenGL ES / GLSL / EGL", "${sg.openGl.version} · ${sg.openGl.glslVersion} · ${sg.openGl.eglVersion}")
            kv("GL Limits", "MaxTex=${sg.openGl.maxTextureSize} · 3D=${sg.openGl.max3dTextureSize} · Viewport=${sg.openGl.maxViewportDims} · Ext=${sg.openGl.extensions.size}")
            if (sg.gpuOppSteps.isNotEmpty()) {
                kv("GPU OPP Steps (${sg.gpuDriverNode})", sg.gpuOppSteps.joinToString(" | ") { "${it.freqMhz}MHz @ ${it.voltageMv}" }, mono = true)
            }
            kv("Vulkan", "${sg.vulkan.apiVersion} · ${sg.vulkan.hardwareLevel} · dEQP ${sg.vulkan.deqpLevel}")
            kv("PMIC / NPU / AI", "PMIC: ${sg.pmicSummary} · NPU/DSP: ${sg.npuDspHardware} · AI: ${sg.nnapiAndOpenCl}")
            kv("CPUIdle & BogoMIPS", "${sg.cpuIdleSummary} · ${sg.bogomipsAndRev}", mono = true)
            kv("Regulators & Cooling", "${sg.regulators.size} regulator rails · ${sg.coolingDevices.size} cooling devices")
        }

        // 4. RAM & MEMORI
        if (m.totalRamReadable.isNotBlank()) {
            appendLine(t("\n## 4. RAM, Memori & Penyimpanan", "\n## 4. RAM, Memory & Storage"))
            kv("RAM", "Kernel ${m.totalRamReadable} · Usable ${m.usableRamReadable} · ${t("Tersedia", "Available")} ${m.availableRamReadable}")
            kv("DRAM Chip", "${m.dramTypeInfo} (${m.dramProbeNode})")
            kv("ZRAM & Swappiness", "${m.zramDisksize} · Algo ${m.zramAlgorithm} · ${t("Rasio", "Ratio")} ${m.zramCompressionRatio} · swappiness=${m.swappiness}")
            kv(t("Storage Internal (/data)", "Internal Storage (/data)"), "Total ${m.storageTotalReadable} · ${t("Terpakai", "Used")} ${m.storageUsedReadable} · ${t("Bebas", "Free")} ${m.storageFreeReadable}")
            kv("Flash IC & Interface", "${m.flashInterface} · ${m.flashVendorModel} · Flash ID: ${m.flashId}")
            kv("SCSI Info", m.scsiInfo)
            kv("I/O & Read-Ahead", "${m.ioScheduler} · Read-Ahead ${m.readAheadKb}")
            kv("UFS/eMMC Health", "LifeTime A: ${m.storageLifeA} · LifeTime B: ${m.storageLifeB} · Pre-EOL: ${m.storagePreEol}")
            kv("PSI & VM Tuning", "${m.psiSummary} · ${m.vmTuningSummary}", mono = true)
            kv(t("Enkripsi / TRIM / Inodes", "Encryption / TRIM / Inodes"), "${m.storageEncryptionDetail} · ${m.dataInodesSummary}")
            kv(t("Kartu MicroSD Eksternal", "External MicroSD Card"), m.externalSdCard)
        }

        // 5. PARTISI & MOUNT
        if (pm.partitions.isNotEmpty() || pm.mounts.isNotEmpty()) {
            appendLine(t("\n## 5. Partisi Blok & Mount Points", "\n## 5. Block Partitions & Mount Points"))
            kv(t("Ringkasan", "Summary"), "${pm.partitions.size} ${t("partisi blok", "block partitions")} · ${pm.mounts.size} mount points")
            if (pm.superBreakdown.isNotEmpty()) {
                appendLine("\n### Dynamic super Breakdown")
                pm.superBreakdown.forEach { appendLine("- `${it.label}`: ${it.value} (${it.tag})") }
            }
            if (pm.partitions.isNotEmpty()) {
                appendLine(t("\n### Partisi Blok (${pm.partitions.size})", "\n### Block Partitions (${pm.partitions.size})"))
                pm.partitions.forEach { pt ->
                    appendLine("- `${pt.name}` (${pt.sizeReadable}) · `${pt.blockDevice}` → `${pt.byNamePath}`")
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
                val suffix = if (extraOverlay > 0) " · +$extraOverlay bind/overlay library" else ""
                appendLine(t("\n### Mount Points Fisik (${primaryMounts.size}$suffix)", "\n### Physical Mount Points (${primaryMounts.size}$suffix)"))
                primaryMounts.forEach { mt ->
                    appendLine("- `${mt.mountPoint}` (${mt.fsType.uppercase(Locale.ROOT)}, ${mt.accessMode}) ← `${mt.source}`")
                }
            }
        }

        // 6. DRIVERS & CHIP
        if (dr.touchChip.isNotBlank() || dr.i2cDevices.isNotEmpty() || dr.spiDevices.isNotEmpty() || dr.platformDrivers.isNotEmpty() || dr.kernelModules.isNotEmpty()) {
            appendLine(t("\n## 6. Drivers & Chip Hardware", "\n## 6. Hardware Drivers & Chips"))
            kv("Touchscreen IC", "${dr.touchChip} (${dr.touchNode})")
            kv("Audio Card & Smart Amp", "${dr.audioSoundCard} · ${dr.audioAmpChip}")
            kv("Fingerprint / Haptic / RTC", "${dr.fingerprintChip} · ${dr.hapticChip} · ${dr.rtcChip}")
            val yesNo = { v: Boolean -> if (v) t("Ya", "Yes") else t("Tidak", "No") }
            kv("WLAN / BT / NFC / UWB / IR", "${dr.wlanBtChip} · NFC: ${dr.nfcChip} · UWB: ${yesNo(dr.hasUwb)} · IR: ${yesNo(dr.hasIrBlaster)}")
            kv(t("Security HAL & Biometrik", "Security HAL & Biometrics"), "${dr.securityHalSummary} · ${dr.biometricDetail}")
            kv("USB-C & HID", "${dr.usbTypeCPortInfo} · ${dr.externalPeripherals} · OEM: ${dr.oemProjectInfo}")
            kv("PMIC & Sub-PMIC", dr.pmicChip)
            kv("Charger / Charge Pump / PD", dr.chargerChip)
            kv("Fuel Gauge & USB", "${dr.fuelGaugeChip} · ${dr.usbSummary}")
            kv(t("Ringkasan Bus", "Bus Summary"), "I2C=${dr.i2cDevices.size} · SPI=${dr.spiDevices.size} · IIO=${dr.iioDevices.size} · Platform=${dr.platformDrivers.size} · Input=${dr.inputDevices.size} · USB=${dr.usbConnectedDevices.size} · PCIe/SDIO=${dr.pcieSdioDevices.size} · Modules=${dr.kernelModules.size}")
            if (dr.i2cDevices.isNotEmpty()) {
                appendLine("\n### I2C Bus Devices (${dr.i2cDevices.size})")
                dr.i2cDevices.forEach { appendLine("- `${it.busAddress}` **${it.name}** — ${it.detail}") }
            }
            if (dr.spiDevices.isNotEmpty()) {
                appendLine("\n### SPI Bus Devices (${dr.spiDevices.size})")
                dr.spiDevices.forEach { appendLine("- `${it.busAddress}` **${it.name}** — ${it.detail}") }
            }
            if (dr.iioDevices.isNotEmpty()) {
                appendLine("\n### IIO Sensor & ADC Devices (${dr.iioDevices.size})")
                dr.iioDevices.forEach { appendLine("- `${it.busAddress}` **${it.name}** — ${it.detail}") }
            }
            if (dr.inputDevices.isNotEmpty()) {
                appendLine("\n### Input Devices (${dr.inputDevices.size})")
                dr.inputDevices.forEach { appendLine("- **${it.name}** — ${it.detail}") }
            }
            if (dr.usbConnectedDevices.isNotEmpty()) {
                appendLine(t("\n### Perangkat USB Tersambung (${dr.usbConnectedDevices.size})", "\n### Connected USB Devices (${dr.usbConnectedDevices.size})"))
                dr.usbConnectedDevices.forEach { appendLine("- **${it.name}** — ${it.detail}") }
            }
            if (dr.pcieSdioDevices.isNotEmpty()) {
                appendLine("\n### PCIe & SDIO Devices (${dr.pcieSdioDevices.size})")
                dr.pcieSdioDevices.forEach { appendLine("- `${it.busAddress}` **${it.name}** — ${it.detail}") }
            }
            if (dr.kernelModules.isNotEmpty()) {
                appendLine("\n### Loaded Kernel Modules (${dr.kernelModules.size})")
                dr.kernelModules.forEach { appendLine("- `${it.name}` (${it.detail})") }
            }
        }

        // 7. LAYAR, AUDIO & MEDIA
        if (dm.panelName.isNotBlank() || dm.resolutionPx.isNotBlank() || dm.codecs.isNotEmpty()) {
            appendLine(t("\n## 7. Layar, Audio, DRM & Media Codecs", "\n## 7. Display, Audio, DRM & Media Codecs"))
            kv("Panel LCM", "${dm.panelName} (`${dm.panelNode}`)")
            kv(t("Resolusi & Dimensi", "Resolution & Dimensions"), "${dm.resolutionPx} (${dm.resolutionDp}) · ${dm.diagonalAndMm} · ${dm.densityInfo} · ${dm.aspectRatio}")
            kv("Refresh Rate", "${dm.currentRefreshHz} · ${t("Didukung", "Supported")}: ${dm.supportedRefreshChips.joinToString(", ")}")
            kv(t("HDR & Gamut Warna", "HDR & Color Gamut"), "${dm.hdrAndColorChips.joinToString(", ")} · Luminance: ${dm.luminanceRange}")
            kv("Cutout / Backlight / HWC", "${dm.cutoutInfo} · `${dm.backlightAndColorMode}` · ${dm.displayPipelineHwc}")
            kv("Audio ALSA & Latency", "${dm.soundCard} · ${dm.audioHardwareLatency}")
            if (dm.audioOutputRoutes.isNotEmpty()) kv("Audio Routes", dm.audioOutputRoutes.joinToString(", "))
            if (dm.audioCapabilities.isNotEmpty()) kv("Audio Caps", dm.audioCapabilities.joinToString(", "))
            kv("Widevine DRM", "${dm.widevineLevel} · ${dm.widevineVendorVersion} · HDCP ${dm.widevineHdcp} · SysID ${codeSafe(sens(dm.widevineSystemId))}")
            kv(t("ClearKey & DRM Lain", "ClearKey & Other DRM"), "${dm.clearKeySupported} · ${dm.extraDrmSupport}")
            if (dm.videoDecodeMatrix.isNotEmpty()) kv("Hardware Decode Matrix", dm.videoDecodeMatrix.joinToString(", "))
            val hwCodecs = dm.codecs.filter { it.isHardware }
            kv("Total MediaCodecs", "${dm.codecs.size} total (${hwCodecs.size} Hardware Accelerated)")
            if (hwCodecs.isNotEmpty()) {
                appendLine("\n### Hardware Media Codecs (${hwCodecs.size})")
                hwCodecs.forEach { c ->
                    appendLine("- `${c.name}` [${if (c.isEncoder) "ENC" else "DEC"}]: ${c.mimeTypes}")
                }
            }
        }

        // 8. BATERAI & TERMAL
        if (b.status.isNotBlank() || b.levelPercent > 0 || b.powerSupplyNodes.isNotEmpty()) {
            appendLine(t("\n## 8. Baterai & Telemetri Daya", "\n## 8. Battery & Power Telemetry"))
            kv(t("Status & Level", "Level & Status"), "${b.levelPercent}% · ${b.status} · ${t("Kesehatan API", "API Health")}: ${b.health}")
            kv(t("Telemetri Live", "Live Telemetry"), "${t("Suhu", "Temp")} ${b.tempC} · ${t("Tegangan", "Voltage")} ${b.voltageMv} · ${t("Arus", "Current")} ${b.currentMa} · ${t("Daya", "Power")} ${b.livePowerWatts}")
            kv(t("Pengisian & VBUS", "Charging & VBUS"), "${t("Sumber", "Source")}: ${b.chargeSource} · ${t("Protokol", "Protocol")}: ${b.fastChargeProtocol} · VBUS/IBUS: ${codeSafe(b.vbusIbusReading)}")
            kv(t("Kapasitas", "Capacity"), "${t("Desain Kernel", "Kernel Design")} ${b.designCapacityKernel} · PowerProfile ${b.powerProfileCapacity} · ${t("Penuh Aktual", "Actual Full")} ${b.actualFullCapacity} · Est. Health ${b.estimatedHealthPct}")
            kv(t("Siklus & Teknologi", "Cycles & Technology"), "${b.cycleCount} · ${b.technology}")
            if (b.powerSupplyNodes.isNotEmpty()) {
                kv("Power Supply Nodes", b.powerSupplyNodes.joinToString(", ") { "${it.name}(${it.attributes.size})" }, mono = true)
            }
            if (b.topWakelocks.isNotEmpty()) {
                appendLine("\n### Top Kernel Wakelocks (${b.topWakelocks.size})")
                b.topWakelocks.forEach { appendLine("- `${it.label}`: ${it.value}") }
            }
        }

        // 9. KAMERA, SENSOR & KONEKSI
        if (csc.cameras.isNotEmpty() || csc.sensors.isNotEmpty() || cn.wifiStatus.isNotBlank()) {
            appendLine(t("\n## 9. Kamera, Sensor MEMS, Termal & Koneksi", "\n## 9. Cameras, MEMS Sensors, Thermal & Connectivity"))
            if (csc.cameras.isNotEmpty()) {
                appendLine(t("\n### Kamera (${csc.cameras.size} modul)", "\n### Cameras (${csc.cameras.size} modules)"))
                csc.cameras.forEach { cam ->
                    appendLine("- **${cam.title}** (`${cam.kernelSensorIc}`): ${cam.aperture}, ${cam.focalLength} (${cam.focal35mm}), FOV ${cam.fovDegrees}, ${cam.opticalFormat} (${cam.sensorSizeMm}), ${cam.pixelArray} (${cam.pixelPitchUm}), ${cam.hardwareLevel}, ISO ${cam.isoRange}, MaxVideo ${cam.maxVideoResolution}")
                }
            }
            if (csc.sensors.isNotEmpty()) {
                appendLine(t("\n### Sensor MEMS (${csc.sensors.size} sensor)", "\n### MEMS Sensors (${csc.sensors.size} sensors)"))
                csc.sensors.forEach { sn ->
                    appendLine("- **${sn.name}** (${sn.vendor}) · ${sn.reportingMode}${if (sn.isWakeUp) " · Wake-up" else ""} · ${sn.powerMa} · Max ${sn.maxRange}")
                }
            }
            if (csc.thermalZones.isNotEmpty()) {
                appendLine(t("\n### Thermal Zones (${csc.thermalZones.size} zona)", "\n### Thermal Zones (${csc.thermalZones.size} zones)"))
                appendLine(csc.thermalZones.joinToString(" | ") { "`${it.label}`=${it.value}" })
            }
            appendLine(t("\n### Wi-Fi, Seluler, Bluetooth & GNSS", "\n### Wi-Fi, Cellular, Bluetooth & GNSS"))
            kv("Wi-Fi", "${cn.wifiStatus} · ${cn.wifiStandard} · ${cn.wifiLinkSpeed} · ${cn.wifiChannelDetail} · ${cn.wifiRssi} · VPN: ${cn.wifiVpnStatus}")
            kv(t("Identitas Wi-Fi", "Wi-Fi Identity"), "SSID=${codeSafe(sens(cn.wifiSsid))} · BSSID=${codeSafe(sens(cn.wifiBssid))} · IPv4=${codeSafe(sens(cn.wifiIpV4))} · IPv6=${codeSafe(sens(cn.wifiIpV6))} · GW=${codeSafe(sens(cn.wifiGateway))} · DNS=${codeSafe(sens(cn.wifiDns))} · MAC=${codeSafe(sens(cn.wifiMac))}")
            if (cn.wifiFeatures.isNotEmpty()) kv(t("Fitur Wi-Fi", "Wi-Fi Features"), cn.wifiFeatures.joinToString(", "))
            kv(t("Seluler & SIM", "Cellular & SIM"), "${cn.simSummary} · Operator: ${sens(cn.cellOperator)} · ISO: ${cn.cellCountryIso} · Data: ${cn.cellNetworkType} · Radio: ${cn.cellRadioDetail} · IMS: ${cn.volteVowifiStatus} · ${t("Sinyal", "Signal")}: ${cn.cellSignalStrength}")
            if (cn.simSlotsDetail.isNotEmpty()) kv(t("Slot SIM", "SIM Slots"), cn.simSlotsDetail.joinToString(" | ") { sanitizeSimSlotEntry(it, opt, redacted) })
            kv("Bluetooth", "${cn.bluetoothState} · ${t("Fitur", "Features")}: ${cn.bluetoothFeatures.joinToString(", ")} · Codecs: ${cn.bluetoothAudioCodecs.joinToString(", ")}")
            if (cn.gnssFeatures.isNotEmpty()) kv(t("GNSS / Lokasi", "GNSS / Location"), cn.gnssFeatures.joinToString(", "))
            if (cn.nfcCapabilities.isNotEmpty()) kv("NFC", cn.nfcCapabilities.joinToString(", "))
            if (cn.networkInterfaces.isNotEmpty()) {
                kv("Network Interfaces", cn.networkInterfaces.joinToString(" | ") { "${it.label}(${it.tag}): ${it.value}" }, mono = true)
            }
        }

        // 10. APLIKASI
        val appsLoaded = s.sectionStatuses[DeviceInfoTab.APPS] in setOf(SectionLoadStatus.OK, SectionLoadStatus.EMPTY) || DeviceInfoTab.APPS in s.loadedTabs
        appendLine(t("\n## 10. Aplikasi Terpasang", "\n## 10. Installed Apps"))
        if (appsLoaded) {
            val userCnt = s.installedApps.count { !it.isSystem }
            kv(t("Ringkasan Paket", "Package Summary"), "${s.installedApps.size} total ($userCnt ${t("Pengguna", "User")} · ${s.installedApps.size - userCnt} ${t("Sistem", "System")})")
            if (opt.includeApps && s.installedApps.isNotEmpty()) {
                s.installedApps.forEach { a ->
                    val kind = if (a.isSystem) "SYS" else "USR"
                    appendLine("- [$kind] **${a.appName}** (`${a.packageName}`) · v${a.versionName} · API ${a.targetSdk} · ${a.primaryAbi} · ${a.apkSizeReadable}")
                }
            }
        } else {
            kv(t("Ringkasan Paket", "Package Summary"), t("Belum dimuat / gagal dipindai", "Not loaded / scan failed"))
        }

        // 11. KERNEL TUNING PATHS & SYSFS DUMP (LYNX DEV REFERENCE)
        if (opt.includeKernelTuningDump && s.kernelTuningDump.isNotEmpty()) {
            val totalNodes = s.kernelTuningDump.sumOf { it.entries.size }
            appendLine(t("\n## 11. Kernel Tuning Paths & Sysfs Dump ($totalNodes node aktif)", "\n## 11. Kernel Tuning Paths & Sysfs Dump ($totalNodes active nodes)"))
            s.kernelTuningDump.forEach { sec ->
                if (!opt.includeSensitive && sec.key.equals("active_root_modules", ignoreCase = true)) {
                    appendLine("\n### ${sec.title} (${t("$redacted pada mode aman", "$redacted in safe mode")})")
                    return@forEach
                }
                appendLine("\n### ${sec.title} (${sec.entries.size})")
                sec.entries.forEach { e ->
                    val outVal = if (!opt.includeSensitive && isSensitiveKv(e.path)) redacted else e.value
                    appendLine("- `[${e.mode}]` `${e.path}` = ${codeSafe(outVal)}")
                }
            }
        }
    }
}
