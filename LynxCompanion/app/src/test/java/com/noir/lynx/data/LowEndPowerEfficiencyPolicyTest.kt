package com.noir.lynx.data

import com.noir.lynx.feature.hud.overlay.HudMemoryPolicy
import com.noir.lynx.service.LynxAutomationNotificationHelper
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
        assertFalse(HudMemoryPolicy.shouldTerminateHudProcessOnStop(7812L, isAutoTempStop = true, userManuallyPinned = false))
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
}
