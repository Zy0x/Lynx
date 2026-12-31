package com.noir.lynx.feature.deviceinfo.data

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.system.Os
import android.system.OsConstants
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.cache.SystemProbeCache
import com.noir.lynx.feature.deviceinfo.model.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object SocAndMemoryProbe {

    private val SOC_TOKEN_REGEX = Regex(
        "^(?:mediatek,mt[0-9a-z_-]+|qcom,[0-9a-z_-]+|samsung,(?:exynos|s5e)[0-9a-z_-]*|google,(?:gs|tensor|zuma)[0-9a-z_-]*|(?:sprd|unisoc),[0-9a-z_-]+|hisilicon,(?:kirin|hi)[0-9a-z_-]+)$",
        RegexOption.IGNORE_CASE
    )
    private val QCOM_GENERIC_DTB_REGEX = Regex("^qcom,(?:msm|mtp|qrd|cdp|rumi|fpga|atp|idp)$", RegexOption.IGNORE_CASE)
    private val QCOM_MACHINE_REGEX = Regex("\\b(?:sm|sdm|msm|apq)[0-9]{3,4}[a-z0-9_-]*\\b", RegexOption.IGNORE_CASE)
    private val QCOM_PLAT_REGEX = Regex(
        "^(?:(?:sm|sdm|msm|apq)[0-9]|(?:kona|taro|lahaina|waipio|kalama|pineapple|sun|bengal|khaje|trinket|atoll|lito|lagoon|holi|blair|parrot|cape|crow|cliffs|lanai)(?:$|[-_]))"
    )
    private val QCOM_MODEL_REGEX = Regex("^(?:(?:sm|sdm|msm|qcm|qcs|sg)[0-9]|snapdragon)")
    private val EXYNOS_ID_REGEX = Regex("^(?:exynos|s5e)\\d")
    private val TENSOR_ID_REGEX = Regex("^(?:gs[12]01|zuma|zumapro)")
    private val UNISOC_ID_REGEX = Regex("^(?:ums|sc98|t6\\d|t7\\d|t8\\d|udx)")
    private val KIRIN_ID_REGEX = Regex("^(?:kirin|hi36|hi62)")

    private data class HardwareSocTruth(
        val vendorKey: String,
        val vendorDisplay: String,
        val dtbSocToken: String,
        val soc0Machine: String,
        val soc0Family: String,
        val soc0Id: String,
        val groundTruth: String,
        val groundTruthPath: String,
        val propManuf: String,
        val propModel: String,
        val propPlat: String,
        val reported: String,
        val isSpoofed: Boolean,
        val spoofReasons: List<String>,
        val hasVerifiedTruth: Boolean,
        val rootEnvBatchLines: List<String>,
        val selinux: String
    )

    private fun extractSocDtbToken(dtbRaw: String): String {
        val tokens = dtbRaw.split(Regex("\\s+")).filter { it.isNotBlank() }
        val specific = tokens.firstOrNull { SOC_TOKEN_REGEX.matches(it) && !QCOM_GENERIC_DTB_REGEX.matches(it) }
        return specific ?: tokens.firstOrNull { SOC_TOKEN_REGEX.matches(it) } ?: tokens.firstOrNull().orEmpty()
    }

    private fun detectHardwareSocTruth(includeRootAndSelinux: Boolean): HardwareSocTruth {
        val cmds = linkedMapOf(
            "dtb" to "if [ -r /sys/firmware/devicetree/base/compatible ]; then tr '\\0' ' ' < /sys/firmware/devicetree/base/compatible; elif [ -r /proc/device-tree/compatible ]; then tr '\\0' ' ' < /proc/device-tree/compatible; fi | head -n 1",
            "soc0_machine" to "cat /sys/devices/soc0/machine 2>/dev/null",
            "soc0_family" to "cat /sys/devices/soc0/family 2>/dev/null",
            "soc0_id" to "cat /sys/devices/soc0/soc_id 2>/dev/null",
            "mtk_hw" to "([ -d /proc/ppm ] || [ -e /proc/ged ] || [ -c /dev/ged ] || [ -d /proc/gpufreq ] || [ -d /proc/gpufreqv2 ]) && echo 1",
            "qcom_hw" to "([ -d /sys/class/kgsl ] || [ -c /dev/kgsl-3d0 ]) && echo 1",
            "exynos_hw" to "ls -d /sys/devices/platform/*exynos* /sys/devices/system/chip-id 2>/dev/null | head -n 1",
            "unisoc_hw" to "ls -d /sys/devices/platform/*sprd* /sys/devices/platform/soc/soc:ap-ahb 2>/dev/null | head -n 1",
            "kirin_hw" to "ls -d /sys/devices/platform/*kirin* /sys/devices/platform/*hisi* 2>/dev/null | head -n 1"
        )
        if (includeRootAndSelinux) {
            cmds["selinux"] = "getenforce 2>/dev/null"
            cmds["root_env"] = buildRootEnvShellCmd(includeLynxVersion = false)
        }
        val batch = DeviceInfoShell.execBatch(cmds)

        val dtbRaw = batch["dtb"]?.firstOrNull().orEmpty().trim()
        val dtbLower = dtbRaw.lowercase(Locale.US)
        val dtbToken = extractSocDtbToken(dtbRaw)
        val soc0Machine = batch["soc0_machine"]?.firstOrNull().orEmpty().trim()
        val soc0Family = batch["soc0_family"]?.firstOrNull().orEmpty().trim()
        val soc0Id = batch["soc0_id"]?.firstOrNull().orEmpty().trim()
        val soc0FamilyLower = soc0Family.lowercase(Locale.US)
        val soc0IdLower = soc0Id.lowercase(Locale.US)
        val soc0MachineLower = soc0Machine.lowercase(Locale.US)

        // Mutually exclusive hardware ground truth:
        // /sys/devices/soc0 is a generic Linux SoC bus present on MediaTek too, so never treat
        // its existence alone as Qualcomm. Also exclude Samsung SM-G* models & smdk* Exynos boards.
        val hasMtkNodes = batch["mtk_hw"]?.firstOrNull()?.trim() == "1"
        val hasQcomNodes = batch["qcom_hw"]?.firstOrNull()?.trim() == "1"
        val hasExynosNodes = batch["exynos_hw"]?.firstOrNull()?.trim()?.isNotBlank() == true
        val hasUnisocNodes = batch["unisoc_hw"]?.firstOrNull()?.trim()?.isNotBlank() == true
        val hasKirinNodes = batch["kirin_hw"]?.firstOrNull()?.trim()?.isNotBlank() == true

        val isMtkHw = dtbLower.contains("mediatek") ||
            soc0FamilyLower.contains("mediatek") ||
            Regex("^mt\\d").containsMatchIn(soc0IdLower) ||
            hasMtkNodes
        val isExynosHw = !isMtkHw && (
            dtbLower.contains("samsung,exynos") ||
                dtbLower.contains("samsung,s5e") ||
                soc0FamilyLower.contains("exynos") ||
                EXYNOS_ID_REGEX.containsMatchIn(soc0IdLower) ||
                EXYNOS_ID_REGEX.containsMatchIn(soc0MachineLower) ||
                hasExynosNodes
            )
        val isTensorHw = !isMtkHw && !isExynosHw && (
            dtbLower.contains("google,gs") ||
                dtbLower.contains("google,tensor") ||
                dtbLower.contains("google,zuma") ||
                soc0FamilyLower.contains("tensor") ||
                TENSOR_ID_REGEX.containsMatchIn(soc0IdLower)
            )
        val isUnisocHw = !isMtkHw && !isExynosHw && !isTensorHw && (
            dtbLower.contains("sprd,") ||
                dtbLower.contains("unisoc,") ||
                soc0FamilyLower.contains("sprd") ||
                soc0FamilyLower.contains("unisoc") ||
                UNISOC_ID_REGEX.containsMatchIn(soc0IdLower) ||
                hasUnisocNodes
            )
        val isKirinHw = !isMtkHw && !isExynosHw && !isTensorHw && !isUnisocHw && (
            dtbLower.contains("hisilicon,kirin") ||
                dtbLower.contains("hisilicon,hi36") ||
                soc0FamilyLower.contains("hisilicon") ||
                soc0FamilyLower.contains("kirin") ||
                KIRIN_ID_REGEX.containsMatchIn(soc0IdLower) ||
                hasKirinNodes
            )
        val isQcomHw = !isMtkHw && !isExynosHw && !isTensorHw && !isUnisocHw && !isKirinHw && (
            dtbLower.contains("qcom") ||
                dtbLower.contains("qualcomm") ||
                soc0FamilyLower.contains("snapdragon") ||
                soc0FamilyLower.contains("qualcomm") ||
                (!soc0MachineLower.startsWith("smdk") && !soc0MachineLower.startsWith("sm-") &&
                    QCOM_MACHINE_REGEX.containsMatchIn(soc0MachineLower)) ||
                hasQcomNodes
            )

        val (vendorKey, vendorDisplay) = when {
            isMtkHw -> "mtk" to "MediaTek"
            isQcomHw -> "qcom" to "Qualcomm"
            isExynosHw -> "exynos" to "Samsung Exynos"
            isTensorHw -> "tensor" to "Google Tensor"
            isUnisocHw -> "unisoc" to "Unisoc"
            isKirinHw -> "kirin" to "HiSilicon Kirin"
            else -> "generic" to ""
        }

        val propManuf = DeviceInfoShell.getProp("ro.soc.manufacturer")
        val propModel = DeviceInfoShell.getProp("ro.soc.model")
        val propPlat = DeviceInfoShell.getProp("ro.board.platform")
        val reported = listOf(propManuf, propModel, propPlat).filter { it.isNotBlank() }.distinct().joinToString(" · ")
            .ifBlank { Build.HARDWARE.orEmpty() }

        val pmLower = propManuf.lowercase(Locale.US)
        val ppLower = propPlat.lowercase(Locale.US)
        val pmodLower = propModel.lowercase(Locale.US)

        val spoofReasons = mutableListOf<String>()
        if (vendorKey != "generic") {
            val claimsQcom = pmLower.contains("qualcomm") || QCOM_PLAT_REGEX.containsMatchIn(ppLower) || QCOM_MODEL_REGEX.containsMatchIn(pmodLower)
            val claimsMtk = pmLower.contains("mediatek") || Regex("^mt\\d").containsMatchIn(ppLower) || Regex("^mt\\d").containsMatchIn(pmodLower)
            val claimsExynos = pmLower.contains("samsung") && (pmodLower.contains("exynos") || pmodLower.startsWith("s5e")) || ppLower.startsWith("exynos") || ppLower.startsWith("s5e")
            val claimsTensor = pmodLower.contains("tensor") || ppLower == "gs101" || ppLower == "gs201" || ppLower == "zuma" || ppLower == "zumapro"
            val claimsUnisoc = pmLower.contains("unisoc") || pmLower.contains("spreadtrum") || UNISOC_ID_REGEX.containsMatchIn(ppLower)
            val claimsKirin = pmLower.contains("hisilicon") || KIRIN_ID_REGEX.containsMatchIn(ppLower) || pmodLower.contains("kirin")

            if (vendorKey != "qcom" && claimsQcom) {
                if (pmLower.contains("qualcomm")) spoofReasons += "ro.soc.manufacturer=$propManuf (asli $vendorDisplay)"
                if (QCOM_PLAT_REGEX.containsMatchIn(ppLower)) spoofReasons += "ro.board.platform=$propPlat (asli $vendorDisplay)"
                if (QCOM_MODEL_REGEX.containsMatchIn(pmodLower)) spoofReasons += "ro.soc.model=$propModel (asli $vendorDisplay)"
            }
            if (vendorKey != "mtk" && claimsMtk) {
                if (pmLower.contains("mediatek")) spoofReasons += "ro.soc.manufacturer=$propManuf (asli $vendorDisplay)"
                if (Regex("^mt\\d").containsMatchIn(ppLower)) spoofReasons += "ro.board.platform=$propPlat (asli $vendorDisplay)"
                if (Regex("^mt\\d").containsMatchIn(pmodLower)) spoofReasons += "ro.soc.model=$propModel (asli $vendorDisplay)"
            }
            if (vendorKey != "exynos" && claimsExynos) spoofReasons += "prop Exynos terdeteksi (asli $vendorDisplay)"
            if (vendorKey != "tensor" && claimsTensor) spoofReasons += "prop Tensor terdeteksi (asli $vendorDisplay)"
            if (vendorKey != "unisoc" && claimsUnisoc) spoofReasons += "prop Unisoc terdeteksi (asli $vendorDisplay)"
            if (vendorKey != "kirin" && claimsKirin) spoofReasons += "prop Kirin terdeteksi (asli $vendorDisplay)"
        }

        val groundTruth = when {
            soc0Id.isNotBlank() && dtbToken.isNotBlank() -> "$dtbToken ($soc0Id)"
            dtbToken.isNotBlank() -> dtbToken
            soc0Machine.isNotBlank() -> if (soc0Id.isNotBlank()) "$soc0Machine (soc_id=$soc0Id)" else soc0Machine
            soc0Id.isNotBlank() -> "$soc0Family $soc0Id".trim()
            vendorDisplay.isNotBlank() -> "$vendorDisplay Kernel Hardware"
            else -> Build.HARDWARE.orEmpty().ifBlank { "—" }
        }
        val gtPath = when {
            dtbToken.isNotBlank() && soc0Id.isNotBlank() -> "/sys/firmware/devicetree/base/compatible + /sys/devices/soc0/soc_id"
            dtbToken.isNotBlank() -> "/sys/firmware/devicetree/base/compatible"
            soc0Machine.isNotBlank() || soc0Id.isNotBlank() -> "/sys/devices/soc0"
            else -> "Build.HARDWARE"
        }

        return HardwareSocTruth(
            vendorKey = vendorKey,
            vendorDisplay = vendorDisplay,
            dtbSocToken = dtbToken,
            soc0Machine = soc0Machine,
            soc0Family = soc0Family,
            soc0Id = soc0Id,
            groundTruth = groundTruth,
            groundTruthPath = gtPath,
            propManuf = propManuf,
            propModel = propModel,
            propPlat = propPlat,
            reported = reported,
            isSpoofed = spoofReasons.isNotEmpty(),
            spoofReasons = spoofReasons,
            hasVerifiedTruth = vendorKey != "generic",
            rootEnvBatchLines = batch["root_env"].orEmpty(),
            selinux = batch["selinux"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }
        )
    }

    fun loadIdentity(context: Context): IdentityInfo {
        val truth = detectHardwareSocTruth(includeRootAndSelinux = true)

        // If truly spoofed, scan active /data/adb/modules/*/system.prop (skip comments, disabled/removed, and HAL props)
        val suspectModules = if (truth.isSpoofed) {
            DeviceInfoShell.execLines(
                "for m in /data/adb/modules/*; do " +
                    "[ -d \"\$m\" ] || continue; " +
                    "[ -f \"\$m/disable\" ] || [ -f \"\$m/remove\" ] && continue; " +
                    "[ -f \"\$m/system.prop\" ] || continue; " +
                    "grep -vE '^[[:space:]]*#|^[[:space:]]*$' \"\$m/system.prop\" 2>/dev/null " +
                    "| grep -viE '^ro\\.hardware\\.(vulkan|egl|nfc|audio|gralloc|hwcomposer|sensors|camera)=' " +
                    "| grep -qiE '^(ro\\.soc\\.|ro\\.board\\.platform=|ro\\.hardware=)' " +
                    "&& echo \"\${m##*/}\"; " +
                    "done 2>/dev/null"
            ).joinToString(", ").ifBlank { "Tidak ditemukan di system.prop modul aktif (mungkin Zygisk/LSPosed hook)" }
        } else ""

        val firstApiRaw = DeviceInfoShell.getProp("ro.product.first_api_level")
        val firstApi = if (firstApiRaw.isNotBlank()) "API $firstApiRaw (${apiToAndroidVersion(firstApiRaw.toIntOrNull() ?: 0)})" else "—"

        val rootEnv = formatRootEnvFromLines(truth.rootEnvBatchLines, includeLynxDefaultLabel = false)
        val selinux = truth.selinux

        val marketingSoc = when {
            truth.isSpoofed -> "${truth.groundTruth} (Dikunci Anti-Spoof)"
            truth.propModel.isNotBlank() && truth.propManuf.isNotBlank() -> "${truth.propManuf} ${truth.propModel}"
            truth.soc0Family.isNotBlank() && truth.soc0Id.isNotBlank() -> "${truth.soc0Family} ${truth.soc0Id}"
            truth.dtbSocToken.isNotBlank() -> truth.dtbSocToken
            else -> truth.reported
        }

        val reportedStatus = when {
            truth.isSpoofed -> "${truth.reported} (TERDETEKSI PALSU)"
            truth.hasVerifiedTruth -> "${truth.reported} (Konsisten)"
            else -> "${truth.reported} (Belum terverifikasi)"
        }

        val kernelRelease = runCatching { Os.uname().release }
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
            socGroundTruth = truth.groundTruth,
            socGroundTruthPath = truth.groundTruthPath,
            socReportedProp = reportedStatus,
            isSpoofed = truth.isSpoofed,
            spoofReason = truth.spoofReasons.joinToString("; "),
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

    suspend fun loadSystem(context: Context): SystemDetailInfo {
        val pm = context.packageManager
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val buildDate = if (Build.TIME > 0) sdf.format(Date(Build.TIME)) else "—"
        val activeSlot = DeviceInfoShell.getProp("ro.boot.slot_suffix").ifBlank {
            if (DeviceInfoShell.getProp("ro.build.ab_update").equals("true", true)) "A/B (slot tidak diekspos)" else "Non-A/B"
        }
        val dynPart = if (DeviceInfoShell.getProp("ro.boot.dynamic_partitions").equals("true", true)) "Aktif (Dynamic)" else "Legacy"
        val trebleEnabled = DeviceInfoShell.getProp("ro.treble.enabled").equals("true", true)
        val vndkVer = DeviceInfoShell.getProp("ro.vndk.version")
        val trebleStr = when {
            trebleEnabled && vndkVer.isNotBlank() -> "Aktif · VNDK $vndkVer"
            trebleEnabled -> "Aktif"
            else -> "Tidak aktif"
        }
        val crypto = DeviceInfoShell.getProp("ro.crypto.state").ifBlank { "—" }
        val cryptoType = DeviceInfoShell.getProp("ro.crypto.type").ifBlank { "" }
        val encryption = if (cryptoType.isNotBlank()) "$crypto ($cryptoType)" else crypto

        val kernelFull = DeviceInfoShell.readFileDirectOrRoot("/proc/version")
            .ifBlank { System.getProperty("os.version").orEmpty() }
        val cmdline = DeviceInfoShell.readFileDirectOrRoot("/proc/cmdline")
        val selinux = DeviceInfoShell.execSingle("getenforce 2>/dev/null").ifBlank { "—" }
        val vbState = DeviceInfoShell.getProp("ro.boot.verifiedbootstate").ifBlank { "—" }
        val rootEnv = detectRootEnvironment()

        val busyboxPath = DeviceInfoShell.execSingle("command -v busybox 2>/dev/null || ls /data/adb/ksu/bin/busybox /data/adb/magisk/busybox /data/adb/ap/bin/busybox 2>/dev/null | head -n 1")
        val busyboxVer = if (busyboxPath.startsWith("/") && !busyboxPath.contains('\n')) {
            val qBb = "'" + busyboxPath.replace("'", "'\\''") + "'"
            val probe = DeviceInfoShell.execLines("if [ -x $qBb ]; then echo __EXEC__; $qBb 2>/dev/null | head -n 1; fi")
            when {
                probe.firstOrNull() != "__EXEC__" -> "Tidak terpasang"
                probe.getOrNull(1)?.isNotBlank() == true -> "${probe[1].trim()} ($busyboxPath)"
                else -> busyboxPath
            }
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

        // getprop (lossless shared snapshot via SystemProbeCache)
        val propLines = SystemProbeCache.readAllPropsLines {
            DeviceInfoShell.execLines("getprop 2>/dev/null")
        }
        val props = propLines.mapNotNull { line ->
            val m = Regex("^\\[([^\\]]+)\\]: \\[(.*)\\]$").find(line.trim()) ?: return@mapNotNull null
            val k = m.groupValues[1]
            val v = m.groupValues[2]
            val group = k.substringBefore('.', "sys").uppercase(Locale.US)
            DetailSheetItem(label = k, value = v, tag = group, mono = true)
        }.sortedBy { it.label }

        // Fast package count only (full APK inspection lives in AppInspectorProbe / Apps tab)
        val appsSummary = try {
            val pkgs = LynxAppCatalog.getCached().takeIf { it.isNotEmpty() }
                ?: LynxAppCatalog.getApps(context)
            val userCount = pkgs.count { !it.isSystem }
            val sysCount = pkgs.size - userCount
            "${pkgs.size} aplikasi ($userCount User · $sysCount System)"
        } catch (_: Throwable) {
            "—"
        }

        val realGsfId = runCatching {
            val uri = Uri.parse("content://com.google.android.gsf.gservices")
            context.contentResolver.query(uri, null, null, arrayOf("android_id"), null)?.use { c ->
                if (c.moveToFirst() && c.columnCount >= 2) {
                    val raw = c.getString(1)?.toLongOrNull()
                    if (raw != null) raw.toString(16).uppercase(Locale.US) else c.getString(1)
                } else null
            }
        }.getOrNull().orEmpty().ifBlank { "—" }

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
            gsfId = realGsfId,
            systemFeatures = features,
            systemProperties = props,
            installedAppsSummary = appsSummary,
            installedAppsList = emptyList(),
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
        var cpuArchRaw = ""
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
                "cpu architecture" -> if (cpuArchRaw.isBlank()) cpuArchRaw = v
                "features" -> if (featuresLine.isBlank()) featuresLine = v
            }
        }
        if (currentCpu >= 0 && curPart.isNotEmpty()) coreParts[currentCpu] = curImpl to curPart

        val isaList = featuresLine.split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
        val presentRaw = DeviceInfoShell.readFileDirectOrRoot("/sys/devices/system/cpu/present")
        val totalCores = parseCpuRangeCount(presentRaw).takeIf { it > 0 }
            ?: Runtime.getRuntime().availableProcessors()
        val clkTck = runCatching { Os.sysconf(OsConstants._SC_CLK_TCK) }.getOrDefault(100L).takeIf { it > 0L } ?: 100L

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
            val cpuIds = affected.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.sorted()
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
                val secs = ticks / clkTck
                val pct = if (totalTicks > 0L) String.format(Locale.US, "%.1f%%", (ticks * 100.0) / totalTicks) else "—"
                CpuOppStep(
                    freqMhz = mhz,
                    voltageMv = mvStr,
                    timeInStateFormatted = DeviceInfoShell.formatDurationSeconds(secs),
                    percent = pct
                )
            }

            val implPart = coreParts[firstCpu]
            val archName = if (implPart != null) {
                decodeCpuPart(implPart.first, implPart.second)
            } else {
                when (cpuArchRaw) {
                    "9" -> "ARMv9 Core"
                    "8" -> "ARMv8 Core"
                    "7" -> "ARMv7 Core"
                    else -> "—"
                }
            }
            val coreCount = cpuIds.size.coerceAtLeast(1)
            val roleLabel = when {
                policyDirs.size == 1 -> "Cluster 0"
                idx == 0 -> "Cluster 0 · Little"
                idx == policyDirs.lastIndex && policyDirs.size >= 3 -> "Cluster $idx · Prime"
                policyDirs.size == 4 && idx == 1 -> "Cluster 1 · Mid-Little"
                policyDirs.size == 4 && idx == 2 -> "Cluster 2 · Mid-Big"
                else -> "Cluster $idx · Big"
            }
            val cpuRange = if (cpuIds.isNotEmpty()) "CPU ${formatCpuIdRanges(cpuIds)}" else "CPU $firstCpu"
            val cacheSummary = readCpuCacheSummary(firstCpu)

            CpuClusterDetail(
                policyId = policyId,
                name = "$roleLabel ($cpuRange)",
                coreArchitecture = if (archName == "—") "$coreCount core" else "${coreCount}× $archName",
                affectedCpus = affected,
                governor = gov,
                minMhz = steps.minOfOrNull { it.freqMhz } ?: 0,
                maxMhz = steps.maxOfOrNull { it.freqMhz } ?: 0,
                voltageSource = voltSrc,
                cacheSummary = cacheSummary,
                steps = steps
            )
        }

        // GPU OPP & Voltages (MTK gpufreq/gpufreqv2, QCOM KGSL, Exynos, Generic devfreq)
        val (gpuPlatform, gpuNode, gpuOpps) = parseGpuOppSteps()

        // OpenGL & Vulkan
        val openGl = GpuGraphicsProbe.probeOpenGl()
        val vulkan = GpuGraphicsProbe.probeVulkan(context)

        // PMIC & Regulators
        val regulators = readRegulators()
        val pmicSummary = detectPmicSummary()

        // Respect anti-spoof ground truth here just like loadIdentity()
        val truth = detectHardwareSocTruth(includeRootAndSelinux = false)
        val socName = when {
            truth.isSpoofed -> "${truth.groundTruth} (Dikunci Anti-Spoof)"
            truth.propModel.isNotBlank() -> truth.propModel
            else -> truth.groundTruth
        }
        val socVendor = when {
            truth.isSpoofed -> truth.vendorDisplay.ifBlank { "—" }
            truth.vendorDisplay.isNotBlank() -> truth.vendorDisplay
            truth.propManuf.isNotBlank() -> truth.propManuf
            else -> "—"
        }

        val socExtras = DeepForensicsProbe.probeSocExtras(cpuinfo)
        return SocGpuDetailInfo(
            socName = socName,
            socVendor = socVendor,
            boardPlatform = truth.propPlat.ifBlank { Build.BOARD.orEmpty().ifBlank { "—" } },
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
        val memByteMap = linkedMapOf<String, Long>()
        val memRows = ArrayList<DetailSheetItem>(memLines.size)
        for (line in memLines) {
            val parts = line.split(":", limit = 2)
            if (parts.size != 2) continue
            val key = parts[0].trim()
            val rest = parts[1].trim()
            val tokens = rest.split(Regex("\\s+"))
            val num = tokens.firstOrNull()?.toLongOrNull() ?: continue
            val unit = tokens.getOrNull(1).orEmpty()
            if (unit.equals("kB", ignoreCase = true)) {
                val bytes = num * 1024L
                memByteMap[key] = bytes
                memRows += DetailSheetItem(label = key, value = DeviceInfoShell.formatBytes(bytes), mono = true)
            } else {
                val display = if (unit.isNotBlank()) "$num $unit" else num.toString()
                memRows += DetailSheetItem(label = key, value = display, mono = true)
            }
        }

        val totalRam = memByteMap["MemTotal"] ?: mi.totalMem
        val availRam = memByteMap["MemAvailable"] ?: mi.availMem
        val totalRamStr = DeviceInfoShell.formatBytes(totalRam)
        val availRamStr = DeviceInfoShell.formatBytes(availRam)

        // Single batched root read for DRAM, ZRAM, UFS/NVMe/eMMC, Queue, Health, & SCSI
        val mb = DeviceInfoShell.execBatch(
            mapOf(
                "dram" to "for p in /proc/AllHWList/draminfo /proc/ddr_info /proc/devinfo/ddr_type /proc/device-tree/memory/ddr_device_type /proc/device-tree/dram/dram_type; do [ -r \"\$p\" ] || continue; if command -v od >/dev/null 2>&1; then hex=\$(od -An -tx1 -N 128 \"\$p\" 2>/dev/null | tr -d ' \\n'); [ -n \"\$hex\" ] && echo \"\$p|HEX:\$hex\" && break; else v=\$(head -c 256 \"\$p\" 2>/dev/null | tr '\\000\\012' '  ' | tr -cd '[:print:]'); [ -n \"\$v\" ] && echo \"\$p|\$v\" && break; fi; done",
                "zram_disk" to "cat /sys/block/zram0/disksize 2>/dev/null",
                "zram_algo" to "cat /sys/block/zram0/comp_algorithm 2>/dev/null",
                "zram_mm" to "cat /sys/block/zram0/mm_stat 2>/dev/null",
                "swappiness" to "cat /proc/sys/vm/swappiness 2>/dev/null",
                "sda_link" to "readlink /sys/block/sda 2>/dev/null",
                "sda_vendor" to "cat /sys/block/sda/device/vendor 2>/dev/null",
                "sda_model" to "cat /sys/block/sda/device/model 2>/dev/null",
                "nvme_exists" to "[ -e /sys/block/nvme0n1 ] && echo 1",
                "nvme_model" to "cat /sys/block/nvme0n1/device/model 2>/dev/null",
                "nvme_sched" to "cat /sys/block/nvme0n1/queue/scheduler 2>/dev/null",
                "nvme_ra" to "cat /sys/block/nvme0n1/queue/read_ahead_kb 2>/dev/null",
                "vda_exists" to "[ -e /sys/block/vda ] && echo 1",
                "vda_sched" to "cat /sys/block/vda/queue/scheduler 2>/dev/null",
                "vda_ra" to "cat /sys/block/vda/queue/read_ahead_kb 2>/dev/null",
                "mmc_name" to "cat /sys/block/mmcblk0/device/name 2>/dev/null",
                "mmc_manfid" to "cat /sys/block/mmcblk0/device/manfid 2>/dev/null",
                "boot_type" to "cat /proc/bootdevice/type 2>/dev/null",
                "sda_sched" to "cat /sys/block/sda/queue/scheduler 2>/dev/null",
                "sda_ra" to "cat /sys/block/sda/queue/read_ahead_kb 2>/dev/null",
                "mmc_sched" to "cat /sys/block/mmcblk0/queue/scheduler 2>/dev/null",
                "mmc_ra" to "cat /sys/block/mmcblk0/queue/read_ahead_kb 2>/dev/null",
                "mmc_life" to "cat /sys/block/mmcblk0/device/life_time 2>/dev/null",
                "mmc_eol" to "cat /sys/block/mmcblk0/device/pre_eol_info 2>/dev/null",
                "ufs_la" to "cat /sys/devices/platform/*/health_descriptor/life_time_estimation_a /sys/devices/platform/soc/*.ufshc/health_descriptor/life_time_estimation_a /sys/bus/platform/devices/*/health_descriptor/life_time_estimation_a 2>/dev/null | head -n 1",
                "ufs_lb" to "cat /sys/devices/platform/*/health_descriptor/life_time_estimation_b /sys/devices/platform/soc/*.ufshc/health_descriptor/life_time_estimation_b /sys/bus/platform/devices/*/health_descriptor/life_time_estimation_b 2>/dev/null | head -n 1",
                "ufs_eol" to "cat /sys/devices/platform/*/health_descriptor/eol_info /sys/devices/platform/soc/*.ufshc/health_descriptor/eol_info /sys/bus/platform/devices/*/health_descriptor/eol_info 2>/dev/null | head -n 1",
                "scsi" to "cat /proc/scsi/scsi 2>/dev/null"
            )
        )
        val dramHit = mb["dram"]?.firstOrNull().orEmpty()
        val dramSep = dramHit.indexOf('|')
        val dramNode = if (dramSep > 0) dramHit.substring(0, dramSep) else "—"
        val dramInfo = if (dramSep > 0) {
            decodeDramInfoPayload(dramHit.substring(dramSep + 1).trim())
        } else "Tidak diekspos kernel"

        // ZRAM
        val zramDisk = mb["zram_disk"]?.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
        val zramAlgoRaw = mb["zram_algo"]?.firstOrNull().orEmpty().trim()
        val zramAlgo = Regex("\\[([^\\]]+)\\]").find(zramAlgoRaw)?.groupValues?.get(1) ?: zramAlgoRaw.ifBlank { "—" }
        val mmStat = mb["zram_mm"]?.firstOrNull().orEmpty().trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        val zramRatio = if (mmStat.size >= 3 && mmStat[1] > 0L) {
            val ratio = mmStat[0].toDouble() / mmStat[1].toDouble()
            val memTotalNote = if (mmStat[2] > 0L) " · RAM ${DeviceInfoShell.formatBytes(mmStat[2])}" else ""
            String.format(
                Locale.US,
                "%.2f× (%s → %s%s)",
                ratio,
                DeviceInfoShell.formatBytes(mmStat[0]),
                DeviceInfoShell.formatBytes(mmStat[1]),
                memTotalNote
            )
        } else "—"
        val swappiness = mb["swappiness"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }

        // Internal Storage
        val totalSt = SystemProbeCache.readDataStorageTotalBytes().coerceAtLeast(0L)
        val freeSt = SystemProbeCache.readDataStorageFreeBytes().coerceAtLeast(0L)
        val usedSt = (totalSt - freeSt).coerceAtLeast(0L)

        // Flash UFS / NVMe / VirtIO / eMMC Hardware (reject USB/xHCI-backed sda!)
        val sdaLink = mb["sda_link"]?.firstOrNull().orEmpty().trim().lowercase(Locale.US)
        val sdaIsUsb = sdaLink.contains("usb") || sdaLink.contains("xhci") || sdaLink.contains("ehci")
        val sdaVendor = if (!sdaIsUsb) mb["sda_vendor"]?.firstOrNull().orEmpty().trim() else ""
        val sdaModel = if (!sdaIsUsb) mb["sda_model"]?.firstOrNull().orEmpty().trim() else ""
        val isNvme = mb["nvme_exists"]?.firstOrNull()?.trim() == "1"
        val nvmeModel = mb["nvme_model"]?.firstOrNull().orEmpty().trim()
        val isVirtio = mb["vda_exists"]?.firstOrNull()?.trim() == "1"
        val mmcName = mb["mmc_name"]?.firstOrNull().orEmpty().trim()
        val mmcManfid = mb["mmc_manfid"]?.firstOrNull().orEmpty().trim()
        val bootDevType = mb["boot_type"]?.firstOrNull().orEmpty().trim()

        val isUfs = !sdaIsUsb && (
            sdaLink.contains("ufshc") ||
                (bootDevType == "1" && sdaModel.isNotBlank()) ||
                (sdaModel.isNotBlank() && sdaLink.isNotBlank())
            )
        val flashInterface = when {
            isUfs -> "UFS"
            isNvme -> "NVMe"
            isVirtio -> "VirtIO"
            mmcName.isNotBlank() || bootDevType == "0" -> "eMMC"
            else -> "Flash Internal"
        }
        val flashVendorModel = when {
            isUfs && sdaModel.isNotBlank() -> listOf(sdaVendor, sdaModel).filter { it.isNotBlank() }.joinToString(" ")
            isNvme && nvmeModel.isNotBlank() -> nvmeModel
            mmcName.isNotBlank() -> "$mmcName (manfid=$mmcManfid)"
            else -> "Tidak diekspos kernel"
        }

        val schedRaw = when {
            isUfs -> mb["sda_sched"]
            isNvme -> mb["nvme_sched"]
            isVirtio -> mb["vda_sched"]
            else -> mb["mmc_sched"]
        }?.firstOrNull().orEmpty().trim()
        val ioSched = Regex("\\[([^\\]]+)\\]").find(schedRaw)?.groupValues?.get(1) ?: schedRaw.ifBlank { "—" }
        val readAhead = when {
            isUfs -> mb["sda_ra"]
            isNvme -> mb["nvme_ra"]
            isVirtio -> mb["vda_ra"]
            else -> mb["mmc_ra"]
        }?.firstOrNull().orEmpty().trim()
            .let { if (it.isNotBlank()) "$it KiB" else "—" }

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

    private fun buildRootEnvShellCmd(includeLynxVersion: Boolean): String = buildString {
        append("if [ -d /data/adb/ksu ]; then echo KSU; ")
        append("elif [ -d /data/adb/ap ]; then echo AP; ")
        append("elif [ -d /data/adb/magisk ]; then mv=\$(magisk -v 2>/dev/null); echo \"MAGISK|\$mv\"; ")
        append("else echo NONE; fi; ")
        append("mods=''; for m in /data/adb/modules/*; do ")
        append("[ -d \"\$m\" ] || continue; ")
        append("[ -f \"\$m/disable\" ] || [ -f \"\$m/remove\" ] && continue; ")
        append("mods=\"\$mods \${m##*/}\"; done 2>/dev/null; echo \"\$mods\"")
        if (includeLynxVersion) {
            append("; if [ -f /data/adb/modules/Lynx/module.prop ] && [ ! -f /data/adb/modules/Lynx/disable ] && [ ! -f /data/adb/modules/Lynx/remove ]; then ")
            append("grep '^version=' /data/adb/modules/Lynx/module.prop 2>/dev/null | cut -d= -f2; fi")
        }
    }

    private fun formatRootEnvFromLines(lines: List<String>, includeLynxDefaultLabel: Boolean): String {
        val mgrRaw = lines.firstOrNull()?.trim().orEmpty()
        val mgrParts = mgrRaw.split("|", limit = 2)
        val rootMgr = when (mgrParts[0]) {
            "KSU" -> "KernelSU"
            "AP" -> "APatch"
            "MAGISK" -> {
                val mv = mgrParts.getOrNull(1).orEmpty().trim()
                if (mv.isNotBlank()) "Magisk ($mv)" else "Magisk"
            }
            else -> if (includeLynxDefaultLabel) "Non-Root / Standalone" else "Non-Root / Tersembunyi"
        }
        val modsStr = lines.getOrNull(1).orEmpty().lowercase(Locale.US)
        val lynxVer = lines.getOrNull(2)?.trim().orEmpty()
        return buildList {
            add(rootMgr)
            if (modsStr.contains("susfs")) add("SuSFS")
            if (modsStr.contains("zygisk")) add("Zygisk")
            if (lynxVer.isNotBlank()) add("Lynx $lynxVer")
        }.joinToString(" · ")
    }

    private fun detectRootEnvironment(): String {
        val lines = DeviceInfoShell.execLines(buildRootEnvShellCmd(includeLynxVersion = true))
        return formatRootEnvFromLines(lines, includeLynxDefaultLabel = true)
    }

    private fun formatMtkVoltageMv(raw: Double): Double = when {
        raw > 200_000.0 -> raw / 1000.0
        raw > 10_000.0 -> raw / 100.0
        else -> raw
    }

    private fun decodeDramInfoPayload(payload: String): String {
        if (payload.isBlank()) return "Tidak diekspos kernel"
        if (!payload.startsWith("HEX:")) return payload.ifBlank { "Tidak diekspos kernel" }
        val hex = payload.removePrefix("HEX:").trim()
        if (hex.length < 2 || hex.length % 2 != 0) return "Tidak diekspos kernel"
        val bytes = ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        val trimmedEnd = bytes.indexOfLast { it.toInt() != 0 && it.toInt() != 10 && it.toInt() != 13 } + 1
        if (trimmedEnd <= 0) return "Tidak diekspos kernel"
        val slice = bytes.copyOf(trimmedEnd)
        val allPrintable = slice.all { b ->
            val v = b.toInt() and 0xFF
            v in 0x20..0x7E || v == 0x09 || v == 0x0A || v == 0x0D
        }
        if (allPrintable) {
            return String(slice, Charsets.UTF_8).replace('\n', ' ').replace('\r', ' ').trim()
                .ifBlank { "Tidak diekspos kernel" }
        }
        return when (bytes.size) {
            4 -> {
                val u32 = ((bytes[0].toLong() and 0xFF) shl 24) or
                    ((bytes[1].toLong() and 0xFF) shl 16) or
                    ((bytes[2].toLong() and 0xFF) shl 8) or
                    (bytes[3].toLong() and 0xFF)
                if (u32 == 0L) "Tidak diekspos kernel"
                else String.format(Locale.US, "DTB Code 0x%08X (%d)", u32, u32)
            }
            8 -> {
                val u64 = bytes.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
                if (u64 == 0L) "Tidak diekspos kernel"
                else String.format(Locale.US, "DTB Code 0x%016X", u64)
            }
            else -> "Tidak diekspos kernel (biner DTB ${bytes.size} B)"
        }
    }

    private fun parseCpuRangeCount(raw: String): Int {
        val clean = raw.trim()
        if (clean.isEmpty()) return 0
        var count = 0
        for (part in clean.split(',')) {
            val seg = part.trim()
            if (seg.contains('-')) {
                val bounds = seg.split('-', limit = 2)
                val a = bounds[0].trim().toIntOrNull()
                val b = bounds[1].trim().toIntOrNull()
                if (a != null && b != null && b >= a) count += (b - a + 1)
            } else if (seg.toIntOrNull() != null) {
                count++
            }
        }
        return count
    }

    private fun formatCpuIdRanges(sortedIds: List<Int>): String {
        if (sortedIds.isEmpty()) return "—"
        val ranges = mutableListOf<String>()
        var start = sortedIds[0]
        var prev = sortedIds[0]
        for (i in 1 until sortedIds.size) {
            val cur = sortedIds[i]
            if (cur == prev + 1) {
                prev = cur
            } else {
                ranges += if (start == prev) "$start" else "$start–$prev"
                start = cur
                prev = cur
            }
        }
        ranges += if (start == prev) "$start" else "$start–$prev"
        return ranges.joinToString(", ")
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
                    val mv = formatMtkVoltageMv(voltRaw)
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
            val mv = formatMtkVoltageMv(voltRaw)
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
            "for d in /sys/kernel/debug/opp/cpu$firstCpu/opp:*; do " +
                "[ -f \"\$d/rate_hz\" ] || continue; " +
                "read -r r < \"\$d/rate_hz\" 2>/dev/null; " +
                "u=''; " +
                "[ -r \"\$d/supply-0/u_volt_target\" ] && read -r u < \"\$d/supply-0/u_volt_target\" 2>/dev/null; " +
                "[ -z \"\$u\" ] && [ -r \"\$d/u_volt\" ] && read -r u < \"\$d/u_volt\" 2>/dev/null; " +
                "[ -n \"\$r\" ] && [ -n \"\$u\" ] && echo \"\$r \$u\"; " +
                "done 2>/dev/null"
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
        // 1. MediaTek gpufreq_opp_dump (v1 '=' or v2 ':' format, without redundant existence probe)
        val mtkCandidates = listOf("/proc/gpufreq/gpufreq_opp_dump", "/proc/gpufreqv2/gpufreq_opp_dump")
        for (node in mtkCandidates) {
            val mtkDump = DeviceInfoShell.readLinesDirectOrRoot(node)
            if (mtkDump.isEmpty()) continue
            val steps = mtkDump.mapNotNull { line ->
                val idx = Regex("\\[(\\d+)\\]").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val freq = Regex("freq\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
                val vgpu = Regex("(?:vgpu|volt)\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.toDoubleOrNull()
                val vsram = Regex("vsram\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.toDoubleOrNull()
                val power = Regex("(?:gpu_power|power)\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)
                val freqMhz = if (freq > 10_000_000L) (freq / 1_000_000L).toInt() else (freq / 1000L).toInt()
                val mvStr = vgpu?.let {
                    String.format(Locale.US, "%.2f mV", formatMtkVoltageMv(it))
                } ?: "—"
                val extra = buildList {
                    vsram?.let {
                        add(String.format(Locale.US, "VSRAM %.2f mV", formatMtkVoltageMv(it)))
                    }
                    if (!power.isNullOrBlank()) add("$power mW")
                }.joinToString(" · ")
                GpuOppStep(oppIndex = idx, freqMhz = freqMhz, voltageMv = mvStr, extraInfo = extra)
            }
            if (steps.isNotEmpty()) return Triple("MediaTek Mali / GED", node, steps)
        }

        // 2. Qualcomm Adreno KGSL
        val kgslNode = "/sys/class/kgsl/kgsl-3d0/gpu_available_frequencies"
        val kgslFreqs = DeviceInfoShell.readFileDirectOrRoot(kgslNode)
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
            return Triple("Qualcomm Adreno KGSL", kgslNode, steps)
        }

        // 3. Samsung Exynos GPU freq table
        val exynosNode = "/sys/kernel/gpu/gpu_freq_table"
        val exynosFreqs = DeviceInfoShell.readFileDirectOrRoot(exynosNode)
            .split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.sortedDescending()
        if (exynosFreqs.isNotEmpty()) {
            val steps = exynosFreqs.mapIndexed { i, raw ->
                val mhz = if (raw > 10_000_000L) (raw / 1_000_000L).toInt() else (raw / 1000L).toInt()
                GpuOppStep(
                    oppIndex = i,
                    freqMhz = mhz,
                    voltageMv = "—",
                    extraInfo = "Exynos GPU"
                )
            }
            return Triple("Samsung Exynos GPU", exynosNode, steps)
        }

        // 4. Generic / Mali / Tensor / Unisoc Devfreq
        val devfreqHit = DeviceInfoShell.execSingle(
            "for p in /sys/class/devfreq/*gpu*/available_frequencies /sys/class/devfreq/*mali*/available_frequencies /sys/class/misc/mali0/device/devfreq/*/available_frequencies; do " +
                "[ -r \"\$p\" ] || continue; " +
                "read -r v < \"\$p\" 2>/dev/null; " +
                "[ -n \"\$v\" ] && echo \"\$p|\$v\" && break; " +
                "done 2>/dev/null"
        )
        val sep = devfreqHit.indexOf('|')
        if (sep > 0) {
            val dfNode = devfreqHit.substring(0, sep).trim()
            val freqs = devfreqHit.substring(sep + 1).trim()
                .split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.sortedDescending()
            if (freqs.isNotEmpty()) {
                val steps = freqs.mapIndexed { i, raw ->
                    val mhz = if (raw > 10_000_000L) (raw / 1_000_000L).toInt() else (raw / 1000L).toInt()
                    GpuOppStep(
                        oppIndex = i,
                        freqMhz = mhz,
                        voltageMv = "—",
                        extraInfo = "Devfreq GPU"
                    )
                }
                return Triple("Devfreq / Mali GPU", dfNode, steps)
            }
        }

        return Triple("Generic GPU", "—", emptyList())
    }

    private fun readCpuCacheSummary(cpuId: Int): String {
        val lines = DeviceInfoShell.execLines(
            "for d in /sys/devices/system/cpu/cpu$cpuId/cache/index*; do " +
                "[ -f \"\$d/level\" ] || continue; " +
                "read -r lv < \"\$d/level\" 2>/dev/null; " +
                "tp=''; sz=''; " +
                "[ -r \"\$d/type\" ] && read -r tp < \"\$d/type\" 2>/dev/null; " +
                "[ -r \"\$d/size\" ] && read -r sz < \"\$d/size\" 2>/dev/null; " +
                "echo \"L\$lv \$tp \$sz\"; " +
                "done 2>/dev/null"
        )
        return lines.filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Tidak diekspos kernel" }
    }

    private fun readRegulators(): List<DetailSheetItem> {
        val lines = DeviceInfoShell.execLines(
            "for d in /sys/class/regulator/regulator.*; do " +
                "[ -f \"\$d/name\" ] || continue; " +
                "read -r n < \"\$d/name\" 2>/dev/null; " +
                "st=''; uv=''; " +
                "[ -r \"\$d/state\" ] && read -r st < \"\$d/state\" 2>/dev/null; " +
                "[ -r \"\$d/microvolts\" ] && read -r uv < \"\$d/microvolts\" 2>/dev/null; " +
                "echo \"\$n|\$st|\$uv\"; " +
                "done 2>/dev/null | head -n 200"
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
                "plat" to "ls /sys/bus/platform/devices /sys/bus/spmi/devices 2>/dev/null | grep -iE 'mt63[0-9]|pm[678][0-9]|pmk[0-9]|pmi[0-9]|pmr[0-9]|s2mps[0-9]|sc27[0-9]' | head -n 60",
                "i2c" to "for d in /sys/bus/i2c/devices/*; do [ -f \"\$d/name\" ] || continue; read -r n < \"\$d/name\" 2>/dev/null; drv=\$(readlink \"\$d/driver\" 2>/dev/null); echo \"\$n|\${drv##*/}\"; done 2>/dev/null"
            )
        )
        val chargerExcludeRegex = Regex("rt94|rt97|bq25|sc85|ln80|nu21|hl71|sgm41|smb|tcpc|fusb")
        val pmicExtractRegex = Regex("(mt63\\d{2}[a-z]*|pm(?:k|i|r)?[678]\\d{3}[a-z]?|s2mps\\d+[a-z]?|sc27\\d+[a-z]?)", RegexOption.IGNORE_CASE)

        val mainPmics = batch["plat"].orEmpty().mapNotNull { dev ->
            val lower = dev.lowercase(Locale.US)
            if (chargerExcludeRegex.containsMatchIn(lower)) return@mapNotNull null
            val isLikelyPmic = lower.contains("pmic") || lower.contains("regulator") ||
                lower.contains("snd") || lower.contains("flashlights_mt6370") ||
                Regex("^(?:pm(?:k|i|r)?[678]\\d{3}|s2mps\\d+|sc27\\d+)").containsMatchIn(lower) ||
                lower.contains("pm6") || lower.contains("pm7") || lower.contains("pm8") ||
                lower.contains("pmr") || lower.contains("s2mps") || lower.contains("sc27")
            if (!isLikelyPmic) return@mapNotNull null
            pmicExtractRegex.find(dev)?.value?.uppercase(Locale.US)
        }.distinct()
        val i2cPmics = batch["i2c"].orEmpty().mapNotNull { line ->
            val p = line.split("|")
            val n = p.getOrNull(0).orEmpty().trim()
            val d = p.getOrNull(1).orEmpty().trim()
            val chosen = if (d.isNotBlank() && !d.equals(n, true)) "$d ($n)" else n
            val l = chosen.lowercase(Locale.US)
            if (chargerExcludeRegex.containsMatchIn(l)) return@mapNotNull null
            if (l.contains("pmic") || l.contains("pmu") || l.contains("rt51") ||
                l.contains("mt63") || l.contains("s2mps") || l.contains("sc27") ||
                Regex("pm(?:k|i|r)?[678]\\d{3}").containsMatchIn(l)
            ) {
                chosen
            } else null
        }.distinct()
        val combined = (mainPmics + i2cPmics).distinct()
        return combined.joinToString(" · ").ifBlank { "—" }
    }

    private fun decodeLifeBucket(hex: String): String {
        val v = hex.trim().removePrefix("0x").removePrefix("0X").toIntOrNull(16) ?: return "Tidak diekspos"
        return when (v) {
            0x00 -> "0x00 (Tidak didefinisikan)"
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
            0x00 -> "0x00 (Tidak didefinisikan)"
            0x01 -> "0x01 (Normal)"
            0x02 -> "0x02 (Warning — 80% reserved blocks)"
            0x03 -> "0x03 (Urgent / Critical)"
            else -> "0x${v.toString(16).uppercase(Locale.US)}"
        }
    }

    private fun detectExternalSdCard(): String {
        val sdLines = DeviceInfoShell.execLines(
            "for d in /sys/block/mmcblk*; do " +
                "[ -d \"\$d/device\" ] || continue; " +
                "lnk=\$(readlink \"\$d\" 2>/dev/null); " +
                "case \"\$lnk\" in *usb*|*xhci*|*ehci*) continue ;; esac; " +
                "tp=''; [ -r \"\$d/device/type\" ] && read -r tp < \"\$d/device/type\" 2>/dev/null; " +
                "[ \"\$tp\" = 'SD' ] || continue; " +
                "nm=''; mf=''; oe=''; dt=''; sz=''; " +
                "[ -r \"\$d/device/name\" ] && read -r nm < \"\$d/device/name\" 2>/dev/null; " +
                "[ -r \"\$d/device/manfid\" ] && read -r mf < \"\$d/device/manfid\" 2>/dev/null; " +
                "[ -r \"\$d/device/oemid\" ] && read -r oe < \"\$d/device/oemid\" 2>/dev/null; " +
                "[ -r \"\$d/device/date\" ] && read -r dt < \"\$d/device/date\" 2>/dev/null; " +
                "[ -r \"\$d/size\" ] && read -r sz < \"\$d/size\" 2>/dev/null; " +
                "echo \"\${d##*/}|\$nm|\$mf|\$oe|\$dt|\$sz\"; " +
                "done 2>/dev/null"
        )
        val hwInfo = sdLines.firstOrNull()?.split("|")?.takeIf { it.size >= 6 }?.let { p ->
            val blk = p[0].trim()
            val name = p[1].trim()
            val manfid = p[2].trim().lowercase(Locale.US)
            val date = p[4].trim()
            val sectors = p[5].trim().toLongOrNull() ?: 0L
            val capStr = if (sectors > 0L) DeviceInfoShell.formatBytes(sectors * 512L) else ""
            val vendor = when (manfid.removePrefix("0x").trimStart('0')) {
                "1" -> "Panasonic"
                "2" -> "Toshiba/Kioxia"
                "3" -> "SanDisk"
                "13" -> "Micron"
                "1b" -> "Samsung"
                "1d" -> "ADATA"
                "27" -> "Phison/Kingston"
                "28" -> "Lexar"
                "41" -> "Kingston"
                "74" -> "Transcend"
                "82" -> "Sony"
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

        // Only match mounts backed by verified SD mmcblk block devices (exclude USB OTG!)
        val sdBlkName = sdLines.firstOrNull()?.substringBefore('|')?.trim().orEmpty()
        val mounts = DeviceInfoShell.readLinesDirectOrRoot("/proc/mounts")
        val sdMount = mounts.firstOrNull { line ->
            val parts = line.split(Regex("\\s+"))
            val src = parts.getOrNull(0).orEmpty()
            val mp = parts.getOrNull(1).orEmpty()
            val isExternalMp = mp.startsWith("/mnt/media_rw/") || (mp.startsWith("/storage/") && !mp.contains("emulated") && !mp.contains("self"))
            if (!isExternalMp) return@firstOrNull false
            if (sdBlkName.isNotBlank()) {
                src.contains(sdBlkName) || src.contains("vold/public:179")
            } else {
                // Without verified SD sysfs node, only accept mmcblk* / public:179,* (skip public:8,* USB!)
                src.contains("mmcblk") || src.contains("public:179")
            }
        }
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
            "0x41:0xd04" -> "ARM Cortex-A35"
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
            "0x41:0xd85" -> "ARM Cortex-X925"
            "0x41:0xd87" -> "ARM Cortex-A725"
            "0x51:0x001" -> "Qualcomm Oryon"
            "0x51:0x800" -> "Qualcomm Kryo 260/280 Gold"
            "0x51:0x801" -> "Qualcomm Kryo 260/280 Silver"
            "0x51:0x802" -> "Qualcomm Kryo 385 Gold"
            "0x51:0x803" -> "Qualcomm Kryo 385 Silver"
            "0x51:0x804" -> "Qualcomm Kryo 4xx Gold"
            "0x51:0x805" -> "Qualcomm Kryo 4xx Silver"
            else -> "ARM ($impl / $part)"
        }
    }

    private fun apiToAndroidVersion(api: Int): String = when (api) {
        37 -> "Android 17"
        36 -> "Android 16"
        35 -> "Android 15"
        34 -> "Android 14"
        33 -> "Android 13"
        32 -> "Android 12L"
        31 -> "Android 12"
        30 -> "Android 11"
        29 -> "Android 10"
        28 -> "Android 9"
        27 -> "Android 8.1"
        26 -> "Android 8.0"
        else -> "Android SDK $api"
    }
}
