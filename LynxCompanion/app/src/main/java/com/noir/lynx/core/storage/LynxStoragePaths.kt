package com.noir.lynx.core.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.noir.lynx.core.shell.ShellEscape
import com.topjohnwu.superuser.Shell
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Single Source of Truth for all Lynx user-visible storage, backup, and export paths.
 * Canonical root: `/sdcard/Lynx/` (`/storage/emulated/0/Lynx/`).
 * Falls back to `Download/Lynx/<subfolder>/` ONLY when direct storage & root copy both fail.
 */
object LynxStoragePaths {
    const val ROOT_PATH = "/storage/emulated/0/Lynx"
    const val DISPLAY_ROOT = "/sdcard/Lynx"

    const val SUB_BACKUPS = "backups"
    const val SUB_DEFAULTS = "defaults"
    const val SUB_APPS = "apps"
    const val SUB_APPS_APK = "apps/apk"
    const val SUB_REPORTS = "reports"
    const val SUB_LOGS = "logs"
    const val SUB_PROPS = "props"
    const val SUB_MODULES = "modules"
    const val SUB_HOSTS = "hosts"

    const val MAX_IMPORT_BYTES = 512_000

    val PROTECTED_CLEANER_SUBFOLDERS = setOf(
        SUB_BACKUPS,
        SUB_DEFAULTS,
        SUB_APPS,
        SUB_REPORTS,
        SUB_LOGS,
        SUB_PROPS,
        SUB_MODULES,
        SUB_HOSTS
    )

    data class SavedFileResult(
        val ok: Boolean,
        val fileName: String,
        val displayPath: String,
        val refPathOrUri: String,
        val sizeBytes: Long = 0L,
        val usedFallback: Boolean = false,
        val isMediaStore: Boolean = false
    )

    data class StoredFileEntry(
        val name: String,
        val absolutePath: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long
    )

    fun dir(subFolder: String): File =
        if (subFolder.isBlank()) File(ROOT_PATH) else File(ROOT_PATH, sanitizeSubFolder(subFolder))

    fun displayDir(subFolder: String): String =
        if (subFolder.isBlank()) "$DISPLAY_ROOT/" else "$DISPLAY_ROOT/${sanitizeSubFolder(subFolder)}/"

    fun displayPath(subFolder: String, fileName: String): String =
        "${displayDir(subFolder)}$fileName"

    fun sanitizeSubFolder(raw: String): String =
        raw.trim().trim('/').split('/').filter { it.isNotBlank() && it != "." && it != ".." }.joinToString("/")

    /** Strict single-segment filename validation preventing traversal or shell injection. */
    fun isSafeFileName(name: String): Boolean {
        if (name.isBlank() || name.length > 180) return false
        if (name == "." || name == "..") return false
        if (name.contains('/') || name.contains('\\') || name.contains('\u0000') || name.contains("..")) return false
        return name.all { it.isLetterOrDigit() || it in "._- ()+" }
    }

