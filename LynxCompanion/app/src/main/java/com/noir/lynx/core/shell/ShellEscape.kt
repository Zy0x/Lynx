package com.noir.lynx.core.shell

/**
 * Safe POSIX shell quoting and kernel path allowlist helpers for root shell execution.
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
        "/proc/mtk_",
        "/dev/cpuset/",
        "/dev/cpuctl/",
        "/dev/stune/",
        "/dev/memcg/"
    )

    private val BLOCKED_KERNEL_PREFIXES = listOf(
        "/sys/kernel/debug/",
        "/sys/kernel/security/",
        "/sys/kernel/config/",
        "/sys/kernel/tracing/",
        "/sys/firmware/",
        "/proc/sys/kernel/core_pattern",
        "/proc/sys/kernel/modprobe",
        "/proc/sys/kernel/hotplug",
        "/proc/sys/kernel/sysrq",
        "/proc/sys/kernel/panic",
        "/proc/sys/vm/panic_on_oom"
    )

    fun isSafeKernelPath(rawPath: String): Boolean {
        val path = rawPath.trim().substringBefore(':')
        if (path.isEmpty() || !path.startsWith('/') || path.contains("..") ||
            path.contains('\u0000') || path.contains('\n') || path.contains('\r')
        ) return false
        val lower = path.lowercase()
        if (BLOCKED_KERNEL_PREFIXES.any { lower.startsWith(it) }) return false
        return ALLOWED_KERNEL_PREFIXES.any { lower.startsWith(it) }
    }

    fun isSafePackageName(pkg: String): Boolean =
        pkg.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$"))

    fun sanitizeSingleLineValue(value: String): String =
        value.replace("\r", "").replace("\n", "").replace("\u0000", "").trim()
}
