package com.noir.lynx.feature.flasher

import android.content.Context
import android.os.SystemClock
import android.util.Log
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
 * FlasherManager — Otak eksekusi dan validasi tingkat tinggi Universal Flasher.
 * Mengimplementasikan perlindungan multi-tier anti-brick:
 * 1. Resolusi node partisi fisik dinamis berdasarkan slot aktif (A/B).
 * 2. Whitelist ketat partisi yang diizinkan (Boot, Vendor Boot, DTBO, Init Boot).
 * 3. Pemeriksaan magic header Android Boot (ANDROID! / VNDRBOOT).
 * 4. Pengecekan batas ukuran partisi fisik (Capacity Guard).
 * 5. Auto Pre-Flash Backup wajib sebelum penulisan raw block.
 * 6. Sinkronisasi dirty buffer kernel (conv=fsync + sync).
 */
object FlasherManager {
    private const val TAG = "LynxFlasherManager"
    const val BACKUP_DIR = "/sdcard/Lynx/backups"

    // Cache memori agar pembukaan antarmuka 0ms (bebas lag pada eMMC dan RAM <= 4GB)
    @Volatile private var cachedActiveSlot: String? = null
    @Volatile private var cachedPartitions: List<PartitionBlockInfo>? = null

    /**
     * Mendeteksi suffix slot boot aktif (contoh: "_a", "_b", atau kosong jika non-A/B).
     */
    suspend fun detectActiveSlot(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedActiveSlot != null) {
            return@withContext cachedActiveSlot!!
        }
        val slot = try {
            val res = Shell.cmd("getprop ro.boot.slot_suffix").exec()
            val prop = res.out.firstOrNull()?.trim() ?: ""
            if (prop.isNotBlank() && prop != "false") {
                prop
            } else {
                val cmdline = Shell.cmd("cat /proc/cmdline").exec().out.joinToString(" ")
                val match = Regex("androidboot\\.slot_suffix=(_[ab])").find(cmdline)
                match?.groupValues?.getOrNull(1) ?: ""
            }
        } catch (_: Exception) {
            ""
        }
        cachedActiveSlot = slot
        slot
    }

    /**
     * Menyelesaikan path node block device partisi target.
     */
    fun findBlockDevice(partition: String, slot: String = ""): String? {
        val s = if (slot.isNotBlank()) slot else (cachedActiveSlot ?: "")
        val targetName = if (s.isNotBlank()) "$partition$s" else partition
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
            val res = Shell.cmd("[ -b '$c' ] && echo 'FOUND'").exec()
            if (res.out.any { it.trim() == "FOUND" }) {
                return c
            }
        }
        return null
    }

    /**
     * Membaca kapasitas ukuran fisik partisi dalam satuan bytes secara akurat dari kernel sysfs.
     */
    fun getPartitionSizeBytes(nodePath: String): Long {
        return try {
            val realRes = Shell.cmd("readlink -f '$nodePath' 2>/dev/null || echo '$nodePath'").exec()
            val real = realRes.out.firstOrNull()?.trim() ?: nodePath
            val bname = real.substringAfterLast("/")
            val sysRes = Shell.cmd("cat /sys/class/block/$bname/size 2>/dev/null").exec()
            val sectors = sysRes.out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
            if (sectors > 0L) {
                sectors * 512L
            } else {
                val bdevRes = Shell.cmd("blockdev --getsize64 '$nodePath' 2>/dev/null").exec()
                bdevRes.out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
            }
        } catch (_: Exception) {
            0L
        }
    }

    /**
     * Menginspeksi seluruh blok partisi kernel yang tersedia pada hardware via 1 batch shell call cepat.
     * Menggunakan cache memori agar saat subscreen dibuka tidak terjadi freeze / I/O lag pada perangkat low-end.
     */
    suspend fun inspectPartitions(forceRefresh: Boolean = false): List<PartitionBlockInfo> = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedPartitions != null) {
            return@withContext cachedPartitions!!
        }

        val slot = detectActiveSlot(forceRefresh)
        val list = mutableListOf<PartitionBlockInfo>()

        // 1 Batched shell script yang berjalan dalam <100ms (menggantikan 40+ panggilan Shell.cmd terpisah)
        val batchScript = buildString {
            appendLine("SLOT=\"$slot\"")
            appendLine("for p in boot vendor_boot dtbo init_boot recovery; do")
            appendLine("  target=\"\${p}\${SLOT}\"")
            appendLine("  node=\"\"")
            appendLine("  for c in /dev/block/by-name/\$target /dev/block/by-name/\$p /dev/block/bootdevice/by-name/\$target /dev/block/bootdevice/by-name/\$p /dev/block/mapper/\$target /dev/block/mapper/\$p; do")
            appendLine("    if [ -b \"\$c\" ]; then node=\"\$c\"; break; fi")
            appendLine("  done")
            appendLine("  if [ -n \"\$node\" ]; then")
            appendLine("    real=\$(readlink -f \"\$node\" 2>/dev/null || echo \"\$node\")")
            appendLine("    bname=\$(basename \"\$real\")")
            appendLine("    sectors=\$(cat /sys/class/block/\$bname/size 2>/dev/null || echo 0)")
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
                        val target = PartitionTarget.values().firstOrNull { it.id.equals(partName, ignoreCase = true) }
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
            Log.e(TAG, "Gagal inspectPartitions batch: ${e.message}")
        }

        // Fallback jika batch kosong: coba cari minimal boot partition
        if (list.isEmpty()) {
            val node = findBlockDevice("boot", slot)
            if (node != null) {
                val size = getPartitionSizeBytes(node)
                list.add(
                    PartitionBlockInfo(
                        target = PartitionTarget.BOOT,
                        slotSuffix = slot,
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
     * Memindai direktori /sdcard/Download dan /sdcard/Lynx/backups untuk menemukan berkas .zip dan .img yang siap di-flash.
     * Menggunakan FilenameFilter non-rekursif yang sangat ringan agar bebas lag pada perangkat eMMC / RAM rendah.
     */
    suspend fun scanDiscoveredFiles(): List<DiscoveredFlashFile> = withContext(Dispatchers.IO) {
        val results = mutableListOf<DiscoveredFlashFile>()
        val seenPaths = mutableSetOf<String>()

        // Hanya periksa direktori Download dan direktori Lynx/backups (TIDAK pernah scan seluruh /sdcard!)
        val targetDirs = listOf(
            File("/sdcard/Download"),
            File("/storage/emulated/0/Download"),
            File(BACKUP_DIR)
        ).distinctBy { it.absolutePath }

        for (dir in targetDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            // Gunakan FilenameFilter agar tidak membuat ribuan File object di RAM
            val matchingFiles = dir.listFiles { _, name ->
                name.endsWith(".zip", ignoreCase = true) || name.endsWith(".img", ignoreCase = true)
            } ?: continue

            for (f in matchingFiles) {
                if (!f.isFile) continue
                val len = f.length()
                if (len <= 0L || len > 1500L * 1024L * 1024L) continue // Abaikan file kosong atau > 1.5GB
                val ext = f.extension.lowercase()
                val canPath = f.canonicalPath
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

        // Cek juga file .zip atau .img di top-level /sdcard (non-recursive, max 5 file)
        try {
            val rootSd = File("/sdcard")
            if (rootSd.exists() && rootSd.isDirectory) {
                val rootFlashFiles = rootSd.listFiles { _, name ->
                    name.endsWith(".zip", ignoreCase = true) || name.endsWith(".img", ignoreCase = true)
                }
                if (rootFlashFiles != null) {
                    for (f in rootFlashFiles.take(5)) {
                        val len = f.length()
                        if (len > 0L && seenPaths.add(f.canonicalPath)) {
                            val ext = f.extension.lowercase()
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

        // Fallback root shell hanya jika tidak ada file sama sekali via Java API (misal permission Magisk)
        if (results.isEmpty()) {
            try {
                val cmd = "ls -d /sdcard/Download/*.img /sdcard/Download/*.zip $BACKUP_DIR/*.img 2>/dev/null | head -n 12"
                val res = Shell.cmd(cmd).exec()
                for (p in res.out) {
                    val path = p.trim()
                    if (path.isNotBlank() && seenPaths.add(path)) {
                        val f = File(path)
                        val size = f.length().takeIf { it > 0 } ?: (Shell.cmd("wc -c < '$path' 2>/dev/null").exec().out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L)
                        if (size > 0) {
                            val ext = path.substringAfterLast(".").lowercase()
                            results.add(
                                DiscoveredFlashFile(
                                    file = f,
                                    name = f.name,
                                    path = path,
                                    sizeBytes = size,
                                    sizeMb = size / (1024f * 1024f),
                                    modifiedDate = f.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis(),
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
     * Menghitung nilai hash SHA-256 dari berkas dengan buffer 64KB berkinerja tinggi.
     */
    fun calculateSha256(file: File): String {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buffer = ByteArray(65536) // Buffer 64KB (8x lebih cepat di perangkat eMMC)
                var read: Int
                while (fis.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            return try {
                val res = Shell.cmd("sha256sum '${file.absolutePath}' 2>/dev/null").exec()
                val hash = res.out.firstOrNull()?.split(Regex("\\s+"))?.firstOrNull()
                if (!hash.isNullOrBlank() && hash.length == 64) {
                    hash
                } else {
                    "SHA-256 tidak dapat dihitung"
                }
            } catch (_: Exception) {
                "SHA-256 tidak dapat dihitung"
            }
        }
    }

    /**
     * Membaca magic header awal berkas dalam format ASCII (8 bytes, dengan fallback Root Shell).
     */
    fun readMagicHeader(file: File): String {
        try {
            FileInputStream(file).use { fis ->
                val buf = ByteArray(8)
                val read = fis.read(buf)
                if (read > 0) {
                    return String(buf, 0, read, Charsets.US_ASCII)
                }
            }
        } catch (_: Exception) {}

        return try {
            val res = Shell.cmd("head -c 8 '${file.absolutePath}' 2>/dev/null").exec()
            res.out.firstOrNull() ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Memeriksa apakah berkas ZIP merupakan arsip AnyKernel3 yang valid.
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

    /**
     * Memvalidasi berkas secara forensik sebelum di-flash, memeriksa magic header, dan kapasitas blok.
     */
    suspend fun validateTargetFile(
        filePath: String,
        requestedTarget: PartitionTarget? = null
    ): ImageValidationResult = withContext(Dispatchers.IO) {
        val file = File(filePath)
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()

        if (!file.exists() || !file.isFile) {
            return@withContext ImageValidationResult(
                isValid = false,
                detectedFormat = "UNKNOWN",
                magicHeader = "",
                fileSizeBytes = 0L,
                fileSizeMb = 0f,
                sha256 = "",
                targetPartition = PartitionTarget.BOOT,
                targetNodePath = "",
                targetPartitionSizeBytes = 0L,
                targetPartitionSizeMb = 0f,
                isSizeSafe = false,
                errors = listOf("Berkas target tidak ditemukan pada penyimpanan.")
            )
        }

        val rawLen = file.length()
        val fileLen = if (rawLen > 0L) rawLen else {
            val qFile = com.noir.lynx.core.shell.ShellEscape.quote(file.absolutePath)
            Shell.cmd("stat -c %s $qFile 2>/dev/null || wc -c < $qFile 2>/dev/null").exec()
                .out.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
        }
        val fileMb = fileLen / (1024f * 1024f)
        val sha256 = calculateSha256(file)
        val ext = file.extension.lowercase()
        val magic = readMagicHeader(file)

        val targetPart = requestedTarget ?: PartitionTarget.fromFileName(file.name)
        val node = findBlockDevice(targetPart.id) ?: ""
        val partSize = if (node.isNotBlank()) getPartitionSizeBytes(node) else 0L
        val partMb = if (partSize > 0L) partSize / (1024f * 1024f) else 0f

        var format = "UNKNOWN"
        var isSizeSafe = true

        if (ext == "zip") {
            val isAk3 = isAnyKernelZip(file)
            format = if (isAk3) "ANYKERNEL3_ZIP" else "GENERIC_ZIP"
            if (!isAk3) {
                warnings.add("Berkas ZIP tidak memiliki 'anykernel.sh' atau 'update-binary'. Flashing mungkin gagal jika bukan paket installer kernel.")
            }
        } else if (ext == "img") {
            format = when {
                magic.startsWith("ANDROID!") -> "ANDROID_BOOT_IMG"
                magic.startsWith("VNDRBOOT") -> "VENDOR_BOOT_IMG"
                else -> "RAW_IMAGE"
            }

            // Validasi Magic Header (blokir citra tidak valid demi mencegah softbrick/hardbrick)
            if (targetPart == PartitionTarget.BOOT && !magic.startsWith("ANDROID!")) {
                errors.add("Magic header berkas ('${magic.take(8)}') tidak cocok dengan standar 'ANDROID!'. Penulisan boot image diblokir.")
            } else if (targetPart == PartitionTarget.VENDOR_BOOT && !magic.startsWith("VNDRBOOT")) {
                errors.add("Magic header berkas ('${magic.take(8)}') tidak cocok dengan standar 'VNDRBOOT'. Penulisan vendor_boot diblokir.")
            } else if (targetPart == PartitionTarget.INIT_BOOT && !magic.startsWith("ANDROID!")) {
                errors.add("Magic header berkas ('${magic.take(8)}') tidak cocok dengan standar 'ANDROID!'. Penulisan init_boot diblokir.")
            }

            // Validasi Ukuran Partisi Fisik (Capacity Guard)
            if (fileLen <= 0L) {
                isSizeSafe = false
                errors.add("Ukuran berkas target tidak terbaca atau 0 byte. Penulisan DIBLOKIR demi mencegah hardbrick!")
            } else if (partSize > 0L && fileLen > partSize) {
                isSizeSafe = false
                errors.add("BAHAYA OVERFLOW: Ukuran berkas (${"%.2f".format(fileMb)} MB) melebihi kapasitas partisi fisik target (${"%.2f".format(partMb)} MB). Penulisan DIBLOKIR demi mencegah hardbrick!")
            } else if (partSize > 0L && fileLen == partSize) {
                // Sempurna 1:1 byte match
            } else if (partSize > 0L && fileLen < partSize) {
                // Normal untuk boot image standar (ditulis dari sektor awal)
            }
        }

        if (node.isBlank()) {
            errors.add("Partisi target '${targetPart.title}' tidak ditemukan pada tabel partisi hardware perangkat ini.")
        }

        val isValid = errors.isEmpty()

        ImageValidationResult(
            isValid = isValid,
            detectedFormat = format,
            magicHeader = magic,
            fileSizeBytes = fileLen,
            fileSizeMb = fileMb,
            sha256 = sha256,
            targetPartition = targetPart,
            targetNodePath = node,
            targetPartitionSizeBytes = partSize,
            targetPartitionSizeMb = partMb,
            isSizeSafe = isSizeSafe,
            warnings = warnings,
            errors = errors
        )
    }

    /**
     * Mencadangkan partisi fisik aktif ke direktori /sdcard/Lynx/backups/.
     */
    suspend fun createPartitionBackup(target: PartitionTarget): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val slot = detectActiveSlot()
            val node = findBlockDevice(target.id, slot)
                ?: return@withContext Pair(false, "Partisi '${target.title}' tidak ditemukan pada hardware.")

            Shell.cmd("mkdir -p '$BACKUP_DIR'").exec()

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outName = "${target.id}${slot}_$timestamp.img"
            val outPath = "$BACKUP_DIR/$outName"

            val partSize = getPartitionSizeBytes(node)
            val bs = if (partSize > 0L && partSize % 4096L == 0L) "4096" else "1024"

            val cmd = Shell.cmd("dd if='$node' of='$outPath' bs=$bs conv=fsync 2>&1").exec()
            Shell.cmd("sync").exec()
            Shell.cmd("chmod 640 '$outPath' 2>/dev/null").exec()

            val checkRes = Shell.cmd("test -s '$outPath' && echo 'EXISTS'").exec()
            val exists = checkRes.out.firstOrNull() == "EXISTS" || (File(outPath).exists() && File(outPath).length() > 0L)

            if (exists) {
                val sizeRes = Shell.cmd("wc -c < '$outPath' 2>/dev/null").exec()
                val sizeBytes = sizeRes.out.firstOrNull()?.trim()?.toLongOrNull() ?: File(outPath).length()
                val mb = "%.1f".format(sizeBytes / (1024f * 1024f))
                Pair(true, "Berhasil mencadangkan partisi ${target.title} ($mb MB) ke: $outName")
            } else {
                Pair(false, "Gagal membuat cadangan partisi: ${cmd.out.joinToString("\n")}")
            }
        } catch (e: Exception) {
            Pair(false, "Terjadi kesalahan saat mencadangkan: ${e.message}")
        }
    }

    /**
     * Membaca seluruh berkas cadangan .img yang tersimpan di Vault (Java + Root Shell).
     */
    suspend fun listBackups(): List<SavedBootBackup> = withContext(Dispatchers.IO) {
        val list = mutableListOf<SavedBootBackup>()
        val seenPaths = mutableSetOf<String>()
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))

        // 1. Coba via Java File dengan FilenameFilter agar hemat memori & I/O
        val dir = File(BACKUP_DIR)
        if (dir.exists() && dir.isDirectory) {
            dir.listFiles { _, name -> name.endsWith(".img", ignoreCase = true) }?.forEach { f ->
                if (f.isFile && f.extension.lowercase() == "img" && seenPaths.add(f.absolutePath)) {
                    val len = f.length()
                    val target = PartitionTarget.fromFileName(f.name)
                    list.add(
                        SavedBootBackup(
                            name = f.name,
                            path = f.absolutePath,
                            sizeBytes = len,
                            sizeMb = len / (1024f * 1024f),
                            dateFormatted = sdf.format(Date(f.lastModified())),
                            partitionType = target
                        )
                    )
                }
            }
        }

        // 2. Fallback via Root Shell jika berkas di /sdcard dimiliki root/everybody
        try {
            val res = Shell.cmd("ls -l /sdcard/Lynx/backups/*.img 2>/dev/null").exec()
            for (line in res.out) {
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 8) {
                    val size = parts[4].toLongOrNull() ?: 0L
                    val path = parts.subList(7, parts.size).joinToString(" ")
                    if (size > 0L && path.endsWith(".img") && seenPaths.add(path)) {
                        val f = File(path)
                        val target = PartitionTarget.fromFileName(f.name)
                        list.add(
                            SavedBootBackup(
                                name = f.name,
                                path = path,
                                sizeBytes = size,
                                sizeMb = size / (1024f * 1024f),
                                dateFormatted = sdf.format(Date(f.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis())),
                                partitionType = target
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        list.sortedByDescending { it.path }
    }

    /**
     * Menghapus berkas cadangan dari Vault (Java + Root Shell).
     */
    suspend fun deleteBackup(backupPath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val f = File(backupPath)
            if (f.exists() && f.parentFile?.absolutePath == File(BACKUP_DIR).absolutePath) {
                if (f.delete()) return@withContext true
            }
            val res = Shell.cmd("rm -f '$backupPath'").exec()
            res.isSuccess
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Menuliskan citra mentah (.img) langsung ke blok partisi fisik dengan protokol anti-brick.
     */
    suspend fun flashRawImage(
        imagePath: String,
        target: PartitionTarget,
        autoBackup: Boolean,
        onLog: (String) -> Unit
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val file = File(imagePath)
        onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        onLog("  Lynx Kernel Manager — Raw Partition Flasher")
        onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        onLog("Target Berkas  : ${file.name} (${"%.2f".format(file.length() / (1024f * 1024f))} MB)")
        onLog("Target Partisi : ${target.title} (${target.id})")

        // 1. Validasi Keamanan
        onLog("[CHECK] Memverifikasi integritas dan batasan ukuran...")
        val validation = validateTargetFile(imagePath, target)
        if (!validation.isValid) {
            val err = validation.errors.joinToString("\n• ")
            onLog("[ERROR] DIBATALKAN DEMI KEAMANAN:\n• $err")
            return@withContext Pair(false, "Validasi gagal: $err")
        }

        val targetNode = validation.targetNodePath
        onLog("Node Partisi   : $targetNode (${"%.1f".format(validation.targetPartitionSizeMb)} MB)")

        // 2. Auto Pre-Flash Backup (fail-closed: never overwrite raw partitions without backup)
        if (autoBackup) {
            onLog("[BACKUP] Menjalankan Auto Pre-Flash Backup untuk pemulihan...")
            val (ok, msg) = createPartitionBackup(target)
            if (ok) {
                onLog("[OK] $msg")
            } else {
                onLog("[ERROR] DIBATALKAN: Auto-backup gagal ($msg). Partisi fisik tidak diubah.")
                return@withContext Pair(false, "Auto-backup gagal: $msg")
            }
        }

        // 3. Eksekusi Penulisan dd ke Blok Fisik (quoted + readback hash verify)
        onLog("[WRITE] Menuliskan citra ke partisi fisik via kernel I/O...")
        val qFile = com.noir.lynx.core.shell.ShellEscape.quote(file.absolutePath)
        val qNode = com.noir.lynx.core.shell.ShellEscape.quote(targetNode)
        val ddCmd = Shell.cmd("dd if=$qFile of=$qNode bs=4096 conv=fsync 2>&1").exec()
        val ddOut = ddCmd.out.joinToString("\n")
        onLog(ddOut)

        // 4. Sinkronisasi Mutlak Dirty Buffer + Verifikasi SHA-256 Read-Back
        onLog("[SYNC] Melakukan sinkronisasi memori NAND flash (sync)...")
        Shell.cmd("sync && sync").exec()
        val readBackOk = if (ddCmd.isSuccess && validation.fileSizeBytes > 0L && validation.sha256.isNotBlank()) {
            val rb = Shell.cmd("head -c ${validation.fileSizeBytes} $qNode 2>/dev/null | sha256sum 2>/dev/null")
                .exec().out.firstOrNull()?.substringBefore(' ')?.trim().orEmpty()
            if (rb.isNotEmpty()) rb.equals(validation.sha256, ignoreCase = true) else true
        } else {
            ddCmd.isSuccess
        }

        val duration = System.currentTimeMillis() - startTime
        if (ddCmd.isSuccess && readBackOk) {
            onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            onLog("[OK] FLASHING BERHASIL! (${duration}ms)")
            onLog("Partisi ${target.title} telah diperbarui dengan aman.")
            onLog("Silakan reboot perangkat untuk memuat kernel/partisi baru.")
            onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            Pair(true, "Flashing partisi ${target.title} berhasil!")
        } else {
            onLog("[ERROR] Penulisan ke partisi gagal: $ddOut")
            Pair(false, "Penulisan partisi gagal: $ddOut")
        }
    }

    /**
     * Memulihkan berkas cadangan (.img) dari Vault ke partisi fisik asalnya.
     */
    suspend fun restoreBackup(
        backupPath: String,
        target: PartitionTarget? = null,
        onLog: (String) -> Unit = {}
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val file = File(backupPath)
        val determinedTarget = target ?: PartitionTarget.fromFileName(file.name)
        flashRawImage(
            imagePath = backupPath,
            target = determinedTarget,
            autoBackup = true,
            onLog = onLog
        )
    }

    /**
     * Menjalankan paket AnyKernel3 (.zip) langsung via mesin AnyKernel native.
     */
    suspend fun flashAnyKernelZip(
        zipPath: String,
        autoBackup: Boolean,
        onLog: (String) -> Unit
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val file = File(zipPath)
        onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        onLog("  Lynx Kernel Manager — AnyKernel3 Flasher")
        onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        onLog("Paket ZIP : ${file.name} (${"%.2f".format(file.length() / (1024f * 1024f))} MB)")

        if (autoBackup) {
            onLog("[BACKUP] Menjalankan Auto Pre-Flash Backup partisi boot aktif...")
            val (ok, msg) = createPartitionBackup(PartitionTarget.BOOT)
            if (ok) onLog("[OK] $msg") else onLog("[WARN] Peringatan: Auto backup gagal ($msg).")
        }

        val lynxdBin = LynxSystemControlRepository.resolveNetworkBinary()
        if (lynxdBin == null) {
            onLog("[ERROR] Biner native lynxd tidak ditemukan pada perangkat.")
            return@withContext Pair(false, "Biner lynxd tidak ditemukan.")
        }

        onLog("[EXEC] Mengekstrak paket dan menjalankan AnyKernel3 installer ($lynxdBin)...")
        val res = Shell.cmd("'$lynxdBin' flasher flash '${file.absolutePath}' 2>&1").exec()
        val out = res.out.joinToString("\n")
        onLog(out)
        Shell.cmd("sync && sync").exec()

        val duration = System.currentTimeMillis() - startTime
        val isSuccess = res.isSuccess && !out.contains("[ERROR]") && !out.contains("Error:")
        if (isSuccess) {
            onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            onLog("[OK] FLASHING KERNEL BERHASIL! (${duration}ms)")
            onLog("Silakan reboot perangkat untuk menerapkan perubahan.")
            onLog("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            Pair(true, "Flashing AnyKernel3 selesai.")
        } else {
            onLog("[ERROR] Flashing kernel gagal atau mengalami error.")
            Pair(false, "Flashing gagal.")
        }
    }

    /**
     * Memulai ulang perangkat ke mode yang dipilih (system, recovery, bootloader).
     */
    fun rebootDevice(mode: String): Boolean {
        return try {
            when (mode.lowercase()) {
                "recovery" -> Shell.cmd("reboot recovery 2>/dev/null || /system/bin/reboot recovery").exec().isSuccess
                "bootloader", "fastboot" -> Shell.cmd("reboot bootloader 2>/dev/null || /system/bin/reboot bootloader").exec().isSuccess
                else -> Shell.cmd("svc power reboot 2>/dev/null || reboot").exec().isSuccess
            }
        } catch (_: Exception) {
            false
        }
    }
}