    /** Reads at most [maxBytes] from [input] to avoid OOM if the user selects an unexpectedly large file. */
    fun readStreamTextBounded(input: InputStream, maxBytes: Int = MAX_IMPORT_BYTES): String? {
        val out = ByteArrayOutputStream(minOf(maxBytes, 16_384))
        val buf = ByteArray(8_192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /** Reads a file on `/sdcard/Lynx/...` safely with a size cap (direct or root fallback). */
    fun readTextBounded(filePath: String, maxBytes: Int = MAX_IMPORT_BYTES): String? {
        val f = File(filePath)
        if (f.isFile && f.canRead()) {
            if (f.length() > maxBytes) return null
            return runCatching { f.inputStream().use { readStreamTextBounded(it, maxBytes) } }.getOrNull()
        }
        if (Shell.isAppGrantedRoot() != false && filePath.startsWith("$ROOT_PATH/")) {
            val q = ShellEscape.quote(filePath)
            val sz = Shell.cmd("stat -c '%s' $q 2>/dev/null || echo -1").exec().out.firstOrNull()?.trim()?.toLongOrNull() ?: -1L
            if (sz !in 1L..maxBytes.toLong()) return null
            val lines = Shell.cmd("cat $q 2>/dev/null").exec().out
            if (lines.isEmpty()) return null
            return lines.joinToString("\n").takeIf { it.toByteArray(Charsets.UTF_8).size <= maxBytes }
        }
        return null
    }

    /**
     * Streams bytes into `/sdcard/Lynx/<subFolder>/<fileName>` (direct -> root copy -> Download/Lynx fallback).
     */
    fun writeStream(
        context: Context,
        subFolder: String,
        fileName: String,
        mimeType: String,
        writer: (OutputStream) -> Unit
    ): SavedFileResult {
        val cleanSub = sanitizeSubFolder(subFolder)
        val safeName = fileName.takeIf { isSafeFileName(it) }
            ?: fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "lynx_export.bin" }
        val targetDir = dir(cleanSub)
        val targetFile = File(targetDir, safeName)

        // 1. Direct write into /storage/emulated/0/Lynx/<subFolder>/ (preferred when storage permission is granted)
        val directRes = runCatching {
            if (!targetDir.exists()) targetDir.mkdirs()
            val tmp = File(targetDir, ".$safeName.tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    writer(out)
                    out.flush()
                }
                if (targetFile.exists()) targetFile.delete()
                check(tmp.renameTo(targetFile) || tmp.copyTo(targetFile, overwrite = true).exists())
            } finally {
                if (tmp.exists()) tmp.delete()
            }
            scanFile(context, targetFile)
            SavedFileResult(
                ok = true,
                fileName = safeName,
                displayPath = displayPath(cleanSub, safeName),
                refPathOrUri = targetFile.absolutePath,
                sizeBytes = targetFile.length(),
                usedFallback = false,
                isMediaStore = false
            )
        }.getOrNull()
        if (directRes != null && directRes.sizeBytes >= 0L) return directRes

        // 2. Stage in app cacheDir then copy via root Shell (handles Android 11+ without MANAGE_EXTERNAL_STORAGE)
        if (Shell.isAppGrantedRoot() != false) {
            val stageDir = File(context.cacheDir, "storage_stage").apply { mkdirs() }
            val stageFile = File(stageDir, safeName)
            val rootRes = runCatching {
                FileOutputStream(stageFile).use { out ->
                    writer(out)
                    out.flush()
                }
                val qDir = ShellEscape.quote(targetDir.absolutePath)
                val qStage = ShellEscape.quote(stageFile.absolutePath)
                val qDst = ShellEscape.quote(targetFile.absolutePath)
                val cmd = "mkdir -p $qDir && cp -f $qStage $qDst && chmod 664 $qDst && " +
                    "chown media_rw:media_rw $qDst 2>/dev/null || true; " +
                    "[ -f $qDst ] && stat -c '%s' $qDst || echo ERR"
                val out = Shell.cmd(cmd).exec().out.lastOrNull()?.trim().orEmpty()
                val sz = out.toLongOrNull() ?: return@runCatching null
                scanFile(context, targetFile)
                SavedFileResult(
                    ok = true,
                    fileName = safeName,
                    displayPath = displayPath(cleanSub, safeName),
                    refPathOrUri = targetFile.absolutePath,
                    sizeBytes = sz,
                    usedFallback = false,
                    isMediaStore = false
                )
            }.getOrNull()
            runCatching { stageFile.delete() }
            if (rootRes != null) return rootRes
        }

        // 3. Fallback to MediaStore Download/Lynx/<subFolder>/ if neither direct nor root is available
        val dlSub = if (cleanSub.isBlank()) "Lynx" else "Lynx/$cleanSub"
        val fbRes = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$dlSub")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
                try {
                    resolver.openOutputStream(uri)?.use { writer(it) } ?: error("null output stream")
                    val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    SavedFileResult(
                        ok = true,
                        fileName = safeName,
                        displayPath = "Download/$dlSub/$safeName",
                        refPathOrUri = uri.toString(),
                        usedFallback = true,
                        isMediaStore = true
                    )
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
            } else {
                @Suppress("DEPRECATION")
                val dlDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), dlSub)
                if (!dlDir.exists()) dlDir.mkdirs()
                val outFile = File(dlDir, safeName)
                FileOutputStream(outFile).use { writer(it) }
                SavedFileResult(
                    ok = true,
                    fileName = safeName,
                    displayPath = "Download/$dlSub/$safeName",
                    refPathOrUri = outFile.absolutePath,
                    sizeBytes = outFile.length(),
                    usedFallback = true,
                    isMediaStore = false
                )
            }
        }.getOrNull()
        if (fbRes != null) return fbRes

        return SavedFileResult(
            ok = false,
            fileName = safeName,
            displayPath = displayPath(cleanSub, safeName),
            refPathOrUri = "",
            usedFallback = false
        )
    }

    /** Copies an existing local file (e.g. a cached ZIP) to `/sdcard/Lynx/<subFolder>/<fileName>`. */
    fun copyFile(
        context: Context,
        sourceFile: File,
        subFolder: String,
        fileName: String = sourceFile.name,
        mimeType: String
    ): SavedFileResult = writeStream(context, subFolder, fileName, mimeType) { out ->
        sourceFile.inputStream().use { inp -> inp.copyTo(out) }
    }

    /** Lists files inside `/sdcard/Lynx/<subFolder>/` sorted newest-first. */
    fun listFiles(
        subFolder: String,
        prefix: String = "",
        suffix: String = ""
    ): List<StoredFileEntry> {
        val cleanSub = sanitizeSubFolder(subFolder)
        val targetDir = dir(cleanSub)
        val direct = runCatching {
            if (!targetDir.isDirectory || !targetDir.canRead()) return@runCatching null
            targetDir.listFiles()
                ?.filter { f ->
                    f.isFile &&
                        isSafeFileName(f.name) &&
                        !f.name.startsWith(".") &&
                        (prefix.isEmpty() || f.name.startsWith(prefix)) &&
                        (suffix.isEmpty() || f.name.endsWith(suffix, ignoreCase = true))
                }
                ?.map { StoredFileEntry(it.name, it.absolutePath, it.length(), it.lastModified()) }
                ?.sortedByDescending { it.lastModifiedMs }
        }.getOrNull()
        // On Android 11+ FUSE without MANAGE_EXTERNAL_STORAGE, listFiles() may return an empty array
        // rather than throwing; fall through to root Shell listing when direct listing is empty.
        if (!direct.isNullOrEmpty()) return direct

        if (Shell.isAppGrantedRoot() == false) return emptyList()
        val qDir = ShellEscape.quote(targetDir.absolutePath)
        val lines = runCatching {
            Shell.cmd(
                "[ -d $qDir ] && for f in $qDir/*; do [ -f \"\$f\" ] && printf '%s|%s|%s\\n' \"\${f##*/}\" \"\$(stat -c '%s' \"\$f\" 2>/dev/null || echo 0)\" \"\$(stat -c '%Y' \"\$f\" 2>/dev/null || echo 0)\"; done"
            ).exec().out
        }.getOrDefault(emptyList())
        return lines.mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 3) return@mapNotNull null
            val name = p[0].trim()
            if (!isSafeFileName(name) || name.startsWith(".")) return@mapNotNull null
            if (prefix.isNotEmpty() && !name.startsWith(prefix)) return@mapNotNull null
            if (suffix.isNotEmpty() && !name.endsWith(suffix, ignoreCase = true)) return@mapNotNull null
            val sz = p[1].trim().toLongOrNull() ?: 0L
            val modMs = (p[2].trim().toLongOrNull() ?: 0L) * 1000L
            StoredFileEntry(name, File(targetDir, name).absolutePath, sz, modMs)
        }.sortedByDescending { it.lastModifiedMs }
    }

    /** Deletes a single validated file inside `/sdcard/Lynx/<subFolder>/`. */
    fun deleteFile(subFolder: String, fileName: String): Boolean {
        if (!isSafeFileName(fileName)) return false
        val target = File(dir(subFolder), fileName)
        if (!target.absolutePath.startsWith("$ROOT_PATH/")) return false
        val direct = runCatching {
            if (target.exists() && target.delete()) true else false
        }.getOrDefault(false)
        if (direct) return true
        if (Shell.isAppGrantedRoot() == false) return false
        val q = ShellEscape.quote(target.absolutePath)
        return runCatching {
            Shell.cmd("rm -f $q && [ ! -e $q ]").exec().isSuccess
        }.getOrDefault(false)
    }

    /** Stages a shareable copy into cacheDir/exports and opens Android's Share Sheet via FileProvider. */
    fun shareStoredFile(
        context: Context,
        entry: StoredFileEntry,
        mimeType: String,
        chooserTitle: String
    ): Boolean = runCatching {
        if (!isSafeFileName(entry.name)) return@runCatching false
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val staged = File(exportDir, entry.name)
        val src = File(entry.absolutePath)
        if (src.isFile && src.canRead()) {
            src.copyTo(staged, overwrite = true)
        } else if (Shell.isAppGrantedRoot() != false && entry.absolutePath.startsWith("$ROOT_PATH/")) {
            val qSrc = ShellEscape.quote(entry.absolutePath)
            val qDst = ShellEscape.quote(staged.absolutePath)
            Shell.cmd("cp -f $qSrc $qDst && chmod 644 $qDst").exec()
        }
        if (!staged.isFile || staged.length() <= 0L) return@runCatching false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", staged)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, entry.name)
            clipData = android.content.ClipData.newRawUri(entry.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        true
    }.getOrDefault(false)

    private fun scanFile(context: Context, file: File) {
        runCatching {
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null)
        }
    }
}
