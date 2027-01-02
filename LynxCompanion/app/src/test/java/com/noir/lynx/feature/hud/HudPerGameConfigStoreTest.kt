package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.data.HudPerGameConfig
import com.noir.lynx.feature.hud.data.HudPerGameConfig.Companion.ScopeTransition
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HudPerGameConfigStoreTest {

    @Test
    fun roundTripsIsolatedPerGameConfigsWithoutCrossContamination() {
        val genshin = HudPerGameConfig(
            packageName = "com.mihoyo.genshinimpact",
            profile = "extreme",
            targetRefreshRate = 60f,
            kernelTouchBoost = true,
            touchEsportsEnabled = true,
            touchSamplingBoost = true,
            netTurboEnabled = true,
            bypassChargingEnabled = true,
            focusAutoSession = true,
            focusAutoLevel = 3,
            autoSkipEnabled = true,
            autoSkipSpeedMs = 120L,
            autoSkipChoiceRank = 2,
            autoPickupEnabled = true,
            macroCombosRaw = "[{\"id\":\"c1\"}]",
        )
        val mlbb = HudPerGameConfig(
            packageName = "com.mobile.legends",
            profile = "performance",
            targetRefreshRate = 90f,
            touchEsportsEnabled = true,
            netTurboEnabled = false,
            bypassChargingEnabled = false,
            autoSkipEnabled = false,
        )

        val restoredGenshin = HudPerGameConfig.fromJson(genshin.packageName, JSONObject(genshin.toJson().toString()))
        val restoredMlbb = HudPerGameConfig.fromJson(mlbb.packageName, JSONObject(mlbb.toJson().toString()))

        assertEquals("extreme", restoredGenshin.profile)
        assertEquals(60f, restoredGenshin.targetRefreshRate)
        assertTrue(restoredGenshin.bypassChargingEnabled)
        assertEquals(true, restoredGenshin.autoSkipEnabled)
        assertEquals(true, restoredGenshin.autoPickupEnabled)
        assertEquals("[{\"id\":\"c1\"}]", restoredGenshin.macroCombosRaw)

        assertEquals("performance", restoredMlbb.profile)
        assertEquals(90f, restoredMlbb.targetRefreshRate)
        assertFalse(restoredMlbb.bypassChargingEnabled)
        assertEquals(false, restoredMlbb.autoSkipEnabled)
        assertNull(restoredMlbb.autoPickupEnabled)
        assertNull(restoredMlbb.macroCombosRaw)
    }

    @Test
    fun scopeTransitionHandlesEnterSwitchExitAndInvalidPackages() {
        assertEquals(ScopeTransition.NONE, HudPerGameConfig.resolveScopeTransition(null, null))
        assertEquals(ScopeTransition.ENTER_GAME, HudPerGameConfig.resolveScopeTransition(null, "com.mobile.legends"))
        assertEquals(ScopeTransition.SWITCH_GAME, HudPerGameConfig.resolveScopeTransition("com.mobile.legends", "com.miHoYo.GenshinImpact"))
        assertEquals(ScopeTransition.NONE, HudPerGameConfig.resolveScopeTransition("com.mihoyo.genshinimpact", "com.miHoYo.GenshinImpact"))
        assertEquals(ScopeTransition.EXIT_GAME, HudPerGameConfig.resolveScopeTransition("com.mobile.legends", null))
        assertNull(HudPerGameConfig.normalizePkgKey("bad pkg; rm -rf"))
        assertEquals("com.mihoyo.genshinimpact", HudPerGameConfig.normalizePkgKey(" com.miHoYo.GenshinImpact "))
    }

    @Test
    fun legacyAutoSkipOnlyJsonDoesNotShadowGlobalSessionToggles() {
        val legacyJson = JSONObject(
            """
            {
              "pkg": "com.hoyoverse.hkrpgoversea",
              "autoskip_en": true,
              "net_turbo": false,
              "net_cellular": false,
              "net_tcp": false,
              "focus_auto": false,
              "awake_auto": false,
              "bright_lock_auto": false
            }
            """.trimIndent()
        )
        val parsed = HudPerGameConfig.fromJson("com.hoyoverse.hkrpgoversea", legacyJson)
        assertEquals(true, parsed.autoSkipEnabled)
        assertFalse(parsed.netExplicit)
        assertFalse(parsed.focusExplicit)
        assertFalse(parsed.awakeExplicit)
        assertFalse(parsed.brightLockExplicit)

        val explicitOff = parsed.copy(netTurboEnabled = false, netExplicit = true, focusExplicit = true)
        val reparsed = HudPerGameConfig.fromJson(explicitOff.packageName, JSONObject(explicitOff.toJson().toString()))
        assertTrue(reparsed.netExplicit)
        assertTrue(reparsed.focusExplicit)
        assertFalse(reparsed.awakeExplicit)
        assertFalse(reparsed.brightLockExplicit)
    }
}
