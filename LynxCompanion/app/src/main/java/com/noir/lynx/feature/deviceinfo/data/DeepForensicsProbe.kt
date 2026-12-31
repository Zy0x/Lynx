package com.noir.lynx.feature.deviceinfo.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaDrm
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.system.Os
import android.system.OsConstants
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.InputDevice
import com.noir.lynx.feature.deviceinfo.model.BusDeviceEntry
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.Locale
import java.util.UUID

/**
 * Modular, batched deep forensic & sensitive-ID probe covering A1-A8, B1-B20, D1-D14, E1-E5, F1-F3, G3.
 */
object DeepForensicsProbe {

    private const val MAX_IPINFO_BYTES = 64 * 1024 // 64 KB hard cap
    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)
    private val PLAYREADY_UUID = UUID(-0x65fb0f8667bfbd7aL, -0x546d19a41f77a06bL)
    private val WISEPLAY_UUID = UUID.fromString("3d5e6d35-9b9a-41e8-b843-dd3c6e72c42c")

    data class SensitiveIdsBundle(
        val imei1: String,
        val imei2: String,
        val imsi: String,
        val iccid: String,
        val phoneNumber: String,
        val androidIdSsaid: String,
        val gsfIdReal: String,
        val hardwareSerial: String,
        val chipDieId: String,
        val bluetoothMac: String,
        val widevineDeviceId: String
    )

    @SuppressLint("HardwareIds", "MissingPermission")
    fun probeSensitiveIds(context: Context): SensitiveIdsBundle {
        val ssaid = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                .orEmpty().ifBlank { "—" }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            "—"
        }

        // Real GSF ID from GServices ContentProvider (distinguish permission denial cleanly)
        val gsfId = try {
            val uri = Uri.parse("content://com.google.android.gsf.gservices")
            context.contentResolver.query(uri, null, null, arrayOf("android_id"), null)?.use { c ->
                if (c.moveToFirst() && c.columnCount >= 2) {
                    val raw = c.getString(1)?.trim()
                    val asLong = raw?.toLongOrNull()
                    when {
                        asLong != null -> asLong.toString(16).uppercase(Locale.US)
                        !raw.isNullOrBlank() -> raw
                        else -> "—"
                    }
                } else "—"
            } ?: "—"
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            "Butuh izin sistem (READ_GSERVICES)"
        } catch (_: Exception) {
            "—"
        }

        // Widevine Device Unique ID (always release MediaDrm in finally!)
        val wvUniqueId = run {
            var drm: MediaDrm? = null
            try {
                drm = MediaDrm(WIDEVINE_UUID)
                val bytes = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID)
                bytes.joinToString("") { "%02x".format(it) }.uppercase(Locale.US).ifBlank { "—" }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "—"
            } finally {
                try {
                    if (drm != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) drm.close()
                        else @Suppress("DEPRECATION") drm.release()
                    }
                } catch (_: Exception) {
                }
            }
        }

        // 1. Prefer TelephonyManager API where permitted (cleanly ignored on SecurityException)
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        var apiImei1 = ""
        var apiImei2 = ""
        var apiImsi = ""
        var apiIccid = ""
        var apiMsisdn = ""
        var apiSubId: Int? = null
        if (tm != null) {
            apiImei1 = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tm.getImei(0).orEmpty()
                else @Suppress("DEPRECATION") tm.getDeviceId(0).orEmpty()
            } catch (_: Exception) { "" }
            apiImei2 = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tm.getImei(1).orEmpty()
                else @Suppress("DEPRECATION") tm.getDeviceId(1).orEmpty()
            } catch (_: Exception) { "" }
            apiImsi = try { tm.subscriberId.orEmpty() } catch (_: Exception) { "" }
            apiIccid = try { tm.simSerialNumber.orEmpty() } catch (_: Exception) { "" }
            apiMsisdn = try { @Suppress("DEPRECATION") tm.line1Number.orEmpty() } catch (_: Exception) { "" }
        }
        if (sm != null) {
            apiSubId = try {
                @Suppress("DEPRECATION")
                sm.getActiveSubscriptionInfoForSimSlotIndex(0)?.subscriptionId?.takeIf { it > 0 }
            } catch (_: Exception) { null }
        }

        // 2. Single batched root read: resolve active subId dynamically from dumpsys isub,
        //    use genuine SoC die-ID nodes (never android_usb/iSerial!), and avoid hardcoded i32 1.
        val b = DeviceInfoShell.execBatch(
            mapOf(
                "isub_active" to "dumpsys isub 2>/dev/null | grep -m1 'simSlotIndex=0'",
                "isub_dump" to """
                    sub0="${apiSubId ?: ""}"
                    if [ -z "${'$'}sub0" ]; then
                      sub0=$(dumpsys isub 2>/dev/null | grep -m1 'simSlotIndex=0' | grep -oE '(id|subId)=[0-9]+' | head -n 1 | cut -d= -f2)
                    fi
                    if [ -z "${'$'}sub0" ]; then
                      sub0=$(dumpsys isub 2>/dev/null | grep -m1 -E 'mDefaultVoiceSubId=[0-9]+|defaultSubId=[0-9]+' | grep -oE '[0-9]+' | head -n 1)
                    fi
                    echo "SUB0=${'$'}sub0"
                    imei1=$(service call iphonesubinfo 4 i32 0 s16 'com.android.shell' s16 '' 2>/dev/null | grep -o "'[^']*'" | tr -d "'. " | tr -d '\n')
                    [ -z "${'$'}imei1" ] && imei1=$(service call iphonesubinfo 1 s16 'com.android.shell' s16 '' 2>/dev/null | grep -o "'[^']*'" | tr -d "'. " | tr -d '\n')
                    imei2=$(service call iphonesubinfo 4 i32 1 s16 'com.android.shell' s16 '' 2>/dev/null | grep -o "'[^']*'" | tr -d "'. " | tr -d '\n')
                    echo "IMEI1=${'$'}imei1"
                    echo "IMEI2=${'$'}imei2"
                    case "${'$'}sub0" in
                      ''|*[!0-9]*) ;;
                      *)
                        imsi=$(service call iphonesubinfo 8 i32 "${'$'}sub0" s16 'com.android.shell' s16 '' 2>/dev/null | grep -o "'[^']*'" | tr -d "'. " | tr -d '\n')
                        iccid=$(service call iphonesubinfo 12 i32 "${'$'}sub0" s16 'com.android.shell' s16 '' 2>/dev/null | grep -o "'[^']*'" | tr -d "'. " | tr -d '\n')
                        msisdn=$(service call iphonesubinfo 16 i32 "${'$'}sub0" s16 'com.android.shell' s16 '' 2>/dev/null | grep -o "'[^']*'" | tr -d "'. " | tr -d '\n')
                        echo "IMSI=${'$'}imsi"
                        echo "ICCID=${'$'}iccid"
                        echo "MSISDN=${'$'}msisdn"
                        ;;
                    esac
                """.trimIndent(),
                "chip_id" to """
                    for f in /sys/devices/soc0/serial_number /proc/chip/id /sys/devices/platform/soc/soc_info/chip_id /sys/devices/system/chip-id /sys/class/efuse/chip_id; do
                      if [ -r "${'$'}f" ]; then
                        v=$(head -c 64 "${'$'}f" 2>/dev/null | tr -d '\0\r\n ')
                        if [ -n "${'$'}v" ] && [ "${'$'}v" != "0" ] && [ "${'$'}v" != "0x0" ]; then
                          echo "${'$'}v"
                          break
                        fi
                      fi
                    done 2>/dev/null
                """.trimIndent(),
                "bt_mac" to "settings get secure bluetooth_address 2>/dev/null"
            )
        )

        fun cleanDigits(raw: String?, minLen: Int = 8, maxLen: Int = 24): String {
            val r = raw.orEmpty()
            if (r.isBlank() || r.contains("Parcel", true) || r.contains("Exception", true) ||
                r.contains("Error", true) || r.contains("****") || r.equals("null", true)
            ) return "—"
            val s = r.replace(Regex("[^0-9+]"), "")
            return if (s.length in minLen..maxLen) s else "—"
        }

        val kv = b["isub_dump"].orEmpty().associate { line ->
            val eq = line.indexOf('=')
            if (eq > 0) line.substring(0, eq) to line.substring(eq + 1) else "" to ""
        }
        val isubLine = b["isub_active"]?.firstOrNull().orEmpty()

        val imei1 = cleanDigits(apiImei1, 14, 16)
            .let { if (it == "—") cleanDigits(kv["IMEI1"], 14, 16) else it }
        val imei2Raw = cleanDigits(apiImei2, 14, 16)
            .let { if (it == "—") cleanDigits(kv["IMEI2"], 14, 16) else it }
        val imei2 = if (imei2Raw == imei1) "—" else imei2Raw
        val imsi = cleanDigits(apiImsi, 14, 15).let { v ->
            if (v != "—") v else cleanDigits(kv["IMSI"], 14, 15)
        }.let { v ->
            if (v != "—") v else cleanDigits(Regex("imsi=([^\\s\\],]+)").find(isubLine)?.groupValues?.get(1), 14, 15)
        }
        val iccid = cleanDigits(apiIccid, 18, 22).let { v ->
            if (v != "—") v else cleanDigits(kv["ICCID"], 18, 22)
        }.let { v ->
            if (v != "—") v else cleanDigits(Regex("iccId=([^\\s\\],]+)").find(isubLine)?.groupValues?.get(1), 18, 22)
        }
        val msisdn = cleanDigits(apiMsisdn, 7, 16).let { v ->
            if (v != "—") v else cleanDigits(kv["MSISDN"], 7, 16)
        }
        val serial = DeviceInfoShell.getProp("ro.boot.serialno")
            .ifBlank { DeviceInfoShell.getProp("ro.serialno") }
            .ifBlank { "—" }
        val chipDie = b["chip_id"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }
        val btMacRaw = b["bt_mac"]?.firstOrNull()?.trim().orEmpty()
        val btMac = if (btMacRaw.contains(":") && btMacRaw != "02:00:00:00:00:00" && btMacRaw != "null") btMacRaw else "—"

        return SensitiveIdsBundle(
            imei1 = imei1,
            imei2 = imei2,
            imsi = imsi,
            iccid = iccid,
            phoneNumber = msisdn,
            androidIdSsaid = ssaid,
            gsfIdReal = gsfId,
            hardwareSerial = serial,
            chipDieId = chipDie,
            bluetoothMac = btMac,
            widevineDeviceId = wvUniqueId
        )
    }

    /**
     * Strictly on-demand Public IP (WAN) & ISP/ASN lookup. Never called automatically.
     */
    fun fetchPublicIpOnDemand(): String {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://ipinfo.io/json").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "LynxCompanion/7.0")
            }
            if (conn.responseCode != 200) return "Gagal (HTTP ${conn.responseCode})"
            val cType = conn.contentType.orEmpty()
            if (cType.isNotBlank() && !cType.contains("json", ignoreCase = true)) return "Gagal (Tipe respons tidak valid)"
            if (conn.contentLengthLong > MAX_IPINFO_BYTES) return "Gagal (Respons > 64 KB)"
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > MAX_IPINFO_BYTES) return "Gagal (Respons > 64 KB)"
                    out.write(buf, 0, read)
                }
            }
            val json = JSONObject(out.toString(Charsets.UTF_8.name()))
            val ip = json.optString("ip", "—")
            val org = json.optString("org", "")
            val city = json.optString("city", "")
            val country = json.optString("country", "")
            val loc = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
            listOf(ip, org, loc).filter { it.isNotBlank() }.joinToString(" · ")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Offline / Gagal (${e.javaClass.simpleName})"
        } finally {
            conn?.disconnect()
        }
    }

    data class SystemForensicsBundle(
        val uptimeAndDeepSleep: String,
        val kernelPageSize: String,
        val kernelMitigations: String,
        val mainlineAndApex: String,
        val caCertificatesSummary: String,
        val bootloaderFrpStatus: String,
        val debuggingRiskSummary: String,
        val trebleGsiRecommendation: String,
        val gkiKmiStatus: String,
        val schedulerAndTcp: String,
        val tzdataAndFonts: String,
        val kernelConfigItems: List<DetailSheetItem>,
        val modulePropOverrides: List<DetailSheetItem>
    )

    fun probeSystemForensics(context: Context): SystemForensicsBundle {
        // Uptime & Deep Sleep
        val elapsedMs = SystemClock.elapsedRealtime()
        val awakeMs = SystemClock.uptimeMillis()
        val sleepMs = (elapsedMs - awakeMs).coerceAtLeast(0L)
        val sleepPct = if (elapsedMs > 0) (sleepMs * 100.0) / elapsedMs else 0.0
        val uptimeStr = "${DeviceInfoShell.formatDurationSeconds(elapsedMs / 1000L)} · Deep Sleep ${String.format(Locale.US, "%.1f%%", sleepPct)}"

        // Page size (4 KB vs 16 KB)
        val pageSizeBytes = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrDefault(4096L)
        val pageSizeStr = "${pageSizeBytes / 1024L} KB" + if (pageSizeBytes >= 16384L) " (Android 15 16KB Ready)" else " (Standard)"

        // CA Certificates (System vs User) — distinguish failure honestly!
        val caSummary = try {
            val ks = KeyStore.getInstance("AndroidCAStore")
            ks.load(null)
            var sysCa = 0
            var userCa = 0
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val a = aliases.nextElement()
                if (a.startsWith("user:")) userCa++ else sysCa++
            }
            "$sysCa System CA · $userCa User CA" + if (userCa > 0) " (Cek Proxy/MITM)" else " (Bersih)"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Gagal membaca AndroidCAStore (${e.javaClass.simpleName})"
        }

        // Debugging / Anti-Cheat Risk Audit
        val cr = context.contentResolver
        val adbEnabled = runCatching { Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) }.getOrDefault(0) == 1
        val devEnabled = runCatching { Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) }.getOrDefault(0) == 1
        val wirelessAdb = runCatching { Settings.Global.getInt(cr, "adb_wifi_enabled", 0) }.getOrDefault(0) == 1
        val oemUnlock = DeviceInfoShell.getProp("sys.oem_unlock_allowed") == "1"
        val debugRisks = buildList {
            if (adbEnabled) add("USB Debugging (ADB)")
            if (wirelessAdb) add("Wireless ADB")
            if (devEnabled) add("Developer Options")
            if (oemUnlock) add("OEM Unlocking")
        }
        val debugRiskStr = if (debugRisks.isEmpty()) "Bersih (Semua debugging nonaktif)" else "Aktif: ${debugRisks.joinToString(", ")}"

        // Bootloader & FRP partition path (ro.frp.pst is partition path, NOT lock status!)
        val flashLocked = DeviceInfoShell.getProp("ro.boot.flash.locked")
        val frpPst = DeviceInfoShell.getProp("ro.frp.pst").ifBlank { "—" }
        val blFrpStr = "FlashLocked=${flashLocked.ifBlank { "?" }} · OEMUnlock=${if (oemUnlock) "Diizinkan" else "Terkunci"} · FRP Partition=$frpPst"

        // Treble & GSI Compatibility Analyzer (honor a-only vs ab; stop mapping vndk.lite to v/g!)
        val abUpdate = DeviceInfoShell.getProp("ro.build.ab_update").equals("true", true)
        val sar = DeviceInfoShell.getProp("ro.build.system_root_image").equals("true", true) ||
            DeviceInfoShell.getProp("ro.boot.dynamic_partitions").equals("true", true)
        val vndk = DeviceInfoShell.getProp("ro.vndk.version").ifBlank { "—" }
        val arch = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "arm64" else "arm"
        val isAbOrSar = abUpdate || sar
        val slotChar = if (isAbOrSar) "b" else "a"
        val slotType = if (isAbOrSar) "ab (System-as-Root)" else "a-only"
        val vndkNote = when {
            Build.VERSION.SDK_INT >= 35 && vndk == "—" -> "VNDK Deprecated (Android 15+)"
            Build.VERSION.SDK_INT >= 35 -> "VNDK $vndk (Deprecated di Android 15+)"
            else -> "VNDK $vndk"
        }
        val gsiCode = "${arch}_${slotChar}[v/g]N ($slotType · $vndkNote · v=Vanilla/g=GApps)"

        // Mainline / APEX + Kernel Config + Explicitly Labeled Scheduler/TCP/Mitigations + Active Module Props
        val b = DeviceInfoShell.execBatch(
            mapOf(
                "apex_cnt" to "ls -d /apex/* 2>/dev/null | wc -l",
                "tcp" to "cat /proc/sys/net/ipv4/tcp_congestion_control 2>/dev/null",
                "sched" to """
                    echo "EAS=$(cat /proc/sys/kernel/sched_energy_aware 2>/dev/null)"
                    echo "UCLAMP_MIN=$(cat /proc/sys/kernel/sched_util_clamp_min 2>/dev/null)"
                """.trimIndent(),
                "kconfig" to "if [ -r /proc/config.gz ]; then zcat /proc/config.gz 2>/dev/null | grep -E '^(CONFIG_HZ=|CONFIG_PREEMPT|CONFIG_LTO_CLANG|CONFIG_BPF_SYSCALL|CONFIG_EROFS_FS|CONFIG_F2FS_FS|CONFIG_TCP_CONG_BBR|CONFIG_KSU|CONFIG_SUSFS|CONFIG_SECCOMP|CONFIG_RANDOMIZE_BASE|CONFIG_ARM64_PAGE_SHIFT)' | head -n 30; fi",
                "mod_props" to """
                    for m in /data/adb/modules/*; do
                      [ -d "${'$'}m" ] || continue
                      [ -f "${'$'}m/disable" ] && continue
                      [ -f "${'$'}m/remove" ] && continue
                      [ -f "${'$'}m/system.prop" ] || continue
                      grep -vE '^[[:space:]]*#|^[[:space:]]*${'$'}' "${'$'}m/system.prop" 2>/dev/null | head -n 25 | while IFS= read -r l; do
                        echo "${'$'}{m##*/}|${'$'}l"
                      done
                    done 2>/dev/null | head -n 100
                """.trimIndent(),
                "fonts" to "ls /system/fonts/*.ttf /system/fonts/*.otf 2>/dev/null | wc -l",
                "tzdata" to "for f in /apex/com.android.tzdata/etc/tz/tz_version /system/usr/share/zoneinfo/tz_version; do [ -r \"\$f\" ] && head -n 1 \"\$f\" 2>/dev/null && break; done",
                "kver" to "uname -r 2>/dev/null",
                "mitig" to """
                    echo "KPTR=$(cat /proc/sys/kernel/kptr_restrict 2>/dev/null)"
                    echo "USER_ASLR=$(cat /proc/sys/kernel/randomize_va_space 2>/dev/null)"
                    cmdline=$(cat /proc/cmdline 2>/dev/null)
                    case "${'$'}cmdline" in *nokaslr*) echo "CMD_NOKASLR=1" ;; *) echo "CMD_NOKASLR=0" ;; esac
                """.trimIndent()
            )
        )

        val apexCnt = b["apex_cnt"]?.firstOrNull()?.trim()?.toIntOrNull() ?: 0
        val mainlineVer = try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo("com.google.android.modulemetadata", PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo("com.google.android.modulemetadata", 0)
            }
            info.versionName.orEmpty().ifBlank { "—" }
        } catch (_: Exception) {
            "—"
        }
        val mainlineStr = "Play System: $mainlineVer · $apexCnt APEX"

        val kver = b["kver"]?.firstOrNull().orEmpty()
        val gkiMatch = Regex("android(\\d+)-(\\d+)").find(kver)
        val gkiStr = if (gkiMatch != null) "GKI (${gkiMatch.value})" else "Non-GKI / Vendor Kernel ($kver)"

        val tcp = b["tcp"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }
        val schedKv = b["sched"].orEmpty().associate { l ->
            val eq = l.indexOf('=')
            if (eq > 0) l.substring(0, eq) to l.substring(eq + 1).trim() else "" to ""
        }
        val easVal = schedKv["EAS"].orEmpty()
        val uclampMinVal = schedKv["UCLAMP_MIN"].orEmpty()
        val schedParts = buildList {
            if (easVal.isNotBlank()) add("EAS=$easVal")
            if (uclampMinVal.isNotBlank()) add("uclamp_min=$uclampMinVal")
        }
        val schedStr = "TCP: $tcp" + if (schedParts.isNotEmpty()) " · ${schedParts.joinToString(" ")}" else ""

        val kconfigItems = b["kconfig"].orEmpty().mapNotNull { line ->
            val eq = line.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            DetailSheetItem(label = line.substring(0, eq), value = line.substring(eq + 1), mono = true)
        }
        val kconfigMap = kconfigItems.associate { it.label to it.value }

        val modProps = b["mod_props"].orEmpty().mapNotNull { line ->
            val sep = line.indexOf('|')
            if (sep <= 0) return@mapNotNull null
            val mod = line.substring(0, sep)
            val kv = line.substring(sep + 1)
            val eq = kv.indexOf('=')
            if (eq > 0) {
                DetailSheetItem(label = kv.substring(0, eq).trim(), value = kv.substring(eq + 1).trim(), tag = mod, mono = true)
            } else {
                DetailSheetItem(label = kv.trim(), value = "", tag = mod, mono = true)
            }
        }

        val fontsCnt = b["fonts"]?.firstOrNull()?.trim().orEmpty().ifBlank { "—" }
        val tzRaw = b["tzdata"]?.firstOrNull()?.trim().orEmpty()
        val tzVer = tzRaw.split("|").getOrNull(1)?.trim().orEmpty().ifBlank { tzRaw.ifBlank { "—" } }
        val tzFontsStr = "tzdata $tzVer · $fontsCnt system fonts"

        val mitigKv = b["mitig"].orEmpty().associate { l ->
            val eq = l.indexOf('=')
            if (eq > 0) l.substring(0, eq) to l.substring(eq + 1).trim() else "" to ""
        }
        val kptr = mitigKv["KPTR"].orEmpty().ifBlank { "—" }
        val userAslr = mitigKv["USER_ASLR"].orEmpty()
        val userAslrText = when (userAslr) {
            "2" -> "Full (2)"
            "1" -> "Conservative (1)"
            "0" -> "Off (0)"
            "" -> "—"
            else -> userAslr
        }
        val nokaslr = mitigKv["CMD_NOKASLR"] == "1"
        val kaslrText = when {
            nokaslr -> "Off (nokaslr)"
            kconfigMap["CONFIG_RANDOMIZE_BASE"] == "y" -> "Aktif (CONFIG_RANDOMIZE_BASE=y)"
            kconfigMap["CONFIG_RANDOMIZE_BASE"] == "n" -> "Nonaktif (CONFIG_RANDOMIZE_BASE=n)"
            else -> "Tidak diekspos"
        }
        val mitigStr = "Kernel KASLR=$kaslrText · Userspace ASLR=$userAslrText · kptr_restrict=$kptr"

        return SystemForensicsBundle(
            uptimeAndDeepSleep = uptimeStr,
            kernelPageSize = pageSizeStr,
            kernelMitigations = mitigStr,
            mainlineAndApex = mainlineStr,
            caCertificatesSummary = caSummary,
            bootloaderFrpStatus = blFrpStr,
            debuggingRiskSummary = debugRiskStr,
            trebleGsiRecommendation = gsiCode,
            gkiKmiStatus = gkiStr,
            schedulerAndTcp = schedStr,
            tzdataAndFonts = tzFontsStr,
            kernelConfigItems = kconfigItems,
            modulePropOverrides = modProps
        )
    }

    data class SocExtrasBundle(
        val npuDspHardware: String,
        val cpuIdleSummary: String,
        val bogomipsAndRev: String,
        val nnapiAndOpenCl: String,
        val coolingDevices: List<DetailSheetItem>
    )

    fun probeSocExtras(cpuinfoLines: List<String>): SocExtrasBundle {
        val b = DeviceInfoShell.execBatch(
            mapOf(
                "npu" to "ls -d /dev/mdla* /dev/apusys* /dev/vpu* /dev/adsprpc-smd /dev/cdsprpc-smd /sys/class/misc/apusys* 2>/dev/null | head -n 6",
                "cpuidle" to """
                    echo "DRV=$(cat /sys/devices/system/cpu/cpuidle/current_driver 2>/dev/null)"
                    echo "GOV=$(cat /sys/devices/system/cpu/cpuidle/current_governor 2>/dev/null)"
                    states=""
                    for s in /sys/devices/system/cpu/cpu0/cpuidle/state*/name; do
                      [ -r "${'$'}s" ] || continue
                      read -r n < "${'$'}s" 2>/dev/null
                      [ -n "${'$'}n" ] && states="${'$'}states${'$'}n,"
                    done
                    echo "STATES=${'$'}states"
                """.trimIndent(),
                "opencl" to """
                    icd=$(ls /vendor/etc/OpenCL/vendors/*.icd /system/vendor/etc/OpenCL/vendors/*.icd 2>/dev/null | head -n 1)
                    lib=$(ls /vendor/lib64/libOpenCL.so /system/vendor/lib64/libOpenCL.so 2>/dev/null | head -n 1)
                    echo "ICD=${'$'}icd"
                    echo "LIB=${'$'}lib"
                """.trimIndent(),
                "cooling" to "for c in /sys/class/thermal/cooling_device*; do [ -f \"\$c/type\" ] || continue; read -r tp < \"\$c/type\" 2>/dev/null; read -r cur < \"\$c/cur_state\" 2>/dev/null; read -r mx < \"\$c/max_state\" 2>/dev/null; echo \"\${c##*/}|\$tp|\$cur|\$mx\"; done 2>/dev/null | head -n 40"
            )
        )
        val npuList = b["npu"].orEmpty().map { it.substringAfterLast('/') }.distinct()
        val npuStr = if (npuList.isNotEmpty()) npuList.joinToString(", ") else "Tidak terdeteksi / Terintegrasi"

        val idleKv = b["cpuidle"].orEmpty().associate { l ->
            val eq = l.indexOf('=')
            if (eq > 0) l.substring(0, eq) to l.substring(eq + 1).trim() else "" to ""
        }
        val idleDrv = idleKv["DRV"].orEmpty()
        val idleGov = idleKv["GOV"].orEmpty()
        val idleStates = idleKv["STATES"].orEmpty().trimEnd(',')
        val idleStr = buildList {
            if (idleDrv.isNotBlank()) add(idleDrv)
            if (idleGov.isNotBlank()) add("Gov: $idleGov")
            if (idleStates.isNotBlank()) add("States: $idleStates")
        }.joinToString(" · ").ifBlank { "Tidak diekspos kernel" }

        val bogo = cpuinfoLines.firstOrNull { it.startsWith("BogoMIPS", true) }?.substringAfter(":")?.trim().orEmpty()
        val rev = cpuinfoLines.firstOrNull { it.startsWith("CPU revision", true) }?.substringAfter(":")?.trim().orEmpty()
        val variant = cpuinfoLines.firstOrNull { it.startsWith("CPU variant", true) }?.substringAfter(":")?.trim().orEmpty()
        val bogoStr = buildList {
            if (bogo.isNotBlank()) add("BogoMIPS $bogo")
            if (variant.isNotBlank()) add("Variant $variant")
            if (rev.isNotBlank()) add("Rev $rev")
        }.joinToString(" · ").ifBlank { "—" }

        val oclKv = b["opencl"].orEmpty().associate { l ->
            val eq = l.indexOf('=')
            if (eq > 0) l.substring(0, eq) to l.substring(eq + 1).trim() else "" to ""
        }
        val openClIcd = oclKv["ICD"]?.takeIf { it.isNotBlank() }
        val hasOpenClLib = !oclKv["LIB"].isNullOrBlank()
        val openClLabel = when {
            openClIcd != null -> "ICD Tersedia (${openClIcd.substringAfterLast('/')})"
            hasOpenClLib -> "libOpenCL.so ada (tanpa .icd)"
            else -> "Tidak ada"
        }
        val nnapiVer = when {
            Build.VERSION.SDK_INT >= 35 -> "NNAPI Deprecated (API ${Build.VERSION.SDK_INT}; gunakan LiteRT)"
            Build.VERSION.SDK_INT == 34 -> "NNAPI 1.3+ (API 34)"
            Build.VERSION.SDK_INT >= 31 -> "NNAPI 1.3 (API ${Build.VERSION.SDK_INT})"
            Build.VERSION.SDK_INT == 30 -> "NNAPI 1.3"
            Build.VERSION.SDK_INT == 29 -> "NNAPI 1.2"
            else -> "NNAPI 1.1"
        }
        val nnapiStr = "$nnapiVer · OpenCL: $openClLabel"

        val cooling = b["cooling"].orEmpty().mapNotNull { l ->
            val p = l.split("|")
            if (p.size < 4 || p[1].isBlank()) return@mapNotNull null
            DetailSheetItem(
                label = "${p[1]} (${p[0]})",
                value = "State aktif: ${p[2]} / Max ${p[3]}",
                tag = "${p[2]}/${p[3]}",
                mono = true
            )
        }

        return SocExtrasBundle(npuStr, idleStr, bogoStr, nnapiStr, cooling)
    }

    data class MemoryExtrasBundle(
        val psiSummary: String,
        val vmTuningSummary: String,
        val storageEncryptionDetail: String,
        val dataInodesSummary: String
    )

    fun probeMemoryExtras(): MemoryExtrasBundle {
        val b = DeviceInfoShell.execBatch(
            mapOf(
                "psi" to """
                    for p in cpu io memory; do
                      [ -r "/proc/pressure/${'$'}p" ] || continue
                      while IFS= read -r pl; do
                        [ -n "${'$'}pl" ] && echo "${'$'}p|${'$'}pl"
                      done < "/proc/pressure/${'$'}p"
                    done 2>/dev/null
                """.trimIndent(),
                "vm" to """
                    echo "VFS=$(cat /proc/sys/vm/vfs_cache_pressure 2>/dev/null)"
                    echo "DIRTY=$(cat /proc/sys/vm/dirty_ratio 2>/dev/null)"
                    echo "MINFREE=$(cat /proc/sys/vm/min_free_kbytes 2>/dev/null)"
                """.trimIndent(),
                "inodes" to "df -Pi /data 2>/dev/null | tail -n 1",
                "mount_data" to "grep ' /data ' /proc/mounts 2>/dev/null | head -n 1"
            )
        )
        val psiGrouped = LinkedHashMap<String, MutableList<String>>()
        for (l in b["psi"].orEmpty()) {
            val p = l.split("|", limit = 2)
            if (p.size < 2) continue
            val kind = p[1].trim().substringBefore(" ")
            val avg10 = Regex("avg10=([0-9.]+)").find(p[1])?.groupValues?.get(1) ?: continue
            if (kind == "some" || kind == "full") {
                psiGrouped.getOrPut(p[0].uppercase(Locale.US)) { mutableListOf() }.add("$kind ${avg10}%")
            }
        }
        val psiStr = psiGrouped.entries.joinToString(" · ") { (res, vals) ->
            "$res ${vals.joinToString(" / ")}"
        }.ifBlank { "PSI tidak aktif di kernel" }

        val vmKv = b["vm"].orEmpty().associate { l ->
            val eq = l.indexOf('=')
            if (eq > 0) l.substring(0, eq) to l.substring(eq + 1).trim() else "" to ""
        }
        val vmStr = buildList {
            vmKv["VFS"]?.takeIf { it.isNotBlank() }?.let { add("vfs=$it") }
            vmKv["DIRTY"]?.takeIf { it.isNotBlank() }?.let { add("dirty=${it}%") }
            vmKv["MINFREE"]?.takeIf { it.isNotBlank() }?.let { add("min_free=${it}KB") }
        }.joinToString(" ").ifBlank { "—" }

        val inodeParts = b["inodes"]?.firstOrNull()?.trim()?.split(Regex("\\s+")).orEmpty()
        val inodeStr = if (inodeParts.size >= 5) {
            "Terpakai ${inodeParts[2]} / ${inodeParts[1]} (${inodeParts[4]} · Sisa ${inodeParts[3]})"
        } else "—"

        val dataMount = b["mount_data"]?.firstOrNull().orEmpty()
        val cryptoType = DeviceInfoShell.getProp("ro.crypto.type").ifBlank { "—" }
        val fbeVer = DeviceInfoShell.getProp("ro.crypto.volume.filenames_mode")
        val encFlags = buildList {
            add(cryptoType.uppercase(Locale.US))
            if (fbeVer.isNotBlank()) add(fbeVer)
            if (dataMount.contains("inlinecrypt")) add("inlinecrypt")
            if (dataMount.contains("discard")) add("TRIM/discard")
        }.joinToString(" · ")

        return MemoryExtrasBundle(psiStr, vmStr, encFlags, inodeStr)
    }

    fun probeSuperPartitionBreakdown(): List<DetailSheetItem> {
        val lines = DeviceInfoShell.execLines("lpdump 2>/dev/null | grep -E 'Name:|Size:|Total|Free' | head -n 40")
        if (lines.isNotEmpty()) {
            return lines.mapNotNull { l ->
                val clean = l.trim()
                val idx = clean.indexOf(':')
                if (idx <= 0) return@mapNotNull null
                DetailSheetItem(label = clean.substring(0, idx).trim(), value = clean.substring(idx + 1).trim(), mono = true)
            }
        }
        return DeviceInfoShell.execLines(
            "for f in /dev/block/mapper/*; do [ -e \"\$f\" ] || continue; sz=\$(blockdev --getsize64 \"\$f\" 2>/dev/null); [ -n \"\$sz\" ] && echo \"\${f##*/}|\$sz\"; done 2>/dev/null"
        ).mapNotNull { l ->
            val p = l.split("|")
            val bytes = p.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            DetailSheetItem(label = p[0], value = DeviceInfoShell.formatBytes(bytes), tag = "mapper", mono = true)
        }
    }

    data class DriverExtrasBundle(
        val securityHalSummary: String,
        val biometricDetail: String,
        val usbTypeCPortInfo: String,
        val externalPeripherals: String,
        val pcieSdioDevices: List<BusDeviceEntry>
    )

    fun probeDriverExtras(context: Context): DriverExtrasBundle {
        val pm = context.packageManager
        val hasStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        val hasFp = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm.hasSystemFeature(PackageManager.FEATURE_FACE)

        val b = DeviceInfoShell.execBatch(
            mapOf(
                "typec" to "for p in /sys/class/typec/port*; do [ -d \"\$p\" ] || continue; echo \"\${p##*/}|ori=\$(cat \$p/orientation 2>/dev/null)|pwr=\$(cat \$p/power_role 2>/dev/null)|data=\$(cat \$p/data_role 2>/dev/null)\"; done 2>/dev/null",
                "pcie" to "for d in /sys/bus/pci/devices/*; do [ -e \"\$d\" ] || continue; echo \"PCI|\${d##*/}|\$(cat \$d/vendor 2>/dev/null):\$(cat \$d/device 2>/dev/null)\"; done 2>/dev/null",
                "sdio" to "for d in /sys/bus/sdio/devices/*; do [ -e \"\$d\" ] || continue; echo \"SDIO|\${d##*/}|\$(cat \$d/vendor 2>/dev/null):\$(cat \$d/device 2>/dev/null)\"; done 2>/dev/null",
                "gatekeeper" to """
                    gk_svc=$(service list 2>/dev/null | grep -i -m1 'gatekeeper')
                    if [ -n "${'$'}gk_svc" ]; then
                      echo "SVC"
                    elif grep -qi 'android\.hardware\.gatekeeper' /vendor/etc/vintf/manifest*.xml /vendor/etc/vintf/manifest/*.xml /system_ext/etc/vintf/manifest*.xml /system_ext/etc/vintf/manifest/*.xml /odm/etc/vintf/manifest*.xml /odm/etc/vintf/manifest/*.xml 2>/dev/null; then
                      echo "VINTF"
                    else
                      echo "UNKNOWN"
                    fi
                """.trimIndent()
            )
        )

        val gkStatus = b["gatekeeper"]?.firstOrNull()?.trim().orEmpty()
        val secHal = buildList {
            add(if (hasStrongBox) "StrongBox Hardware" else "TEE Keymaster/KeyMint")
            when (gkStatus) {
                "SVC", "VINTF" -> add("Gatekeeper HAL ($gkStatus)")
                else -> add("Gatekeeper: Tidak terdeteksi")
            }
        }.joinToString(" · ")

        val bioStr = buildList {
            if (hasFp) add("Fingerprint")
            if (hasFace) add("Face Unlock")
        }.joinToString(" · ").ifBlank { "Tidak ada biometrik" }

        val typecStr = b["typec"]?.firstOrNull()?.trim().orEmpty().ifBlank { "Tidak diekspos (/sys/class/typec)" }

        val peripherals = runCatching {
            InputDevice.getDeviceIds().toList().mapNotNull { id ->
                val d = InputDevice.getDevice(id) ?: return@mapNotNull null
                if (d.isVirtual) return@mapNotNull null
                val src = d.sources
                val kind = when {
                    (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD -> "Gamepad"
                    (src and InputDevice.SOURCE_STYLUS) == InputDevice.SOURCE_STYLUS -> "Stylus"
                    d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC -> "Keyboard Fisik"
                    else -> null
                }
                kind?.let { "${d.name} ($it)" }
            }.distinct()
        }.getOrDefault(emptyList())
        val periphStr = if (peripherals.isEmpty()) "Tidak ada perangkat eksternal tersambung" else peripherals.joinToString(", ")

        val busList = (b["pcie"].orEmpty() + b["sdio"].orEmpty()).mapNotNull { l ->
            val p = l.split("|")
            if (p.size < 3) return@mapNotNull null
            BusDeviceEntry(name = "${p[0]} ${p[1]}", busAddress = p[0], detail = "Vendor:Device ${p[2]}")
        }

        return DriverExtrasBundle(secHal, bioStr, typecStr, periphStr, busList)
    }

    data class DisplayAudioExtrasBundle(
        val backlightAndColorMode: String,
        val displayPipelineHwc: String,
        val audioHardwareLatency: String,
        val extraDrmSupport: String,
        val videoDecodeMatrix: List<String>
    )

    fun probeDisplayAudioExtras(context: Context, codecMimeList: List<Pair<String, Boolean>>): DisplayAudioExtrasBundle {
        val pm = context.packageManager
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        // Do NOT fabricate "48000" Hz when system property is unavailable
        val sampleRate = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE).orEmpty().ifBlank { "—" }
        val framesBuf = am?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER).orEmpty().ifBlank { "—" }
        val proAudio = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)
        val lowLat = pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)
        val micCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { am?.microphones?.size ?: 0 }.getOrDefault(0)
        } else 0
        val audioLatStr = buildList {
            val srPart = if (sampleRate == "—") "Sample Rate: —" else "$sampleRate Hz"
            add("$srPart · Buffer $framesBuf frames")
            if (lowLat) add("Low-Latency")
            if (proAudio) add("Pro Audio")
            if (micCount > 0) add("$micCount Mic")
        }.joinToString(" · ")

        val playReady = runCatching { MediaDrm.isCryptoSchemeSupported(PLAYREADY_UUID) }.getOrDefault(false)
        val wisePlay = runCatching { MediaDrm.isCryptoSchemeSupported(WISEPLAY_UUID) }.getOrDefault(false)
        val extraDrm = "PlayReady: ${if (playReady) "Didukung" else "Tidak"} · WisePlay: ${if (wisePlay) "Didukung" else "Tidak"}"

        fun hasHw(mime: String) = codecMimeList.any { it.first.contains(mime, true) && it.second }
        fun hasAny(mime: String) = codecMimeList.any { it.first.contains(mime, true) }
        val matrix = listOf(
            "AV1: " + when { hasHw("av01") -> "HW"; hasAny("av01") -> "SW"; else -> "Tidak" },
            "HEVC/H.265: " + when { hasHw("hevc") -> "HW"; hasAny("hevc") -> "SW"; else -> "Tidak" },
            "VP9: " + when { hasHw("vp9") -> "HW"; hasAny("vp9") -> "SW"; else -> "Tidak" },
            "AVC/H.264: " + when { hasHw("avc") -> "HW"; hasAny("avc") -> "SW"; else -> "Tidak" },
            "Dolby Vision: " + if (hasAny("dolby-vision")) "Didukung" else "Tidak"
        )

        val bl = DeviceInfoShell.execBatch(
            mapOf(
                "bl" to "for d in /sys/class/backlight/* /sys/class/leds/lcd-backlight /sys/class/leds/*backlight*; do [ -d \"\$d\" ] && [ -r \"\$d/brightness\" ] && echo \"\${d##*/}: \$(cat \$d/brightness 2>/dev/null) / \$(cat \$d/max_brightness 2>/dev/null)\" && break; done 2>/dev/null"
            )
        )
        val blStr = bl["bl"]?.firstOrNull()?.trim().orEmpty().ifBlank { "Dikontrol panel LCM" }
        val hwcStr = DeviceInfoShell.getProp("ro.hardware.hwcomposer").ifBlank { "HWComposer Android" }

        return DisplayAudioExtrasBundle(blStr, hwcStr, audioLatStr, extraDrm, matrix)
    }

    data class BatteryExtrasBundle(
        val fastChargeProtocol: String,
        val vbusIbusReading: String,
        val topWakelocks: List<DetailSheetItem>
    )

    fun probeBatteryExtras(): BatteryExtrasBundle {
        val b = DeviceInfoShell.execBatch(
            mapOf(
                "fc" to "for p in /sys/class/power_supply/usb/real_type /sys/class/power_supply/usb/usb_type /sys/class/power_supply/charger/type /sys/class/power_supply/mtk-master-charger/type; do [ -r \"\$p\" ] && v=\$(cat \"\$p\" 2>/dev/null) && [ -n \"\$v\" ] && [ \"\$v\" != \"Unknown\" ] && echo \"\$v\" && break; done",
                "vbus" to """
                    for p in /sys/class/power_supply/usb/voltage_now /sys/class/power_supply/charger/voltage_now; do
                      if [ -r "${'$'}p" ]; then
                        v=$(cat "${'$'}p" 2>/dev/null | tr -d ' \r\n')
                        [ -n "${'$'}v" ] && echo "${'$'}p|${'$'}v" && break
                      fi
                    done
                """.trimIndent(),
                "ibus" to """
                    for p in /sys/class/power_supply/usb/current_now /sys/class/power_supply/charger/current_now; do
                      if [ -r "${'$'}p" ]; then
                        v=$(cat "${'$'}p" 2>/dev/null | tr -d ' \r\n')
                        [ -n "${'$'}v" ] && echo "${'$'}p|${'$'}v" && break
                      fi
                    done
                """.trimIndent(),
                "wake" to "if [ -r /sys/kernel/debug/wakeup_sources ]; then awk 'NR>1 && \$7>0 {print \$1\"|\"\$6\"|\"\$7}' /sys/kernel/debug/wakeup_sources 2>/dev/null | sort -t'|' -k3 -nr | head -n 15; elif [ -d /sys/class/wakeup ]; then for w in /sys/class/wakeup/wakeup*; do [ -r \"\$w/total_time_ms\" ] || continue; read -r t < \"\$w/total_time_ms\" 2>/dev/null; [ \"\${t:-0}\" -gt 0 ] 2>/dev/null && read -r n < \"\$w/name\" 2>/dev/null && echo \"\$n|0|\$t\"; done | sort -t'|' -k3 -nr | head -n 15; fi"
            )
        )
        val vbusParts = b["vbus"]?.firstOrNull()?.split("|", limit = 2).orEmpty()
        val vbusPath = vbusParts.getOrNull(0).orEmpty()
        val vbusRaw = vbusParts.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
        val ibusParts = b["ibus"]?.firstOrNull()?.split("|", limit = 2).orEmpty()
        val ibusPath = ibusParts.getOrNull(0).orEmpty()
        val ibusRaw = ibusParts.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L

        val vbusIsMicro = vbusRaw > 100_000L
        val vbusVolts = if (vbusIsMicro) vbusRaw / 1_000_000.0 else vbusRaw / 1000.0
        val sameNode = vbusPath.isNotBlank() && ibusPath.isNotBlank() &&
            vbusPath.substringBeforeLast('/') == ibusPath.substringBeforeLast('/')
        // Linux power_supply ABI specifies µV & µA. Do NOT convert 5000 µA trickle into 5.00 A!
        val ibusIsMicro = when {
            kotlin.math.abs(ibusRaw) > 20_000L -> true // >20 A impossible on USB -> definitely µA
            sameNode -> vbusIsMicro // match voltage_now unit on the exact same power_supply node
            ibusPath.contains("/usb/") || vbusPath.contains("/usb/") -> true // standard USB power_supply ABI
            kotlin.math.abs(ibusRaw) in 1L..10_000L -> false // fallback range guard for mA-reporting charger nodes
            else -> true
        }
        val ibusAmps = if (ibusIsMicro) ibusRaw / 1_000_000.0 else ibusRaw / 1000.0
        val vbusStr = if (vbusVolts >= 0.5) {
            val ampsFmt = if (kotlin.math.abs(ibusAmps) > 0.0 && kotlin.math.abs(ibusAmps) < 0.1) {
                String.format(Locale.US, "%.3f A", ibusAmps)
            } else {
                String.format(Locale.US, "%.2f A", ibusAmps)
            }
            String.format(Locale.US, "%.2f V · %s", vbusVolts, ampsFmt)
        } else "Tidak tercolok (0 V)"
        val fcRaw = b["fc"]?.firstOrNull()?.trim().orEmpty().ifBlank {
            if (vbusVolts < 0.5) "Tidak sedang mengisi" else "Standar / OEM"
        }

        val wakelocks = b["wake"].orEmpty().mapNotNull { l ->
            val p = l.split("|")
            if (p.size < 3 || p[0].isBlank()) return@mapNotNull null
            val ms = p[2].toLongOrNull() ?: 0L
            DetailSheetItem(
                label = p[0],
                value = "Total waktu aktif: ${DeviceInfoShell.formatDurationSeconds(ms / 1000L)}",
                tag = "${ms / 1000L}s",
                mono = true
            )
        }
        return BatteryExtrasBundle(fcRaw, vbusStr, wakelocks)
    }

    fun probeNetworkInterfaces(): List<DetailSheetItem> {
        return DeviceInfoShell.execLines(
            "for d in /sys/class/net/*; do [ -d \"\$d\" ] || continue; n=\${d##*/}; st=\$(cat \$d/operstate 2>/dev/null); rx=\$(cat \$d/statistics/rx_bytes 2>/dev/null); tx=\$(cat \$d/statistics/tx_bytes 2>/dev/null); echo \"\$n|\$st|\$rx|\$tx\"; done 2>/dev/null"
        ).mapNotNull { l ->
            val p = l.split("|")
            if (p.size < 4 || p[0].isBlank()) return@mapNotNull null
            val rx = p[2].toLongOrNull() ?: 0L
            val tx = p[3].toLongOrNull() ?: 0L
            DetailSheetItem(
                label = p[0],
                value = "RX ${DeviceInfoShell.formatBytes(rx)} · TX ${DeviceInfoShell.formatBytes(tx)}",
                tag = p[1].uppercase(Locale.US),
                mono = true
            )
        }
    }
}
