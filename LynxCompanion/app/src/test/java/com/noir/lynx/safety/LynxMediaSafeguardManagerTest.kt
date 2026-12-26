package com.noir.lynx.safety

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LynxMediaSafeguardManagerTest {

    @Test
    fun shouldSkipGpuOverrideRespectsLockAndHighPerformanceProfiles() {
        assertTrue(LynxMediaSafeguardManager.shouldSkipGpuOverride("balance", gpuLocked = true))
        assertTrue(LynxMediaSafeguardManager.shouldSkipGpuOverride("extreme", gpuLocked = false))
        assertTrue(LynxMediaSafeguardManager.shouldSkipGpuOverride("PERFORMANCE", gpuLocked = false))
        assertFalse(LynxMediaSafeguardManager.shouldSkipGpuOverride("balance", gpuLocked = false))
        assertFalse(LynxMediaSafeguardManager.shouldSkipGpuOverride("powersave", gpuLocked = false))
        assertFalse(LynxMediaSafeguardManager.shouldSkipGpuOverride(null, gpuLocked = false))
    }
}
