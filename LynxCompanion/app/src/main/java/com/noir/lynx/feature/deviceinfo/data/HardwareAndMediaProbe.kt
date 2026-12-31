package com.noir.lynx.feature.deviceinfo.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.usb.UsbManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaDrm
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.view.WindowManager
import com.noir.lynx.core.cache.SystemProbeCache
import com.noir.lynx.feature.deviceinfo.model.*
import com.noir.lynx.feature.thermal.model.ThermalZoneClassifier
import java.net.Inet4Address
import java.net.Inet6Address
import java.util.Locale
import java.util.UUID
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object HardwareAndMediaProbe {

    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)
    private val CLEARKEY_UUID = UUID(-0x1d8e62a7567a4c37L, 0x781ab030af78d30eL)

    fun loadPartitionsMounts(): PartitionsMountsInfo {
        // Resolve /dev/block/by-name/* and /dev/block/mapper/* -> real block device mapping
        val linkLines = DeviceInfoShell.execLines(
            "echo __BYNAME__; ls -l /dev/block/by-name /dev/block/platform/bootdevice/by-name /dev/block/bootdevice/by-name 2>/dev/null; " +
                "echo __MAPPER__; ls -l /dev/block/mapper 2>/dev/null"
        )
        val devToByName = mutableMapOf<String, String>()
        val devToFriendlyPath = mutableMapOf<String, String>()
        var inMapper = false
        for (line in linkLines) {
            if (line == "__BYNAME__") { inMapper = false; continue }
            if (line == "__MAPPER__") { inMapper = true; continue }
            if (!line.contains("->")) continue
            val right = line.substringAfter("->").trim().substringAfterLast('/')
            val left = line.substringBefore("->").trim().substringAfterLast(' ')
            if (right.isNotBlank() && left.isNotBlank() && !devToByName.containsKey(right)) {
                devToByName[right] = left
                devToFriendlyPath[right] = if (inMapper) "/dev/block/mapper/$left" else "/dev/block/by-name/$left"
            }
        }

        val partLines = DeviceInfoShell.readLinesDirectOrRoot("/proc/partitions")
        val partitions = partLines.drop(2).mapNotNull { line ->
            val seg = line.trim().split(Regex("\\s+"))
            if (seg.size < 4) return@mapNotNull null
            val blocksKb = seg[2].toLongOrNull() ?: return@mapNotNull null
            val dev = seg[3]
            if (dev.startsWith("ram") || dev.startsWith("loop")) return@mapNotNull null
            val friendlyName = devToByName[dev] ?: dev
            PartitionEntry(
                name = friendlyName,
                blockDevice = "/dev/block/$dev",
                sizeReadable = DeviceInfoShell.formatBytes(blocksKb * 1024L),
                blocksKb = blocksKb,
                byNamePath = devToFriendlyPath[dev].orEmpty()
            )
        }.sortedByDescending { it.blocksKb }

        val dmRegex = Regex("^/dev/block/dm-\\d+$")
        val mountLines = DeviceInfoShell.readLinesDirectOrRoot("/proc/mounts")
        val mounts = mountLines.mapNotNull { line ->
            val seg = line.trim().split(Regex("\\s+"))
            if (seg.size < 4) return@mapNotNull null
            val src = seg[0]
            val mp = seg[1]
            val fs = seg[2]
            val flags = seg[3]
            val rw = if (flags.split(",").any { it == "rw" }) "RW" else "RO"
            val isPhysical = src.startsWith("/dev/block/") &&
                !src.contains("/loop") &&
                !src.contains("/zram") &&
                !dmRegex.matches(src)
            MountEntry(
                mountPoint = mp,
                source = src,
                fsType = fs,
                accessMode = rw,
                flags = flags,
                isPhysical = isPhysical
            )
        }

        return PartitionsMountsInfo(
            partitions = partitions,
            mounts = mounts,
            superBreakdown = DeepForensicsProbe.probeSuperPartitionBreakdown()
        )
    }

    fun loadDriversHardware(context: Context): DriversHardwareInfo {
        // Single batched shell call using built-in ${d##*/} & `read -r` (zero basename/cat fork storms!)
        val db = DeviceInfoShell.execBatch(
            mapOf(
                "i2c" to "for d in /sys/bus/i2c/devices/*; do [ -f \"\$d/name\" ] || continue; read -r n < \"\$d/name\" 2>/dev/null; drv=\$(readlink \"\$d/driver\" 2>/dev/null); comp=\$(cat \"\$d/of_node/compatible\" 2>/dev/null | tr '\\0' ',' | cut -d',' -f1); echo \"\${d##*/}|\$n|\${drv##*/}|\$comp\"; done 2>/dev/null",
                "spi" to "for d in /sys/bus/spi/devices/*; do [ -e \"\$d\" ] || continue; read -r m < \"\$d/modalias\" 2>/dev/null; drv=\$(readlink \"\$d/driver\" 2>/dev/null); echo \"\${d##*/}|\$m|\${drv##*/}\"; done 2>/dev/null",
                "iio" to "for d in /sys/bus/iio/devices/iio:device*; do [ -e \"\$d\" ] || continue; read -r n < \"\$d/name\" 2>/dev/null; echo \"\${d##*/}|\$n\"; done 2>/dev/null",
                "plat" to "ls /sys/bus/platform/drivers 2>/dev/null | head -n 400",
                "plat_pwr" to "ls /sys/bus/platform/devices /sys/bus/spmi/devices 2>/dev/null | grep -iE 'pmic|mt63[0-9]|pm[678r][0-9]|pmk[0-9]|pmi[0-9]|s2mps|s2mpb|sc27|max777|bq28z|rt9426|cw221|gauge|bq27|max170|cw201|rt-pd|pd_adapter|flashlights_mt63' | head -n 120",
                "mods" to "cat /proc/modules 2>/dev/null",
                "input" to "cat /proc/bus/input/devices 2>/dev/null",
                "sound" to "cat /proc/asound/cards 2>/dev/null; cat /proc/asound/card0/id 2>/dev/null",
                "rtc" to "cat /sys/class/rtc/rtc0/name 2>/dev/null",
                "fp" to "cat /proc/fp_id 2>/dev/null",
                "touch" to "for p in /proc/driver/tp_info /proc/tp_info /proc/hw_info/tp_info /proc/AEON_TPD /proc/touchpanel/tp_info /proc/nvt_fw_version /proc/nvt_touch_stats; do [ -e \"\$p\" ] && v=\$(head -n 2 \"\$p\" 2>/dev/null | tr '\\000\\012' '  ') && echo \"\$p|\$v\" && break; done"
            )
        )

        val i2cDevices = db["i2c"].orEmpty().mapNotNull { l ->
            val p = l.split("|")
            if (p.size < 2 || p[1].isBlank() || p[0].startsWith("i2c-")) return@mapNotNull null
            val addr = p[0]
            val name = p[1].trim()
            val drv = p.getOrNull(2)?.trim().orEmpty()
            val comp = p.getOrNull(3)?.trim().orEmpty()
            val displayName = if (drv.isNotBlank() && !drv.equals(name, true) && !drv.startsWith("kd_camera", true) && drv != "MAINAF") {
                "$drv ($name)"
            } else name
            val detailParts = buildList {
                if (drv.isNotBlank()) add("Driver: $drv")
                if (comp.isNotBlank()) add("OF: $comp")
            }
            BusDeviceEntry(
                name = displayName,
                busAddress = addr,
                detail = detailParts.joinToString(" · ").ifBlank { "I2C Device ($addr)" }
            )
        }

        val spiDevices = db["spi"].orEmpty().mapNotNull { l ->
            val p = l.split("|")
            if (p.isEmpty() || p[0].isBlank()) return@mapNotNull null
            val bus = p[0]
            val mod = p.getOrNull(1).orEmpty().removePrefix("spi:")
            val drv = p.getOrNull(2).orEmpty()
            BusDeviceEntry(
                name = drv.ifBlank { mod.ifBlank { bus } },
                busAddress = bus,
                detail = if (mod.isNotBlank()) "Modalias: $mod" else "SPI Bus Device"
            )
        }

        val iioDevices = db["iio"].orEmpty().mapNotNull { l ->
            val p = l.split("|")
            if (p.isEmpty() || p[0].isBlank()) return@mapNotNull null
            BusDeviceEntry(
                name = p.getOrNull(1)?.ifBlank { p[0] } ?: p[0],
                busAddress = p[0],
                detail = "Industrial I/O Device"
            )
        }

        val platformDrivers = db["plat"].orEmpty().filter { it.isNotBlank() }.map {
            BusDeviceEntry(name = it, busAddress = "platform", detail = "/sys/bus/platform/drivers/$it")
        }

        val kernelModules = db["mods"].orEmpty().mapNotNull { l ->
            val seg = l.trim().split(Regex("\\s+"))
            if (seg.size < 2) return@mapNotNull null
            BusDeviceEntry(name = seg[0], busAddress = "${seg[1]} B", detail = seg.drop(2).joinToString(" "))
        }

        // Input devices
        val inputLines = db["input"].orEmpty()
        val inputDevices = mutableListOf<BusDeviceEntry>()
        var curName = ""
        var curPhys = ""
        var curHandlers = ""
        for (l in inputLines) {
            when {
                l.startsWith("N: Name=") -> curName = l.substringAfter("Name=").trim().trim('"')
                l.startsWith("P: Phys=") -> curPhys = l.substringAfter("Phys=").trim()
                l.startsWith("H: Handlers=") -> curHandlers = l.substringAfter("Handlers=").trim()
                l.isBlank() && curName.isNotBlank() -> {
                    inputDevices += BusDeviceEntry(
                        name = curName,
                        busAddress = curHandlers.ifBlank { "input" },
                        detail = curPhys.ifBlank { "Linux Input Event Device" }
                    )
                    curName = ""; curPhys = ""; curHandlers = ""
                }
            }
        }
        if (curName.isNotBlank()) {
            inputDevices += BusDeviceEntry(name = curName, busAddress = curHandlers.ifBlank { "input" }, detail = curPhys)
        }

        // USB connected devices via UsbManager
        val usbMgr = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        val usbConnected = try {
            usbMgr?.deviceList?.values?.map { dev ->
                BusDeviceEntry(
                    name = dev.productName ?: dev.deviceName,
                    busAddress = String.format(Locale.US, "VID:%04X PID:%04X", dev.vendorId, dev.productId),
                    detail = "${dev.manufacturerName ?: "USB"} · Class ${dev.deviceClass} · ${dev.deviceName}"
                )
            }.orEmpty()
        } catch (_: Throwable) { emptyList() }

        val pm = context.packageManager
        val hasUsbHost = pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        val hasUsbAcc = pm.hasSystemFeature(PackageManager.FEATURE_USB_ACCESSORY)
        val usbFunc = DeviceInfoShell.getProp("sys.usb.config").ifBlank { DeviceInfoShell.getProp("persist.sys.usb.config") }
        val usbSummary = buildList {
            if (hasUsbHost) add("USB Host (OTG)")
            if (hasUsbAcc) add("Accessory")
            if (usbFunc.isNotBlank()) add("Mode: $usbFunc")
        }.joinToString(" · ").ifBlank { "—" }

        val soundLines = db["sound"].orEmpty()
        val rawSoundCard = soundLines.firstOrNull { it.trim().startsWith("0 ") }?.trim()
            ?: soundLines.lastOrNull { it.isNotBlank() }?.trim()
            ?: ""
        val soundCard = if (rawSoundCard.contains("]:")) {
            val afterColon = rawSoundCard.substringAfter("]:").trim()
            val cleanName = afterColon.substringBefore(" - ").trim().ifBlank { afterColon }
            val cardIdx = rawSoundCard.substringBefore("[").trim()
            "$cleanName (Card $cardIdx)"
        } else {
            rawSoundCard.replace(Regex("\\s+"), " ").ifBlank { "—" }
        }

        val rtcChip = db["rtc"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }
        val fpTokenRegex = Regex("(^|[^a-z0-9])(fp|fpc|goodix|elan|silead|egistec|chipone|finger|fingerprint)([^a-z0-9]|$)", RegexOption.IGNORE_CASE)
        val fpChip = db["fp"]?.firstOrNull()?.trim().orEmpty()
            .ifBlank { DeviceInfoShell.getProp("persist.vendor.sys.fp.vendor") }
            .ifBlank {
                spiDevices.firstOrNull { dev ->
                    val n = dev.name.lowercase(Locale.US)
                    !n.contains("sfp") && fpTokenRegex.containsMatchIn(n)
                }?.name.orEmpty()
            }
            .ifBlank { if (pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) "Fingerprint HAL Aktif" else "Tidak ada" }

        val touchHit = db["touch"]?.firstOrNull().orEmpty()
        val touchSep = touchHit.indexOf('|')
        var touchNode = if (touchSep > 0) touchHit.substring(0, touchSep) else ""
        var touchInfo = if (touchSep > 0) touchHit.substring(touchSep + 1).trim() else ""
        if (touchNode.contains("nvt_touch", true) && touchInfo.isBlank()) {
            touchInfo = "Novatek Touch Controller (NVT)"
        }
        val touchTokenRegex = Regex("(^|[^a-z0-9])(ts|tpd|fts|nvt|gt9\\d*|touch|novatek|ilitek|himax|synaptics|focaltech)([^a-z0-9]|$)|touchscreen|touchpanel", RegexOption.IGNORE_CASE)
        fun isLikelyTouch(name: String): Boolean {
            val l = name.lowercase(Locale.US)
            if (l.contains("tsens") || l.contains("sensor") || l.contains("sfp") || l.contains("finger") || l.contains("thermal")) return false
            return touchTokenRegex.containsMatchIn(l)
        }
        if (touchInfo.isBlank()) {
            val spiTouch = spiDevices.firstOrNull { isLikelyTouch(it.name) }
            val i2cTouch = i2cDevices.firstOrNull { isLikelyTouch(it.name) }
            val inputTouch = inputDevices.firstOrNull { isLikelyTouch(it.name) }
            touchInfo = when {
                spiTouch != null -> "${spiTouch.name} (${spiTouch.busAddress})"
                i2cTouch != null -> "${i2cTouch.name} (${i2cTouch.busAddress})"
                inputTouch != null -> inputTouch.name
                else -> "—"
            }
            touchNode = when {
                spiTouch != null -> "/sys/bus/spi/devices/${spiTouch.busAddress}"
                i2cTouch != null -> "/sys/bus/i2c/devices/${i2cTouch.busAddress}"
                inputTouch != null -> "/proc/bus/input/devices"
                else -> "—"
            }
        }

        val audioAmpTokenRegex = Regex("(^|[^a-z0-9])(amp|pa)([^a-z0-9]|$)|pa_|fs16|tfa98|tas25|aw88|cs35|max98|sma130|es92", RegexOption.IGNORE_CASE)
        val audioAmpChip = i2cDevices.firstOrNull {
            val n = it.name.lowercase(Locale.US)
            !n.contains("sample") && !n.contains("ramp") && !n.contains("temp") && audioAmpTokenRegex.containsMatchIn(n)
        }?.let { "${it.name} (${it.busAddress})" } ?: "—"

        // Detect Main PMIC (Platform/SPMI bus) + Sub-PMIC (I2C bus)
        val platPwr = db["plat_pwr"].orEmpty().map { it.trim() }.filter { it.isNotBlank() }
        val chargerExcludeRegex = Regex("rt94|rt97|bq25|bq28z|sc85|ln80|nu21|hl71|sgm41|smb|tcpc|fusb|cw221")
        val pmicExtractRegex = Regex("(mt63\\d{2}[a-z]*|pm(?:k|i|r)?[678]\\d{3}[a-z]?|s2mps\\d+[a-z]?|s2mpb\\d+[a-z]?|sc27\\d+[a-z]?)", RegexOption.IGNORE_CASE)
        val mainPmicNames = platPwr.mapNotNull { dev ->
            val lower = dev.lowercase(Locale.US)
            if (chargerExcludeRegex.containsMatchIn(lower)) return@mapNotNull null
            when {
                lower.contains("mt63") && (lower.contains("pmic") || lower.contains("regulator") || lower.contains("snd")) -> {
                    Regex("mt63\\d{2}[a-z]*", RegexOption.IGNORE_CASE).find(dev)?.value?.uppercase(Locale.US)?.let { "$it (Main PMIC)" }
                }
                lower.contains("flashlights_mt6370") -> "MT6370 (Sub-PMIC)"
                pmicExtractRegex.containsMatchIn(lower) -> {
                    pmicExtractRegex.find(dev)?.value?.uppercase(Locale.US)?.let { "$it (SPMI/Platform PMIC)" }
                }
                else -> null
            }
        }.distinct()
        val i2cPmics = i2cDevices.filter {
            val n = it.name.lowercase(Locale.US)
            !chargerExcludeRegex.containsMatchIn(n) && (
                n.contains("pmic") || n.contains("pmu") || n.contains("rt51") ||
                    n.contains("mt63") || n.contains("max77") || n.contains("s2mps") ||
                    n.contains("s2mpb") || n.contains("sc27")
                )
        }.map { "${it.name} (${it.busAddress})" }
        val pmicChip = (mainPmicNames + i2cPmics).distinct().joinToString(" · ").ifBlank { "—" }

        // Detect ALL Charging ICs: Switching Charger, Direct Charge Pump, Fast-Charge Protocol IC, & USB Type-C PD
        val i2cChargers = i2cDevices.filter {
            val n = it.name.lowercase(Locale.US)
            n.contains("chg") || n.contains("rt94") || n.contains("rt97") || n.contains("rfc_ta") ||
                n.contains("bq25") || n.contains("smb") || n.contains("sc85") || n.contains("ln80") ||
                n.contains("nu21") || n.contains("usb_type_c") || n.contains("tcpc") || n.contains("fusb302") ||
                n.contains("hl71") || n.contains("sgm41")
        }.map { "${it.name} (${it.busAddress})" }
        val platPd = platPwr.filter { it.contains("rt-pd", true) || it.contains("pd_adapter", true) || it.contains("rt9426", true) }
            .map { "$it (PD/CHG)" }
        val chargerChip = (i2cChargers + platPd).distinct().joinToString(" · ").ifBlank { "—" }

        // Detect Fuel Gauge IC
        val fgRegex = Regex("gauge|bq27|bq28z|max170|max777|cw201|cw221|rt9426", RegexOption.IGNORE_CASE)
        val fuelGaugeChip = platPwr.firstOrNull { fgRegex.containsMatchIn(it) }
            ?: i2cDevices.firstOrNull { fgRegex.containsMatchIn(it.name) }?.let { "${it.name} (${it.busAddress})" }
            ?: "—"
        val hapticRegex = Regex("haptic|awinic|aw86|drv26|cs40l|vibra|vibrator", RegexOption.IGNORE_CASE)
        val hapticChip = i2cDevices.firstOrNull { hapticRegex.containsMatchIn(it.name) }
            ?.let { "${it.name} (${it.busAddress})" }
            ?: "—"
        val nfcChip = i2cDevices.firstOrNull { it.name.contains("nfc", true) || it.name.contains("pn5", true) || it.name.contains("st21", true) }
            ?.let { "${it.name} (${it.busAddress})" }
            ?: if (pm.hasSystemFeature(PackageManager.FEATURE_NFC)) "NFC Didukung" else "Tidak ada"
        val wlanChip = DeviceInfoShell.readFileDirectOrRoot("/proc/device-tree/wireless-wlan/wifi_chip_type")
            .ifBlank { DeviceInfoShell.getProp("persist.vendor.connsys.chipid") }
            .ifBlank { DeviceInfoShell.getProp("ro.hardware.wifi") }
            .ifBlank { "—" }

        val hasUwb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pm.hasSystemFeature("android.hardware.uwb")
        val hasIrBlaster = pm.hasSystemFeature(PackageManager.FEATURE_CONSUMER_IR)

        val projectInfo = DeviceInfoShell.readFileDirectOrRoot("/proc/hwinfo")
            .ifBlank { DeviceInfoShell.readFileDirectOrRoot("/proc/app_info") }
            .ifBlank { "${Build.DEVICE} · ${Build.BOARD} · ${Build.PRODUCT}" }

        val drvExtras = DeepForensicsProbe.probeDriverExtras(context)
        return DriversHardwareInfo(
            touchChip = touchInfo,
            touchNode = touchNode,
            audioSoundCard = soundCard,
            audioAmpChip = audioAmpChip,
            fingerprintChip = fpChip,
            pmicChip = pmicChip,
            chargerChip = chargerChip,
            fuelGaugeChip = fuelGaugeChip,
            rtcChip = rtcChip,
            hapticChip = hapticChip,
            wlanBtChip = wlanChip,
            nfcChip = nfcChip,
            hasUwb = hasUwb,
            hasIrBlaster = hasIrBlaster,
            usbSummary = usbSummary,
            oemProjectInfo = projectInfo,
            i2cDevices = i2cDevices,
            spiDevices = spiDevices,
            iioDevices = iioDevices,
            platformDrivers = platformDrivers,
            kernelModules = kernelModules,
            inputDevices = inputDevices,
            usbConnectedDevices = usbConnected,
            securityHalSummary = drvExtras.securityHalSummary,
            biometricDetail = drvExtras.biometricDetail,
            usbTypeCPortInfo = drvExtras.usbTypeCPortInfo,
            externalPeripherals = drvExtras.externalPeripherals,
            pcieSdioDevices = drvExtras.pcieSdioDevices
        )
    }

    fun loadDisplayMedia(context: Context): DisplayMediaInfo {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        val display = wm?.defaultDisplay
        @Suppress("DEPRECATION")
        display?.getRealMetrics(dm)

        val wPx = dm.widthPixels
        val hPx = dm.heightPixels
        val xdpi = if (dm.xdpi in 50f..1200f) dm.xdpi else dm.densityDpi.toFloat()
        val ydpi = if (dm.ydpi in 50f..1200f) dm.ydpi else dm.densityDpi.toFloat()
        val wInch = if (xdpi > 0f) wPx / xdpi else 0f
        val hInch = if (ydpi > 0f) hPx / ydpi else 0f
        val diagInch = hypot(wInch.toDouble(), hInch.toDouble())
        val wMm = (wInch * 25.4).roundToInt()
        val hMm = (hInch * 25.4).roundToInt()
        val dpW = if (dm.density > 0f) (wPx / dm.density).roundToInt() else 0
        val dpH = if (dm.density > 0f) (hPx / dm.density).roundToInt() else 0
        val longSide = maxOf(wPx, hPx).toDouble()
        val shortSide = minOf(wPx, hPx).toDouble()
        val ratio = if (shortSide > 0.0) String.format(Locale.US, "%.2f : 9", (longSide / shortSide) * 9.0) else "—"
        val bucket = when {
            dm.densityDpi <= 120 -> "ldpi"
            dm.densityDpi <= 160 -> "mdpi"
            dm.densityDpi <= 240 -> "hdpi"
            dm.densityDpi <= 320 -> "xhdpi"
            dm.densityDpi <= 480 -> "xxhdpi"
            else -> "xxxhdpi"
        }

        val rrChips = display?.supportedModes
            ?.map { "${it.refreshRate.roundToInt()} Hz" }
            ?.distinct()
            ?.sortedBy { it.substringBefore(' ').toIntOrNull() ?: 0 }
            .orEmpty()
        val curRr = display?.refreshRate?.let { String.format(Locale.US, "%.1f Hz", it) } ?: "—"

        val hdrChips = mutableListOf<String>()
        var luminance = "—"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val hdr = display?.hdrCapabilities
            @Suppress("DEPRECATION")
            hdr?.supportedHdrTypes?.forEach { t ->
                when (t) {
                    android.view.Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> hdrChips += "Dolby Vision"
                    android.view.Display.HdrCapabilities.HDR_TYPE_HDR10 -> hdrChips += "HDR10"
                    android.view.Display.HdrCapabilities.HDR_TYPE_HLG -> hdrChips += "HLG"
                    android.view.Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> hdrChips += "HDR10+"
                }
            }
            if (hdr != null && hdr.desiredMaxLuminance > 0f) {
                luminance = String.format(Locale.US, "%.0f – %.0f nits", hdr.desiredMinLuminance, hdr.desiredMaxLuminance)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && display?.isWideColorGamut == true) {
            hdrChips += "Wide Color (DCI-P3)"
        }
        hdrChips += "sRGB"

        // Panel LCM probe
        val lcmCandidates = listOf("/proc/AllHWList/LCM", "/proc/driver/lcm_info", "/sys/android_lcd/lcd_name", "/proc/hw_info/lcd_info")
        var panelName = ""
        var panelNode = ""
        for (p in lcmCandidates) {
            val v = DeviceInfoShell.readFileDirectOrRoot(p)
            if (v.isNotBlank()) { panelName = v; panelNode = p; break }
        }
        if (panelName.isBlank()) {
            val cmd = DeviceInfoShell.readFileDirectOrRoot("/proc/cmdline")
            val m = Regex("(?:lcm=|mdss_dsi_|dsi_panel=)([^\\s]+)").find(cmd)
            if (m != null) {
                panelName = m.groupValues[1]
                panelNode = "/proc/cmdline"
            }
        }
        if (panelName.isBlank()) {
            panelName = "—"
            panelNode = "—"
        }

        val cutoutInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val c = display?.cutout
            if (c != null) {
                val parts = buildList {
                    if (c.safeInsetTop > 0) add("Top ${c.safeInsetTop} px")
                    if (c.safeInsetBottom > 0) add("Bottom ${c.safeInsetBottom} px")
                    if (c.safeInsetLeft > 0) add("Left ${c.safeInsetLeft} px")
                    if (c.safeInsetRight > 0) add("Right ${c.safeInsetRight} px")
                }
                if (parts.isNotEmpty()) parts.joinToString(" · ") else "Tidak ada cutout"
            } else "Tidak ada cutout"
        } else "—"

        // Audio
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val pm = context.packageManager
        val audioRoutes = try {
            am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { dev ->
                when (dev.type) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "3.5mm Jack"
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
                    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
                    else -> "Output #${dev.type}"
                }
            }?.distinct().orEmpty()
        } catch (_: Throwable) { emptyList() }

        val audioCaps = buildList {
            if (pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)) add("Low-Latency Audio")
            if (pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)) add("Pro Audio")
            if (pm.hasSystemFeature(PackageManager.FEATURE_MIDI)) add("MIDI Support")
            if (am?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") add("Unprocessed Mic")
            val sr = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            val fpb = am?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
            if (!sr.isNullOrBlank()) add("Native $sr Hz")
            if (!fpb.isNullOrBlank()) add("Buffer $fpb frames")
        }

        val soundCard = DeviceInfoShell.readLinesDirectOrRoot("/proc/asound/cards")
            .firstOrNull { it.trim().startsWith("0 ") }?.trim().orEmpty().ifBlank { "—" }

        // Widevine & ClearKey DRM
        var wvLevel = "Tidak didukung"
        var wvVendorVer = "—"
        var wvHdcp = "—"
        var wvSysId = "—"
        var drm: MediaDrm? = null
        try {
            if (MediaDrm.isCryptoSchemeSupported(WIDEVINE_UUID)) {
                drm = MediaDrm(WIDEVINE_UUID)
                wvLevel = drm.getPropertyString("securityLevel").ifBlank { "Didukung" }
                val vendor = drm.getPropertyString(MediaDrm.PROPERTY_VENDOR)
                val ver = drm.getPropertyString(MediaDrm.PROPERTY_VERSION)
                wvVendorVer = "$vendor · v$ver"
                wvHdcp = try {
                    "Max ${drm.getPropertyString("maxHdcpLevel")} (Aktif: ${drm.getPropertyString("hdcpLevel")})"
                } catch (_: Throwable) { "—" }
                wvSysId = try { drm.getPropertyString("systemId") } catch (_: Throwable) { "—" }
            }
        } catch (_: Throwable) {
        } finally {
            try {
                if (drm != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close() else @Suppress("DEPRECATION") drm.release()
                }
            } catch (_: Throwable) {
            }
        }
        val ckSupported = if (try { MediaDrm.isCryptoSchemeSupported(CLEARKEY_UUID) } catch (_: Throwable) { false }) "Didukung" else "Tidak"

        // MediaCodecList (shared immutable HAL inventory via SystemProbeCache)
        val codecs = try {
            SystemProbeCache.readAllCodecInfos().map { info ->
                val isHw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")
                val types = info.supportedTypes.joinToString(", ")
                val capDetails = info.supportedTypes.firstOrNull()?.let { mime ->
                    try {
                        val caps = info.getCapabilitiesForType(mime)
                        val vc = caps.videoCapabilities
                        val ac = caps.audioCapabilities
                        when {
                            vc != null -> {
                                val maxBr = vc.bitrateRange.upper
                                val brStr = when {
                                    maxBr >= 1_000_000 -> "${maxBr / 1_000_000} Mbps"
                                    maxBr >= 1_000 -> "${maxBr / 1_000} kbps"
                                    maxBr > 0 -> "$maxBr bps"
                                    else -> "—"
                                }
                                "Max ${vc.supportedWidths.upper}×${vc.supportedHeights.upper} · Bitrate $brStr · FPS ${vc.supportedFrameRates.upper}"
                            }
                            ac != null -> {
                                val sr = ac.supportedSampleRateRanges.lastOrNull()?.upper
                                val srStr = if (sr != null && sr > 0) "$sr Hz" else "—"
                                "Sample $srStr · Max ${ac.maxInputChannelCount} ch"
                            }
                            else -> "Profil: ${caps.profileLevels.size}"
                        }
                    } catch (_: Throwable) { "" }
                }.orEmpty()
                CodecEntry(
                    name = info.name,
                    isEncoder = info.isEncoder,
                    isHardware = isHw,
                    mimeTypes = types,
                    detail = capDetails
                )
            }.sortedWith(compareByDescending<CodecEntry> { it.isHardware }.thenBy { it.name })
        } catch (_: Throwable) { emptyList() }

        // Only pass decoders to videoDecodeMatrix so encoders are never counted as HW decoders
        val decoderMimes = codecs.filter { !it.isEncoder }.map { it.mimeTypes to it.isHardware }
        val dispExtras = DeepForensicsProbe.probeDisplayAudioExtras(context, decoderMimes)
        return DisplayMediaInfo(
            panelName = panelName,
            panelNode = panelNode,
            resolutionPx = "$wPx × $hPx px",
            resolutionDp = "$dpW × $dpH dp",
            diagonalAndMm = String.format(Locale.US, "%.2f inci (%d × %d mm)", diagInch, wMm, hMm),
            densityInfo = "${dm.densityDpi} dpi ($bucket)",
            aspectRatio = ratio,
            cutoutInfo = cutoutInfo,
            currentRefreshHz = curRr,
            supportedRefreshChips = rrChips,
            hdrAndColorChips = hdrChips.distinct(),
            luminanceRange = luminance,
            soundCard = soundCard,
            audioOutputRoutes = audioRoutes,
            audioCapabilities = audioCaps,
            widevineLevel = wvLevel,
            widevineVendorVersion = wvVendorVer,
            widevineHdcp = wvHdcp,
            widevineSystemId = wvSysId,
            clearKeySupported = ckSupported,
            codecs = codecs,
            backlightAndColorMode = dispExtras.backlightAndColorMode,
            displayPipelineHwc = dispExtras.displayPipelineHwc,
            audioHardwareLatency = dispExtras.audioHardwareLatency,
            extraDrmSupport = dispExtras.extraDrmSupport,
            videoDecodeMatrix = dispExtras.videoDecodeMatrix
        )
    }

    private fun decodePlugSource(plugged: Int): String = when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC Adapter"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB Port"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
        BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
        else -> "Baterai (Unplugged)"
    }

    /**
     * Reads BATTERY_PROPERTY_CURRENT_NOW safely using Long to prevent abs(Int.MIN_VALUE) overflow.
     * Per Android BatteryManager contract, the unit is always microamperes (µA).
     * Returns (curMa, formattedString).
     */
    private fun readBatteryCurrentMa(bm: BatteryManager?): Pair<Double?, String> {
        val rawLong = try {
            bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Long.MIN_VALUE
        } catch (_: Throwable) {
            Long.MIN_VALUE
        }
        if (rawLong == Long.MIN_VALUE || rawLong == Int.MIN_VALUE.toLong()) {
            return null to "—"
        }
        if (rawLong == 0L) {
            return 0.0 to "0 mA"
        }
        val ma = rawLong.toDouble() / 1000.0
        val fmt = if (kotlin.math.abs(ma) < 10.0) {
            String.format(Locale.US, "%+.1f mA", ma)
        } else {
            String.format(Locale.US, "%+.0f mA", ma)
        }
        return ma to fmt
    }

    fun loadBattery(context: Context): BatteryHardwareDetail {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "—" }
        val statusInt = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val healthInt = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        val statusStr = when (statusInt) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }
        val healthStr = when (healthInt) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }
        val plugStr = decodePlugSource(plugged)

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val (curMa, curMaStr) = readBatteryCurrentMa(bm)

        // PowerProfile reflection (framework design capacity)
        val ppMah = try {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val ctor = cls.getConstructor(Context::class.java)
            val inst = ctor.newInstance(context)
            val cap = cls.getMethod("getBatteryCapacity").invoke(inst) as? Double ?: 0.0
            if (cap > 0) "${cap.roundToInt()} mAh" else "—"
        } catch (_: Throwable) { "—" }

        // Single batched shell call for ALL /sys/class/power_supply/* nodes (filtered for safe non-sensitive reads)
        val psuRaw = DeviceInfoShell.execLines(
            "for d in /sys/class/power_supply/*; do [ -d \"\$d\" ] || continue; echo \"PSU|\${d##*/}\"; for f in \"\$d\"/*; do [ -f \"\$f\" ] && [ -r \"\$f\" ] || continue; bn=\$(printf '%s' \"\${f##*/}\" | tr '[:upper:]' '[:lower:]'); case \"\$bn\" in uevent|power|device|subsystem|of_node|*serial*|*mac*|*imei*|*uuid*|*token*|*secret*|*debug*|*calib*) continue ;; esac; v=\$(head -c 256 \"\$f\" 2>/dev/null | head -n 1); [ -n \"\$v\" ] && echo \"ATTR|\${f##*/}|\$v\"; done; done 2>/dev/null"
        )
        val metricPsuNames = listOf("battery", "bms", "sec-battery", "fg", "main", "max170xx_battery", "max77779fg", "cw2015-battery", "cw2217", "mtk-gauge", "mtk_battery", "qcom-battery", "bq27xxx-battery")
        val designByPsu = mutableMapOf<String, Long>()
        val fullByPsu = mutableMapOf<String, Long>()
        val cycleByPsu = mutableMapOf<String, String>()
        val psuNodes = mutableListOf<PowerSupplyNode>()
        var curPsuName = ""
        var curPsuAttrs = mutableListOf<DetailSheetItem>()
        for (line in psuRaw) {
            if (line.startsWith("PSU|")) {
                if (curPsuName.isNotBlank()) {
                    psuNodes += PowerSupplyNode(name = curPsuName, attributes = curPsuAttrs.toList())
                }
                curPsuName = line.substring(4).trim()
                curPsuAttrs = mutableListOf()
            } else if (line.startsWith("ATTR|") && curPsuName.isNotBlank()) {
                val rest = line.substring(5)
                val sep = rest.indexOf('|')
                if (sep > 0) {
                    val k = rest.substring(0, sep)
                    val v = rest.substring(sep + 1).trim()
                    if (v.isNotBlank()) {
                        curPsuAttrs += DetailSheetItem(label = k, value = v, mono = true)
                        if (metricPsuNames.contains(curPsuName.lowercase(Locale.US))) {
                            val keyName = curPsuName.lowercase(Locale.US)
                            when (k) {
                                "charge_full_design" -> v.toLongOrNull()?.takeIf { it > 0L }?.let { designByPsu[keyName] = it }
                                "charge_full" -> v.toLongOrNull()?.takeIf { it > 0L }?.let { fullByPsu[keyName] = it }
                                "cycle_count" -> if (v.isNotBlank()) cycleByPsu[keyName] = v
                            }
                        }
                    }
                }
            }
        }
        if (curPsuName.isNotBlank()) {
            psuNodes += PowerSupplyNode(name = curPsuName, attributes = curPsuAttrs.toList())
        }

        val designRaw = metricPsuNames.firstNotNullOfOrNull { designByPsu[it] } ?: 0L
        val fullRaw = metricPsuNames.firstNotNullOfOrNull { fullByPsu[it] } ?: 0L
        val rawCycle = metricPsuNames.firstNotNullOfOrNull { cycleByPsu[it] }.orEmpty().trim()
        val cycleCountNum = rawCycle.toIntOrNull()?.takeIf { it >= 0 }

        val designMah = if (designRaw > 100_000) designRaw / 1000L else designRaw
        val fullMah = if (fullRaw > 100_000) fullRaw / 1000L else fullRaw

        val rawHealth = if (designMah > 0 && fullMah > 0) (fullMah * 100.0) / designMah else -1.0
        val healthPct = if (rawHealth in 1.0..125.0) {
            String.format(Locale.US, "%.1f%%", rawHealth)
        } else "—"

        val batExtras = DeepForensicsProbe.probeBatteryExtras()
        val wattsStr = if (curMa != null && voltageMv > 0) {
            val watts = (voltageMv / 1000.0) * (curMa / 1000.0)
            String.format(Locale.US, "%.2f W", kotlin.math.abs(watts))
        } else "—"
        return BatteryHardwareDetail(
            levelPercent = pct,
            status = statusStr,
            health = healthStr,
            technology = tech,
            tempC = String.format(Locale.US, "%.1f °C", tempRaw / 10.0),
            voltageMv = if (voltageMv > 0) "$voltageMv mV" else "—",
            currentMa = curMaStr,
            designCapacityKernel = if (designMah > 0) "$designMah mAh" else "Tidak diekspos kernel",
            powerProfileCapacity = ppMah,
            actualFullCapacity = if (fullMah > 0) "$fullMah mAh" else "Tidak diekspos kernel",
            estimatedHealthPct = healthPct,
            cycleCount = if (cycleCountNum != null) "$cycleCountNum siklus" else "Tidak diekspos",
            chargeSource = plugStr,
            powerSupplyNodes = psuNodes,
            livePowerWatts = wattsStr,
            fastChargeProtocol = batExtras.fastChargeProtocol,
            vbusIbusReading = batExtras.vbusIbusReading,
            topWakelocks = batExtras.topWakelocks
        )
    }

    @SuppressLint("MissingPermission")
    fun loadCameraSensorsConn(context: Context): CameraSensorsConnInfo {
        // 1. Cameras (Camera2 API + safe camera-ID/facing mapped kernel module names)
        val kernelCamById = mapOf(
            "0" to DeviceInfoShell.readFileDirectOrRoot("/proc/driver/CameraModule0").ifBlank { DeviceInfoShell.getProp("persist.vendor.camera.sensor0") },
            "1" to DeviceInfoShell.readFileDirectOrRoot("/proc/driver/FrontModule").ifBlank { DeviceInfoShell.getProp("persist.vendor.camera.sensor1") },
            "2" to DeviceInfoShell.readFileDirectOrRoot("/proc/driver/CameraModule2").ifBlank { DeviceInfoShell.getProp("persist.vendor.camera.sensor2") },
            "3" to DeviceInfoShell.readFileDirectOrRoot("/proc/driver/CameraModule3")
        )
        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val cameras = try {
            camMgr?.cameraIdList?.mapNotNull { camId ->
                try {
                    val ch = camMgr.getCameraCharacteristics(camId)
                    val facingInt = ch.get(CameraCharacteristics.LENS_FACING)
                    val facing = when (facingInt) {
                        CameraCharacteristics.LENS_FACING_BACK -> "Belakang"
                        CameraCharacteristics.LENS_FACING_FRONT -> "Depan"
                        CameraCharacteristics.LENS_FACING_EXTERNAL -> "Eksternal"
                        else -> "Kamera"
                    }
                    val pixelArr = ch.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                    val mp = if (pixelArr != null) String.format(Locale.US, "%.1f MP", (pixelArr.width.toDouble() * pixelArr.height.toDouble()) / 1_000_000.0) else "—"
                    val sensorSz = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                    val focal = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                    val aperture = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull()
                    val diagMm = if (sensorSz != null) hypot(sensorSz.width.toDouble(), sensorSz.height.toDouble()) else 0.0
                    val cropFactor = if (diagMm > 0) 43.27 / diagMm else 0.0
                    val focal35 = if (focal != null && cropFactor > 0) "${(focal * cropFactor).roundToInt()} mm eq." else "—"
                    val fov = if (focal != null && sensorSz != null && focal > 0f) {
                        val deg = Math.toDegrees(2.0 * atan(sensorSz.width.toDouble() / (2.0 * focal.toDouble())))
                        String.format(Locale.US, "%.1f°", deg)
                    } else "—"
                    val pixelPitch = if (sensorSz != null && pixelArr != null && pixelArr.width > 0) {
                        String.format(Locale.US, "%.2f µm", (sensorSz.width.toDouble() * 1000.0) / pixelArr.width.toDouble())
                    } else "—"
                    val optFmt = if (diagMm > 0) String.format(Locale.US, "1/%.2f\"", 16.0 / diagMm) else "—"

                    val hwLvl = when (ch.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                        else -> "—"
                    }
                    val cfa = when (ch.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)) {
                        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGGB -> "RGGB"
                        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GRBG -> "GRBG"
                        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GBRG -> "GBRG"
                        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_BGGR -> "BGGR"
                        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_MONO -> "MONOCHROME"
                        else -> "—"
                    }
                    val maxZoom = ch.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)?.let { String.format(Locale.US, "%.1f×", it) } ?: "—"
                    val caps = ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList()?.mapNotNull { cap ->
                        when (cap) {
                            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW / DNG"
                            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "Manual Sensor"
                            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "Burst"
                            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "Depth"
                            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME -> "Monochrome"
                            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MOTION_TRACKING -> "Motion Tracking"
                            else -> null
                        }
                    }.orEmpty().toMutableList()
                    if (ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) caps += "Flash"
                    val oisModes = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                    if (oisModes != null && oisModes.any { it != 0 }) caps += "OIS"

                    val afModes = ch.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.map { m ->
                        when (m) {
                            0 -> "OFF"
                            1 -> "AUTO"
                            2 -> "MACRO"
                            3 -> "CONT_VIDEO"
                            4 -> "CONT_PICTURE"
                            5 -> "EDOF"
                            else -> "AF_$m"
                        }
                    }.orEmpty()

                    val fpsStr = ch.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                        ?.joinToString(", ") { "${it.lower}–${it.upper}" }.orEmpty()

                    val streamMap = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    val photoRes = streamMap?.getOutputSizes(android.graphics.ImageFormat.JPEG)
                        ?.sortedByDescending { it.width * it.height }
                        ?.take(6)
                        ?.map { sz ->
                            val mpVal = (sz.width.toDouble() * sz.height.toDouble()) / 1_000_000.0
                            String.format(Locale.US, "%d×%d (%.1f MP)", sz.width, sz.height, mpVal)
                        }.orEmpty()
                    val rawRes = streamMap?.getOutputSizes(android.graphics.ImageFormat.RAW_SENSOR)
                        ?.sortedByDescending { it.width * it.height }
                        ?.take(3)
                        ?.map { "${it.width}×${it.height}" }
                        .orEmpty()
                    val hsVideo = try {
                        streamMap?.highSpeedVideoSizes?.flatMap { sz ->
                            streamMap.getHighSpeedVideoFpsRangesFor(sz).map { rng ->
                                "${sz.width}×${sz.height} @ ${rng.lower}–${rng.upper} fps"
                            }
                        }?.distinct()?.take(6).orEmpty()
                    } catch (_: Throwable) { emptyList() }
                    val maxVid = streamMap?.getOutputSizes(android.media.MediaRecorder::class.java)
                        ?.maxByOrNull { it.width * it.height }
                        ?.let { "${it.width}×${it.height}" }.orEmpty()

                    val isoRng = ch.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                        ?.let { "ISO ${it.lower} – ${it.upper}" } ?: "—"
                    val expRng = ch.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { r ->
                        val minS = if (r.lower > 0L) "1/${(1_000_000_000L / r.lower).coerceAtLeast(1)}s" else "${r.lower}ns"
                        val maxS = when {
                            r.upper <= 0L -> "—"
                            r.upper >= 1_000_000_000L -> String.format(Locale.US, "%.1fs", r.upper / 1_000_000_000.0)
                            else -> "1/${(1_000_000_000L / r.upper).coerceAtLeast(1)}s"
                        }
                        "$minS – $maxS"
                    } ?: "—"
                    val eisModes = ch.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                    val hasEis = eisModes != null && eisModes.any { it != 0 }
                    val hasOis = oisModes != null && oisModes.any { it != 0 }
                    val stabStr = buildList {
                        if (hasOis) add("OIS (Optik)")
                        if (hasEis) add("EIS (Elektronik)")
                    }.joinToString(" + ").ifBlank { "Tidak ada" }

                    // Only map physical IDs 0..3 when facing matches expected slot; never blind positional index
                    val matchedKernelIc = when {
                        camId == "0" && facingInt == CameraCharacteristics.LENS_FACING_BACK -> kernelCamById["0"]
                        camId == "1" && facingInt == CameraCharacteristics.LENS_FACING_FRONT -> kernelCamById["1"]
                        camId == "2" -> kernelCamById["2"]
                        camId == "3" -> kernelCamById["3"]
                        else -> null
                    }.orEmpty().ifBlank { "Camera2 ID $camId" }

                    CameraDetailEntry(
                        id = camId,
                        title = "Kamera $camId · $facing ($mp)",
                        facing = facing,
                        megapixels = mp,
                        kernelSensorIc = matchedKernelIc,
                        aperture = aperture?.let { String.format(Locale.US, "f/%.2f", it) } ?: "—",
                        focalLength = focal?.let { String.format(Locale.US, "%.2f mm", it) } ?: "—",
                        focal35mm = focal35,
                        fovDegrees = fov,
                        opticalFormat = optFmt,
                        sensorSizeMm = sensorSz?.let { String.format(Locale.US, "%.2f × %.2f mm (Diag %.2f mm)", it.width, it.height, diagMm) } ?: "—",
                        pixelArray = pixelArr?.let { "${it.width} × ${it.height} px" } ?: "—",
                        pixelPitchUm = pixelPitch,
                        cropFactor = if (cropFactor > 0) String.format(Locale.US, "%.2f×", cropFactor) else "—",
                        maxDigitalZoom = maxZoom,
                        hardwareLevel = hwLvl,
                        colorFilter = cfa,
                        capabilities = caps.distinct(),
                        afModes = afModes,
                        fpsRanges = fpsStr.ifBlank { "—" },
                        maxVideoResolution = maxVid.ifBlank { "—" },
                        photoResolutions = photoRes,
                        rawResolutions = rawRes,
                        highSpeedVideo = hsVideo,
                        isoRange = isoRng,
                        exposureRange = expRng,
                        videoStabilization = stabStr
                    )
                } catch (_: Throwable) {
                    null
                }
            }.orEmpty()
        } catch (_: Throwable) { emptyList() }

        // 2. MEMS Sensors
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensors = sm?.getSensorList(Sensor.TYPE_ALL)?.mapIndexed { idx, s ->
            val repMode = when (s.reportingMode) {
                Sensor.REPORTING_MODE_CONTINUOUS -> "Continuous"
                Sensor.REPORTING_MODE_ON_CHANGE -> "On-Change"
                Sensor.REPORTING_MODE_ONE_SHOT -> "One-Shot"
                Sensor.REPORTING_MODE_SPECIAL_TRIGGER -> "Special"
                else -> "Standard"
            }
            val delayStr = when {
                s.minDelay == 0 && s.maxDelay == 0 -> "Event-driven"
                s.minDelay == 0 -> "Event-driven – ${s.maxDelay} µs"
                else -> "${s.minDelay} – ${s.maxDelay} µs"
            }
            MemsSensorEntry(
                key = "${s.type}|${s.name}|${s.isWakeUpSensor}|$idx",
                type = s.type,
                name = s.name,
                vendor = s.vendor,
                typeName = s.stringType.substringAfterLast('.'),
                powerMa = String.format(Locale.US, "%.2f mA", s.power),
                resolution = "${s.resolution}",
                maxRange = "${s.maximumRange}",
                delayRange = delayStr,
                reportingMode = repMode,
                isWakeUp = s.isWakeUpSensor
            )
        }.orEmpty()

        // 3. Thermal Zones (zero basename/cat fork storms, handles millidegrees & tenths-of-°C!)
        val tzLines = DeviceInfoShell.execLines(
            "for z in /sys/class/thermal/thermal_zone*; do [ -f \"\$z/type\" ] || continue; read -r tp < \"\$z/type\" 2>/dev/null; read -r tm < \"\$z/temp\" 2>/dev/null; echo \"\${z##*/}|\$tp|\$tm\"; done 2>/dev/null"
        )
        val thermals = tzLines.mapNotNull { l ->
            val seg = l.split("|")
            if (seg.size < 3) return@mapNotNull null
            val rawT = seg[2].trim().toDoubleOrNull() ?: return@mapNotNull null
            val absT = kotlin.math.abs(rawT)
            val tempC = when {
                absT > 1000.0 -> rawT / 1000.0
                absT in 120.0..1000.0 -> rawT / 10.0
                else -> rawT
            }
            if (tempC <= -40 || tempC >= 150) return@mapNotNull null
            val human = ThermalZoneClassifier.classifyDomain(seg[1]).heroLabel
            DetailSheetItem(
                label = "$human (${seg[0]})",
                value = "Driver: ${seg[1]} · ${String.format(Locale.US, "%.1f °C", tempC)}",
                tag = String.format(Locale.US, "%.1f°C", tempC)
            )
        }

        // 4. Connectivity (Wi-Fi, Cellular, Bluetooth, GNSS)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val activeNet = cm?.activeNetwork
        val activeNetCaps = activeNet?.let { cm.getNetworkCapabilities(it) }

        // Query TRANSPORT_WIFI explicitly instead of activeNetwork (which may be cellular/VPN)
        @Suppress("DEPRECATION")
        val wifiNet = cm?.allNetworks?.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        val wifiLinkProps = wifiNet?.let { cm.getLinkProperties(it) }

        val ipv4 = wifiLinkProps?.linkAddresses?.mapNotNull { it.address as? Inet4Address }?.firstOrNull()?.hostAddress.orEmpty().ifBlank { "—" }
        val ipv6 = wifiLinkProps?.linkAddresses?.mapNotNull { it.address as? Inet6Address }?.firstOrNull { !it.isLinkLocalAddress }?.hostAddress.orEmpty().ifBlank { "—" }
        val gw = wifiLinkProps?.routes?.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress.orEmpty().ifBlank { "—" }
        val dns = wifiLinkProps?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(" / ").orEmpty().ifBlank { "—" }
        val vpnActive = activeNetCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        @Suppress("DEPRECATION")
        val wifiInfo = wm?.connectionInfo
        val ssid = wifiInfo?.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" } ?: "—"
        val bssid = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" } ?: "—"
        val linkSpeed = wifiInfo?.linkSpeed?.takeIf { it > 0 }?.let { "$it Mbps" } ?: "—"
        val freq = wifiInfo?.frequency?.takeIf { it > 0 }?.let { "$it MHz" } ?: "—"
        val rssi = wifiInfo?.rssi?.takeIf { it > -127 }?.let { "$it dBm" } ?: "—"
        val wifiStd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            when (wifiInfo.wifiStandard) {
                1 -> "Wi-Fi (802.11a/b/g)"
                4 -> "Wi-Fi 4 (802.11n)"
                5 -> "Wi-Fi 5 (802.11ac)"
                6 -> "Wi-Fi 6 (802.11ax)"
                7 -> "Wi-Fi WiGig (802.11ad)"
                8 -> "Wi-Fi 7 (802.11be)"
                else -> "Wi-Fi"
            }
        } else "Wi-Fi"

        val pm = context.packageManager
        val wifiFeats = buildList {
            if (wm?.is5GHzBandSupported == true) add("5 GHz Band")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm?.is6GHzBandSupported == true) add("6 GHz Band")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wm?.isWpa3SaeSupported == true) add("WPA3-SAE")
            if (pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) add("Wi-Fi Direct")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && pm.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)) add("Wi-Fi Aware")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pm.hasSystemFeature(PackageManager.FEATURE_WIFI_RTT)) add("Wi-Fi RTT")
        }

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val opName = tm?.networkOperatorName.orEmpty().ifBlank { "—" }
        val opCode = tm?.networkOperator.orEmpty()
        val country = tm?.networkCountryIso.orEmpty().uppercase(Locale.US).ifBlank { "—" }
        @Suppress("DEPRECATION")
        val modemSlots = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> tm?.activeModemCount ?: 1
            else -> tm?.phoneCount ?: 1
        }.coerceAtLeast(1)
        // Dual-SIM per-slot detection via system props (works reliably even without READ_PHONE_STATE!)
        val simAlphaRaw = DeviceInfoShell.getProp("gsm.sim.operator.alpha")
        val simNumericRaw = DeviceInfoShell.getProp("gsm.sim.operator.numeric")
        val simStateRaw = DeviceInfoShell.getProp("gsm.sim.state")
        val simAlphaList = if (simAlphaRaw.isBlank()) emptyList() else simAlphaRaw.split(",")
        val simNumericList = if (simNumericRaw.isBlank()) emptyList() else simNumericRaw.split(",")
        val simStateList = if (simStateRaw.isBlank()) emptyList() else simStateRaw.split(",")
        val slotTotal = maxOf(modemSlots, simStateList.size)
        var insertedSims = 0
        val simSlotsDetail = (0 until slotTotal).mapNotNull { slot ->
            val st = simStateList.getOrNull(slot)?.trim().orEmpty()
            val alpha = simAlphaList.getOrNull(slot)?.trim().orEmpty()
            val num = simNumericList.getOrNull(slot)?.trim().orEmpty()
            if (st.isBlank() && alpha.isBlank()) return@mapNotNull null
            val upper = st.uppercase(Locale.US)
            if (upper == "LOADED" || upper == "READY" || upper == "PIN_REQUIRED" || upper == "PUK_REQUIRED" || upper == "NETWORK_LOCKED") {
                insertedSims++
            }
            val statusTxt = when (upper) {
                "LOADED", "READY" -> if (alpha.isNotBlank()) "$alpha${if (num.isNotBlank()) " ($num)" else ""}" else "Terpasang"
                "ABSENT" -> "Kosong (Tidak ada SIM)"
                "PIN_REQUIRED" -> "Terkunci PIN"
                "PUK_REQUIRED" -> "Terkunci PUK"
                "NOT_READY" -> "Belum Siap"
                else -> st.ifBlank { "—" }
            }
            "SIM ${slot + 1}: $statusTxt"
        }
        val simSummary = "$insertedSims/$modemSlots SIM Terpasang" +
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)) " · eSIM Didukung" else ""
        val cellSignal = try {
            val ss = tm?.signalStrength
            val dbm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ss?.cellSignalStrengths?.firstOrNull()?.dbm
            } else null
            val lvl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ss?.level ?: -1 else -1
            when {
                dbm != null && dbm in -140..-30 && lvl >= 0 -> "$dbm dBm (Level $lvl/4)"
                dbm != null && dbm in -140..-30 -> "$dbm dBm"
                lvl >= 0 -> "Level $lvl/4"
                else -> "—"
            }
        } catch (_: Throwable) { "—" }

        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btAdapter = try { btMgr?.adapter } catch (_: Throwable) { null }
        val btState = try {
            when {
                btAdapter == null -> "Tidak ada"
                btAdapter.isEnabled -> "Aktif"
                else -> "Nonaktif"
            }
        } catch (_: Throwable) { "Tidak dapat dibaca" }
        val btFeats = buildList {
            if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) add("Bluetooth LE")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && btAdapter != null) {
                try { if (btAdapter.isLe2MPhySupported) add("LE 2M PHY") } catch (_: Throwable) {}
                try { if (btAdapter.isLeCodedPhySupported) add("LE Coded PHY") } catch (_: Throwable) {}
                try { if (btAdapter.isLeExtendedAdvertisingSupported) add("Extended Adv") } catch (_: Throwable) {}
                try { if (btAdapter.isLePeriodicAdvertisingSupported) add("Periodic Adv") } catch (_: Throwable) {}
                try { if (btAdapter.isMultipleAdvertisementSupported) add("Multi Adv") } catch (_: Throwable) {}
                try { if (btAdapter.isOffloadedFilteringSupported) add("Offloaded Filter") } catch (_: Throwable) {}
                try { if (btAdapter.isOffloadedScanBatchingSupported) add("Scan Batching") } catch (_: Throwable) {}
            }
        }

        // Honest Bluetooth audio codec probing (no unconditional hardcoded LDAC/AAC/SBC)
        val btProbeBatch = DeviceInfoShell.execBatch(
            mapOf(
                "libs" to "ls /system/lib64/libldacBT_enc.so /vendor/lib64/libldacBT_enc.so /apex/com.android.btservices/lib64/libldacBT_enc.so /system/lib64/libfraunhoferaac.so /vendor/lib64/libaptX_encoder.so /vendor/lib64/libaptXHD_encoder.so /vendor/lib64/libaptXAdaptive_encoder.so /vendor/lib64/liblhdc*.so /system/lib64/liblhdc*.so /system/lib64/liblc3*.so /vendor/lib64/liblc3*.so /apex/com.android.btservices/lib64/liblc3*.so /system/lib64/libopus*.so /vendor/lib64/libopus*.so 2>/dev/null",
                "dump" to "dumpsys bluetooth_manager 2>/dev/null | grep -iE 'codec|a2dp.*cap|sbc|aac|aptx|ldac|lhdc|lc3|opus' | head -n 30"
            )
        )
        val offloadCap = (
            DeviceInfoShell.getProp("ro.bluetooth.a2dp_offload.cap") + " " +
                DeviceInfoShell.getProp("persist.bluetooth.a2dp_offload.cap")
            ).lowercase(Locale.US)
        val btLibsText = btProbeBatch["libs"].orEmpty().joinToString(" ").lowercase(Locale.US)
        val btDumpText = btProbeBatch["dump"].orEmpty().joinToString(" ").lowercase(Locale.US)
        val btCorpus = "$offloadCap $btLibsText $btDumpText"
        val aptxHdDisabled = DeviceInfoShell.getProp("persist.vendor.bt.a2dp.aptx_hd_disable").equals("true", true)
        val leAudioEnabled = DeviceInfoShell.getProp("ro.bluetooth.leaudio.enabled").equals("true", true) ||
            DeviceInfoShell.getProp("persist.bluetooth.leaudio.enabled").equals("true", true)
        val btAudioCodecs = buildList {
            if (Regex("\\bsbc\\b").containsMatchIn(btCorpus)) add("SBC")
            if (Regex("\\baac\\b|libfraunhoferaac").containsMatchIn(btCorpus)) add("AAC")
            if (DeviceInfoShell.getProp("ro.bluetooth.a2dp_offload.supported").equals("true", true)) add("A2DP Offload")
            if (Regex("aptx[_ -]?adaptive|libaptxadaptive").containsMatchIn(btCorpus)) add("aptX Adaptive")
            if (Regex("aptx[_ -]?hd|libaptxhd").containsMatchIn(btCorpus)) {
                if (!aptxHdDisabled) add("aptX HD")
            } else if (Regex("\\baptx\\b|libaptx_encoder").containsMatchIn(btCorpus)) {
                add("aptX")
            }
            if (Regex("\\bldac\\b|libldacbt_enc").containsMatchIn(btCorpus)) add("LDAC")
            if (Regex("\\blhdc\\b|liblhdc").containsMatchIn(btCorpus)) add("LHDC")
            if (Regex("\\blc3\\b|liblc3").containsMatchIn(btCorpus) || leAudioEnabled) add("LC3")
            if (Regex("\\bopus\\b|libopus").containsMatchIn(btCorpus)) add("Opus")
        }.distinct()

        val gnssFeats = buildList {
            if (pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)) add("GPS / GNSS Hardware")
            if (pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_NETWORK)) add("Network Location")
        }

        val nfcCaps = buildList {
            if (pm.hasSystemFeature(PackageManager.FEATURE_NFC)) add("NFC Reader")
            if (pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)) add("HCE")
            if (pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION_NFCF)) add("FeliCa (NFC-F)")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pm.hasSystemFeature(PackageManager.FEATURE_SE_OMAPI_ESE)) add("eSE")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pm.hasSystemFeature(PackageManager.FEATURE_SE_OMAPI_UICC)) add("UICC SE")
        }
        val wifiChanStr = wifiInfo?.frequency?.takeIf { it > 0 }?.let { f ->
            val ch = when {
                f in 2412..2472 -> (f - 2407) / 5
                f == 2484 -> 14
                f in 5180..5885 -> (f - 5000) / 5
                f == 5935 -> 2
                f in 5955..7115 -> (f - 5950) / 5
                else -> 0
            }
            if (ch > 0) "Ch $ch ($f MHz)" else "$f MHz"
        } ?: "—"

        val isAirplaneMode = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        }.getOrDefault(false)
        val hasActiveSim = insertedSims > 0
        val wifiEnabled = runCatching { wm?.isWifiEnabled == true }.getOrDefault(false)

        val volteOvr = DeviceInfoShell.getProp("persist.dbg.volte_avail_ovr") == "1" ||
            DeviceInfoShell.getProp("persist.dbg.ims_volte_enable") == "1"
        val volteSvcRunning = DeviceInfoShell.getProp("init.svc.vendor.volte_stack") == "running"
        val imsType0 = DeviceInfoShell.getProp("gsm.ims.type0").takeIf { it.isNotBlank() && it != "0" }
        val volteLabel = when {
            isAirplaneMode -> "Tidak aktif (Mode Pesawat)"
            !hasActiveSim -> "Tidak aktif (Tanpa SIM)"
            imsType0 != null -> "Tersedia ($imsType0)"
            volteSvcRunning -> "Siap (IMS Service)"
            volteOvr -> "Override aktif (Belum terverifikasi)"
            else -> "Standby / Tidak diketahui"
        }

        val wfcOvr = DeviceInfoShell.getProp("persist.dbg.wfc_avail_ovr") == "1"
        val wfcSvcRunning = DeviceInfoShell.getProp("init.svc.wfca") == "running"
        val vowifiLabel = when {
            isAirplaneMode && !wifiEnabled -> "Tidak aktif (Mode Pesawat)"
            !hasActiveSim -> "Tidak aktif (Tanpa SIM)"
            wfcSvcRunning -> "Siap (WFC Service)"
            wfcOvr -> "Override aktif (Belum terverifikasi)"
            else -> "Standby / Tidak diketahui"
        }
        val imsStr = "VoLTE: $volteLabel · VoWiFi: $vowifiLabel"
        val radioTech = DeviceInfoShell.getProp("gsm.network.type").ifBlank { "—" }
        val netIfaces = DeepForensicsProbe.probeNetworkInterfaces()

        return CameraSensorsConnInfo(
            cameras = cameras,
            sensors = sensors,
            thermalZones = thermals,
            connectivity = ConnectivityDetailInfo(
                wifiStatus = if (wifiEnabled) "Aktif" else "Nonaktif",
                wifiSsid = ssid,
                wifiBssid = bssid,
                wifiStandard = wifiStd,
                wifiLinkSpeed = linkSpeed,
                wifiFrequencyChannel = freq,
                wifiRssi = rssi,
                wifiIpV4 = ipv4,
                wifiIpV6 = ipv6,
                wifiGateway = gw,
                wifiDns = dns,
                wifiMac = DeviceInfoShell.readFileDirectOrRoot("/sys/class/net/wlan0/address").ifBlank { "—" },
                wifiVpnStatus = if (vpnActive) "VPN Aktif" else "Nonaktif",
                wifiFeatures = wifiFeats,
                simSummary = simSummary,
                simSlotsDetail = simSlotsDetail,
                cellOperator = if (opCode.isNotBlank()) "$opName ($opCode)" else opName,
                cellNetworkType = if (activeNetCaps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) "Seluler Aktif" else "Standby",
                cellCountryIso = country,
                cellSignalStrength = cellSignal,
                bluetoothState = btState,
                bluetoothFeatures = btFeats,
                bluetoothAudioCodecs = btAudioCodecs,
                gnssFeatures = gnssFeats,
                cellRadioDetail = radioTech,
                volteVowifiStatus = imsStr,
                wifiChannelDetail = wifiChanStr,
                nfcCapabilities = nfcCaps,
                networkInterfaces = netIfaces
            )
        )
    }

    /**
     * Ultra-lightweight (<1ms, zero root shell) battery live telemetry tick for Tab Baterai.
     */
    fun refreshBatteryLiveSnapshot(context: Context, current: BatteryHardwareDetail): BatteryHardwareDetail {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return current
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else current.levelPercent
        val tempRaw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val statusInt = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val statusStr = when (statusInt) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> current.status
        }
        val plugStr = decodePlugSource(plugged)
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val (curMa, curMaStr) = readBatteryCurrentMa(bm)
        val wattsStr = if (curMa != null && voltageMv > 0) {
            val watts = (voltageMv / 1000.0) * (curMa / 1000.0)
            String.format(Locale.US, "%.2f W", kotlin.math.abs(watts))
        } else "—"
        return current.copy(
            levelPercent = pct,
            status = statusStr,
            tempC = String.format(Locale.US, "%.1f °C", tempRaw / 10.0),
            voltageMv = if (voltageMv > 0) "$voltageMv mV" else "—",
            currentMa = curMaStr,
            livePowerWatts = wattsStr,
            chargeSource = plugStr
        )
    }
}
