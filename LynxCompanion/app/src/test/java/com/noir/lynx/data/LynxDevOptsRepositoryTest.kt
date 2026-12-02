package com.noir.lynx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LynxDevOptsRepositoryTest {

    @Test
    fun parseStatusJsonExtractsCapabilitiesAndLiveDevOptsState() {
        val raw = """
            {
              "sdk_version": 34,
              "supports_cached_apps_freezer": true,
              "supports_window_blurs": true,
              "supports_phantom_guard": true,
              "supports_tether_offload": true,
              "supports_game_driver": false,
              "supports_angle": true,
              "supports_bt_abs_vol": true,
              "driver_packages": ["com.android.angle"],
              "window_animation_scale": 0.5,
              "transition_animation_scale": 0.25,
              "animator_duration_scale": 1.0,
              "disable_window_blurs": true,
              "blurs_mode": "auto",
              "cached_apps_freezer": "enabled",
              "game_bg_process_limit": 2,
              "disable_phantom_procs": true,
              "logd_size": "256K",
              "stay_awake": false,
              "adb_verifier_disabled": true,
              "baseline_captured": true,
              "baseline_keys_count": 14,
              "baseline_timestamp": 1796214000
            }
        """.trimIndent()

        val state = LynxDevOptsRepository.parseStatusJson(raw)
        assertTrue(state.isLoaded)
        assertEquals(34, state.capabilities.sdkVersion)
        assertTrue(state.capabilities.supportsCachedAppsFreezer)
        assertFalse(state.capabilities.supportsGameDriver)
        assertTrue(state.capabilities.supportsAngle)
        assertEquals(listOf("com.android.angle"), state.capabilities.driverPackages)
        assertEquals(0.5f, state.windowAnimationScale, 0.001f)
        assertEquals(0.25f, state.transitionAnimationScale, 0.001f)
        assertEquals(1.0f, state.animatorDurationScale, 0.001f)
        assertTrue(state.disableWindowBlurs)
        assertEquals("auto", state.blursMode)
        assertEquals("enabled", state.cachedAppsFreezer)
        assertEquals(2, state.gameBgProcessLimit)
        assertTrue(state.disablePhantomProcs)
        assertEquals("256K", state.logdSize)
        assertFalse(state.stayAwake)
        assertTrue(state.adbVerifierDisabled)
        assertTrue(state.baselineCaptured)
        assertEquals(14, state.baselineKeysCount)
        assertEquals(1796214000L, state.baselineTimestamp)
    }

    @Test
    fun parseActionJsonHandlesSuccessAndErrorPayloads() {
        val okPayload = LynxDevOptsRepository.parseActionJson(
            """{"ok":true,"message":"Baseline OEM dipulihkan"}""",
            "fallback"
        )
        assertTrue(okPayload.first)
        assertEquals("Baseline OEM dipulihkan", okPayload.second)

        val errPayload = LynxDevOptsRepository.parseActionJson(
            """{"ok":false,"message":"Kernel tidak mendukung cgroup freezer"}""",
            "fallback"
        )
        assertFalse(errPayload.first)
        assertEquals("Kernel tidak mendukung cgroup freezer", errPayload.second)
    }
}
