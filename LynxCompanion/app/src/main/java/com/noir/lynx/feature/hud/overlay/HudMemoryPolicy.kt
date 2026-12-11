package com.noir.lynx.feature.hud.overlay

import java.io.File

internal object HudMemoryPolicy {
    const val LOW_RAM_THRESHOLD_MB: Long = 4500L

    fun readDeviceTotalRamMb(): Long {
        return runCatching {
            val line = File("/proc/meminfo").useLines { lines ->
                lines.firstOrNull { it.startsWith("MemTotal:") }
            } ?: return 0L
            val kb = line.removePrefix("MemTotal:").trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()
                ?: return 0L
            kb / 1024L
        }.getOrDefault(0L)
    }

    fun isLowRamDevice(totalRamMb: Long = readDeviceTotalRamMb()): Boolean =
        totalRamMb in 1L..LOW_RAM_THRESHOLD_MB

    fun shouldTerminateHudProcessOnStop(
        totalRamMb: Long,
        isAutoTempStop: Boolean,
        userManuallyPinned: Boolean,
    ): Boolean {
        if (isAutoTempStop && !userManuallyPinned) return true
        if (totalRamMb in 1L..LOW_RAM_THRESHOLD_MB) {
            return isAutoTempStop || !userManuallyPinned
        }
        return !userManuallyPinned
    }
}
