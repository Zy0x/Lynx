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
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.view.WindowManager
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
        // Resolve /dev/block/by-name/* -> real block device mapping
        val byNameLinks = DeviceInfoShell.execLines(
            "ls -l /dev/block/by-name /dev/block/platform/bootdevice/by-name /dev/block/bootdevice/by-name 2>/dev/null"
        )
        val devToByName = mutableMapOf<String, String>()
        for (line in byNameLinks) {
            if (!line.contains("->")) continue
            val right = line.substringAfter("->").trim().substringAfterLast('/')
            val left = line.substringBefore("->").trim().substringAfterLast(' ')
            if (right.isNotBlank() && left.isNotBlank()) {
                devToByName[right] = left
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
                byNamePath = if (devToByName.containsKey(dev)) "/dev/block/by-name/$friendlyName" else ""
            )
        }.sortedByDescending { it.blocksKb }

        val mountLines = DeviceInfoShell.readLinesDirectOrRoot("/proc/mounts")
        val mounts = mountLines.mapNotNull { line ->
            val seg = line.trim().split(Regex("\\s+"))
            if (seg.size < 4) return@mapNotNull null
            val src = seg[0]
            val mp = seg[1]
            val fs = seg[2]
            val flags = seg[3]
            val rw = if (flags.split(",").any { it == "rw" }) "RW" else "RO"
            val isPhysical = src.startsWith("/dev/block/") && !src.contains("/loop")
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
                "plat" to "ls /sys/bus/platform/drivers 2>/dev/null | head -n 120",
                "plat_pwr" to "ls /sys/bus/platform/devices /sys/bus/spmi/devices 2>/dev/null | grep -iE 'pmic|mt63[0-9]|pm8[0-9]|pmk8[0-9]|pmi8[0-9]|gauge|bq27|max170|cw201|rt-pd|pd_adapter|flashlights_mt63' | head -n 40",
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
        val fpChip = db["fp"]?.firstOrNull()?.trim().orEmpty()
            .ifBlank { DeviceInfoShell.getProp("persist.vendor.sys.fp.vendor") }
            .ifBlank { spiDevices.firstOrNull { it.name.contains("fp", true) || it.name.contains("goodix", true) || it.name.contains("fpc", true) }?.name.orEmpty() }
            .ifBlank { if (pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) "Fingerprint HAL Aktif" else "Tidak ada" }

        val touchHit = db["touch"]?.firstOrNull().orEmpty()
        val touchSep = touchHit.indexOf('|')
        var touchNode = if (touchSep > 0) touchHit.substring(0, touchSep) else ""
        var touchInfo = if (touchSep > 0) touchHit.substring(touchSep + 1).trim() else ""
        if (touchNode.contains("nvt_touch", true) && touchInfo.isBlank()) {
            touchInfo = "Novatek Touch Controller (NVT)"
        }
        if (touchInfo.isBlank()) {
            val spiTouch = spiDevices.firstOrNull {
                it.name.contains("nvt", true) || it.name.contains("novatek", true) ||
                    it.name.contains("ilitek", true) || it.name.contains("fts", true) ||
                    it.name.contains("goodix", true) || it.name.contains("himax", true) ||
                    it.name.contains("touch", true) || it.name.contains("tpd", true)
            }
            val i2cTouch = i2cDevices.firstOrNull {
                it.name.contains("ts", true) || it.name.contains("touch", true) ||
                    it.name.contains("gt9", true) || it.name.contains("ilitek", true) ||
                    it.name.contains("nvt", true) || it.name.contains("fts", true)
            }
            val inputTouch = inputDevices.firstOrNull {
                it.name.contains("touch", true) || it.name.contains("tpd", true) || it.name.contains("ts", true)
            }
            touchInfo = when {
                spiTouch != null -> "${spiTouch.name} (${spiTouch.busAddress})"
                i2cTouch != null -> "${i2cTouch.name} (${i2cTouch.busAddress})"
                inputTouch != null -> inputTouch.name
                else -> "Touchscreen Driver"
            }
            touchNode = when {
                spiTouch != null -> "/sys/bus/spi/devices/${spiTouch.busAddress}"
                i2cTouch != null -> "/sys/bus/i2c/devices/${i2cTouch.busAddress}"
                else -> "/proc/bus/input/devices"
            }
        }

        val audioAmpChip = i2cDevices.firstOrNull {
            val n = it.name.lowercase(Locale.US)
            n.contains("fs16") || n.contains("tfa98") || n.contains("tas25") ||
                n.contains("aw88") || n.contains("cs35") || n.contains("max98") ||
                n.contains("sma130") || n.contains("es92") || n.contains("amp") || n.contains("pa_")
        }?.let { "${it.name} (${it.busAddress})" } ?: "Terintegrasi PMIC / Codec"

        // Detect Main PMIC (Platform/SPMI bus) + Sub-PMIC (I2C bus)
        val platPwr = db["plat_pwr"].orEmpty().map { it.trim() }.filter { it.isNotBlank() }
        val mainPmicNames = platPwr.mapNotNull { dev ->
            val lower = dev.lowercase(Locale.US)
            when {
                lower.contains("mt63") && (lower.contains("pmic") || lower.contains("regulator") || lower.contains("snd")) -> {
                    Regex("mt63\\d{2}", RegexOption.IGNORE_CASE).find(dev)?.value?.uppercase(Locale.US)?.let { "$it (Main PMIC)" }
                }
                lower.matches(Regex(".*(pm8\\d{3}|pmk8\\d{3}|pmi8\\d{3}).*")) -> {
                    Regex("(pmk?i?8\\d{3}[a-z]?)", RegexOption.IGNORE_CASE).find(dev)?.value?.uppercase(Locale.US)?.let { "$it (SPMI PMIC)" }
                }
                lower.contains("flashlights_mt6370") -> "MT6370 (Sub-PMIC)"
                else -> null
            }
        }.distinct()
        val i2cPmics = i2cDevices.filter {
            val n = it.name.lowercase(Locale.US)
            n.contains("pmic") || n.contains("pmu") || n.contains("rt51") || n.contains("mt63") || n.contains("max77")
        }.map { "${it.name} (${it.busAddress})" }
        val pmicChip = (mainPmicNames + i2cPmics).distinct().joinToString(" · ").ifBlank { rtcChip }

        // Detect ALL Charging ICs: Switching Charger, Direct Charge Pump, Fast-Charge Protocol IC, & USB Type-C PD
        val i2cChargers = i2cDevices.filter {
            val n = it.name.lowercase(Locale.US)
            n.contains("chg") || n.contains("rt94") || n.contains("rt97") || n.contains("rfc_ta") ||
                n.contains("bq25") || n.contains("smb") || n.contains("sc85") || n.contains("ln80") ||
                n.contains("nu21") || n.contains("usb_type_c") || n.contains("tcpc") || n.contains("fusb302") ||
                n.contains("hl71") || n.contains("sgm41")
        }.map { "${it.name} (${it.busAddress})" }
        val platPd = platPwr.filter { it.contains("rt-pd", true) || it.contains("pd_adapter", true) }
            .map { "$it (PD)" }
        val chargerChip = (i2cChargers + platPd).distinct().joinToString(" · ").ifBlank { "—" }

        // Detect Fuel Gauge IC
        val fuelGaugeChip = platPwr.firstOrNull {
            val l = it.lowercase(Locale.US)
            l.contains("gauge") || l.contains("bq27") || l.contains("max170") || l.contains("cw201")
        } ?: i2cDevices.firstOrNull {
            val l = it.name.lowercase(Locale.US)
            l.contains("gauge") || l.contains("bq27") || l.contains("max170") || l.contains("cw201")
        }?.let { "${it.name} (${it.busAddress})" } ?: "Terintegrasi PMIC"
        val hapticChip = i2cDevices.firstOrNull { it.name.contains("haptic", true) || it.name.contains("awinic", true) || it.name.contains("vib", true) }
            ?.let { "${it.name} (${it.busAddress})" }
            ?: "Vibrator Subsystem"
        val nfcChip = i2cDevices.firstOrNull { it.name.contains("nfc", true) || it.name.contains("pn5", true) || it.name.contains("st21", true) }
            ?.let { "${it.name} (${it.busAddress})" }
            ?: if (pm.hasSystemFeature(PackageManager.FEATURE_NFC)) "NFC Didukung" else "Tidak ada"
        val wlanChip = DeviceInfoShell.readFileDirectOrRoot("/proc/device-tree/wireless-wlan/wifi_chip_type")
            .ifBlank { DeviceInfoShell.getProp("persist.vendor.connsys.chipid") }
            .ifBlank { DeviceInfoShell.getProp("ro.hardware.wifi") }
            .ifBlank { "Terintegrasi SoC" }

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
        val xdpi = if (dm.xdpi > 0) dm.xdpi else dm.densityDpi.toFloat()
        val ydpi = if (dm.ydpi > 0) dm.ydpi else dm.densityDpi.toFloat()
        val wInch = wPx / xdpi
        val hInch = hPx / ydpi
        val diagInch = hypot(wInch.toDouble(), hInch.toDouble())
        val wMm = (wInch * 25.4).roundToInt()
        val hMm = (hInch * 25.4).roundToInt()
        val dpW = (wPx / dm.density).roundToInt()
        val dpH = (hPx / dm.density).roundToInt()
        val ratio = if (wPx > 0) String.format(Locale.US, "%.2f : 9", (hPx.toDouble() / wPx.toDouble()) * 9.0) else "—"
        val bucket = when {
            dm.densityDpi >= 560 -> "xxxhdpi"
            dm.densityDpi >= 420 -> "xxhdpi+"
            dm.densityDpi >= 360 -> "xxhdpi"
            dm.densityDpi >= 280 -> "xhdpi"
            else -> "hdpi"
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
            panelName = "Panel Layar OEM"
            panelNode = "Display API"
        }

        val cutoutInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val c = display?.cutout
            if (c != null && (c.safeInsetTop > 0 || c.safeInsetBottom > 0)) {
                "Top ${c.safeInsetTop} px · Bottom ${c.safeInsetBottom} px"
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
        try {
            if (MediaDrm.isCryptoSchemeSupported(WIDEVINE_UUID)) {
                val drm = MediaDrm(WIDEVINE_UUID)
                wvLevel = drm.getPropertyString("securityLevel").ifBlank { "Didukung" }
                val vendor = drm.getPropertyString(MediaDrm.PROPERTY_VENDOR)
                val ver = drm.getPropertyString(MediaDrm.PROPERTY_VERSION)
                wvVendorVer = "$vendor · v$ver"
                wvHdcp = try {
                    "Max ${drm.getPropertyString("maxHdcpLevel")} (Aktif: ${drm.getPropertyString("hdcpLevel")})"
                } catch (_: Throwable) { "—" }
                wvSysId = try { drm.getPropertyString("systemId") } catch (_: Throwable) { "—" }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close() else @Suppress("DEPRECATION") drm.release()
            }
        } catch (_: Throwable) {
        }
        val ckSupported = if (try { MediaDrm.isCryptoSchemeSupported(CLEARKEY_UUID) } catch (_: Throwable) { false }) "Didukung" else "Tidak"

        // MediaCodecList
        val codecs = try {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.map { info ->
                val isHw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")
                val types = info.supportedTypes.joinToString(", ")
                val capDetails = info.supportedTypes.firstOrNull()?.let { mime ->
                    try {
                        val caps = info.getCapabilitiesForType(mime)
                        val vc = caps.videoCapabilities
                        val ac = caps.audioCapabilities
                        when {
                            vc != null -> "Max ${vc.supportedWidths.upper}×${vc.supportedHeights.upper} · Bitrate ${vc.bitrateRange.upper / 1_000_000} Mbps · FPS ${vc.supportedFrameRates.upper}"
                            ac != null -> "Sample ${ac.supportedSampleRateRanges.lastOrNull()?.upper ?: 48000} Hz · Max ${ac.maxInputChannelCount} ch"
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

        val dispExtras = DeepForensicsProbe.probeDisplayAudioExtras(context, codecs.map { it.mimeTypes to it.isHardware })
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

    fun loadBattery(context: Context): BatteryHardwareDetail {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Li-poly" }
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
        val plugStr = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Adapter"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB Port"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Baterai (Unplugged)"
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val curUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val curMa = if (kotlin.math.abs(curUa) > 10000) curUa / 1000 else curUa

        // PowerProfile reflection (framework design capacity)
        val ppMah = try {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val ctor = cls.getConstructor(Context::class.java)
            val inst = ctor.newInstance(context)
            val cap = cls.getMethod("getBatteryCapacity").invoke(inst) as? Double ?: 0.0
            if (cap > 0) "${cap.roundToInt()} mAh" else "—"
        } catch (_: Throwable) { "—" }

        // Single batched shell call for ALL /sys/class/power_supply/* nodes (zero basename/head fork storms!)
        val psuRaw = DeviceInfoShell.execLines(
            "for d in /sys/class/power_supply/*; do [ -d \"\$d\" ] || continue; echo \"PSU|\${d##*/}\"; c=0; for f in \"\$d\"/*; do [ -f \"\$f\" ] && [ -r \"\$f\" ] || continue; read -r v < \"\$f\" 2>/dev/null; [ -n \"\$v\" ] && echo \"ATTR|\${f##*/}|\$v\" && c=\$((c+1)); [ \$c -ge 35 ] && break; done; done 2>/dev/null"
        )
        val psuNodes = mutableListOf<PowerSupplyNode>()
        var curPsuName = ""
        var curPsuAttrs = mutableListOf<DetailSheetItem>()
        var designRaw = 0L
        var fullRaw = 0L
        var cycleRaw = ""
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
                        if (curPsuName == "battery") {
                            when (k) {
                                "charge_full_design" -> designRaw = v.toLongOrNull() ?: designRaw
                                "charge_full" -> fullRaw = v.toLongOrNull() ?: fullRaw
                                "cycle_count" -> cycleRaw = v
                            }
                        }
                    }
                }
            }
        }
        if (curPsuName.isNotBlank()) {
            psuNodes += PowerSupplyNode(name = curPsuName, attributes = curPsuAttrs.toList())
        }

        val designMah = if (designRaw > 100_000) designRaw / 1000L else designRaw
        val fullMah = if (fullRaw > 100_000) fullRaw / 1000L else fullRaw

        val healthPct = if (designMah > 0 && fullMah > 0) {
            String.format(Locale.US, "%.1f%%", (fullMah * 100.0) / designMah)
        } else "—"

        val batExtras = DeepForensicsProbe.probeBatteryExtras()
        val watts = (voltageMv / 1000.0) * (curMa / 1000.0)
        return BatteryHardwareDetail(
            levelPercent = pct,
            status = statusStr,
            health = healthStr,
            technology = tech,
            tempC = String.format(Locale.US, "%.1f °C", tempRaw / 10.0),
            voltageMv = "$voltageMv mV",
            currentMa = "$curMa mA",
            designCapacityKernel = if (designMah > 0) "$designMah mAh" else "Tidak diekspos kernel",
            powerProfileCapacity = ppMah,
            actualFullCapacity = if (fullMah > 0) "$fullMah mAh" else "Tidak diekspos kernel",
            estimatedHealthPct = healthPct,
            cycleCount = if (cycleRaw.isNotBlank()) "$cycleRaw siklus" else "Tidak diekspos",
            chargeSource = plugStr,
            powerSupplyNodes = psuNodes,
            livePowerWatts = String.format(Locale.US, "%.2f W", kotlin.math.abs(watts)),
            fastChargeProtocol = batExtras.fastChargeProtocol,
            vbusIbusReading = batExtras.vbusIbusReading,
            topWakelocks = batExtras.topWakelocks
        )
    }

    @SuppressLint("MissingPermission")
    fun loadCameraSensorsConn(context: Context): CameraSensorsConnInfo {
        // 1. Cameras (Camera2 API + kernel module names)
        val kernelCamModules = listOf(
            DeviceInfoShell.readFileDirectOrRoot("/proc/driver/CameraModule0").ifBlank { DeviceInfoShell.getProp("persist.vendor.camera.sensor0") },
            DeviceInfoShell.readFileDirectOrRoot("/proc/driver/FrontModule").ifBlank { DeviceInfoShell.getProp("persist.vendor.camera.sensor1") },
            DeviceInfoShell.readFileDirectOrRoot("/proc/driver/CameraModule2").ifBlank { DeviceInfoShell.getProp("persist.vendor.camera.sensor2") },
            DeviceInfoShell.readFileDirectOrRoot("/proc/driver/CameraModule3")
        )
        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val cameras = try {
            camMgr?.cameraIdList?.mapIndexed { idx, camId ->
                val ch = camMgr.getCameraCharacteristics(camId)
                val facing = when (ch.get(CameraCharacteristics.LENS_FACING)) {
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
                    val minS = if (r.lower > 0) "1/${(1_000_000_000L / r.lower).coerceAtLeast(1)}s" else "${r.lower}ns"
                    val maxS = if (r.upper >= 1_000_000_000L) String.format(Locale.US, "%.1fs", r.upper / 1_000_000_000.0) else "1/${(1_000_000_000L / r.upper).coerceAtLeast(1)}s"
                    "$minS – $maxS"
                } ?: "—"
                val eisModes = ch.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                val hasEis = eisModes != null && eisModes.any { it != 0 }
                val hasOis = oisModes != null && oisModes.any { it != 0 }
                val stabStr = buildList {
                    if (hasOis) add("OIS (Optik)")
                    if (hasEis) add("EIS (Elektronik)")
                }.joinToString(" + ").ifBlank { "Tidak ada" }

                CameraDetailEntry(
                    id = camId,
                    title = "Kamera $camId · $facing ($mp)",
                    facing = facing,
                    megapixels = mp,
                    kernelSensorIc = kernelCamModules.getOrNull(idx).orEmpty().ifBlank { "Camera2 ID $camId" },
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
            MemsSensorEntry(
                key = "${s.type}|${s.name}|${s.isWakeUpSensor}|$idx",
                type = s.type,
                name = s.name,
                vendor = s.vendor,
                typeName = s.stringType.substringAfterLast('.'),
                powerMa = String.format(Locale.US, "%.2f mA", s.power),
                resolution = "${s.resolution}",
                maxRange = "${s.maximumRange}",
                delayRange = "${s.minDelay} – ${s.maxDelay} µs",
                reportingMode = repMode,
                isWakeUp = s.isWakeUpSensor
            )
        }.orEmpty()

        // 3. Thermal Zones (zero basename/cat fork storms!)
        val tzLines = DeviceInfoShell.execLines(
            "for z in /sys/class/thermal/thermal_zone*; do [ -f \"\$z/type\" ] || continue; read -r tp < \"\$z/type\" 2>/dev/null; read -r tm < \"\$z/temp\" 2>/dev/null; echo \"\${z##*/}|\$tp|\$tm\"; done 2>/dev/null"
        )
        val thermals = tzLines.mapNotNull { l ->
            val seg = l.split("|")
            if (seg.size < 3) return@mapNotNull null
            val rawT = seg[2].trim().toDoubleOrNull() ?: return@mapNotNull null
            val tempC = if (kotlin.math.abs(rawT) > 200) rawT / 1000.0 else rawT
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
        val netCaps = activeNet?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNet?.let { cm.getLinkProperties(it) }

        val ipv4 = linkProps?.linkAddresses?.mapNotNull { it.address as? Inet4Address }?.firstOrNull()?.hostAddress.orEmpty().ifBlank { "—" }
        val ipv6 = linkProps?.linkAddresses?.mapNotNull { it.address as? Inet6Address }?.firstOrNull { !it.isLinkLocalAddress }?.hostAddress.orEmpty().ifBlank { "—" }
        val gw = linkProps?.routes?.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress.orEmpty().ifBlank { "—" }
        val dns = linkProps?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(" / ").orEmpty().ifBlank { "—" }
        val vpnActive = netCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        @Suppress("DEPRECATION")
        val wifiInfo = wm?.connectionInfo
        val ssid = wifiInfo?.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" } ?: "—"
        val bssid = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" } ?: "—"
        val linkSpeed = wifiInfo?.linkSpeed?.takeIf { it > 0 }?.let { "$it Mbps" } ?: "—"
        val freq = wifiInfo?.frequency?.takeIf { it > 0 }?.let { "$it MHz" } ?: "—"
        val rssi = wifiInfo?.rssi?.takeIf { it > -127 }?.let { "$it dBm" } ?: "—"
        val wifiStd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            when (wifiInfo.wifiStandard) {
                4 -> "Wi-Fi 4 (802.11n)"
                5 -> "Wi-Fi 5 (802.11ac)"
                6 -> "Wi-Fi 6 (802.11ax)"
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
        val simCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tm?.activeModemCount ?: 1 else 1
        val simSummary = "$simCount Slot Aktif" + if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)) " · eSIM Didukung" else ""
        // Dual-SIM per-slot detection via system props (works reliably even without READ_PHONE_STATE!)
        val simAlphaList = DeviceInfoShell.getProp("gsm.sim.operator.alpha").split(",")
        val simNumericList = DeviceInfoShell.getProp("gsm.sim.operator.numeric").split(",")
        val simStateList = DeviceInfoShell.getProp("gsm.sim.state").split(",")
        val simSlotsDetail = (0 until simCount.coerceAtLeast(simStateList.size.coerceAtLeast(1))).mapNotNull { slot ->
            val st = simStateList.getOrNull(slot)?.trim().orEmpty()
            val alpha = simAlphaList.getOrNull(slot)?.trim().orEmpty()
            val num = simNumericList.getOrNull(slot)?.trim().orEmpty()
            if (st.isBlank() && alpha.isBlank()) return@mapNotNull null
            val statusTxt = when (st.uppercase(Locale.US)) {
                "LOADED", "READY" -> if (alpha.isNotBlank()) "$alpha${if (num.isNotBlank()) " ($num)" else ""}" else "Aktif"
                "ABSENT" -> "Kosong (Tidak ada SIM)"
                "PIN_REQUIRED" -> "Terkunci PIN"
                "NOT_READY" -> "Belum Siap"
                else -> st.ifBlank { "—" }
            }
            "SIM ${slot + 1}: $statusTxt"
        }
        val cellSignal = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val ss = tm?.signalStrength
                val dbm = ss?.cellSignalStrengths?.firstOrNull()?.dbm
                val lvl = ss?.level ?: -1
                if (dbm != null && dbm in -140..-30) "$dbm dBm (Level $lvl/4)" else if (lvl >= 0) "Level $lvl/4" else "—"
            } else "—"
        } catch (_: Throwable) { "—" }

        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btAdapter = btMgr?.adapter
        val btState = if (btAdapter == null) "Tidak ada" else if (btAdapter.isEnabled) "Aktif" else "Nonaktif"
        val btFeats = buildList {
            if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) add("Bluetooth LE")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && btAdapter != null) {
                if (btAdapter.isLe2MPhySupported) add("LE 2M PHY")
                if (btAdapter.isLeCodedPhySupported) add("LE Coded PHY")
                if (btAdapter.isLeExtendedAdvertisingSupported) add("Extended Adv")
                if (btAdapter.isLePeriodicAdvertisingSupported) add("Periodic Adv")
                if (btAdapter.isMultipleAdvertisementSupported) add("Multi Adv")
                if (btAdapter.isOffloadedFilteringSupported) add("Offloaded Filter")
                if (btAdapter.isOffloadedScanBatchingSupported) add("Scan Batching")
            }
        }
        val btAudioCodecs = buildList {
            add("SBC")
            add("AAC")
            val offload = DeviceInfoShell.getProp("ro.bluetooth.a2dp_offload.supported")
            if (offload.equals("true", true)) add("A2DP Offload")
            if (DeviceInfoShell.getProp("persist.vendor.bt.a2dp.aptx_hd_disable") != "true" &&
                (DeviceInfoShell.getProp("ro.bluetooth.a2dp_offload.cap").contains("aptx", true) ||
                    DeviceInfoShell.getProp("persist.bluetooth.a2dp_offload.cap").contains("aptx", true))
            ) {
                add("aptX / aptX HD")
            }
            if (DeviceInfoShell.getProp("ro.bluetooth.a2dp_offload.cap").contains("ldac", true) ||
                DeviceInfoShell.getProp("persist.bluetooth.a2dp_offload.cap").contains("ldac", true) ||
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ) {
                add("LDAC")
            }
            if (DeviceInfoShell.getProp("ro.bluetooth.a2dp_offload.cap").contains("lhdc", true)) add("LHDC")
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
                f in 5955..7115 -> (f - 5950) / 5
                else -> 0
            }
            if (ch > 0) "Ch $ch ($f MHz)" else "$f MHz"
        } ?: "—"
        val volteProp = DeviceInfoShell.getProp("persist.dbg.volte_avail_ovr") == "1" ||
            DeviceInfoShell.getProp("persist.dbg.ims_volte_enable") == "1" ||
            DeviceInfoShell.getProp("init.svc.vendor.volte_stack") == "running" ||
            DeviceInfoShell.getProp("gsm.ims.type0").isNotBlank()
        val vowifiProp = DeviceInfoShell.getProp("persist.dbg.wfc_avail_ovr") == "1" ||
            DeviceInfoShell.getProp("init.svc.wfca") == "running"
        val imsStr = "VoLTE: ${if (volteProp) "Aktif" else "Standby"} · VoWiFi: ${if (vowifiProp) "Aktif" else "Standby"}"
        val radioTech = DeviceInfoShell.getProp("gsm.network.type").ifBlank { "—" }
        val netIfaces = DeepForensicsProbe.probeNetworkInterfaces()

        return CameraSensorsConnInfo(
            cameras = cameras,
            sensors = sensors,
            thermalZones = thermals,
            connectivity = ConnectivityDetailInfo(
                wifiStatus = if (wm?.isWifiEnabled == true) "Aktif" else "Nonaktif",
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
                cellNetworkType = if (netCaps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) "Seluler Aktif" else "Standby",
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
        val plugStr = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Adapter"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB Port"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Baterai (Unplugged)"
        }
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val curUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val curMa = if (kotlin.math.abs(curUa) > 10000) curUa / 1000 else curUa
        val watts = (voltageMv / 1000.0) * (curMa / 1000.0)
        return current.copy(
            levelPercent = pct,
            status = statusStr,
            tempC = String.format(Locale.US, "%.1f °C", tempRaw / 10.0),
            voltageMv = "$voltageMv mV",
            currentMa = "$curMa mA",
            livePowerWatts = String.format(Locale.US, "%.2f W", kotlin.math.abs(watts)),
            chargeSource = plugStr
        )
    }
}
