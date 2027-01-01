package com.noir.lynx.feature.hud.autoskip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class InstalledVisionPack(
    val pack: VisionPack,
    val directory: File,
    val patchSignatures: Map<String, ByteArray>
)

/**
 * Local storage & strict SAF importer for declarative [VisionPack] v1 bundles (`.json` or `.lynxskip.zip`).
 * Rejects zip bombs, path traversal, oversized files, and unsupported schema versions before saving.
 */
object VisionPackStore {
    private const val ROOT_DIR_NAME = "autoskip_packs"
    private const val RULES_FILE = "rules.json"
    private const val SIGS_FILE = "signatures.json"

    private fun rootDir(context: Context): File =
        File(context.filesDir, ROOT_DIR_NAME).apply { if (!exists()) mkdirs() }

    fun importFromUri(context: Context, uri: Uri): VisionPackValidationResult {
        val rawBytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readBounded(stream, VisionPackCodec.MAX_ZIP_BYTES)
            }
        }.getOrElse {
            return VisionPackValidationResult(null, listOf("Gagal membaca file: ${it.message}"))
        } ?: return VisionPackValidationResult(null, listOf("File tidak dapat dibuka atau melebihi batas 2 MB."))

        val looksZip = rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
        return if (looksZip) {
            importZipBytes(context, rawBytes)
        } else {
            val text = runCatching { String(rawBytes, Charsets.UTF_8) }.getOrElse {
                return VisionPackValidationResult(null, listOf("File bukan JSON UTF-8 yang valid."))
            }
            importJsonText(context, text, emptyMap())
        }
    }

    private fun importZipBytes(context: Context, zipBytes: ByteArray): VisionPackValidationResult {
        var rulesJson: String? = null
        val rawPatches = linkedMapOf<String, ByteArray>()
        var totalUncompressed = 0L
        var entryCount = 0

        val parseErr = runCatching {
            ZipInputStream(zipBytes.inputStream()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount++
                    if (entryCount > VisionPackCodec.MAX_ZIP_ENTRIES) {
                        return@use "Arsip melebihi batas ${VisionPackCodec.MAX_ZIP_ENTRIES} file."
                    }
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    val cleanName = entry.name.replace('\\', '/').trim()
                    if (cleanName.startsWith("/") || cleanName.contains("..")) {
                        return@use "Path tidak aman di dalam ZIP: '$cleanName'."
                    }
                    val remaining = (VisionPackCodec.MAX_UNCOMPRESSED_BYTES - totalUncompressed)
                        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    if (remaining <= 0) {
                        return@use "Ukuran ekstrak ZIP melebihi batas 4 MB."
                    }
                    val data = readBounded(zis, remaining)
                        ?: return@use "Ukuran ekstrak ZIP melebihi batas 4 MB."
                    totalUncompressed += data.size.toLong()
                    when {
                        cleanName == RULES_FILE -> rulesJson = String(data, Charsets.UTF_8)
                        cleanName.startsWith("patches/") -> {
                            val fileName = cleanName.removePrefix("patches/")
                            if (!VisionPackCodec.isSafePatchFileName(fileName)) {
                                return@use "Nama patch tidak valid: '$fileName'."
                            }
                            rawPatches[fileName] = data
                        }
                    }
                    zis.closeEntry()
                }
                null
            }
        }.getOrElse { "Arsip ZIP rusak: ${it.message}" }

        if (parseErr != null) return VisionPackValidationResult(null, listOf(parseErr))
        val json = rulesJson ?: return VisionPackValidationResult(null, listOf("File rules.json tidak ditemukan di root arsip ZIP."))
        return importJsonText(context, json, rawPatches)
    }

    private fun importJsonText(
        context: Context,
        rulesJson: String,
        rawPatches: Map<String, ByteArray>
    ): VisionPackValidationResult {
        val validation = VisionPackCodec.parseAndValidate(rulesJson)
        val pack = validation.pack ?: return validation
        val errors = mutableListOf<String>()
        val signatures = linkedMapOf<String, String>()

        // Decode & validate all referenced PNG patches into compact 16×12×3 RGB signatures
        pack.referencedPatchFiles().forEach { fileName ->
            val pngBytes = rawPatches[fileName]
            if (pngBytes == null) {
                errors.add("Patch '$fileName' dirujuk oleh rules.json tetapi tidak ditemukan di folder patches/.")
                return@forEach
            }
            val sigBytes = decodePngSignature(pngBytes)
            if (sigBytes == null) {
                errors.add("Patch '$fileName' gagal dibaca sebagai gambar PNG.")
                return@forEach
            }
            signatures[fileName] = AutoSkipBetaCodec.encodeSignatureHex(sigBytes)
        }
        if (errors.isNotEmpty()) {
            return VisionPackValidationResult(null, errors, validation.warnings)
        }

        val targetDir = File(rootDir(context), pack.id)
        val stagingDir = File(rootDir(context), "${pack.id}.tmp")
        runCatching {
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            stagingDir.mkdirs()
            File(stagingDir, RULES_FILE).writeText(rulesJson, Charsets.UTF_8)
            val sigJson = JSONObject()
            signatures.forEach { (k, v) -> sigJson.put(k, v) }
            File(stagingDir, SIGS_FILE).writeText(sigJson.toString(), Charsets.UTF_8)
            if (rawPatches.isNotEmpty()) {
                val pDir = File(stagingDir, "patches").apply { mkdirs() }
                rawPatches.forEach { (name, bytes) ->
                    if (VisionPackCodec.isSafePatchFileName(name)) {
                        File(pDir, name).writeBytes(bytes)
                    }
                }
            }
            if (targetDir.exists()) targetDir.deleteRecursively()
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
        }.onFailure {
            runCatching { stagingDir.deleteRecursively() }
            return VisionPackValidationResult(null, listOf("Gagal menyimpan Vision Pack: ${it.message}"))
        }
        return validation
    }

    private fun decodePngSignature(pngBytes: ByteArray): ByteArray? = runCatching {
        val raw = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size) ?: return null
        val bmp = if (raw.config == Bitmap.Config.ARGB_8888) raw else {
            val copy = raw.copy(Bitmap.Config.ARGB_8888, false)
            raw.recycle()
            copy ?: return null
        }
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) {
            bmp.recycle()
            return null
        }
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        bmp.recycle()
        VisionPackEvaluator.sampleSignatureFromArgbPixels(pixels, w, h)
    }.getOrNull()

    fun listInstalled(context: Context): List<InstalledVisionPack> {
        val root = rootDir(context)
        val dirs = root.listFiles()?.filter { it.isDirectory && !it.name.endsWith(".tmp") } ?: return emptyList()
        return dirs.mapNotNull { dir -> loadPackFromDir(dir) }.sortedBy { it.pack.name.lowercase() }
    }

    fun findForPackage(context: Context, packageName: String): InstalledVisionPack? {
        if (packageName.isBlank()) return null
        return listInstalled(context).firstOrNull { installed ->
            installed.pack.packages.any { it.equals(packageName, ignoreCase = true) }
        }
    }

    fun allPackages(context: Context): Set<String> =
        listInstalled(context).flatMap { it.pack.packages }.toSet()

    fun removePack(context: Context, packId: String): Boolean {
        if (!VisionPackCodec.isValidPackId(packId)) return false
        val dir = File(rootDir(context), packId)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    private fun loadPackFromDir(dir: File): InstalledVisionPack? {
        val rulesFile = File(dir, RULES_FILE)
        if (!rulesFile.isFile) return null
        val text = runCatching { rulesFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val pack = VisionPackCodec.parseAndValidate(text).pack ?: return null
        val sigs = linkedMapOf<String, ByteArray>()
        val sigFile = File(dir, SIGS_FILE)
        if (sigFile.isFile) {
            runCatching {
                val obj = JSONObject(sigFile.readText(Charsets.UTF_8))
                obj.keys().forEach { key ->
                    val decoded = AutoSkipBetaCodec.decodeSignatureHex(obj.optString(key, ""))
                    if (decoded.size == AutoSkipBetaCodec.SIG_BYTES) sigs[key] = decoded
                }
            }
        }
        return InstalledVisionPack(pack, dir, sigs)
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
