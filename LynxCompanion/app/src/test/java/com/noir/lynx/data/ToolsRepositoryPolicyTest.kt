package com.noir.lynx.data

import com.noir.lynx.feature.system.data.LogDiagnosticsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsRepositoryPolicyTest {

    @Test
    fun aggregateWakelocksMergesDuplicateEventpollEntries() {
        val raw = listOf(
            WakelockItem(name = "eventpoll", activeCount = 120L, preventSuspendMs = 450L),
            WakelockItem(name = "NETLINK", activeCount = 50L, preventSuspendMs = 100L),
            WakelockItem(name = " eventpoll ", activeCount = 80L, preventSuspendMs = 250L),
            WakelockItem(name = "EventPoll", activeCount = 10L, preventSuspendMs = 30L),
            WakelockItem(name = "   ", activeCount = 999L, preventSuspendMs = 999L)
        )

        val aggregated = LynxWakelockRepository.aggregateWakelocks(raw, limit = 10)
        assertEquals(2, aggregated.size)
        assertEquals("eventpoll", aggregated[0].name)
        assertEquals(210L, aggregated[0].activeCount)
        assertEquals(730L, aggregated[0].preventSuspendMs)
        assertEquals("NETLINK", aggregated[1].name)
    }

    @Test
    fun candidateDaemonLogPathsPrioritizesActiveRuntimeLocations() {
        val paths = LogDiagnosticsRepository.candidateDaemonLogPaths()
        assertTrue(paths.contains("/data/adb/lynx/lynxd.log"))
        assertTrue(paths.contains("/data/adb/modules/Lynx/logs/lynxd.log"))
        assertTrue(paths.indexOf("/data/adb/lynx/lynxd.log") < paths.indexOf("/storage/emulated/0/Lynx/Lynx.log"))
    }

    @Test
    fun filterDaemonLogLinesAppliesCategoryFiltersAccurately() {
        val lines = listOf(
            "[INFO] Peralihan ke profil Performance selesai",
            "[INFO] Thermal charging limit adjusted",
            "[ERROR] Failed to write sysfs node",
            "[WARN] Minor governor fallback"
        )
        assertEquals(4, LogDiagnosticsRepository.filterDaemonLogLines(lines, "ALL").size)
        assertEquals(2, LogDiagnosticsRepository.filterDaemonLogLines(lines, "ERRORS").size)
        assertEquals(1, LogDiagnosticsRepository.filterDaemonLogLines(lines, "PROFILE").size)
        assertEquals(1, LogDiagnosticsRepository.filterDaemonLogLines(lines, "CHARGING").size)
    }

    @Test
    fun batteryHealthStatsDefaultsAreUnmeasuredUntilLoaded() {
        val defaults = BatteryHealthStats()
        assertFalse(defaults.isSupported)
        assertEquals(0, defaults.designedCapacityMah)
        assertEquals(0, defaults.actualCapacityMah)
        assertEquals(0, defaults.healthPct)
    }
}
