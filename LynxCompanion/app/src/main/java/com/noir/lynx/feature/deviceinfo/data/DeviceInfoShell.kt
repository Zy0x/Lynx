package com.noir.lynx.feature.deviceinfo.data

import com.topjohnwu.superuser.Shell
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.reflect.Method
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Ultra-fast, safe read-only shell & file helper for Device Info probing.
 *
 * Hardening & optimizations:
 * 1. Caches Android hidden SystemProperties.get reflection Method once and caches immutable
 *    `ro.*` getprop fallback lookups in memory.
 * 2. Properly single-quote escapes all interpolated paths/keys and sanitizes batch keys.
 * 3. Uses per-call random nonce sentinels and per-section timeout guards in [execBatch]
 *    so one hanging sysfs node or crafted output cannot stall or spoof other sections.
 * 4. Caps direct and root file reads to 256 KiB and avoids redundant root fallbacks on
 *    genuinely empty readable files.
 */
object DeviceInfoShell {

    private const val DEFAULT_TIMEOUT_SEC = 6
    private const val MAX_DIRECT_READ_BYTES = 256 * 1024
    private val SAFE_KEY_REGEX = Regex("[^a-zA-Z0-9_.-]")
    private val roPropCache = ConcurrentHashMap<String, String>()

    private val sysPropGetMethod: Method? by lazy {
        try {
            Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java, String::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun readFileCapped(file: File, maxBytes: Int = MAX_DIRECT_READ_BYTES): String {
        file.inputStream().use { input ->
            val buf = ByteArray(4096)
            val out = ByteArrayOutputStream()
            var total = 0
            while (total < maxBytes) {
                val toRead = minOf(buf.size, maxBytes - total)
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                total += n
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    private fun rawExecLines(cmd: String): List<String> {
        return try {
            val res = Shell.cmd(cmd).exec()
            if (res.isSuccess || res.out.isNotEmpty()) res.out else emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun wrapWithTimeout(cmd: String, timeoutSec: Int): String {
        if (timeoutSec <= 0) return cmd
        val t = timeoutSec.coerceIn(1, 120)
        val quoted = shellQuote(cmd)
        return "if command -v timeout >/dev/null 2>&1; then " +
            "if timeout -k 1 1 true >/dev/null 2>&1; then timeout -k 2 $t sh -c $quoted; " +
            "elif timeout 1 true >/dev/null 2>&1; then timeout $t sh -c $quoted; " +
            "elif timeout -t 1 true >/dev/null 2>&1; then timeout -t $t sh -c $quoted; " +
            "else sh -c $quoted; fi; " +
            "else sh -c $quoted; fi"
    }

    fun execLines(cmd: String): List<String> = execLines(cmd, DEFAULT_TIMEOUT_SEC)

    fun execLines(cmd: String, timeoutSec: Int): List<String> {
        if (cmd.isBlank()) return emptyList()
        return rawExecLines(wrapWithTimeout(cmd, timeoutSec))
    }

    fun execSingle(cmd: String): String = execSingle(cmd, DEFAULT_TIMEOUT_SEC)

    fun execSingle(cmd: String, timeoutSec: Int): String {
        return execLines(cmd, timeoutSec).firstOrNull()?.trim().orEmpty()
    }

    /**
     * Executes multiple independent shell commands in ONE single libsu round-trip.
     * Uses a per-call random nonce sentinel, sanitized keys, `{ ...; }` isolation, and
     * per-section timeout guards so one failing/hanging command cannot break the batch.
     */
    fun execBatch(sections: Map<String, String>): Map<String, List<String>> =
        execBatch(sections, DEFAULT_TIMEOUT_SEC)

    fun execBatch(sections: Map<String, String>, timeoutSec: Int): Map<String, List<String>> {
        if (sections.isEmpty()) return emptyMap()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val secPrefix = "__LYNX_${nonce}_SEC:"
        val endMarker = "__LYNX_${nonce}_END__"
        val safeToOrig = LinkedHashMap<String, String>(sections.size)
        val clampedTimeout = timeoutSec.coerceIn(0, 120)

        val script = buildString(sections.size * 96 + 256) {
            if (clampedTimeout > 0) {
                append("_lynx_to=''\n")
                append("if command -v timeout >/dev/null 2>&1; then ")
                append("if timeout -k 1 1 true >/dev/null 2>&1; then _lynx_to='timeout -k 2 ")
                append(clampedTimeout)
                append("'; elif timeout 1 true >/dev/null 2>&1; then _lynx_to='timeout ")
                append(clampedTimeout)
                append("'; elif timeout -t 1 true >/dev/null 2>&1; then _lynx_to='timeout -t ")
                append(clampedTimeout)
                append("'; fi; fi\n")
            }
            for ((origKey, cmd) in sections) {
                val base = origKey.replace(SAFE_KEY_REGEX, "_").ifBlank { "sec" }
                var safeKey = base
                var suffix = 1
                while (safeToOrig.containsKey(safeKey)) {
                    safeKey = "${base}_$suffix"
                    suffix++
                }
                safeToOrig[safeKey] = origKey

                val safeCmd = cmd.ifBlank { ":" }
                append("printf '\\n")
                append(secPrefix)
                append(safeKey)
                append("__\\n'\n")
                if (clampedTimeout > 0) {
                    append("if [ -n \"\$_lynx_to\" ]; then \$_lynx_to sh -c ")
                    append(shellQuote(safeCmd))
                    append(" || true; else {\n")
                    append(safeCmd)
                    append("\n} || true; fi\n")
                } else {
                    append("{\n")
                    append(safeCmd)
                    append("\n} || true\n")
                }
            }
            append("printf '\\n")
            append(endMarker)
            append("\\n'\n")
        }

        val raw = rawExecLines(script)
        val result = LinkedHashMap<String, MutableList<String>>(sections.size)
        var currentList: MutableList<String>? = null
        for (line in raw) {
            if (line.startsWith(secPrefix) && line.endsWith("__")) {
                currentList?.let { list ->
                    while (list.isNotEmpty() && list.last().isEmpty()) list.removeAt(list.lastIndex)
                }
                val safeKey = line.substring(secPrefix.length, line.length - 2)
                val origKey = safeToOrig[safeKey]
                currentList = if (origKey != null) result.getOrPut(origKey) { mutableListOf() } else null
            } else if (line == endMarker) {
                currentList?.let { list ->
                    while (list.isNotEmpty() && list.last().isEmpty()) list.removeAt(list.lastIndex)
                }
                currentList = null
            } else if (currentList != null) {
                currentList.add(line)
            }
        }
        currentList?.let { list ->
            while (list.isNotEmpty() && list.last().isEmpty()) list.removeAt(list.lastIndex)
        }
        return result
    }

    fun readFileDirectOrRoot(path: String): String {
        val f = File(path)
        if (f.exists() && f.canRead()) {
            try {
                return readFileCapped(f).replace('\u0000', ' ').trim()
            } catch (_: Throwable) {
                // Fall through to root shell (e.g. SELinux EACCES after stat).
            }
        }
        val q = shellQuote(path)
        return execLines("head -c $MAX_DIRECT_READ_BYTES $q 2>/dev/null | tr '\\0' ' '")
            .joinToString("\n")
            .trim()
    }

    fun readLinesDirectOrRoot(path: String): List<String> {
        val f = File(path)
        if (f.exists() && f.canRead()) {
            try {
                val content = readFileCapped(f)
                return if (content.isEmpty()) emptyList() else content.reader().readLines()
            } catch (_: Throwable) {
                // Fall through to root shell.
            }
        }
        val q = shellQuote(path)
        return execLines("head -c $MAX_DIRECT_READ_BYTES $q 2>/dev/null")
    }

    /**
     * Reads the first readable non-empty file among [paths] in at most ONE shell call.
     * Returns (path, content) or ("" to "").
     */
    fun readFirstExisting(paths: List<String>): Pair<String, String> {
        if (paths.isEmpty()) return "" to ""
        val fallbackPaths = ArrayList<String>(paths.size)
        for (p in paths) {
            val f = File(p)
            if (f.exists() && f.canRead()) {
                try {
                    val txt = readFileCapped(f).replace('\u0000', ' ').trim()
                    if (txt.isNotEmpty()) return p to txt
                    continue
                } catch (_: Throwable) {
                    // Unreadable directly despite stat; include in root fallback.
                }
            }
            fallbackPaths.add(p)
        }
        if (fallbackPaths.isEmpty()) return "" to ""
        val cmd = buildString {
            append("for p in ")
            fallbackPaths.forEach { append(shellQuote(it)).append(' ') }
            append("; do if [ -r \"\$p\" ]; then v=\$(head -c ")
            append(MAX_DIRECT_READ_BYTES)
            append(" \"\$p\" 2>/dev/null | tr '\\0' ' '); if [ -n \"\$v\" ]; then printf '%s|%s\\n' \"\$p\" \"\$v\"; break; fi; fi; done")
        }
        val hit = execLines(cmd).joinToString("\n").trim()
        val sep = hit.indexOf('|')
        return if (sep > 0) hit.substring(0, sep) to hit.substring(sep + 1).trim() else "" to ""
    }

    fun getProp(key: String): String {
        val m = sysPropGetMethod
        if (m != null) {
            try {
                return (m.invoke(null, key, "") as? String)?.trim().orEmpty()
            } catch (_: Throwable) {
            }
        }
        if (key.startsWith("ro.")) {
            roPropCache[key]?.let { return it }
            val value = execSingle("getprop ${shellQuote(key)} 2>/dev/null")
            roPropCache[key] = value
            return value
        }
        return execSingle("getprop ${shellQuote(key)} 2>/dev/null")
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes == 0L) return "0 B"
        val kib = bytes / 1024.0
        val mib = kib / 1024.0
        val gib = mib / 1024.0
        val tib = gib / 1024.0
        return when {
            tib >= 1.0 -> String.format(Locale.US, "%.2f TiB", tib)
            gib >= 1.0 -> String.format(Locale.US, "%.2f GiB", gib)
            mib >= 1.0 -> String.format(Locale.US, "%.1f MiB", mib)
            kib >= 1.0 -> String.format(Locale.US, "%.0f KiB", kib)
            else -> "$bytes B"
        }
    }

    fun formatDurationSeconds(totalSeconds: Long): String {
        if (totalSeconds < 0L) return "—"
        val days = totalSeconds / 86400L
        val hrs = (totalSeconds % 86400L) / 3600L
        val mins = (totalSeconds % 3600L) / 60L
        val secs = totalSeconds % 60L
        return if (days > 0L) {
            String.format(Locale.US, "%dd %02d:%02d:%02d", days, hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
        }
    }
}
