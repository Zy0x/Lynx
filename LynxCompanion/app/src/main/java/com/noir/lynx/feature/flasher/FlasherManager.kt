package com.noir.lynx.feature.flasher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.StatFs
import android.util.Log
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.data.LynxSystemControlRepository
import com.topjohnwu.superuser.Shell
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FlasherManager — Pelaksana dan pemeriksa keamanan untuk pemasangan paket kernel (.zip)
 * maupun citra partisi (.img), pencadangan beserta berkas SHA-256, dan reboot terarah.
 */
object FlasherManager {
    private const val TAG = "LynxFlasherManager"
    const val BACKUP_DIR = "/sdcard/Lynx/backups"

    private const val MIN_BATTERY_SAFE_PERCENT = 30
    private const val MIN_DATA_SAFE_BYTES = 512L * 1024L * 1024L
    private const val MIN_DATA_WARN_BYTES = 1024L * 1024L * 1024L
    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val SAFE_IDENTIFIER_REGEX = Regex("^[a-zA-Z0-9_]+$")

    private val DTBO_MAGIC = byteArrayOf(0xD7.toByte(), 0xB7.toByte(), 0xAB.toByte(), 0x1E.toByte())
    private val FDT_MAGIC = byteArrayOf(0xD0.toByte(), 0x0D.toByte(), 0xFE.toByte(), 0xED.toByte())
    private val SPARSE_MAGIC = byteArrayOf(0x3A.toByte(), 0xFF.toByte(), 0x26.toByte(), 0xED.toByte())

    @Volatile private var cachedActiveSlot: String? = null
    @Volatile private var cachedPartitions: List<PartitionBlockInfo>? = null
    @Volatile private var cachedSlotAvbStatus: SlotAndAvbStatus? = null

    fun isValidSha256(value: String): Boolean = SHA256_REGEX.matches(value.trim())

    private fun sidecarPathFor(imagePath: String): String = "$imagePath.sha256"

