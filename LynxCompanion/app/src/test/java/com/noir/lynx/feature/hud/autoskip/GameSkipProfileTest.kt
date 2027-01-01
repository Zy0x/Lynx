package com.noir.lynx.feature.hud.autoskip

import com.noir.lynx.feature.hud.data.HudPerGameConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameSkipProfileTest {

    @Test
    fun onlyGenshinUsesVisionProfile() {
        assertEquals(GameSkipProfileType.VISION_GENSHIN, GameSkipProfileRegistry.resolveProfileType("com.miHoYo.GenshinImpact"))
        assertEquals(GameSkipProfileType.VISION_GENSHIN, GameSkipProfileRegistry.resolveProfileType("com.miHoYo.Yuanshen"))
        assertEquals(GameSkipProfileType.MANUAL_CUSTOM, GameSkipProfileRegistry.resolveProfileType("com.HoYoverse.hkrpgoversea"))
        assertEquals(GameSkipProfileType.MANUAL_CUSTOM, GameSkipProfileRegistry.resolveProfileType("com.HoYoverse.Nap"))
        assertEquals(GameSkipProfileType.MANUAL_CUSTOM, GameSkipProfileRegistry.resolveProfileType("com.kurogame.wutheringwaves.global"))
        assertEquals(GameSkipProfileType.MANUAL_CUSTOM, GameSkipProfileRegistry.resolveProfileType("com.miHoYo.bh3oversea"))
        assertEquals(GameSkipProfileType.MANUAL_CUSTOM, GameSkipProfileRegistry.resolveProfileType("com.nexon.bluearchive"))
    }

    @Test
    fun defaultEnabledOnlyForGenshinOrUserCustomPackages() {
        val customs = setOf("com.nexon.bluearchive")
        assertTrue(GameSkipProfileRegistry.defaultEnabledWhenUnset("com.miHoYo.GenshinImpact", customs))
        assertFalse(GameSkipProfileRegistry.defaultEnabledWhenUnset("com.HoYoverse.hkrpgoversea", customs))
        assertFalse(GameSkipProfileRegistry.defaultEnabledWhenUnset("com.HoYoverse.Nap", customs))
        assertTrue(GameSkipProfileRegistry.defaultEnabledWhenUnset("com.nexon.bluearchive", customs))
    }

    @Test
    fun manualTapAlternatesTwoPinsAndRespectsSinglePinMode() {
        val two = ManualTapSpec(pin1X = 0.90f, pin1Y = 0.10f, pin2X = 0.50f, pin2Y = 0.80f, useTwoPins = true)
        val t0 = GameSkipProfileRegistry.computeManualTapTarget(two, 0, 1080, 2400)
        val t1 = GameSkipProfileRegistry.computeManualTapTarget(two, 1, 1080, 2400)
        assertEquals(2160, t0.x)
        assertEquals(108, t0.y)
        assertEquals(1200, t1.x)
        assertEquals(864, t1.y)

        val one = two.copy(useTwoPins = false)
        val s0 = GameSkipProfileRegistry.computeManualTapTarget(one, 0, 2400, 1080)
        val s1 = GameSkipProfileRegistry.computeManualTapTarget(one, 1, 2400, 1080)
        assertEquals(s0, s1)
    }

    @Test
    fun sceneSlugSanitizesBuiltInsAndCustomPackages() {
        assertEquals("hsr", GameSkipProfileRegistry.sanitizeSceneSlug("com.HoYoverse.hkrpgoversea"))
        assertEquals("wuwa", GameSkipProfileRegistry.sanitizeSceneSlug("com.kurogame.wutheringwaves.global"))
        assertEquals("bluearchive", GameSkipProfileRegistry.sanitizeSceneSlug("com.nexon.bluearchive"))
        assertEquals("custom", GameSkipProfileRegistry.sanitizeSceneSlug("../../../etc"))
    }

    @Test
    fun perGameConfigRoundTripsNewAutoSkipFieldsAndSyncMap() {
        val cfg = HudPerGameConfig(
            packageName = "com.HoYoverse.hkrpgoversea",
            autoSkipEnabled = true,
            autoSkipSpeedMs = 820L,
            autoSkipUseTwoPins = true,
            autoSkipPin1X = 0.91f,
            autoSkipPin1Y = 0.12f,
            autoSkipPin2X = 0.48f,
            autoSkipPin2Y = 0.77f,
            autoSkipTouchYield = false,
            autoSkipManualTimeoutSec = 120
        )
        val syncMap = GameSkipProfileRegistry.upsertSyncedProfileJson("{}", cfg.packageName, cfg.toAutoSkipSyncJson())
        val entryJson = GameSkipProfileRegistry.readSyncedProfileJson(syncMap, "COM.HOYOVERSE.HKRPGOVERSEA")
        assertNotNull(entryJson)
        val restored = HudPerGameConfig.fromJson(cfg.packageName, entryJson ?: JSONObject())
        assertEquals(true, restored.autoSkipEnabled)
        assertEquals(820L, restored.autoSkipSpeedMs)
        assertEquals(true, restored.autoSkipUseTwoPins)
        assertEquals(0.91f, restored.autoSkipPin1X ?: 0f, 0.001f)
        assertEquals(0.12f, restored.autoSkipPin1Y ?: 0f, 0.001f)
        assertEquals(false, restored.autoSkipTouchYield)
        assertEquals(120, restored.autoSkipManualTimeoutSec)

        val cleared = GameSkipProfileRegistry.upsertSyncedProfileJson(syncMap, cfg.packageName, null)
        assertNull(GameSkipProfileRegistry.readSyncedProfileJson(cleared, cfg.packageName))
    }
}
