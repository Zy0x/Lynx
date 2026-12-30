package com.noir.lynx.core.shell

/**
 * Safe POSIX shell quoting and strict kernel path allowlist helpers for root shell execution.
 */
object ShellEscape {
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private val ALLOWED_KERNEL_PREFIXES = listOf(
        "/sys/devices/",
        "/sys/class/",
        "/sys/block/",
        "/sys/module/",
        "/sys/kernel/",
        "/proc/sys/",
        "/proc/ppm/",
        "/proc/gpufreq/",
        "/proc/gpufreqv2/",
        "/proc/ged/",
        "/proc/mali/",
        "/proc/cpufreq/",
        "/proc/driver/thermal/",
        "/proc/mtk_"
    )

    private val BLOCKED_KERNEL_PREFIXES = listOf(
        "/sys/kernel/debug/",
        "/sys/kernel/security/",
        "/sys/kernel/config/",
        "/sys/kernel/tracing/",
        "/sys/firmware/",
        "/sys/power/",
        "/proc/sys/kernel/core_pattern",
        "/proc/sys/kernel/modprobe",
        "/proc/sys/kernel/hotplug",
        "/proc/sys/kernel/poweroff_cmd",
        "/proc/sys/kernel/uevent_helper",
        "/proc/sys/kernel/crash_kexec_post_notifiers",
        "/proc/sys/kernel/modules_disabled",
        "/proc/sys/kernel/ctrl-alt-del",
        "/proc/sys/kernel/kptr_restrict",
        "/proc/sys/kernel/dmesg_restrict",
        "/proc/sys/kernel/randomize_va_space",
        "/proc/sys/kernel/sysrq",
        "/proc/sys/kernel/panic",
        "/proc/sys/fs/suid_dumpable",
        "/proc/sys/vm/panic_on_oom"
    )

    private val SHELL_META_REGEX = Regex("[\$`\"';|&\\\\\\s<>(){}\\[\\]*?]")

    fun isSafeKernelPath(rawPath: String): Boolean {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith('/') || trimmed.contains("..") ||
            trimmed.contains('\u0000') || trimmed.contains('\n') || trimmed.contains('\r') ||
            SHELL_META_REGEX.containsMatchIn(trimmed)
        ) return false
        // Support virtual PPM policy selector strictly for numeric indices
        val checkPath = if (trimmed.startsWith("/proc/ppm/policy_status:")) {
            val idx = trimmed.removePrefix("/proc/ppm/policy_status:")
            if (!idx.matches(Regex("^\\d+$"))) return false
            "/proc/ppm/policy_status"
        } else {
            trimmed
        }
        val lower = checkPath.lowercase()
        if (lower.endsWith("/uevent") || lower.endsWith("/bind") || lower.endsWith("/unbind")) return false
        if (BLOCKED_KERNEL_PREFIXES.any { lower.startsWith(it) }) return false
        return ALLOWED_KERNEL_PREFIXES.any { lower.startsWith(it) }
    }

    fun isSafePackageName(pkg: String): Boolean =
        pkg.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$"))

    /** Strict component class check for `pm enable/disable <pkg>/<cls>` receiver toggles. */
    fun isSafeComponentClass(cls: String): Boolean {
        val trimmed = cls.trim()
        if (trimmed.isEmpty() || trimmed.length > 256 || trimmed.contains("..")) return false
        return trimmed.matches(Regex("^\\.?[a-zA-Z][a-zA-Z0-9_$]*(\\.[a-zA-Z0-9_$]+)*$"))
    }

    /** Strict Android App Link domain check (supports optional `*.` wildcard, rejects shell meta). */
    fun isSafeDomain(domain: String): Boolean {
        val d = domain.trim().lowercase()
        if (d.isEmpty() || d.length > 253 || d.contains("..")) return false
        val core = if (d.startsWith("*.")) d.removePrefix("*.") else d
        if (!core.contains('.')) return false
        return core.matches(Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$"))
    }

    /** Strict Android RoleManager role identifier check. */
    fun isSafeRoleName(role: String): Boolean =
        role.trim().matches(Regex("^android\\.app\\.role\\.[A-Z0-9_]+$"))

    /** Strict URI scheme check (RFC 3986) for custom scheme queries. */
    fun isSafeScheme(scheme: String): Boolean {
        val s = scheme.trim().removeSuffix(":").lowercase()
        return s.length in 2..32 && s.matches(Regex("^[a-z][a-z0-9+.-]*$"))
    }

    /** Strict Android system property key check (e.g. `debug.hwui.renderer`, `ro.sf.lcd_density`). */
    fun isSafePropKey(key: String): Boolean {
        val k = key.trim()
        return k.length in 3..128 &&
            !k.contains("..") &&
            k.matches(Regex("^[a-zA-Z][a-zA-Z0-9._-]*$"))
    }

    /** Rejects control characters, newlines, and shell metacharacters in `resetprop` values. */
    fun isSafePropValue(value: String): Boolean {
        if (value.length > 256) return false
        return value.none { it == '\u0000' || it == '\n' || it == '\r' || it in ";`$|&" }
    }

    /** Strict Magisk/KernelSU/APatch module ID check (prevents path traversal under `/data/adb/modules/`). */
    fun isSafeModuleId(id: String): Boolean {
        val s = id.trim()
        if (s.isEmpty() || s.length > 64 || s == "." || s == ".." || s.contains("..")) return false
        return s.matches(Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]*$"))
    }

    /** Strict `/etc/hosts` domain check (no protocol, no wildcards, no spaces/slashes). */
    fun isSafeHostsDomain(raw: String): Boolean {
        val d = raw.trim().lowercase()
        if (d.length !in 4..253 || d.contains("..") || !d.contains('.')) return false
        return d.matches(Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$"))
    }

    /** Strict single-line relative path check inside a module directory (blocks traversal). */
    fun isSafeRelativeModulePath(rel: String): Boolean {
        val r = rel.trim().trimStart('/')
        if (r.isEmpty() || r.length > 260 || r.contains('\u0000') || r.contains('\n') || r.contains('\r')) return false
        if (r.startsWith("..") || r.contains("/../") || r.endsWith("/..") || r.contains('\\')) return false
        return true
    }

    fun sanitizeSingleLineValue(value: String): String =
        value.replace("\r", "").replace("\n", "").replace("\u0000", "").trim()
}