    private fun bytesStartWith(data: ByteArray, prefix: ByteArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) {
            if (data[i] != prefix[i]) return false
        }
        return true
    }

    /**
     * Mendeteksi suffix slot boot aktif ("_a", "_b", atau "" pada perangkat non-A/B).
     */
    suspend fun detectActiveSlot(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedActiveSlot != null) {
            return@withContext cachedActiveSlot!!
        }
        val slot = readActiveSlotInternal()
        cachedActiveSlot = slot
        slot
    }

    private fun readActiveSlotInternal(): String {
        return try {
            val prop = Shell.cmd("getprop ro.boot.slot_suffix 2>/dev/null")
                .exec().out.firstOrNull()?.trim().orEmpty()
            if (prop == "_a" || prop == "_b") {
                prop
            } else {
                val cmdline = Shell.cmd("cat /proc/cmdline 2>/dev/null").exec().out.joinToString(" ")
                val match = Regex("androidboot\\.slot_suffix=(_[ab])").find(cmdline)
                val fromCmdline = match?.groupValues?.getOrNull(1).orEmpty()
                if (fromCmdline.isNotBlank()) {
                    fromCmdline
                } else {
                    val bctl = Shell.cmd("command -v bootctl >/dev/null 2>&1 && bootctl get-current-slot 2>/dev/null")
                        .exec().out.firstOrNull()?.trim().orEmpty()
                    when (bctl) {
                        "0" -> "_a"
                        "1" -> "_b"
                        else -> ""
                    }
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Membaca status slot A/B, dukungan partisi dinamis (Fastbootd), dan status AVB/vbmeta
     * secara read-only tanpa mengubah properti atau partisi apa pun.
     */
    suspend fun probeSlotAndAvbStatus(forceRefresh: Boolean = false): SlotAndAvbStatus =
        withContext(Dispatchers.IO) {
            if (!forceRefresh && cachedSlotAvbStatus != null) {
                return@withContext cachedSlotAvbStatus!!
            }

            val script = """
                echo "SLOT:${'$'}(getprop ro.boot.slot_suffix 2>/dev/null)"
                echo "DYN:${'$'}(getprop ro.boot.dynamic_partitions 2>/dev/null)"
                echo "VBMETA_STATE:${'$'}(getprop ro.boot.vbmeta.device_state 2>/dev/null)"
                echo "VB_STATE:${'$'}(getprop ro.boot.verifiedbootstate 2>/dev/null)"
                echo "FLASH_LOCKED:${'$'}(getprop ro.boot.flash.locked 2>/dev/null)"
                echo "VBMETA_DIGEST:${'$'}(getprop ro.boot.vbmeta.digest 2>/dev/null)"
                if command -v bootctl >/dev/null 2>&1; then
                  echo "BOOTCTL:${'$'}(bootctl get-current-slot 2>/dev/null)"
                fi
                echo "CMDLINE:${'$'}(cat /proc/cmdline 2>/dev/null)"
            """.trimIndent()

            var propSlot = ""
            var cmdline = ""
            var bootctlSlot = ""
            var dynRaw = ""
            var vbmetaState = ""
            var vbState = ""
            var flashLocked = ""
            var vbmetaDigest = ""

            try {
                val res = Shell.cmd(script).exec()
                for (raw in res.out) {
                    val idx = raw.indexOf(':')
                    if (idx <= 0) continue
                    val key = raw.substring(0, idx)
                    val valStr = raw.substring(idx + 1).trim()
                    when (key) {
                        "SLOT" -> propSlot = valStr
                        "DYN" -> dynRaw = valStr
                        "VBMETA_STATE" -> vbmetaState = valStr
                        "VB_STATE" -> vbState = valStr
                        "FLASH_LOCKED" -> flashLocked = valStr
                        "VBMETA_DIGEST" -> vbmetaDigest = valStr
                        "BOOTCTL" -> bootctlSlot = valStr
                        "CMDLINE" -> cmdline = valStr
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gagal membaca status slot/AVB: ${e.message}")
            }

            val resolvedSlot = when {
                propSlot == "_a" || propSlot == "_b" -> propSlot
                else -> Regex("androidboot\\.slot_suffix=(_[ab])").find(cmdline)
                    ?.groupValues?.getOrNull(1)
                    ?: when (bootctlSlot) {
                        "0" -> "_a"
                        "1" -> "_b"
                        else -> ""
                    }
            }
            val isAb = resolvedSlot == "_a" || resolvedSlot == "_b"
            val inactive = when (resolvedSlot) {
                "_a" -> "_b"
                "_b" -> "_a"
                else -> ""
            }
            val hasDyn = dynRaw.equals("true", ignoreCase = true) || dynRaw == "1"

            cachedActiveSlot = resolvedSlot
            val status = SlotAndAvbStatus(
                activeSlot = resolvedSlot,
                isAbDevice = isAb,
                inactiveSlot = inactive,
                bootctlCurrentSlot = bootctlSlot,
                hasDynamicPartitions = hasDyn,
                vbmetaDeviceState = vbmetaState.lowercase(Locale.US),
                verifiedBootState = vbState.lowercase(Locale.US),
                flashLocked = flashLocked,
                vbmetaDigestPrefix = vbmetaDigest.take(12)
            )
            cachedSlotAvbStatus = status
            status
        }

    /**
     * Memeriksa kondisi baterai (%) dan ruang kosong /data (GB). Tidak pernah melewati pengecekan
     * secara diam-diam: bila nilai tidak terbaca, peringatan eksplisit tetap ditambahkan.
     */
    suspend fun checkEnvironmentStatus(
        context: Context? = null,
        requiredBackupBytes: Long = 0L
    ): FlashEnvironmentStatus = withContext(Dispatchers.IO) {
        var batteryPct = -1
        var isCharging = false

        // 1. Baca baterai melalui Android BatteryManager (cepat, tanpa root)
        if (context != null) {
            try {
                val sticky = context.applicationContext.registerReceiver(
                    null,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED)
                )
                if (sticky != null) {
                    val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    val status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    if (level >= 0 && scale > 0) {
                        batteryPct = ((level * 100f) / scale).toInt().coerceIn(0, 100)
                    }
                    isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                }
            } catch (_: Exception) {}
        }

        // 2. Fallback root jika sticky intent tidak tersedia
        if (batteryPct !in 0..100) {
            try {
                val capRes = Shell.cmd("cat /sys/class/power_supply/battery/capacity 2>/dev/null").exec()
                val cap = capRes.out.firstOrNull()?.trim()?.toIntOrNull()
                if (cap != null && cap in 0..100) {
                    batteryPct = cap
                }
                val stRes = Shell.cmd("cat /sys/class/power_supply/battery/status 2>/dev/null").exec()
                val st = stRes.out.firstOrNull()?.trim().orEmpty()
                if (st.equals("Charging", true) || st.equals("Full", true)) {
                    isCharging = true
                }
            } catch (_: Exception) {}
        }

        // 3. Baca ruang kosong /data (StatFs lalu fallback root df)
        var dataFreeBytes = -1L
        try {
            val stat = StatFs("/data")
            dataFreeBytes = stat.availableBytes
        } catch (_: Exception) {
            try {
                val dfRes = Shell.cmd("df -k /data 2>/dev/null | tail -n 1").exec()
                val cols = dfRes.out.firstOrNull()?.trim()?.split(Regex("\\s+")).orEmpty()
                if (cols.size >= 4) {
                    val availKb = cols[3].toLongOrNull()
                    if (availKb != null && availKb >= 0L) {
                        dataFreeBytes = availKb * 1024L
                    }
                }
            } catch (_: Exception) {}
        }

        val dataFreeGb = if (dataFreeBytes >= 0L) {
            dataFreeBytes / (1024f * 1024f * 1024f)
        } else {
            -1f
        }

        val warnings = mutableListOf<String>()
        if (batteryPct !in 0..100) {
            warnings.add("Persentase baterai tidak terbaca. Pastikan daya mencukupi sebelum memasang.")
        } else if (batteryPct < MIN_BATTERY_SAFE_PERCENT) {
            warnings.add("Baterai di bawah $MIN_BATTERY_SAFE_PERCENT% ($batteryPct%) — sebaiknya isi daya terlebih dahulu.")
        }

        val recommendedBytes = maxOf(
            MIN_DATA_SAFE_BYTES,
            if (requiredBackupBytes > 0L) requiredBackupBytes * 2L else 0L
        )
        if (dataFreeBytes < 0L) {
            warnings.add("Ruang kosong /data tidak terbaca. Pastikan penyimpanan tidak penuh.")
        } else if (dataFreeBytes < recommendedBytes || dataFreeBytes < MIN_DATA_WARN_BYTES) {
            val freeGbTxt = String.format(Locale.US, "%.1f", dataFreeGb)
            val needGbTxt = String.format(Locale.US, "%.1f", maxOf(MIN_DATA_WARN_BYTES, recommendedBytes) / (1024f * 1024f * 1024f))
            warnings.add("Ruang kosong /data menipis ($freeGbTxt GB). Disarankan minimal $needGbTxt GB agar cadangan aman.")
        }

        FlashEnvironmentStatus(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            dataFreeBytes = dataFreeBytes,
            dataFreeGb = dataFreeGb,
            warnings = warnings
        )
    }

    /**
     * Menyelesaikan path node block device partisi target.
     */
    fun findBlockDevice(partition: String, slot: String = ""): String? {
        if (!SAFE_IDENTIFIER_REGEX.matches(partition)) return null
        val rawSlot = if (slot.isNotBlank()) slot else (cachedActiveSlot ?: "")
        val safeSlot = if (rawSlot == "_a" || rawSlot == "_b") rawSlot else ""
        val targetName = if (safeSlot.isNotBlank()) "$partition$safeSlot" else partition
        val candidates = listOf(
            "/dev/block/by-name/$targetName",
            "/dev/block/by-name/$partition",
            "/dev/block/bootdevice/by-name/$targetName",
            "/dev/block/bootdevice/by-name/$partition",
            "/dev/block/mapper/$targetName",
            "/dev/block/mapper/$partition"
        )
        for (c in candidates) {
            if (File(c).exists()) return c
            val qCandidate = ShellEscape.quote(c)
            val res = Shell.cmd("[ -b $qCandidate ] && echo FOUND").exec()
            if (res.out.any { it.trim() == "FOUND" }) {
                return c
            }
        }
        return null
    }

    /**
     * Membaca kapasitas fisik partisi (byte) dari sysfs kernel atau blockdev.
     */
    fun getPartitionSizeBytes(nodePath: String): Long {
        return try {
            val qNode = ShellEscape.quote(nodePath)
            val realRes = Shell.cmd("readlink -f $qNode 2>/dev/null || printf '%s\\n' $qNode").exec()
            val real = realRes.out.firstOrNull()?.trim().orEmpty().ifBlank { nodePath }
            val bname = real.substringAfterLast("/")
            val sectors = if (SAFE_IDENTIFIER_REGEX.matches(bname)) {
                val qSys = ShellEscape.quote("/sys/class/block/$bname/size")
                Shell.cmd("cat $qSys 2>/dev/null").exec().out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
            } else {
                0L
            }
            if (sectors > 0L) {
                sectors * 512L
            } else {
                val bdevRes = Shell.cmd("blockdev --getsize64 $qNode 2>/dev/null").exec()
                bdevRes.out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
            }
        } catch (_: Exception) {
            0L
        }
    }

    /**
     * Menginspeksi seluruh partisi boot/recovery fisik via satu batch shell call.
     */
    suspend fun inspectPartitions(forceRefresh: Boolean = false): List<PartitionBlockInfo> = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedPartitions != null) {
            return@withContext cachedPartitions!!
        }

        val slot = detectActiveSlot(forceRefresh)
        val safeSlot = if (slot == "_a" || slot == "_b") slot else ""
        val qSlot = ShellEscape.quote(safeSlot)
        val list = mutableListOf<PartitionBlockInfo>()

        val batchScript = buildString {
            appendLine("SLOT=$qSlot")
            appendLine("for p in boot vendor_boot dtbo init_boot recovery; do")
            appendLine("  target=\"\${p}\${SLOT}\"")
            appendLine("  node=\"\"")
            appendLine("  for c in /dev/block/by-name/\"\$target\" /dev/block/by-name/\"\$p\" /dev/block/bootdevice/by-name/\"\$target\" /dev/block/bootdevice/by-name/\"\$p\" /dev/block/mapper/\"\$target\" /dev/block/mapper/\"\$p\"; do")
            appendLine("    if [ -b \"\$c\" ]; then node=\"\$c\"; break; fi")
            appendLine("  done")
            appendLine("  if [ -n \"\$node\" ]; then")
            appendLine("    real=\$(readlink -f \"\$node\" 2>/dev/null || printf '%s\\n' \"\$node\")")
            appendLine("    bname=\$(basename \"\$real\")")
            appendLine("    sectors=\$(cat \"/sys/class/block/\$bname/size\" 2>/dev/null || echo 0)")
            appendLine("    bytes=\$((sectors * 512))")
            appendLine("    if [ \"\$bytes\" -eq 0 ]; then")
            appendLine("      bytes=\$(blockdev --getsize64 \"\$node\" 2>/dev/null || echo 0)")
            appendLine("    fi")
            appendLine("    echo \"PART:\$p:\$SLOT:\$node:\$real:\$bytes\"")
            appendLine("  fi")
            appendLine("done")
        }

        try {
            val res = Shell.cmd(batchScript).exec()
            for (line in res.out) {
                if (line.startsWith("PART:")) {
                    val parts = line.split(":")
                    if (parts.size >= 6) {
                        val partName = parts[1]
                        val partSlot = parts[2]
                        val nodePath = parts[3]
                        val realPath = parts[4]
                        val sizeBytes = parts[5].toLongOrNull() ?: 0L
                        val target = PartitionTarget.entries.firstOrNull { it.id.equals(partName, ignoreCase = true) }
                        if (target != null) {
                            list.add(
                                PartitionBlockInfo(
                                    target = target,
                                    slotSuffix = partSlot,
                                    nodePath = nodePath,
                                    realDevice = realPath,
                                    sizeBytes = sizeBytes,
                                    sizeMb = if (sizeBytes > 0L) (sizeBytes / (1024f * 1024f)) else 0f,
                                    isAvailable = true
                                )
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal membaca tabel partisi: ${e.message}")
        }

        if (list.isEmpty()) {
            val node = findBlockDevice("boot", safeSlot)
            if (node != null) {
                val size = getPartitionSizeBytes(node)
                list.add(
                    PartitionBlockInfo(
                        target = PartitionTarget.BOOT,
                        slotSuffix = safeSlot,
                        nodePath = node,
                        realDevice = node,
                        sizeBytes = size,
                        sizeMb = if (size > 0L) (size / (1024f * 1024f)) else 0f,
                        isAvailable = true
                    )
                )
            }
        }

        cachedPartitions = list
        list
    }

    /**
     * Memindai berkas .zip dan .img di Download dan folder cadangan secara non-rekursif.
     */
    suspend fun scanDiscoveredFiles(): List<DiscoveredFlashFile> = withContext(Dispatchers.IO) {
        val results = mutableListOf<DiscoveredFlashFile>()
        val seenPaths = mutableSetOf<String>()

        val targetDirs = listOf(
            File("/sdcard/Download"),
            File("/storage/emulated/0/Download"),
            File(BACKUP_DIR)
        ).distinctBy { it.absolutePath }

        for (dir in targetDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val matchingFiles = dir.listFiles { _, name ->
                name.endsWith(".zip", ignoreCase = true) || name.endsWith(".img", ignoreCase = true)
            } ?: continue

            for (f in matchingFiles) {
                if (!f.isFile) continue
                val len = f.length()
                if (len <= 0L || len > 1500L * 1024L * 1024L) continue
                val ext = f.extension.lowercase(Locale.US)
                val canPath = try { f.canonicalPath } catch (_: Exception) { f.absolutePath }
                if (seenPaths.add(canPath)) {
                    results.add(
                        DiscoveredFlashFile(
                            file = f,
                            name = f.name,
                            path = f.absolutePath,
                            sizeBytes = len,
                            sizeMb = len / (1024f * 1024f),
                            modifiedDate = f.lastModified(),
                            isZip = ext == "zip",
                            isImg = ext == "img"
                        )
                    )
                }
            }
        }

        try {
            val rootSd = File("/sdcard")
            if (rootSd.exists() && rootSd.isDirectory) {
                val rootFlashFiles = rootSd.listFiles { _, name ->
                    name.endsWith(".zip", ignoreCase = true) || name.endsWith(".img", ignoreCase = true)
                }
                if (rootFlashFiles != null) {
                    for (f in rootFlashFiles.take(5)) {
                        val len = f.length()
                        val canPath = try { f.canonicalPath } catch (_: Exception) { f.absolutePath }
                        if (len > 0L && seenPaths.add(canPath)) {
                            val ext = f.extension.lowercase(Locale.US)
                            results.add(
                                DiscoveredFlashFile(
                                    file = f,
                                    name = f.name,
                                    path = f.absolutePath,
                                    sizeBytes = len,
                                    sizeMb = len / (1024f * 1024f),
                                    modifiedDate = f.lastModified(),
                                    isZip = ext == "zip",
                                    isImg = ext == "img"
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        if (results.isEmpty()) {
            try {
                val qDownload = ShellEscape.quote("/sdcard/Download")
                val qBackup = ShellEscape.quote(BACKUP_DIR)
                val cmd = "ls -d $qDownload/*.img $qDownload/*.zip $qBackup/*.img 2>/dev/null | head -n 12"
                val res = Shell.cmd(cmd).exec()
                for (p in res.out) {
                    val path = p.trim()
                    if (path.isNotBlank() && seenPaths.add(path)) {
                        val f = File(path)
                        val qPath = ShellEscape.quote(path)
                        val size = f.length().takeIf { it > 0L }
                            ?: (Shell.cmd("wc -c < $qPath 2>/dev/null").exec().out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L)
                        if (size > 0L) {
                            val ext = path.substringAfterLast(".").lowercase(Locale.US)
                            results.add(
                                DiscoveredFlashFile(
                                    file = f,
                                    name = f.name,
                                    path = path,
                                    sizeBytes = size,
                                    sizeMb = size / (1024f * 1024f),
                                    modifiedDate = f.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                                    isZip = ext == "zip",
                                    isImg = ext == "img"
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        results.sortedByDescending { it.modifiedDate }
    }

    /**
     * Menghitung SHA-256 dengan buffer 64 KB. Mengembalikan string kosong bila gagal dihitung.
     */
    fun calculateSha256(file: File): String {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(65536)
                var read: Int
                while (fis.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (isValidSha256(hex)) return hex
        } catch (_: Exception) {}

        return try {
            val qFile = ShellEscape.quote(file.absolutePath)
            val res = Shell.cmd("sha256sum $qFile 2>/dev/null").exec()
            val hash = res.out.firstOrNull()?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty()
            if (res.isSuccess && isValidSha256(hash)) hash.lowercase(Locale.US) else ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Membaca 8 byte awal berkas secara biner (aman untuk header DTBO maupun ASCII).
     */
    fun readMagicBytes(file: File, count: Int = 8): ByteArray {
        val safeCount = count.coerceIn(1, 32)
        try {
            FileInputStream(file).use { fis ->
                val buf = ByteArray(safeCount)
                val read = fis.read(buf)
                if (read > 0) return buf.copyOf(read)
            }
        } catch (_: Exception) {}

        return try {
            val qFile = ShellEscape.quote(file.absolutePath)
            val res = Shell.cmd("od -An -tx1 -N $safeCount $qFile 2>/dev/null").exec()
            val hexTokens = res.out.joinToString(" ").trim().split(Regex("\\s+")).filter { it.length == 2 }
            if (hexTokens.isEmpty()) return ByteArray(0)
            ByteArray(hexTokens.size) { idx -> hexTokens[idx].toInt(16).toByte() }
        } catch (_: Exception) {
            ByteArray(0)
        }
    }

    /**
     * Membaca magic header awal berkas dalam ASCII printable (8 byte).
     */
    fun readMagicHeader(file: File): String {
        val bytes = readMagicBytes(file, 8)
        if (bytes.isEmpty()) return ""
        return when {
            bytesStartWith(bytes, DTBO_MAGIC) -> "DTBO_TBL"
            bytesStartWith(bytes, FDT_MAGIC) -> "RAW_DTB"
            bytesStartWith(bytes, SPARSE_MAGIC) -> "SPARSE"
            else -> String(bytes, Charsets.US_ASCII)
                .map { ch -> if (ch.code in 32..126) ch else '.' }
                .joinToString("")
        }
    }

    /**
     * Memeriksa apakah berkas ZIP berisi skrip AnyKernel3 atau update-binary.
     */
    fun isAnyKernelZip(file: File): Boolean {
        return try {
            ZipFile(file).use { zip ->
                val hasAnykernelSh = zip.getEntry("anykernel.sh") != null
                val hasUpdateBinary = zip.getEntry("META-INF/com/google/android/update-binary") != null
                hasAnykernelSh || hasUpdateBinary
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun isReadableZip(file: File): Boolean {
        return try {
            ZipFile(file).use { it.size() >= 0 }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Memvalidasi berkas terhadap format, kecocokan partisi (termasuk RECOVERY & DTBO),
     * kapasitas fisik blok, serta kondisi baterai dan ruang /data.
     */
    suspend fun validateTargetFile(
        filePath: String,
        requestedTarget: PartitionTarget? = null,
        context: Context? = null
    ): ImageValidationResult = withContext(Dispatchers.IO) {
        val file = File(filePath)
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val qFile = ShellEscape.quote(file.absolutePath)

        val existsViaShell = if (file.exists() && file.isFile) true else {
            Shell.cmd("[ -f $qFile ] && echo OK").exec().out.any { it.trim() == "OK" }
        }

        if (!existsViaShell) {
            val env = checkEnvironmentStatus(context)
            return@withContext ImageValidationResult(
                isValid = false,
                detectedFormat = "UNKNOWN",
                magicHeader = "",
                fileSizeBytes = 0L,
                fileSizeMb = 0f,
                sha256 = "",
                targetPartition = requestedTarget ?: PartitionTarget.BOOT,
                targetNodePath = "",
                targetPartitionSizeBytes = 0L,
                targetPartitionSizeMb = 0f,
                isSizeSafe = false,
                warnings = env.warnings,
                errors = listOf("Berkas tidak ditemukan pada penyimpanan."),
                isMagicSafe = false,
                isEnvironmentSafe = env.isSafe,
                batteryPercent = env.batteryPercent,
                dataFreeGb = env.dataFreeGb
            )
        }

        val rawLen = file.length()
        val fileLen = if (rawLen > 0L) rawLen else {
            Shell.cmd("stat -c %s $qFile 2>/dev/null || wc -c < $qFile 2>/dev/null").exec()
                .out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
        }
        val fileMb = fileLen / (1024f * 1024f)
        val sha256 = calculateSha256(file)
        if (!isValidSha256(sha256)) {
            warnings.add("SHA-256 berkas belum dapat dihitung — verifikasi ulang setelah penulisan akan gagal.")
        }

        val ext = file.extension.lowercase(Locale.US)
        val magicBytes = readMagicBytes(file, 8)
        val magicAscii = if (magicBytes.isNotEmpty()) {
            String(magicBytes, Charsets.US_ASCII)
        } else {
            ""
        }
        val magicLabel = when {
            magicBytes.isEmpty() -> ""
            bytesStartWith(magicBytes, DTBO_MAGIC) -> "DTBO_TBL"
            bytesStartWith(magicBytes, FDT_MAGIC) -> "RAW_DTB"
            bytesStartWith(magicBytes, SPARSE_MAGIC) -> "SPARSE"
            else -> magicAscii.map { ch -> if (ch.code in 32..126) ch else '.' }.joinToString("")
        }

        val targetPart = requestedTarget ?: PartitionTarget.fromFileName(file.name)
        val node = findBlockDevice(targetPart.id) ?: ""
        val partSize = if (node.isNotBlank()) getPartitionSizeBytes(node) else 0L
        val partMb = if (partSize > 0L) partSize / (1024f * 1024f) else 0f

        val env = checkEnvironmentStatus(context, if (partSize > 0L) partSize else fileLen)
        warnings.addAll(env.warnings)

        var format = "UNKNOWN"
        var isSizeSafe = true
        var isMagicSafe = true

        if (fileLen <= 0L) {
            isSizeSafe = false
            errors.add("Ukuran berkas 0 byte atau tidak terbaca.")
        }

        if (ext == "zip") {
            if (!isReadableZip(file)) {
                isMagicSafe = false
                format = "UNKNOWN"
                errors.add("Arsip ZIP rusak atau tidak dapat dibaca.")
            } else {
                val isAk3 = isAnyKernelZip(file)
                format = if (isAk3) "ANYKERNEL3_ZIP" else "GENERIC_ZIP"
                if (!isAk3) {
                    warnings.add("Arsip ZIP tidak memiliki anykernel.sh atau update-binary. Pastikan berkas benar-benar paket kernel.")
                }
            }
        } else if (ext == "img") {
            val isAndroidBoot = magicAscii.startsWith("ANDROID!")
            val isVendorBoot = magicAscii.startsWith("VNDRBOOT")
            val isDtboTable = bytesStartWith(magicBytes, DTBO_MAGIC)
            val isRawFdt = bytesStartWith(magicBytes, FDT_MAGIC)
            val isSparse = bytesStartWith(magicBytes, SPARSE_MAGIC)

            format = when {
                isSparse -> "SPARSE_IMG"
                isAndroidBoot -> "ANDROID_BOOT_IMG"
                isVendorBoot -> "VENDOR_BOOT_IMG"
                isDtboTable -> "DTBO_IMG"
                isRawFdt -> "RAW_DTB"
                magicBytes.isNotEmpty() -> "RAW_IMAGE"
                else -> "UNKNOWN"
            }

            if (isSparse) {
                isMagicSafe = false
                errors.add("Berkas ini berformat Android sparse image. Konversi ke raw image terlebih dahulu sebelum dipasang.")
            } else when (targetPart) {
                PartitionTarget.BOOT, PartitionTarget.INIT_BOOT, PartitionTarget.RECOVERY -> {
                    if (!isAndroidBoot) {
                        isMagicSafe = false
                        val detail = when {
                            isVendorBoot -> "Format berkas adalah Vendor Boot (VNDRBOOT), tidak cocok untuk ${targetPart.title}."
                            isDtboTable || isRawFdt -> "Format berkas adalah DTBO/DTB, tidak cocok untuk ${targetPart.title}."
                            magicLabel.isBlank() -> "Header berkas tidak terbaca — pastikan citra ${targetPart.title} tidak rusak."
                            else -> "Header berkas ('$magicLabel') tidak cocok dengan standar ANDROID! untuk ${targetPart.title}."
                        }
                        errors.add(detail)
                    }
                }
                PartitionTarget.VENDOR_BOOT -> {
                    if (!isVendorBoot) {
                        isMagicSafe = false
                        val detail = when {
                            isAndroidBoot -> "Format berkas adalah Boot Android (ANDROID!), bukan Vendor Boot."
                            isDtboTable || isRawFdt -> "Format berkas adalah DTBO/DTB, bukan Vendor Boot."
                            magicLabel.isBlank() -> "Header berkas tidak terbaca — pastikan citra Vendor Boot tidak rusak."
                            else -> "Header berkas ('$magicLabel') tidak cocok dengan standar VNDRBOOT."
                        }
                        errors.add(detail)
                    }
                }
                PartitionTarget.DTBO -> {
                    when {
                        isAndroidBoot -> {
                            isMagicSafe = false
                            errors.add("Format berkas adalah Boot Android (ANDROID!), bukan DTBO.")
                        }
                        isVendorBoot -> {
                            isMagicSafe = false
                            errors.add("Format berkas adalah Vendor Boot (VNDRBOOT), bukan DTBO.")
                        }
                        isDtboTable -> Unit
                        isRawFdt -> {
                            warnings.add("Berkas berformat DTB mentah (bukan tabel DTBO standar). Pastikan kompatibel dengan perangkat.")
                        }
                        magicLabel.isBlank() -> {
                            isMagicSafe = false
                            errors.add("Header berkas DTBO tidak terbaca.")
                        }
                        else -> {
                            isMagicSafe = false
                            errors.add("Header berkas ('$magicLabel') tidak dikenali sebagai citra DTBO yang valid.")
                        }
                    }
                }
            }

            if (fileLen > 0L && partSize > 0L && fileLen > partSize) {
                isSizeSafe = false
                errors.add(
                    "Ukuran berkas (${String.format(Locale.US, "%.2f", fileMb)} MB) melebihi kapasitas ${targetPart.title} (${String.format(Locale.US, "%.1f", partMb)} MB)."
                )
            }
        } else {
            isMagicSafe = false
            errors.add("Ekstensi berkas tidak didukung. Pilih paket .zip atau citra .img.")
        }

        if (node.isBlank()) {
            errors.add("Partisi '${targetPart.title}' tidak ditemukan pada perangkat ini.")
        }

        ImageValidationResult(
            isValid = errors.isEmpty(),
            detectedFormat = format,
            magicHeader = magicLabel,
            fileSizeBytes = fileLen,
            fileSizeMb = fileMb,
            sha256 = sha256,
            targetPartition = targetPart,
            targetNodePath = node,
            targetPartitionSizeBytes = partSize,
            targetPartitionSizeMb = partMb,
            isSizeSafe = isSizeSafe,
            warnings = warnings,
            errors = errors,
            isMagicSafe = isMagicSafe,
            isEnvironmentSafe = env.isSafe,
            batteryPercent = env.batteryPercent,
            dataFreeGb = env.dataFreeGb
        )
    }

    /**
     * Mencadangkan partisi fisik aktif ke /sdcard/Lynx/backups/ beserta berkas pendamping .sha256.
     */
    suspend fun createPartitionBackup(target: PartitionTarget): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val slot = detectActiveSlot()
            val safeSlot = if (slot == "_a" || slot == "_b") slot else ""
            val node = findBlockDevice(target.id, safeSlot)
                ?: return@withContext Pair(false, "Partisi '${target.title}' tidak ditemukan pada perangkat.")

            val partSize = getPartitionSizeBytes(node)
            val env = checkEnvironmentStatus(null, partSize)
            if (env.dataFreeBytes >= 0L && partSize > 0L && env.dataFreeBytes < partSize + 16L * 1024L * 1024L) {
                val freeMb = String.format(Locale.US, "%.0f", env.dataFreeBytes / (1024f * 1024f))
                val needMb = String.format(Locale.US, "%.0f", (partSize + 16L * 1024L * 1024L) / (1024f * 1024f))
                return@withContext Pair(false, "Ruang /data tidak cukup untuk cadangan ($freeMb MB kosong, butuh minimal $needMb MB).")
            }

            val qBackupDir = ShellEscape.quote(BACKUP_DIR)
            Shell.cmd("mkdir -p $qBackupDir").exec()

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = "${target.id}${safeSlot}_$timestamp.img"
            val outPath = "$BACKUP_DIR/$outName"
            val qNode = ShellEscape.quote(node)
            val qOutPath = ShellEscape.quote(outPath)

            val bs = if (partSize > 0L && partSize % 4096L == 0L) "4096" else "1024"
            val cmd = Shell.cmd("dd if=$qNode of=$qOutPath bs=$bs conv=fsync 2>&1").exec()
            Shell.cmd("sync").exec()
            Shell.cmd("chmod 640 $qOutPath 2>/dev/null").exec()

            val checkRes = Shell.cmd("test -s $qOutPath && echo EXISTS").exec()
            val exists = checkRes.out.any { it.trim() == "EXISTS" } ||
                (File(outPath).exists() && File(outPath).length() > 0L)

            if (!cmd.isSuccess || !exists) {
                Shell.cmd("rm -f $qOutPath 2>/dev/null").exec()
                return@withContext Pair(false, "Gagal membuat cadangan ${target.title}: ${cmd.out.joinToString("\n")}")
            }

            val sizeRes = Shell.cmd("wc -c < $qOutPath 2>/dev/null").exec()
            val sizeBytes = sizeRes.out.firstOrNull()?.trim()?.toLongOrNull() ?: File(outPath).length()
            val mb = String.format(Locale.US, "%.1f", sizeBytes / (1024f * 1024f))

            // Buat berkas pendamping SHA-256
            val sha = calculateSha256(File(outPath))
            val sidecarSaved = if (isValidSha256(sha)) {
                val sidecarPath = sidecarPathFor(outPath)
                val line = "$sha  $outName"
                try {
                    File(sidecarPath).writeText("$line\n", Charsets.UTF_8)
                    true
                } catch (_: Exception) {
                    val qLine = ShellEscape.quote(line)
                    val qSidecar = ShellEscape.quote(sidecarPath)
                    val writeRes = Shell.cmd("printf '%s\\n' $qLine > $qSidecar && chmod 640 $qSidecar 2>/dev/null").exec()
                    writeRes.isSuccess
                }
            } else {
                false
            }

            val suffix = if (sidecarSaved) " + SHA-256 tersimpan." else " (tanpa berkas .sha256)."
            Pair(true, "Cadangan ${target.title} ($mb MB) disimpan ke $outName$suffix")
        } catch (e: Exception) {
            Pair(false, "Gagal mencadangkan partisi: ${e.message}")
        }
    }

    /**
     * Memeriksa keutuhan berkas cadangan (.img) terhadap berkas pendamping (.sha256) secara read-only.
     */
    suspend fun verifyBackupIntegrity(backupPath: String): BackupIntegrityResult = withContext(Dispatchers.IO) {
        try {
            val file = File(backupPath)
            val qBackup = ShellEscape.quote(backupPath)
            val exists = (file.exists() && file.length() > 0L) ||
                Shell.cmd("test -s $qBackup && echo OK").exec().out.any { it.trim() == "OK" }
            if (!exists) {
                return@withContext BackupIntegrityResult(
                    state = BackupIntegrityState.ERROR,
                    message = "Berkas cadangan tidak ditemukan atau kosong."
                )
            }

            val computed = calculateSha256(file)
            if (!isValidSha256(computed)) {
                return@withContext BackupIntegrityResult(
                    state = BackupIntegrityState.ERROR,
                    message = "SHA-256 berkas cadangan gagal dihitung."
                )
            }

            val expected = readSidecarSha256(backupPath)
            if (!isValidSha256(expected)) {
                return@withContext BackupIntegrityResult(
                    state = BackupIntegrityState.NO_SIDECAR,
                    computedSha256 = computed,
                    message = "Berkas .sha256 belum ada. Hash saat ini: ${computed.take(12)}..."
                )
            }

            if (computed.equals(expected, ignoreCase = true)) {
                BackupIntegrityResult(
                    state = BackupIntegrityState.VERIFIED,
                    computedSha256 = computed,
                    expectedSha256 = expected,
                    message = "Cocok (${computed.take(12)}...)."
                )
            } else {
                BackupIntegrityResult(
                    state = BackupIntegrityState.MISMATCH,
                    computedSha256 = computed,
                    expectedSha256 = expected,
                    message = "SHA-256 tidak cocok! Jangan pulihkan berkas ini."
                )
            }
        } catch (e: Exception) {
            BackupIntegrityResult(
                state = BackupIntegrityState.ERROR,
                message = "Gagal memeriksa cadangan: ${e.message}"
            )
        }
    }

    private fun readSidecarSha256(backupPath: String): String {
        val sidecarPath = sidecarPathFor(backupPath)
        val rawText = try {
            val f = File(sidecarPath)
            if (f.exists() && f.isFile) f.readText(Charsets.UTF_8) else ""
        } catch (_: Exception) {
            ""
        }.ifBlank {
            val qSidecar = ShellEscape.quote(sidecarPath)
            Shell.cmd("[ -f $qSidecar ] && cat $qSidecar 2>/dev/null").exec().out.firstOrNull().orEmpty()
        }
        val token = rawText.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        return if (isValidSha256(token)) token.lowercase(Locale.US) else ""
    }

    /**
     * Membaca seluruh cadangan .img yang tersimpan di /sdcard/Lynx/backups/.
     */
    suspend fun listBackups(): List<SavedBootBackup> = withContext(Dispatchers.IO) {
        val list = mutableListOf<SavedBootBackup>()
        val seenPaths = mutableSetOf<String>()
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))

        val dir = File(BACKUP_DIR)
        if (dir.exists() && dir.isDirectory) {
            dir.listFiles { _, name -> name.endsWith(".img", ignoreCase = true) }?.forEach { f ->
                if (f.isFile && seenPaths.add(f.absolutePath)) {
                    val len = f.length()
                    val target = PartitionTarget.fromFileName(f.name)
                    val sidecarHash = readSidecarSha256(f.absolutePath)
                    list.add(
                        SavedBootBackup(
                            name = f.name,
                            path = f.absolutePath,
                            sizeBytes = len,
                            sizeMb = len / (1024f * 1024f),
                            dateFormatted = sdf.format(Date(f.lastModified())),
                            partitionType = target,
                            hasSha256Sidecar = sidecarHash.isNotEmpty(),
                            sha256Prefix = sidecarHash.take(12)
                        )
                    )
                }
            }
        }

        try {
            val qBackupDir = ShellEscape.quote(BACKUP_DIR)
            val statRes = Shell.cmd("stat -c '%s|%Y|%n' $qBackupDir/*.img 2>/dev/null").exec()
            if (statRes.out.any { it.contains('|') }) {
                for (line in statRes.out) {
                    val first = line.indexOf('|')
                    val second = if (first >= 0) line.indexOf('|', first + 1) else -1
                    if (first <= 0 || second <= first) continue
                    val size = line.substring(0, first).trim().toLongOrNull() ?: 0L
                    val mtimeSec = line.substring(first + 1, second).trim().toLongOrNull() ?: 0L
                    val path = line.substring(second + 1).trim()
                    if (size > 0L && path.endsWith(".img", ignoreCase = true) && seenPaths.add(path)) {
                        val f = File(path)
                        val target = PartitionTarget.fromFileName(f.name)
                        val sidecarHash = readSidecarSha256(path)
                        val tsMs = if (mtimeSec > 0L) mtimeSec * 1000L else System.currentTimeMillis()
                        list.add(
                            SavedBootBackup(
                                name = f.name,
                                path = path,
                                sizeBytes = size,
                                sizeMb = size / (1024f * 1024f),
                                dateFormatted = sdf.format(Date(tsMs)),
                                partitionType = target,
                                hasSha256Sidecar = sidecarHash.isNotEmpty(),
                                sha256Prefix = sidecarHash.take(12)
                            )
                        )
                    }
                }
            } else {
                val res = Shell.cmd("ls -l $qBackupDir/*.img 2>/dev/null").exec()
                for (line in res.out) {
                    val parts = line.trim().split(Regex("\\s+"))
                    if (parts.size >= 8) {
                        val size = parts[4].toLongOrNull() ?: 0L
                        val path = parts.subList(7, parts.size).joinToString(" ")
                        if (size > 0L && path.endsWith(".img", ignoreCase = true) && seenPaths.add(path)) {
                            val f = File(path)
                            val target = PartitionTarget.fromFileName(f.name)
                            val sidecarHash = readSidecarSha256(path)
                            list.add(
                                SavedBootBackup(
                                    name = f.name,
                                    path = path,
                                    sizeBytes = size,
                                    sizeMb = size / (1024f * 1024f),
                                    dateFormatted = sdf.format(Date(f.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis())),
                                    partitionType = target,
                                    hasSha256Sidecar = sidecarHash.isNotEmpty(),
                                    sha256Prefix = sidecarHash.take(12)
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        list.sortedByDescending { it.path }
    }

    /**
     * Menghapus berkas cadangan (.img) dan berkas pendamping (.sha256) di dalam BACKUP_DIR.
     */
    suspend fun deleteBackup(backupPath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val backupRoot = File(BACKUP_DIR).canonicalFile
            val f = File(backupPath).canonicalFile
            if (f.parentFile != backupRoot) {
                return@withContext false
            }
            val sidecar = File(sidecarPathFor(f.absolutePath))
            var deleted = false
            if (f.exists()) {
                deleted = f.delete()
            }
            if (sidecar.exists()) {
                sidecar.delete()
            }
            if (deleted) return@withContext true

            val qPath = ShellEscape.quote(f.absolutePath)
            val qSidecar = ShellEscape.quote(sidecarPathFor(f.absolutePath))
            val res = Shell.cmd("rm -f $qPath $qSidecar 2>/dev/null").exec()
            res.isSuccess
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Menuliskan citra mentah (.img) ke partisi fisik dengan pemeriksaan format, ukuran,
     * cadangan wajib bila diaktifkan, sinkronisasi NAND, dan verifikasi ulang SHA-256.
     */
    suspend fun flashRawImage(
        imagePath: String,
        target: PartitionTarget,
        autoBackup: Boolean,
        onLog: (String) -> Unit
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val file = File(imagePath)
        onLog("Target berkas  : ${file.name}")
        onLog("Target partisi : ${target.title} (${target.id})")

        // 1. Validasi berkas & kondisi perangkat
        onLog("[CHECK] Memeriksa format, ukuran, baterai & ruang /data...")
        val validation = validateTargetFile(imagePath, target)
        if (validation.batteryPercent >= 0) {
            onLog("[INFO] Baterai: ${validation.batteryPercent}%")
        } else {
            onLog("[WARN] Persentase baterai tidak terbaca.")
        }
        if (validation.dataFreeGb >= 0f) {
            onLog("[INFO] Ruang kosong /data: ${String.format(Locale.US, "%.1f", validation.dataFreeGb)} GB")
        } else {
            onLog("[WARN] Ruang kosong /data tidak terbaca.")
        }
        if (!validation.isValid) {
            val err = validation.errors.joinToString("\n• ")
            onLog("[ERROR] Dibatalkan:\n• $err")
            return@withContext Pair(false, "Validasi gagal: $err")
        }
        validation.warnings.forEach { w -> onLog("[WARN] $w") }

        val targetNode = validation.targetNodePath
        onLog("[INFO] Node partisi: $targetNode (${String.format(Locale.US, "%.1f", validation.targetPartitionSizeMb)} MB)")

        // 2. Cadangan otomatis wajib berhenti bila gagal
        if (autoBackup) {
            onLog("[BACKUP] Mencadangkan partisi ${target.title} saat ini...")
            val (ok, msg) = createPartitionBackup(target)
            if (ok) {
                onLog("[OK] $msg")
            } else {
                onLog("[ERROR] Dibatalkan: cadangan gagal ($msg). Partisi belum diubah.")
                return@withContext Pair(false, "Cadangan gagal: $msg")
            }
        } else {
            onLog("[WARN] Melanjutkan tanpa cadangan otomatis.")
        }

        // 3. Penulisan ke blok fisik
        onLog("[WRITE] Menulis citra ke partisi fisik...")
        val qFile = ShellEscape.quote(file.absolutePath)
        val qNode = ShellEscape.quote(targetNode)
        val ddCmd = Shell.cmd("dd if=$qFile of=$qNode bs=4096 conv=fsync 2>&1").exec()
        val ddOut = ddCmd.out.joinToString("\n")
        if (ddOut.isNotBlank()) onLog(ddOut)

        // 4. Sinkronisasi & verifikasi ulang SHA-256 (harus benar-benar terverifikasi, bukan default true)
        onLog("[SYNC] Menyinkronkan buffer penyimpanan...")
        Shell.cmd("sync && sync").exec()

        val readBackOk: Boolean
        if (!ddCmd.isSuccess) {
            readBackOk = false
        } else if (validation.fileSizeBytes <= 0L || !isValidSha256(validation.sha256)) {
            onLog("[ERROR] Verifikasi SHA-256 tidak dapat dijalankan (hash sumber tidak tersedia).")
            readBackOk = false
        } else {
            onLog("[VERIFY] Memeriksa ulang SHA-256 dari partisi...")
            val rbRes = Shell.cmd("head -c ${validation.fileSizeBytes} $qNode 2>/dev/null | sha256sum 2>/dev/null").exec()
            val rbHash = rbRes.out.firstOrNull()?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty()
            readBackOk = rbRes.isSuccess && isValidSha256(rbHash) && rbHash.equals(validation.sha256, ignoreCase = true)
            if (readBackOk) {
                onLog("[OK] SHA-256 partisi cocok (${rbHash.take(12)}...).")
            } else if (!isValidSha256(rbHash)) {
                onLog("[ERROR] Hasil baca ulang SHA-256 kosong atau tidak valid.")
            } else {
                onLog("[ERROR] SHA-256 partisi (${rbHash.take(12)}...) tidak cocok dengan sumber (${validation.sha256.take(12)}...).")
            }
        }

        val duration = System.currentTimeMillis() - startTime
        if (ddCmd.isSuccess && readBackOk) {
            onLog("[OK] Pemasangan selesai (${duration} ms). Mulai ulang perangkat agar aktif.")
            Pair(true, "Partisi ${target.title} berhasil diperbarui.")
        } else {
            val failReason = if (!ddCmd.isSuccess) {
                "Penulisan partisi gagal: $ddOut"
            } else {
                "Verifikasi ulang SHA-256 gagal."
            }
            onLog("[ERROR] $failReason")
            Pair(false, failReason)
        }
    }

    /**
     * Memulihkan cadangan (.img) ke partisi asalnya setelah memeriksa berkas .sha256 bila ada.
     */
    suspend fun restoreBackup(
        backupPath: String,
        target: PartitionTarget? = null,
        onLog: (String) -> Unit = {}
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val file = File(backupPath)
        val determinedTarget = target ?: PartitionTarget.fromFileName(file.name)

        onLog("[CHECK] Memeriksa integritas cadangan sebelum pemulihan...")
        val integrity = verifyBackupIntegrity(backupPath)
        when (integrity.state) {
            BackupIntegrityState.VERIFIED -> onLog("[OK] SHA-256 cadangan cocok (${integrity.computedSha256.take(12)}...).")
            BackupIntegrityState.NO_SIDECAR -> onLog("[WARN] Berkas .sha256 tidak ditemukan; melanjutkan dengan validasi header & ukuran.")
            BackupIntegrityState.MISMATCH, BackupIntegrityState.ERROR -> {
                onLog("[ERROR] Pemulihan dibatalkan: ${integrity.message}")
                return@withContext Pair(false, integrity.message)
            }
        }

        flashRawImage(
            imagePath = backupPath,
            target = determinedTarget,
            autoBackup = true,
            onLog = onLog
        )
    }

    /**
     * Menjalankan paket AnyKernel3 (.zip) melalui biner native lynxd.
     * Bila autoBackup aktif dan cadangan boot gagal, pemasangan langsung dibatalkan.
     */
    suspend fun flashAnyKernelZip(
        zipPath: String,
        autoBackup: Boolean,
        onLog: (String) -> Unit
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val file = File(zipPath)
        onLog("Paket ZIP : ${file.name}")

        onLog("[CHECK] Memeriksa baterai, ruang /data & struktur ZIP...")
        val env = checkEnvironmentStatus(null, file.length())
        if (env.batteryPercent >= 0) onLog("[INFO] Baterai: ${env.batteryPercent}%")
        if (env.dataFreeGb >= 0f) onLog("[INFO] Ruang kosong /data: ${String.format(Locale.US, "%.1f", env.dataFreeGb)} GB")
        env.warnings.forEach { onLog("[WARN] $it") }

        val qZip = ShellEscape.quote(file.absolutePath)
        val zipExists = (file.exists() && file.length() > 0L) ||
            Shell.cmd("test -s $qZip && echo OK").exec().out.any { it.trim() == "OK" }
        if (!zipExists) {
            onLog("[ERROR] Berkas ZIP tidak ditemukan atau kosong.")
            return@withContext Pair(false, "Berkas ZIP tidak ditemukan.")
        }
        if (!isReadableZip(file)) {
            onLog("[ERROR] Arsip ZIP rusak atau tidak dapat dibaca.")
            return@withContext Pair(false, "Arsip ZIP tidak valid.")
        }

        if (autoBackup) {
            onLog("[BACKUP] Mencadangkan partisi Boot saat ini sebelum memasang...")
            val (ok, msg) = createPartitionBackup(PartitionTarget.BOOT)
            if (ok) {
                onLog("[OK] $msg")
            } else {
                onLog("[ERROR] Dibatalkan: cadangan gagal ($msg). Partisi belum diubah.")
                return@withContext Pair(false, "Cadangan gagal: $msg")
            }
        } else {
            onLog("[WARN] Melanjutkan tanpa cadangan otomatis.")
        }

        val lynxdBin = LynxSystemControlRepository.resolveNetworkBinary()
        if (lynxdBin == null) {
            onLog("[ERROR] Layanan lynxd tidak ditemukan pada perangkat.")
            return@withContext Pair(false, "Layanan lynxd tidak ditemukan.")
        }

        val qBin = ShellEscape.quote(lynxdBin)
        onLog("[EXEC] Menjalankan pemasang AnyKernel3...")
        val res = Shell.cmd("$qBin flasher flash $qZip 2>&1").exec()
        val out = res.out.joinToString("\n")
        if (out.isNotBlank()) onLog(out)
        Shell.cmd("sync && sync").exec()

        val duration = System.currentTimeMillis() - startTime
        val isSuccess = res.isSuccess && !out.contains("[ERROR]") && !out.contains("Error:")
        if (isSuccess) {
            onLog("[OK] Pemasangan paket selesai (${duration} ms). Mulai ulang perangkat agar aktif.")
            Pair(true, "Pemasangan AnyKernel3 selesai.")
        } else {
            onLog("[ERROR] Pemasangan paket gagal.")
            Pair(false, "Pemasangan paket gagal.")
        }
    }

    /**
     * Memulai ulang perangkat ke mode terpisah: system, recovery, bootloader, atau fastbootd.
     */
    fun rebootDevice(mode: String): Boolean {
        return try {
            when (mode.lowercase(Locale.US)) {
                "recovery" -> Shell.cmd("reboot recovery 2>/dev/null || /system/bin/reboot recovery").exec().isSuccess
                "bootloader" -> Shell.cmd("reboot bootloader 2>/dev/null || /system/bin/reboot bootloader").exec().isSuccess
                "fastboot", "fastbootd" -> Shell.cmd("reboot fastboot 2>/dev/null || /system/bin/reboot fastboot").exec().isSuccess
                else -> Shell.cmd("svc power reboot 2>/dev/null || reboot").exec().isSuccess
            }
        } catch (_: Exception) {
            false
        }
    }
}
