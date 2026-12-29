package com.noir.lynx.feature.flasher

import java.io.File

/**
 * Target partisi fisik Android yang diizinkan untuk di-flash atau dicadangkan.
 * Membatasi penulisan hanya pada partisi boot/recovery yang relevan.
 */
enum class PartitionTarget(
    val id: String,
    val title: String,
    val desc: String,
    val expectedMagic: String = ""
) {
    BOOT("boot", "Boot (Kernel)", "Kernel & ramdisk utama", "ANDROID!"),
    VENDOR_BOOT("vendor_boot", "Vendor Boot", "Ramdisk vendor, modul & DTB", "VNDRBOOT"),
    DTBO("dtbo", "DTBO", "Device tree blob overlay", ""),
    INIT_BOOT("init_boot", "Init Boot", "Ramdisk generik (Android 13+)", "ANDROID!"),
    RECOVERY("recovery", "Recovery", "Mode pemulihan khusus", "ANDROID!");

    fun localizedDesc(isEnglish: Boolean): String = when (this) {
        BOOT -> if (isEnglish) "Kernel & primary ramdisk" else "Kernel & ramdisk utama"
        VENDOR_BOOT -> if (isEnglish) "Vendor ramdisk, modules & DTB" else "Ramdisk vendor, modul & DTB"
        DTBO -> if (isEnglish) "Device tree blob overlay" else "Device tree blob overlay"
        INIT_BOOT -> if (isEnglish) "Generic ramdisk (Android 13+)" else "Ramdisk generik (Android 13+)"
        RECOVERY -> if (isEnglish) "Dedicated custom recovery" else "Mode pemulihan khusus"
    }

    companion object {
        fun fromFileName(name: String): PartitionTarget {
            val lower = name.lowercase()
            return when {
                lower.startsWith("init_boot") || lower.contains("init_boot") -> INIT_BOOT
                lower.startsWith("vendor_boot") || lower.contains("vendor_boot") -> VENDOR_BOOT
                lower.startsWith("dtbo") || lower.contains("dtbo") -> DTBO
                lower.startsWith("recovery") || lower.contains("recovery") || lower.contains("twrp") || lower.contains("orangefox") -> RECOVERY
                else -> BOOT
            }
        }

        fun fromId(id: String): PartitionTarget =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BOOT
    }
}

/**
 * Informasi blok partisi fisik kernel yang terdeteksi pada hardware.
 */
data class PartitionBlockInfo(
    val target: PartitionTarget,
    val slotSuffix: String,
    val nodePath: String,
    val realDevice: String,
    val sizeBytes: Long,
    val sizeMb: Float,
    val isAvailable: Boolean
)

/**
 * Berkas paket kernel (.zip) atau citra mentah (.img) yang terdeteksi di penyimpanan lokal.
 */
data class DiscoveredFlashFile(
    val file: File,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val sizeMb: Float,
    val modifiedDate: Long,
    val isZip: Boolean,
    val isImg: Boolean
)

/**
 * Ringkasan kondisi baterai & ruang kosong /data sebelum operasi penulisan partisi.
 */
data class FlashEnvironmentStatus(
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val dataFreeBytes: Long = -1L,
    val dataFreeGb: Float = -1f,
    val warnings: List<String> = emptyList()
) {
    val isBatteryKnown: Boolean get() = batteryPercent in 0..100
    val isBatteryLow: Boolean get() = batteryPercent in 0..29
    val isDataKnown: Boolean get() = dataFreeBytes >= 0L && dataFreeGb >= 0f
    val isDataLow: Boolean get() = dataFreeGb in 0f..0.99f
    val isDataTight: Boolean get() = dataFreeGb in 0f..4.99f
    val isSafe: Boolean get() = isBatteryKnown && !isBatteryLow && isDataKnown && !isDataLow
}

/**
 * Status read-only slot A/B, dukungan partisi dinamis (Fastbootd), dan metadata AVB/vbmeta.
 */
data class SlotAndAvbStatus(
    val activeSlot: String = "",
    val isAbDevice: Boolean = false,
    val inactiveSlot: String = "",
    val bootctlCurrentSlot: String = "",
    val hasDynamicPartitions: Boolean = false,
    val vbmetaDeviceState: String = "",
    val verifiedBootState: String = "",
    val flashLocked: String = "",
    val vbmetaDigestPrefix: String = ""
)

/**
 * Status pemeriksaan SHA-256 berkas cadangan terhadap berkas pendamping (.sha256).
 */
enum class BackupIntegrityState {
    VERIFIED,
    MISMATCH,
    NO_SIDECAR,
    ERROR
}

data class BackupIntegrityResult(
    val state: BackupIntegrityState,
    val computedSha256: String = "",
    val expectedSha256: String = "",
    val message: String = ""
)

/**
 * Hasil validasi berkas sebelum ditulis ke partisi boot/recovery.
 */
data class ImageValidationResult(
    val isValid: Boolean,
    val detectedFormat: String, // "ANYKERNEL3_ZIP", "GENERIC_ZIP", "ANDROID_BOOT_IMG", "VENDOR_BOOT_IMG", "DTBO_IMG", "RAW_DTB", "SPARSE_IMG", "RAW_IMAGE", "UNKNOWN"
    val magicHeader: String,
    val fileSizeBytes: Long,
    val fileSizeMb: Float,
    val sha256: String,
    val targetPartition: PartitionTarget,
    val targetNodePath: String,
    val targetPartitionSizeBytes: Long,
    val targetPartitionSizeMb: Float,
    val isSizeSafe: Boolean,
    val warnings: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
    val isMagicSafe: Boolean = true,
    val isEnvironmentSafe: Boolean = true,
    val batteryPercent: Int = -1,
    val dataFreeGb: Float = -1f
)

/**
 * Entri berkas cadangan (.img) partisi boot/recovery di /sdcard/Lynx/backups/.
 */
data class SavedBootBackup(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val sizeMb: Float,
    val dateFormatted: String,
    val partitionType: PartitionTarget,
    val hasSha256Sidecar: Boolean = false,
    val sha256Prefix: String = ""
)
