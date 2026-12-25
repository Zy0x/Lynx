package com.noir.lynx.feature.deviceinfo.data

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.noir.lynx.feature.deviceinfo.model.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object SocAndMemoryProbe {

    fun loadIdentity(context: Context): IdentityInfo {
        val batch = DeviceInfoShell.execBatch(
            mapOf(
                "dtb" to "cat /sys/firmware/devicetree/base/compatible /proc/device-tree/compatible 2>/dev/null | tr '\\0' ' ' | head -n 1",
                "soc0_machine" to "cat /sys/devices/soc0/machine 2>/dev/null",
                "soc0_family" to "cat /sys/devices/soc0/family 2>/dev/null",
                "soc0_id" to "cat /sys/devices/soc0/soc_id 2>/dev/null",
                "mtk_hw" to "[ -d /proc/ppm ] || [ -e /proc/ged ] || [ -d /proc/gpufreq ] && echo 1",
                "qcom_hw" to "[ -d /sys/class/kgsl ] || [ -c /dev/kgsl-3d0 ] && echo 1",
                "selinux" to "getenforce 2>/dev/null",
                "root_env" to "if [ -d /data/adb/ksu ]; then echo KSU; elif [ -d /data/adb/ap ]; then echo AP; elif [ -d /data/adb/magisk ]; then echo MAGISK; fi; ls /data/adb/modules 2>/dev/null | tr '\\n' ' '"
            )
        )
        val dtbRaw = batch["dtb"]?.firstOrNull().orEmpty().trim()
        val dtbClean = dtbRaw.split(Regex("\\s+")).firstOrNull { it.isNotBlank() }.orEmpty()
        val soc0Machine = batch["soc0_machine"]?.firstOrNull().orEmpty().trim()
        val soc0Family = batch["soc0_family"]?.firstOrNull().orEmpty().trim()
        val soc0Id = batch["soc0_id"]?.firstOrNull().orEmpty().trim()

        // Mutually exclusive hardware ground truth:
        // Note: /sys/devices/soc0 is a generic Linux SoC bus present on MediaTek too (family=Mediatek, soc_id=MT6781V/CD),
        // so NEVER treat directory existence of /sys/devices/soc0 alone as Qualcomm!
        val hasMtkNodes = batch["mtk_hw"]?.firstOrNull()?.trim() == "1"
        val hasQcomNodes = batch["qcom_hw"]?.firstOrNull()?.trim() == "1"

        val isMtkHw = dtbRaw.contains("mediatek", true) ||
            soc0Family.contains("mediatek", true) ||
            soc0Id.startsWith("MT", true) ||
            hasMtkNodes
        val isQcomHw = !isMtkHw && (
            dtbRaw.contains("qcom", true) ||
                dtbRaw.contains("qualcomm", true) ||
                soc0Family.contains("snapdragon", true) ||
                soc0Family.contains("qualcomm", true) ||
                soc0Machine.contains("SM", true) ||
                soc0Machine.contains("SDM", true) ||
                hasQcomNodes
            )

        val propManuf = DeviceInfoShell.getProp("ro.soc.manufacturer")
        val propModel = DeviceInfoShell.getProp("ro.soc.model")
        val propPlat = DeviceInfoShell.getProp("ro.board.platform")
        val reported = listOf(propManuf, propModel, propPlat).filter { it.isNotBlank() }.distinct().joinToString(" · ")
            .ifBlank { Build.HARDWARE.orEmpty() }

        val spoofReasons = mutableListOf<String>()
        if (isMtkHw) {
            if (propManuf.contains("qualcomm", true)) spoofReasons += "ro.soc.manufacturer=$propManuf (asli MediaTek)"
            if (propPlat.lowercase(Locale.US).matches(Regex("^(sm|sdm|msm|kona|taro|kalama|pineapple).*"))) {
                spoofReasons += "ro.board.platform=$propPlat (asli MediaTek)"
            }
            if (propModel.lowercase(Locale.US).matches(Regex("^(sm|sdm|msm|snapdragon).*"))) {
                spoofReasons += "ro.soc.model=$propModel (asli MediaTek)"
            }
        } else if (isQcomHw) {
            if (propManuf.contains("mediatek", true)) spoofReasons += "ro.soc.manufacturer=$propManuf (asli Qualcomm)"
            if (propPlat.lowercase(Locale.US).startsWith("mt")) {
                spoofReasons += "ro.board.platform=$propPlat (asli Qualcomm)"
            }
            if (propModel.lowercase(Locale.US).startsWith("mt")) {
                spoofReasons += "ro.soc.model=$propModel (asli Qualcomm)"
            }
        }
        val isSpoofed = spoofReasons.isNotEmpty()

        // If truly spoofed, scan /data/adb/modules/*/system.prop to identify the exact culprit module(s)
        val suspectModules = if (isSpoofed) {
            DeviceInfoShell.execLines(
                "for m in /data/adb/modules/*; do [ -f \"\$m/system.prop\" ] && grep -qiE 'ro\\.soc\\.|ro\\.board\\.platform|ro\\.hardware' \"\$m/system.prop\" 2>/dev/null && echo \"\${m##*/}\"; done 2>/dev/null"
            ).joinToString(", ").ifBlank { "Tidak ditemukan di system.prop modul (mungkin Zygisk/LSPosed hook)" }
        } else ""

        val groundTruth = when {
            soc0Id.isNotBlank() && dtbClean.isNotBlank() -> "$dtbClean ($soc0Id)"
            dtbClean.isNotBlank() -> dtbClean
            soc0Machine.isNotBlank() -> "$soc0Machine (soc_id=$soc0Id)"
            soc0Id.isNotBlank() -> "$soc0Family $soc0Id".trim()
            isMtkHw -> "MediaTek Kernel Hardware"
            isQcomHw -> "Qualcomm Kernel Hardware"
            else -> Build.HARDWARE.orEmpty()
        }
        val gtPath = when {
            dtbClean.isNotBlank() && soc0Id.isNotBlank() -> "/sys/firmware/devicetree/base/compatible + /sys/devices/soc0/soc_id"
            dtbClean.isNotBlank() -> "/sys/firmware/devicetree/base/compatible"
            soc0Machine.isNotBlank() || soc0Id.isNotBlank() -> "/sys/devices/soc0"
            else -> "Build.HARDWARE"
        }

        val firstApiRaw = DeviceInfoShell.getProp("ro.product.first_api_level")
        val firstApi = if (firstApiRaw.isNotBlank()) "API $firstApiRaw (${apiToAndroidVersion(firstApiRaw.toIntOrNull() ?: 0)})" else "—"

        val rootLines = batch["root_env"].orEmpty()
        val rootMgr = when (rootLines.firstOrNull()?.trim()) {
            "KSU" -> "KernelSU"
            "AP" -> "APatch"
            "MAGISK" -> "Magisk"
            else -> "Non-Root / Tersembunyi"
        }
        val modsStr = rootLines.getOrNull(1).orEmpty().lowercase(Locale.US)
        val rootEnv = buildList {
            add(rootMgr)
            if (modsStr.contains("susfs")) add("SuSFS")
            if (modsStr.contains("zygisk")) add("Zygisk")
        }.joinToString(" · ")
        val selinux = batch["selinux"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }

        val marketingSoc = when {
            isSpoofed -> "$groundTruth (Dikunci Anti-Spoof)"
            propModel.isNotBlank() && propManuf.isNotBlank() -> "$propManuf $propModel"
            soc0Family.isNotBlank() && soc0Id.isNotBlank() -> "$soc0Family $soc0Id"
            dtbClean.isNotBlank() -> dtbClean
            else -> reported
        }

        val kernelRelease = runCatching { android.system.Os.uname().release }
            .getOrNull().orEmpty()
            .ifBlank { System.getProperty("os.version").orEmpty() }
            .ifBlank { "—" }

        val sens = DeepForensicsProbe.probeSensitiveIds(context)
        return IdentityInfo(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            deviceCodename = Build.DEVICE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            board = Build.BOARD.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            kernelVersion = kernelRelease,
            socMarketing = marketingSoc,
            socGroundTruth = groundTruth,
            socGroundTruthPath = gtPath,
            socReportedProp = if (isSpoofed) "$reported (TERDETEKSI PALSU)" else "$reported (Konsisten)",
            isSpoofed = isSpoofed,
            spoofReason = spoofReasons.joinToString("; "),
            spoofSuspectModules = suspectModules,
            firstApiLevel = firstApi,
            buildFingerprint = Build.FINGERPRINT.orEmpty(),
            rootEnvironment = rootEnv,
            selinuxMode = selinux,
            imei1 = sens.imei1,
            imei2 = sens.imei2,
            imsi = sens.imsi,
            iccid = sens.iccid,
            phoneNumber = sens.phoneNumber,
            androidIdSsaid = sens.androidIdSsaid,
            gsfIdReal = sens.gsfIdReal,
            hardwareSerial = sens.hardwareSerial,
            chipDieId = sens.chipDieId,
            bluetoothMac = sens.bluetoothMac,
            widevineDeviceId = sens.widevineDeviceId
        )
    }

    fun loadSystem(context: Context): SystemDetailInfo {
        val pm = context.packageManager
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val buildDate = if (Build.TIME > 0) sdf.format(Date(Build.TIME)) else "—"
        val activeSlot = DeviceInfoShell.getProp("ro.boot.slot_suffix").ifBlank { "Non-A/B" }
        val dynPart = if (DeviceInfoShell.getProp("ro.boot.dynamic_partitions").equals("true", true)) "Aktif (Dynamic)" else "Legacy"
        val trebleEnabled = DeviceInfoShell.getProp("ro.treble.enabled").equals("true", true)
        val vndkVer = DeviceInfoShell.getProp("ro.vndk.version").ifBlank { "—" }
        val trebleStr = if (trebleEnabled) "Aktif · VNDK $vndkVer" else "Tidak aktif"
        val crypto = DeviceInfoShell.getProp("ro.crypto.state").ifBlank { "—" }
        val cryptoType = DeviceInfoShell.getProp("ro.crypto.type").ifBlank { "" }
        val encryption = if (cryptoType.isNotBlank()) "$crypto ($cryptoType)" else crypto

        val kernelFull = DeviceInfoShell.readFileDirectOrRoot("/proc/version")
            .ifBlank { System.getProperty("os.version").orEmpty() }
        val cmdline = DeviceInfoShell.readFileDirectOrRoot("/proc/cmdline")
        val selinux = DeviceInfoShell.execSingle("getenforce 2>/dev/null").ifBlank { "—" }
        val vbState = DeviceInfoShell.getProp("ro.boot.verifiedbootstate").ifBlank { "—" }
        val rootEnv = detectRootEnvironment()

        val busyboxPath = DeviceInfoShell.execSingle("which busybox 2>/dev/null || ls /data/adb/ksu/bin/busybox /data/adb/magisk/busybox /data/adb/ap/bin/busybox 2>/dev/null | head -n 1")
        val busyboxVer = if (busyboxPath.isNotBlank()) {
            val v = DeviceInfoShell.execSingle("'$busyboxPath' | head -n 1")
            if (v.isNotBlank()) "$v ($busyboxPath)" else busyboxPath
        } else "Tidak terpasang"

        val gmsVer = try {
            pm.getPackageInfo("com.google.android.gms", 0).versionName.orEmpty()
        } catch (_: Throwable) { "Tidak terpasang" }

        val webviewVer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.webkit.WebView.getCurrentWebViewPackage()?.let { "${it.versionName} (${it.packageName})" } ?: "—"
            } else "—"
        } catch (_: Throwable) { "—" }

        val sslVer = try {
            val sslCtx = javax.net.ssl.SSLContext.getDefault()
            "${sslCtx.provider.name} ${sslCtx.provider.version} (${sslCtx.protocol})"
        } catch (_: Throwable) { "—" }

        val javaVm = "${System.getProperty("java.vm.name").orEmpty()} ${System.getProperty("java.vm.version").orEmpty()}".trim()

        // System Features
        val features = try {
            pm.systemAvailableFeatures
                .filter { !it.name.isNullOrBlank() }
                .sortedBy { it.name }
                .map { f ->
                    DetailSheetItem(
                        label = f.name,
                        value = if (f.version > 0) "Version ${f.version}" else "Didukung",
                        mono = true
                    )
                }
        } catch (_: Throwable) { emptyList() }

        // getprop
        val propLines = DeviceInfoShell.execLines("getprop 2>/dev/null")
        val props = propLines.mapNotNull { line ->
            val m = Regex("^\\[([^\\]]+)\\]: \\[(.*)\\]$").find(line.trim()) ?: return@mapNotNull null
            val k = m.groupValues[1]
            val v = m.groupValues[2]
            val group = k.substringBefore('.', "sys").uppercase(Locale.US)
            DetailSheetItem(label = k, value = v, tag = group, mono = true)
        }.sortedBy { it.label }

        // Installed Apps Summary
        val apps = try {
            @Suppress("DEPRECATION")
            val pkgs = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            val userCount = pkgs.count { ((it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) == 0 }
            val sysCount = pkgs.size - userCount
            val list = pkgs.sortedBy { it.applicationInfo?.loadLabel(pm)?.toString()?.lowercase(Locale.US) ?: it.packageName }
                .mapNotNull { pkg ->
                    val appInfo = pkg.applicationInfo ?: return@mapNotNull null
                    val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val label = appInfo.loadLabel(pm).toString()
                    val targetSdk = appInfo.targetSdkVersion
                    val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0
                    val perms = pkg.requestedPermissions?.size ?: 0
                    val apkBytes = try {
                        val baseSize = appInfo.sourceDir?.let { File(it).length() } ?: 0L
                        val splitSize = appInfo.splitSourceDirs?.sumOf { File(it).length() } ?: 0L
                        baseSize + splitSize
                    } catch (_: Throwable) { 0L }
                    val splitCount = appInfo.splitSourceDirs?.size ?: 0
                    val installer = try {
                        val src = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            pm.getInstallSourceInfo(pkg.packageName).installingPackageName
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getInstallerPackageName(pkg.packageName)
                        }
                        when (src) {
                            "com.android.vending" -> "Play Store"
                            null, "" -> if (isSys) "Pre-installed" else "Sideload"
                            else -> src.substringAfterLast('.')
                        }
                    } catch (_: Throwable) { if (isSys) "Pre-installed" else "Sideload" }
                    val sizeStr = if (apkBytes > 0L) DeviceInfoShell.formatBytes(apkBytes) else "—"
                    val splitNote = if (splitCount > 0) " · +$splitCount split" else ""
                    DetailSheetItem(
                        label = label,
                        value = "${pkg.packageName}\nv${pkg.versionName ?: "?"} · $sizeStr$splitNote · $installer\ntargetSDK $targetSdk · minSDK $minSdk · $perms izin",
                        tag = if (isSys) "System" else "User"
                    )
                }
            Pair("${pkgs.size} aplikasi ($userCount User · $sysCount System)", list)
        } catch (_: Throwable) {
            Pair("Tidak tersedia", emptyList())
        }

        val dmVerity = DeviceInfoShell.getProp("ro.boot.veritymode").ifBlank { "—" }
        val vbHashAlg = DeviceInfoShell.getProp("ro.boot.vbmeta.hash_alg")
        val vbDigestRaw = DeviceInfoShell.getProp("ro.boot.vbmeta.digest")
        val vbDigest = if (vbDigestRaw.isNotBlank()) {
            if (vbHashAlg.isNotBlank()) "$vbDigestRaw ($vbHashAlg)" else vbDigestRaw
        } else "—"

        val sysForensics = DeepForensicsProbe.probeSystemForensics(context)
        return SystemDetailInfo(
            androidVersion = "Android ${Build.VERSION.RELEASE}",
            apiLevel = "API ${Build.VERSION.SDK_INT}",
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            buildId = Build.ID.orEmpty(),
            buildType = Build.TYPE.orEmpty(),
            buildTags = Build.TAGS.orEmpty(),
            buildIncremental = Build.VERSION.INCREMENTAL.orEmpty(),
            buildDate = buildDate,
            buildHost = Build.HOST.orEmpty(),
            baseband = Build.getRadioVersion().orEmpty().ifBlank { DeviceInfoShell.getProp("gsm.version.baseband") },
            bootloader = Build.BOOTLOADER.orEmpty(),
            activeSlot = activeSlot,
            dynamicPartitions = dynPart,
            trebleVndk = trebleStr,
            encryptionState = encryption,
            languageTimezone = "${Locale.getDefault().toLanguageTag()} · ${TimeZone.getDefault().id}",
            kernelVersionFull = kernelFull,
            kernelCmdline = cmdline,
            selinuxMode = selinux,
            verifiedBootState = vbState,
            dmVerityMode = dmVerity,
            vbmetaDigest = vbDigest,
            rootEnvironment = rootEnv,
            busyboxInfo = busyboxVer,
            javaVm = javaVm,
            gmsVersion = gmsVer,
            webviewVersion = webviewVer,
            sslVersion = sslVer,
            gsfId = DeviceInfoShell.getProp("ro.serialno").ifBlank { "—" },
            systemFeatures = features,
            systemProperties = props,
            installedAppsSummary = apps.first,
            installedAppsList = apps.second,
            uptimeAndDeepSleep = sysForensics.uptimeAndDeepSleep,
            kernelPageSize = sysForensics.kernelPageSize,
            kernelMitigations = sysForensics.kernelMitigations,
            mainlineAndApex = sysForensics.mainlineAndApex,
            caCertificatesSummary = sysForensics.caCertificatesSummary,
            bootloaderFrpStatus = sysForensics.bootloaderFrpStatus,
            debuggingRiskSummary = sysForensics.debuggingRiskSummary,
            trebleGsiRecommendation = sysForensics.trebleGsiRecommendation,
            gkiKmiStatus = sysForensics.gkiKmiStatus,
            schedulerAndTcp = sysForensics.schedulerAndTcp,
            tzdataAndFonts = sysForensics.tzdataAndFonts,
            kernelConfigItems = sysForensics.kernelConfigItems,
            modulePropOverrides = sysForensics.modulePropOverrides
        )
    }

    fun loadSocGpu(context: Context): SocGpuDetailInfo {
        val cpuinfo = DeviceInfoShell.readLinesDirectOrRoot("/proc/cpuinfo")
        var featuresLine = ""
        val coreParts = mutableMapOf<Int, Pair<String, String>>() // cpuId -> (implementer, part)
        var currentCpu = -1
        var curImpl = ""
        var curPart = ""
        for (line in cpuinfo) {
            val parts = line.split(":", limit = 2)
            if (parts.size != 2) continue
            val k = parts[0].trim().lowercase(Locale.US)
            val v = parts[1].trim()
            when (k) {
                "processor" -> {
                    if (currentCpu >= 0 && curPart.isNotEmpty()) coreParts[currentCpu] = curImpl to curPart
                    currentCpu = v.toIntOrNull() ?: -1
                    curImpl = ""
                    curPart = ""
                }
                "cpu implementer" -> curImpl = v.lowercase(Locale.US)
                "cpu part" -> curPart = v.lowercase(Locale.US)
                "features" -> if (featuresLine.isBlank()) featuresLine = v
            }
        }
        if (currentCpu >= 0 && curPart.isNotEmpty()) coreParts[currentCpu] = curImpl to curPart

        val isaList = featuresLine.split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
        val totalCores = Runtime.getRuntime().availableProcessors()

        // Parse MediaTek CPU OPP voltages if present (/proc/cpufreq/MT_CPU_DVFS_*/cpufreq_oppidx)
        val mtkOppByFirstCpu = parseMtkCpuOppVoltages()
        val cciSteps = parseMtkCciOpp()

        // Read cpufreq policy clusters
        val policyDirs = DeviceInfoShell.execLines("ls -d /sys/devices/system/cpu/cpufreq/policy* 2>/dev/null")
            .sortedBy { it.substringAfter("policy").toIntOrNull() ?: 99 }

        val clusters = policyDirs.mapIndexed { idx, dir ->
            val policyId = dir.substringAfterLast('/')
            val firstCpu = policyId.removePrefix("policy").toIntOrNull() ?: 0
            val affected = DeviceInfoShell.readFileDirectOrRoot("$dir/related_cpus")
                .ifBlank { DeviceInfoShell.readFileDirectOrRoot("$dir/affected_cpus") }
                .ifBlank { firstCpu.toString() }
            val cpuIds = affected.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
            val gov = DeviceInfoShell.readFileDirectOrRoot("$dir/scaling_governor").ifBlank { "—" }
            val availFreqs = DeviceInfoShell.readFileDirectOrRoot("$dir/scaling_available_frequencies")
                .split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.sortedDescending()

            // Time in state
            val tisLines = DeviceInfoShell.readLinesDirectOrRoot("$dir/stats/time_in_state")
            val tisMap = mutableMapOf<Long, Long>()
            var totalTicks = 0L
            for (l in tisLines) {
                val seg = l.trim().split(Regex("\\s+"))
                if (seg.size >= 2) {
                    val f = seg[0].toLongOrNull() ?: continue
                    val t = seg[1].toLongOrNull() ?: continue
                    tisMap[f] = t
                    totalTicks += t
                }
            }

            // Voltage map: MTK first, then debugfs opp fallback
            var voltMap = mtkOppByFirstCpu[firstCpu].orEmpty()
            var voltSrc = if (voltMap.isNotEmpty()) "/proc/cpufreq/MT_CPU_DVFS_*/cpufreq_oppidx" else ""
            if (voltMap.isEmpty()) {
                voltMap = parseDebugfsCpuOpp(firstCpu)
                if (voltMap.isNotEmpty()) voltSrc = "/sys/kernel/debug/opp/cpu$firstCpu"
            }
            if (voltSrc.isBlank()) voltSrc = "Voltase tidak diekspos kernel"

            val steps = (if (availFreqs.isNotEmpty()) availFreqs else tisMap.keys.sortedDescending()).map { khz ->
                val mhz = (khz / 1000L).toInt()
                val mvStr = voltMap[khz] ?: "—"
                val ticks = tisMap[khz] ?: 0L
                val secs = ticks / 100L
                val pct = if (totalTicks > 0L) String.format(Locale.US, "%.1f%%", (ticks * 100.0) / totalTicks) else "—"
                CpuOppStep(
                    freqMhz = mhz,
                    voltageMv = mvStr,
                    timeInStateFormatted = DeviceInfoShell.formatDurationSeconds(secs),
                    percent = pct
                )
            }

            val implPart = coreParts[firstCpu]
            val archName = if (implPart != null) decodeCpuPart(implPart.first, implPart.second) else "ARMv8 Core"
            val coreCount = cpuIds.size.coerceAtLeast(1)
            val roleLabel = when {
                policyDirs.size == 1 -> "Cluster 0"
                idx == 0 -> "Cluster 0 · Little"
                idx == policyDirs.lastIndex && policyDirs.size >= 3 -> "Cluster $idx · Prime"
                else -> "Cluster $idx · Big"
            }
            val cpuRange = if (cpuIds.size > 1) "CPU ${cpuIds.first()}–${cpuIds.last()}" else "CPU $firstCpu"
            val cacheSummary = readCpuCacheSummary(firstCpu)

            CpuClusterDetail(
                policyId = policyId,
                name = "$roleLabel ($cpuRange)",
                coreArchitecture = "${coreCount}× $archName",
                affectedCpus = affected,
                governor = gov,
                minMhz = steps.minOfOrNull { it.freqMhz } ?: 0,
                maxMhz = steps.maxOfOrNull { it.freqMhz } ?: 0,
                voltageSource = voltSrc,
                cacheSummary = cacheSummary,
                steps = steps
            )
        }

        // GPU OPP & Voltages (MTK gpufreq / gpufreqv2, then Qualcomm KGSL)
        val (gpuPlatform, gpuNode, gpuOpps) = parseGpuOppSteps()

        // OpenGL & Vulkan
        val openGl = GpuGraphicsProbe.probeOpenGl()
        val vulkan = GpuGraphicsProbe.probeVulkan(context)

        // PMIC & Regulators
        val regulators = readRegulators()
        val pmicSummary = detectPmicSummary()

        val dtb = DeviceInfoShell.readFileDirectOrRoot("/sys/firmware/devicetree/base/compatible")
            .split(Regex("\\s+")).firstOrNull { it.isNotBlank() }.orEmpty()
        val socName = DeviceInfoShell.getProp("ro.soc.model").ifBlank { dtb.ifBlank { Build.HARDWARE.orEmpty() } }
        val socVendor = DeviceInfoShell.getProp("ro.soc.manufacturer").ifBlank {
            when {
                dtb.contains("mediatek", true) -> "MediaTek"
                dtb.contains("qcom", true) -> "Qualcomm"
                else -> Build.BOARD.orEmpty()
            }
        }

        val socExtras = DeepForensicsProbe.probeSocExtras(cpuinfo)
        return SocGpuDetailInfo(
            socName = socName,
            socVendor = socVendor,
            boardPlatform = DeviceInfoShell.getProp("ro.board.platform").ifBlank { Build.BOARD.orEmpty() },
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            cpuCoresTotal = totalCores,
            isaExtensions = isaList,
            clusters = clusters,
            cciSteps = cciSteps,
            gpuPlatform = gpuPlatform,
            gpuDriverNode = gpuNode,
            gpuOppSteps = gpuOpps,
            openGl = openGl,
            vulkan = vulkan,
            pmicSummary = pmicSummary,
            regulators = regulators,
            npuDspHardware = socExtras.npuDspHardware,
            cpuIdleSummary = socExtras.cpuIdleSummary,
            bogomipsAndRev = socExtras.bogomipsAndRev,
            nnapiAndOpenCl = socExtras.nnapiAndOpenCl,
            coolingDevices = socExtras.coolingDevices
        )
    }

    fun loadMemory(context: Context): MemoryDetailInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)

        val memLines = DeviceInfoShell.readLinesDirectOrRoot("/proc/meminfo")
        val memMap = linkedMapOf<String, Long>()
        for (line in memLines) {
            val parts = line.split(":", limit = 2)
            if (parts.size == 2) {
                val kb = parts[1].trim().substringBefore(' ').toLongOrNull() ?: continue
                memMap[parts[0].trim()] = kb * 1024L
            }
        }
        val memRows = memMap.entries.take(45).map { (k, v) ->
            DetailSheetItem(label = k, value = DeviceInfoShell.formatBytes(v), mono = true)
        }

        val totalRam = memMap["MemTotal"] ?: mi.totalMem
        val availRam = memMap["MemAvailable"] ?: mi.availMem
        val totalRamStr = DeviceInfoShell.formatBytes(totalRam)
        val availRamStr = DeviceInfoShell.formatBytes(availRam)

        // Single batched root read for DRAM, ZRAM, UFS/eMMC, Queue, Health, & SCSI (18x fewer shell round-trips)
        val mb = DeviceInfoShell.execBatch(
            mapOf(
                "dram" to "for p in /proc/AllHWList/draminfo /proc/ddr_info /proc/devinfo/ddr_type /proc/device-tree/memory/ddr_device_type /proc/device-tree/dram/dram_type; do [ -r \"\$p\" ] && v=\$(cat \"\$p\" 2>/dev/null | tr '\\000\\012' '  ') && [ -n \"\$v\" ] && echo \"\$p|\$v\" && break; done",
                "zram_disk" to "cat /sys/block/zram0/disksize 2>/dev/null",
                "zram_algo" to "cat /sys/block/zram0/comp_algorithm 2>/dev/null",
                "zram_mm" to "cat /sys/block/zram0/mm_stat 2>/dev/null",
                "swappiness" to "cat /proc/sys/vm/swappiness 2>/dev/null",
                "sda_vendor" to "cat /sys/block/sda/device/vendor 2>/dev/null",
                "sda_model" to "cat /sys/block/sda/device/model 2>/dev/null",
                "mmc_name" to "cat /sys/block/mmcblk0/device/name 2>/dev/null",
                "mmc_manfid" to "cat /sys/block/mmcblk0/device/manfid 2>/dev/null",
                "boot_type" to "cat /proc/bootdevice/type 2>/dev/null",
                "sda_sched" to "cat /sys/block/sda/queue/scheduler 2>/dev/null",
                "sda_ra" to "cat /sys/block/sda/queue/read_ahead_kb 2>/dev/null",
                "mmc_sched" to "cat /sys/block/mmcblk0/queue/scheduler 2>/dev/null",
                "mmc_ra" to "cat /sys/block/mmcblk0/queue/read_ahead_kb 2>/dev/null",
                "mmc_life" to "cat /sys/block/mmcblk0/device/life_time 2>/dev/null",
                "mmc_eol" to "cat /sys/block/mmcblk0/device/pre_eol_info 2>/dev/null",
                "ufs_la" to "cat /sys/devices/platform/*/health_descriptor/life_time_estimation_a /sys/bus/platform/devices/*/health_descriptor/life_time_estimation_a 2>/dev/null | head -n 1",
                "ufs_lb" to "cat /sys/devices/platform/*/health_descriptor/life_time_estimation_b /sys/bus/platform/devices/*/health_descriptor/life_time_estimation_b 2>/dev/null | head -n 1",
                "ufs_eol" to "cat /sys/devices/platform/*/health_descriptor/eol_info /sys/bus/platform/devices/*/health_descriptor/eol_info 2>/dev/null | head -n 1",
                "scsi" to "cat /proc/scsi/scsi 2>/dev/null"
            )
        )
        val dramHit = mb["dram"]?.firstOrNull().orEmpty()
        val dramSep = dramHit.indexOf('|')
        val dramNode = if (dramSep > 0) dramHit.substring(0, dramSep) else "—"
        val dramInfo = if (dramSep > 0) dramHit.substring(dramSep + 1).trim().ifBlank { "Tidak diekspos kernel" } else "Tidak diekspos kernel"

        // ZRAM
        val zramDisk = mb["zram_disk"]?.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
        val zramAlgoRaw = mb["zram_algo"]?.firstOrNull().orEmpty().trim()
        val zramAlgo = Regex("\\[([^\\]]+)\\]").find(zramAlgoRaw)?.groupValues?.get(1) ?: zramAlgoRaw.ifBlank { "—" }
        val mmStat = mb["zram_mm"]?.firstOrNull().orEmpty().trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        val zramRatio = if (mmStat.size >= 3 && mmStat[1] > 0L) {
            val ratio = mmStat[0].toDouble() / mmStat[1].toDouble()
            String.format(Locale.US, "%.2f× (%s → %s)", ratio, DeviceInfoShell.formatBytes(mmStat[0]), DeviceInfoShell.formatBytes(mmStat[1]))
        } else "—"
        val swappiness = mb["swappiness"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }

        // Internal Storage
        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalSt = statFs.totalBytes
        val freeSt = statFs.availableBytes
        val usedSt = (totalSt - freeSt).coerceAtLeast(0L)

        // Flash UFS / eMMC Hardware
        val sdaVendor = mb["sda_vendor"]?.firstOrNull().orEmpty().trim()
        val sdaModel = mb["sda_model"]?.firstOrNull().orEmpty().trim()
        val mmcName = mb["mmc_name"]?.firstOrNull().orEmpty().trim()
        val mmcManfid = mb["mmc_manfid"]?.firstOrNull().orEmpty().trim()
        val bootDevType = mb["boot_type"]?.firstOrNull().orEmpty().trim()

        val isUfs = sdaModel.isNotBlank() || bootDevType == "1"
        val flashInterface = when {
            isUfs -> "UFS"
            mmcName.isNotBlank() || bootDevType == "0" -> "eMMC"
            else -> "Flash Internal"
        }
        val flashVendorModel = when {
            sdaModel.isNotBlank() -> listOf(sdaVendor, sdaModel).filter { it.isNotBlank() }.joinToString(" ")
            mmcName.isNotBlank() -> "$mmcName (manfid=$mmcManfid)"
            else -> "Tidak diekspos kernel"
        }

        val schedRaw = (if (isUfs) mb["sda_sched"] else mb["mmc_sched"])?.firstOrNull().orEmpty().trim()
        val ioSched = Regex("\\[([^\\]]+)\\]").find(schedRaw)?.groupValues?.get(1) ?: schedRaw.ifBlank { "—" }
        val readAhead = (if (isUfs) mb["sda_ra"] else mb["mmc_ra"])?.firstOrNull().orEmpty().trim()
            .let { if (it.isNotBlank()) "$it KB" else "—" }

        // Storage Health (UFS health_descriptor or eMMC life_time / pre_eol_info)
        val lifeRaw = mb["mmc_life"]?.firstOrNull().orEmpty().trim()
        val eolRaw = mb["mmc_eol"]?.firstOrNull().orEmpty().trim()
        val ufsLifeA = mb["ufs_la"]?.firstOrNull().orEmpty().trim()
        val ufsLifeB = mb["ufs_lb"]?.firstOrNull().orEmpty().trim()
        val ufsEol = mb["ufs_eol"]?.firstOrNull().orEmpty().trim()

        val lifeParts = lifeRaw.split(Regex("\\s+")).filter { it.isNotBlank() }
        val lifeA = decodeLifeBucket(ufsLifeA.ifBlank { lifeParts.getOrNull(0).orEmpty() })
        val lifeB = decodeLifeBucket(ufsLifeB.ifBlank { lifeParts.getOrNull(1).orEmpty() })
        val preEol = decodePreEol(ufsEol.ifBlank { eolRaw })

        val scsiRawLines = mb["scsi"].orEmpty()
            .filter { it.contains("Vendor:", true) || it.contains("Model:", true) }
            .map { line ->
                val vendor = Regex("Vendor:\\s*(.+?)\\s+Model:", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.trim().orEmpty()
                val model = Regex("Model:\\s*(.+?)\\s+Rev:", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.trim().orEmpty()
                val rev = Regex("Rev:\\s*(\\S+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.trim().orEmpty()
                if (vendor.isNotBlank() || model.isNotBlank()) {
                    listOf(vendor, model).filter { it.isNotBlank() }.joinToString(" ") +
                        if (rev.isNotBlank()) " (Rev $rev)" else ""
                } else {
                    line.trim().replace(Regex("\\s+"), " ")
                }
            }
        val scsiCounts = linkedMapOf<String, Int>()
        for (entry in scsiRawLines) {
            scsiCounts[entry] = (scsiCounts[entry] ?: 0) + 1
        }
        val scsiInfo = scsiCounts.entries.joinToString("\n") { (dev, count) ->
            if (count > 1) "$dev · $count LUN" else dev
        }.ifBlank { "—" }

        val sdCard = detectExternalSdCard()

        val memExtras = DeepForensicsProbe.probeMemoryExtras()
        return MemoryDetailInfo(
            totalRamReadable = totalRamStr,
            usableRamReadable = DeviceInfoShell.formatBytes(mi.totalMem),
            availableRamReadable = availRamStr,
            dramTypeInfo = dramInfo,
            dramProbeNode = dramNode,
            zramDisksize = if (zramDisk > 0) DeviceInfoShell.formatBytes(zramDisk) else "Nonaktif",
            zramAlgorithm = zramAlgo,
            zramCompressionRatio = zramRatio,
            swappiness = swappiness,
            meminfoRows = memRows,
            storageTotalReadable = DeviceInfoShell.formatBytes(totalSt),
            storageUsedReadable = DeviceInfoShell.formatBytes(usedSt),
            storageFreeReadable = DeviceInfoShell.formatBytes(freeSt),
            flashInterface = flashInterface,
            flashVendorModel = flashVendorModel,
            flashId = if (isUfs) sdaVendor.ifBlank { "UFS" } else mmcManfid.ifBlank { "—" },
            scsiInfo = scsiInfo,
            ioScheduler = ioSched,
            readAheadKb = readAhead,
            storageLifeA = lifeA,
            storageLifeB = lifeB,
            storagePreEol = preEol,
            externalSdCard = sdCard,
            psiSummary = memExtras.psiSummary,
            vmTuningSummary = memExtras.vmTuningSummary,
            storageEncryptionDetail = memExtras.storageEncryptionDetail,
            dataInodesSummary = memExtras.dataInodesSummary
        )
    }

    // ── Helper Parsers ──

    private fun detectRootEnvironment(): String {
        val ksu = DeviceInfoShell.execSingle("[ -d /data/adb/ksu ] && echo 1") == "1"
        val ap = DeviceInfoShell.execSingle("[ -d /data/adb/ap ] && echo 1") == "1"
        val magisk = DeviceInfoShell.execSingle("magisk -v 2>/dev/null")
        val lynxVer = DeviceInfoShell.execSingle("grep '^version=' /data/adb/modules/Lynx/module.prop 2>/dev/null | cut -d= -f2")
        val mgr = when {
            ksu -> "KernelSU"
            ap -> "APatch"
            magisk.isNotBlank() -> "Magisk ($magisk)"
            else -> "Root / Standalone"
        }
        return if (lynxVer.isNotBlank()) "$mgr · Lynx $lynxVer" else mgr
    }

    private fun parseMtkCpuOppVoltages(): Map<Int, Map<Long, String>> {
        val result = mutableMapOf<Int, Map<Long, String>>()
        val files = DeviceInfoShell.execLines("ls /proc/cpufreq/MT_CPU_DVFS_*/cpufreq_oppidx 2>/dev/null")
        val headerRegex = Regex("\\[MT_CPU_DVFS_[^/]+/(\\d+)\\]")
        val rowRegex = Regex("^\\s*\\d+\\s+\\((\\d+),\\s*(\\d+)\\)")
        for (path in files) {
            if (path.contains("CCI", true)) continue
            val lines = DeviceInfoShell.readLinesDirectOrRoot(path)
            var cpuId = -1
            val map = mutableMapOf<Long, String>()
            for (l in lines) {
                headerRegex.find(l)?.let { cpuId = it.groupValues[1].toIntOrNull() ?: -1 }
                rowRegex.find(l)?.let { m ->
                    val khz = m.groupValues[1].toLongOrNull() ?: return@let
                    val voltRaw = m.groupValues[2].toDoubleOrNull() ?: return@let
                    val mv = if (voltRaw > 10000) voltRaw / 100.0 else voltRaw
                    map[khz] = String.format(Locale.US, "%.2f mV", mv)
                }
            }
            if (cpuId >= 0 && map.isNotEmpty()) result[cpuId] = map
        }
        return result
    }

    private fun parseMtkCciOpp(): List<CpuOppStep> {
        val lines = DeviceInfoShell.readLinesDirectOrRoot("/proc/cpufreq/MT_CPU_DVFS_CCI/cpufreq_oppidx")
        val rowRegex = Regex("^\\s*\\d+\\s+\\((\\d+),\\s*(\\d+)\\)")
        return lines.mapNotNull { l ->
            val m = rowRegex.find(l) ?: return@mapNotNull null
            val khz = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val voltRaw = m.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
            val mv = if (voltRaw > 10000) voltRaw / 100.0 else voltRaw
            CpuOppStep(
                freqMhz = (khz / 1000L).toInt(),
                voltageMv = String.format(Locale.US, "%.2f mV", mv),
                timeInStateFormatted = "CCI Interconnect",
                percent = "—"
            )
        }
    }

    private fun parseDebugfsCpuOpp(firstCpu: Int): Map<Long, String> {
        val out = DeviceInfoShell.execLines(
            "for d in /sys/kernel/debug/opp/cpu$firstCpu/opp:*; do [ -f \"\$d/rate_hz\" ] && echo \"\$(cat \$d/rate_hz) \$(cat \$d/supply-0/u_volt_target 2>/dev/null || cat \$d/u_volt 2>/dev/null)\"; done 2>/dev/null"
        )
        val map = mutableMapOf<Long, String>()
        for (l in out) {
            val parts = l.trim().split(Regex("\\s+"))
            if (parts.size >= 2) {
                val hz = parts[0].toLongOrNull() ?: continue
                val uv = parts[1].toDoubleOrNull() ?: continue
                map[hz / 1000L] = String.format(Locale.US, "%.1f mV", uv / 1000.0)
            }
        }
        return map
    }

    private fun parseGpuOppSteps(): Triple<String, String, List<GpuOppStep>> {
        // 1. MediaTek gpufreq_opp_dump (v1 or v2)
        val mtkDump = DeviceInfoShell.readLinesDirectOrRoot("/proc/gpufreq/gpufreq_opp_dump")
            .ifEmpty { DeviceInfoShell.readLinesDirectOrRoot("/proc/gpufreqv2/gpufreq_opp_dump") }
        if (mtkDump.isNotEmpty()) {
            val node = if (File("/proc/gpufreq/gpufreq_opp_dump").exists() ||
                DeviceInfoShell.execSingle("[ -f /proc/gpufreq/gpufreq_opp_dump ] && echo 1") == "1"
            ) "/proc/gpufreq/gpufreq_opp_dump" else "/proc/gpufreqv2/gpufreq_opp_dump"

            val steps = mtkDump.mapNotNull { line ->
                val idx = Regex("\\[(\\d+)\\]").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val freq = Regex("freq\\s*=\\s*(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
                val vgpu = Regex("(?:vgpu|volt)\\s*=\\s*(\\d+)").find(line)?.groupValues?.get(1)?.toDoubleOrNull()
                val vsram = Regex("vsram\\s*=\\s*(\\d+)").find(line)?.groupValues?.get(1)?.toDoubleOrNull()
                val power = Regex("(?:gpu_power|power)\\s*=\\s*(\\d+)").find(line)?.groupValues?.get(1)
                val mvStr = vgpu?.let {
                    val mv = if (it > 10000) it / 100.0 else it
                    String.format(Locale.US, "%.2f mV", mv)
                } ?: "—"
                val extra = buildList {
                    vsram?.let {
                        val sMv = if (it > 10000) it / 100.0 else it
                        add(String.format(Locale.US, "VSRAM %.2f mV", sMv))
                    }
                    if (!power.isNullOrBlank()) add("$power mW")
                }.joinToString(" · ")
                GpuOppStep(oppIndex = idx, freqMhz = (freq / 1000L).toInt(), voltageMv = mvStr, extraInfo = extra)
            }
            if (steps.isNotEmpty()) return Triple("MediaTek Mali / GED", node, steps)
        }

        // 2. Qualcomm Adreno KGSL
        val kgslFreqs = DeviceInfoShell.readFileDirectOrRoot("/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies")
            .split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.sortedDescending()
        if (kgslFreqs.isNotEmpty()) {
            val steps = kgslFreqs.mapIndexed { i, hz ->
                GpuOppStep(
                    oppIndex = i,
                    freqMhz = (hz / 1_000_000L).toInt(),
                    voltageMv = "PwrLevel $i (Voltase DTB)",
                    extraInfo = "Adreno KGSL"
                )
            }
            return Triple("Qualcomm Adreno KGSL", "/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies", steps)
        }

        return Triple("Generic GPU", "—", emptyList())
    }

    private fun readCpuCacheSummary(cpuId: Int): String {
        val lines = DeviceInfoShell.execLines(
            "for d in /sys/devices/system/cpu/cpu$cpuId/cache/index*; do [ -f \"\$d/level\" ] && echo \"L\$(cat \$d/level) \$(cat \$d/type 2>/dev/null) \$(cat \$d/size 2>/dev/null)\"; done 2>/dev/null"
        )
        return lines.filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Tidak diekspos kernel" }
    }

    private fun readRegulators(): List<DetailSheetItem> {
        val lines = DeviceInfoShell.execLines(
            "for d in /sys/class/regulator/regulator.*; do [ -f \"\$d/name\" ] && echo \"\$(cat \$d/name 2>/dev/null)|\$(cat \$d/state 2>/dev/null)|\$(cat \$d/microvolts 2>/dev/null)\"; done 2>/dev/null | head -n 80"
        )
        return lines.mapNotNull { l ->
            val p = l.split("|")
            if (p.size < 3 || p[0].isBlank()) return@mapNotNull null
            val uv = p[2].toLongOrNull()
            val voltStr = if (uv != null && uv > 0) String.format(Locale.US, "%.1f mV (%d µV)", uv / 1000.0, uv) else "—"
            DetailSheetItem(label = p[0], value = "State: ${p[1].ifBlank { "—" }} · $voltStr", tag = p[1].uppercase(Locale.US), mono = true)
        }
    }

    private fun detectPmicSummary(): String {
        val batch = DeviceInfoShell.execBatch(
            mapOf(
                "plat" to "ls /sys/bus/platform/devices /sys/bus/spmi/devices 2>/dev/null | grep -iE 'mt63[0-9]|pm8[0-9]|pmk8[0-9]|pmi8[0-9]' | head -n 30",
                "i2c" to "for d in /sys/bus/i2c/devices/*; do [ -f \"\$d/name\" ] || continue; read -r n < \"\$d/name\" 2>/dev/null; drv=\$(readlink \"\$d/driver\" 2>/dev/null); echo \"\$n|\${drv##*/}\"; done 2>/dev/null"
            )
        )
        val mainPmics = batch["plat"].orEmpty().mapNotNull { dev ->
            val lower = dev.lowercase(Locale.US)
            when {
                lower.contains("mt63") && (lower.contains("pmic") || lower.contains("regulator") || lower.contains("snd") || lower.contains("flashlights_mt6370")) ->
                    Regex("mt63\\d{2}", RegexOption.IGNORE_CASE).find(dev)?.value?.uppercase(Locale.US)
                lower.matches(Regex(".*(pm8\\d{3}|pmk8\\d{3}|pmi8\\d{3}).*")) ->
                    Regex("(pmk?i?8\\d{3}[a-z]?)", RegexOption.IGNORE_CASE).find(dev)?.value?.uppercase(Locale.US)
                else -> null
            }
        }.distinct()
        val i2cPmics = batch["i2c"].orEmpty().mapNotNull { line ->
            val p = line.split("|")
            val n = p.getOrNull(0).orEmpty().trim()
            val d = p.getOrNull(1).orEmpty().trim()
            val chosen = if (d.isNotBlank() && !d.equals(n, true)) "$d ($n)" else n
            val l = chosen.lowercase(Locale.US)
            if (l.contains("pmic") || l.contains("pmu") || l.contains("rt51") || l.contains("rt94") || l.contains("rt97") || l.contains("mt63") || l.contains("pm8") || l.contains("bq25")) {
                chosen
            } else null
        }.distinct()
        val combined = (mainPmics + i2cPmics).distinct()
        return combined.joinToString(" · ").ifBlank { "Terintegrasi SoC" }
    }

    private fun decodeLifeBucket(hex: String): String {
        val v = hex.trim().removePrefix("0x").removePrefix("0X").toIntOrNull(16) ?: return "Tidak diekspos"
        return when (v) {
            0x01 -> "0x01 (0–10% terpakai)"
            0x02 -> "0x02 (10–20% terpakai)"
            0x03 -> "0x03 (20–30% terpakai)"
            0x04 -> "0x04 (30–40% terpakai)"
            0x05 -> "0x05 (40–50% terpakai)"
            0x06 -> "0x06 (50–60% terpakai)"
            0x07 -> "0x07 (60–70% terpakai)"
            0x08 -> "0x08 (70–80% terpakai)"
            0x09 -> "0x09 (80–90% terpakai)"
            0x0A -> "0x0A (90–100% terpakai)"
            0x0B -> "0x0B (Melebihi estimasi umur)"
            else -> "0x${v.toString(16).uppercase(Locale.US)}"
        }
    }

    private fun decodePreEol(hex: String): String {
        val v = hex.trim().removePrefix("0x").removePrefix("0X").toIntOrNull(16) ?: return "Tidak diekspos"
        return when (v) {
            0x01 -> "0x01 (Normal)"
            0x02 -> "0x02 (Warning — 80% reserved blocks)"
            0x03 -> "0x03 (Urgent / Critical)"
            else -> "0x${v.toString(16).uppercase(Locale.US)}"
        }
    }

    private fun detectExternalSdCard(): String {
        val sdLines = DeviceInfoShell.execLines(
            "for d in /sys/block/mmcblk*; do [ -d \"\$d/device\" ] || continue; tp=\$(cat \$d/device/type 2>/dev/null); [ \"\$tp\" = \"SD\" ] || continue; echo \"\${d##*/}|\$(cat \$d/device/name 2>/dev/null)|\$(cat \$d/device/manfid 2>/dev/null)|\$(cat \$d/device/oemid 2>/dev/null)|\$(cat \$d/device/date 2>/dev/null)|\$(cat \$d/size 2>/dev/null)\"; done 2>/dev/null"
        )
        val hwInfo = sdLines.firstOrNull()?.split("|")?.takeIf { it.size >= 6 }?.let { p ->
            val blk = p[0].trim()
            val name = p[1].trim()
            val manfid = p[2].trim().lowercase(Locale.US)
            val date = p[4].trim()
            val sectors = p[5].trim().toLongOrNull() ?: 0L
            val capStr = if (sectors > 0L) DeviceInfoShell.formatBytes(sectors * 512L) else ""
            val vendor = when (manfid.removePrefix("0x").trimStart('0')) {
                "1b" -> "Samsung"
                "3" -> "SanDisk"
                "2" -> "Toshiba/Kioxia"
                "27" -> "Phison/Kingston"
                "41" -> "Kingston"
                "74" -> "Transcend"
                "13" -> "Micron"
                "ad" -> "Longsys/Lexar"
                else -> if (manfid.isNotBlank()) "ID $manfid" else ""
            }
            buildList {
                val title = listOf(vendor, name).filter { it.isNotBlank() }.joinToString(" ")
                if (title.isNotBlank()) add(title)
                if (capStr.isNotBlank()) add(capStr)
                if (date.isNotBlank()) add("Prod $date")
                add("/dev/block/$blk")
            }.joinToString(" · ")
        }
        val mounts = DeviceInfoShell.readLinesDirectOrRoot("/proc/mounts")
        val sdMount = mounts.firstOrNull { it.contains("/mnt/media_rw/") || (it.contains("/storage/") && !it.contains("emulated") && !it.contains("self")) }
        val mountStr = sdMount?.split(Regex("\\s+"))?.let { parts ->
            "${parts.getOrNull(1).orEmpty()} (${parts.getOrNull(2).orEmpty()})"
        }
        return when {
            hwInfo != null && mountStr != null -> "$hwInfo\nMount: $mountStr"
            hwInfo != null -> hwInfo
            mountStr != null -> mountStr
            else -> "Tidak terpasang"
        }
    }

    private fun decodeCpuPart(impl: String, part: String): String {
        return when ("$impl:$part") {
            "0x41:0xd03" -> "ARM Cortex-A53"
            "0x41:0xd05" -> "ARM Cortex-A55"
            "0x41:0xd07" -> "ARM Cortex-A57"
            "0x41:0xd08" -> "ARM Cortex-A72"
            "0x41:0xd09" -> "ARM Cortex-A73"
            "0x41:0xd0a" -> "ARM Cortex-A75"
            "0x41:0xd0b" -> "ARM Cortex-A76"
            "0x41:0xd0d" -> "ARM Cortex-A77"
            "0x41:0xd41" -> "ARM Cortex-A78"
            "0x41:0xd44" -> "ARM Cortex-X1"
            "0x41:0xd46" -> "ARM Cortex-A510"
            "0x41:0xd47" -> "ARM Cortex-A710"
            "0x41:0xd48" -> "ARM Cortex-X2"
            "0x41:0xd4d" -> "ARM Cortex-A715"
            "0x41:0xd4e" -> "ARM Cortex-X3"
            "0x41:0xd80" -> "ARM Cortex-A520"
            "0x41:0xd81" -> "ARM Cortex-A720"
            "0x41:0xd82" -> "ARM Cortex-X4"
            "0x51:0x800" -> "Qualcomm Kryo 260/280 Gold"
            "0x51:0x801" -> "Qualcomm Kryo 260/280 Silver"
            "0x51:0x802" -> "Qualcomm Kryo 385 Gold"
            "0x51:0x803" -> "Qualcomm Kryo 385 Silver"
            "0x51:0x804" -> "Qualcomm Kryo 485 Gold"
            "0x51:0x805" -> "Qualcomm Kryo 485 Silver"
            else -> "ARM ($impl / $part)"
        }
    }

    private fun apiToAndroidVersion(api: Int): String = when (api) {
        35 -> "Android 15"
        34 -> "Android 14"
        33 -> "Android 13"
        32, 31 -> "Android 12"
        30 -> "Android 11"
        29 -> "Android 10"
        28 -> "Android 9"
        27, 26 -> "Android 8"
        else -> "Android SDK $api"
    }
}
