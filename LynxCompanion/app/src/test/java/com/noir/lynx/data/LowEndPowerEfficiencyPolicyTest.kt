package com.noir.lynx.data

import com.noir.lynx.feature.hud.overlay.HudMemoryPolicy
import com.noir.lynx.hardware.GpuCapabilityDetector
import com.noir.lynx.service.LynxAutomationNotificationHelper
import com.noir.lynx.ui.formatDashboardGpuLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowEndPowerEfficiencyPolicyTest {

    @Test
    fun hudMemoryPolicyKillsProcessOnStopForLowRamWhenUnpinnedOrAutoStopped() {
        assertTrue(HudMemoryPolicy.shouldTerminateHudProcessOnStop(3663L, isAutoTempStop = true, userManuallyPinned = false))
        assertTrue(HudMemoryPolicy.shouldTerminateHudProcessOnStop(3663L, isAutoTempStop = true, userManuallyPinned = true))
        assertTrue(HudMemoryPolicy.shouldTerminateHudProcessOnStop(4096L, isAutoTempStop = false, userManuallyPinned = false))
        assertFalse(HudMemoryPolicy.shouldTerminateHudProcessOnStop(4096L, isAutoTempStop = false, userManuallyPinned = true))
        assertTrue(HudMemoryPolicy.shouldTerminateHudProcessOnStop(7812L, isAutoTempStop = true, userManuallyPinned = false))
        assertFalse(HudMemoryPolicy.shouldTerminateHudProcessOnStop(7812L, isAutoTempStop = false, userManuallyPinned = true))
    }

    @Test
    fun dashboardGpuLabelResolvesFullModelAndHandlesSpoofing() {
        assertEquals(
            "Adreno 512",
            formatDashboardGpuLabel("Adreno (TM) 512", "Qualcomm Adreno Adreno512v2", false, "adreno")
        )
        assertEquals(
            "Mali-G57 MC2",
            formatDashboardGpuLabel("Mali-G57 MC2", "ARM Mali (r38p1)", false, "mali_ged")
        )
        assertEquals(
            "Adreno 740",
            formatDashboardGpuLabel("Qualcomm Adreno (TM) 740", "Qualcomm Adreno 740", false, "adreno")
        )
        assertEquals(
            "Mali (r38p1)",
            formatDashboardGpuLabel("Adreno (TM) 740", "ARM Mali (r38p1)", true, "mali_ged")
        )
        assertEquals(
            "Adreno 512",
            formatDashboardGpuLabel("Generic GPU", "Qualcomm Adreno512v2", false, "adreno")
        )
        assertEquals(
            "Adreno",
            formatDashboardGpuLabel("", "Generic GPU", false, "adreno")
        )
    }

    @Test
    fun glesClientFallbackDetectorFlagsAllClientOrSaturationMismatch() {
        val (fullFlag, fullReason) = LynxGraphicsEngineRepository.detectGlesClientFallback(
            listOf("CLIENT | StatusBar", "CLIENT | NavigationBar"),
            "1.0"
        )
        assertTrue(fullFlag)
        assertTrue(fullReason.contains("100% CLIENT GLES"))

        val (mixedFlag, _) = LynxGraphicsEngineRepository.detectGlesClientFallback(
            listOf("CLIENT | Wallpaper", "DEVICE | AppWindow"),
            "1.0"
        )
        assertFalse(mixedFlag)

        val (satFlag, satReason) = LynxGraphicsEngineRepository.detectGlesClientFallback(
            listOf("DEVICE | AppWindow"),
            "1.1"
        )
        assertTrue(satFlag)
        assertTrue(satReason.contains("color_saturation=1.1"))
    }

    @Test
    fun notificationDedupBlocksIdenticalAndThrottlesStandbyTicks() {
        assertFalse(
            LynxAutomationNotificationHelper.shouldEmitNotificationUpdate(
                titleText = "Balance",
                statusText = "Otomasi Siaga • 35°C • 50%",
                profile = "balance",
                lastTitle = "Balance",
                lastStatus = "Otomasi Siaga • 35°C • 50%",
                lastProfile = "balance",
                isStandbyTelemetryTick = true,
                nowElapsedMs = 120_000L,
                lastUpdateElapsedMs = 10_000L,
            )
        )
        assertFalse(
            LynxAutomationNotificationHelper.shouldEmitNotificationUpdate(
                titleText = "Balance",
                statusText = "Otomasi Siaga • 36°C • 49%",
                profile = "balance",
                lastTitle = "Balance",
                lastStatus = "Otomasi Siaga • 35°C • 50%",
                lastProfile = "balance",
                isStandbyTelemetryTick = true,
                nowElapsedMs = 30_000L,
                lastUpdateElapsedMs = 10_000L,
            )
        )
        assertTrue(
            LynxAutomationNotificationHelper.shouldEmitNotificationUpdate(
                titleText = "Performance",
                statusText = "Genshin Impact",
                profile = "performance",
                lastTitle = "Balance",
                lastStatus = "Otomasi Siaga • 35°C • 50%",
                lastProfile = "balance",
                isStandbyTelemetryTick = false,
                nowElapsedMs = 15_000L,
                lastUpdateElapsedMs = 10_000L,
            )
        )
    }

    @Test
    fun standaloneDaemonRestartDetectsStaleExeDeletedOrOlderRev() {
        val target = "/data/local/tmp/lynxd"
        assertTrue(LynxRepository.shouldRestartRunningDaemon("/data/local/tmp/lynxd (deleted)", "lynxd v0.5.0 (7.0.0-RC608 rev=1300)", target, 1300, moduleInstalled = false))
        assertTrue(LynxRepository.shouldRestartRunningDaemon("/data/local/tmp/lynxd", "", target, 1300, moduleInstalled = false))
        assertTrue(LynxRepository.shouldRestartRunningDaemon("/data/local/tmp/lynxd", "lynxd v0.5.0 (7.0.0-RC607 rev=1299)", target, 1300, moduleInstalled = false))
        assertTrue(LynxRepository.shouldRestartRunningDaemon("/data/adb/lynx/lynxd", "lynxd v0.5.0 (7.0.0-RC608 rev=1300)", target, 1300, moduleInstalled = false))
        assertFalse(LynxRepository.shouldRestartRunningDaemon("/data/local/tmp/lynxd", "lynxd v0.5.0 (7.0.0-RC608 rev=1300)", target, 1300, moduleInstalled = false))
        assertFalse(LynxRepository.shouldRestartRunningDaemon("/data/adb/modules/Lynx/system/bin/lynxd", "lynxd v0.5.0 (7.0.0-RC609 rev=1301)", "/data/adb/modules/Lynx/system/bin/lynxd", 1300, moduleInstalled = true))
    }

    @Test
    fun daemonRestartCooldownPreventsDuplicateColdStartKills() {
        assertFalse(LynxRepository.isInDaemonRestartCooldown(lastRestartElapsedMs = 0L, nowElapsedMs = 5_000L))
        assertTrue(LynxRepository.isInDaemonRestartCooldown(lastRestartElapsedMs = 10_000L, nowElapsedMs = 10_600L))
        assertTrue(LynxRepository.isInDaemonRestartCooldown(lastRestartElapsedMs = 10_000L, nowElapsedMs = 19_999L))
        assertFalse(LynxRepository.isInDaemonRestartCooldown(lastRestartElapsedMs = 10_000L, nowElapsedMs = 20_000L))
        assertFalse(LynxRepository.isInDaemonRestartCooldown(lastRestartElapsedMs = 10_000L, nowElapsedMs = 9_500L))
    }

    @Test
    fun fastGpuDetectorNormalizesGlesAndKgslModels() {
        assertEquals(
            "ARM" to "Mali-G57 MC2",
            GpuCapabilityDetector.normalizeFastGpuModel(
                "GLES: ARM, Mali-G57 MC2, OpenGL ES 3.2 v1.r38p1",
                ""
            )
        )
        assertEquals(
            "Qualcomm" to "Adreno (TM) 512",
            GpuCapabilityDetector.normalizeFastGpuModel(
                "GLES: Qualcomm, Adreno (TM) 512, OpenGL ES 3.2 V@0502.0",
                "Adreno512v2"
            )
        )
        assertEquals(
            "Qualcomm" to "Adreno 512",
            GpuCapabilityDetector.normalizeFastGpuModel("", "Adreno512")
        )
        assertEquals(
            "" to "",
            GpuCapabilityDetector.normalizeFastGpuModel("", "")
        )
    }
}
