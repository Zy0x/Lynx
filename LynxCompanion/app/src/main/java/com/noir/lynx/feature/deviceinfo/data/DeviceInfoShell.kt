package com.noir.lynx.feature.deviceinfo.data

import com.topjohnwu.superuser.Shell
import java.io.File

/**
 * Lightweight, safe read-only shell & file helper for Device Info probing.
 * Uses libsu root shell when available, falling back gracefully to direct userspace reads.
 */
object DeviceInfoShell {

    fun execLines(cmd: String): List<String> {
        return try {
            val res = Shell.cmd(cmd).exec()
            if (res.isSuccess || res.out.isNotEmpty()) res.out else emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun execSingle(cmd: String): String {
        return execLines(cmd).firstOrNull()?.trim().orEmpty()
    }

    fun readFileDirectOrRoot(path: String): String {
        try {
            val f = File(path)
            if (f.exists() && f.canRead()) {
                val txt = f.readText().replace('\u0000', ' ').trim()
                if (txt.isNotEmpty()) return txt
            }
        } catch (_: Throwable) {
        }
        return execSingle("cat '$path' 2>/dev/null | tr '\\0' ' '").trim()
    }

    fun readLinesDirectOrRoot(path: String): List<String> {
        try {
            val f = File(path)
            if (f.exists() && f.canRead()) {
                val lines = f.readLines()
                if (lines.isNotEmpty()) return lines
            }
        } catch (_: Throwable) {
        }
        return execLines("cat '$path' 2>/dev/null")
    }

    fun getProp(key: String): String {
        try {
            val cls = Class.forName("android.os.SystemProperties")
            val m = cls.getMethod("get", String::class.java, String::class.java)
            val v = (m.invoke(null, key, "") as? String)?.trim().orEmpty()
            if (v.isNotEmpty()) return v
        } catch (_: Throwable) {
        }
        return execSingle("getprop '$key' 2>/dev/null")
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(java.util.Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDurationSeconds(totalSeconds: Long): String {
        if (totalSeconds <= 0L) return "00:00:00"
        val hrs = totalSeconds / 3600
        val mins = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    }
}
