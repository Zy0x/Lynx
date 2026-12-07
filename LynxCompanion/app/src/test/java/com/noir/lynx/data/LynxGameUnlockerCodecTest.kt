package com.noir.lynx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LynxGameUnlockerCodecTest {

    @Test
    fun all_active_flagship_presets_have_complete_deep_fields() {
        val activePresets = LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS.filter { it.id != "none" }
        assertTrue("Expected at least 12 flagship presets", activePresets.size >= 12)

        for (preset in activePresets) {
            assertTrue("Missing manufacturer on ${preset.id}", preset.manufacturer.isNotBlank())
            assertTrue("Missing brand on ${preset.id}", preset.brand.isNotBlank())
            assertTrue("Missing model on ${preset.id}", preset.model.isNotBlank())
            assertTrue("Missing device on ${preset.id}", preset.device.isNotBlank())
            assertTrue("Missing product on ${preset.id}", preset.product.isNotBlank())
            assertTrue("Missing board on ${preset.id}", preset.board.isNotBlank())
            assertTrue("Missing hardware on ${preset.id}", preset.hardware.isNotBlank())
            assertTrue("Missing socModel on ${preset.id}", preset.socModel.isNotBlank())
            assertTrue("Missing fingerprint on ${preset.id}", preset.fingerprint.isNotBlank())
        }
    }

    @Test
    fun quick_profiles_map_to_valid_presets() {
        val quick = LynxGraphicsEngineRepository.POPULAR_GAME_QUICK_PROFILES
        assertTrue(quick.any { it.packageName == "com.tencent.ig" })
        assertTrue(quick.any { it.packageName == "com.mobile.legends" })
        for (q in quick) {
            assertNotNull("Preset ${q.defaultPreset} for ${q.packageName} not found",
                LynxGraphicsEngineRepository.findUnlockPreset(q.defaultPreset))
        }
    }

    @Test
    fun conf_line_roundtrip_handles_v2_and_legacy_v1() {
        val preset = LynxGraphicsEngineRepository.findUnlockPreset("rog8")!!
        val ruleDeep = PerAppGraphicsRule(
            packageName = "com.tencent.ig",
            appName = "PUBG Mobile",
            fpsUnlockPreset = "rog8",
            unlockDeepProps = true
        )
        val encoded = LynxGraphicsEngineRepository.formatUnlockerConfLine(ruleDeep, preset)
        val cols = encoded.split("|")
        assertEquals(14, cols.size)
        assertEquals("com.tencent.ig", cols[0])
        assertEquals("rog8", cols[1])
        assertEquals("SM8650", cols[10])
        assertEquals("3", cols[12])

        val parsedV2 = LynxGraphicsEngineRepository.parseUnlockerConfLine(encoded)
        assertEquals("com.tencent.ig" to ("rog8" to true), parsedV2)

        val ruleJavaOnly = ruleDeep.copy(unlockDeepProps = false)
        val encodedJavaOnly = LynxGraphicsEngineRepository.formatUnlockerConfLine(ruleJavaOnly, preset)
        assertEquals("com.tencent.ig" to ("rog8" to false),
            LynxGraphicsEngineRepository.parseUnlockerConfLine(encodedJavaOnly))

        val legacyV1 = "com.mobile.legends|xiaomi14|Xiaomi|Xiaomi|23116PN5BC|shennong|shennong"
        val parsedV1 = LynxGraphicsEngineRepository.parseUnlockerConfLine(legacyV1)
        assertEquals("com.mobile.legends" to ("xiaomi14" to false), parsedV1)

        assertNull(LynxGraphicsEngineRepository.parseUnlockerConfLine("# comment"))
        assertNull(LynxGraphicsEngineRepository.parseUnlockerConfLine(""))
    }

    @Test
    fun game_overlay_formats_fps_and_downscale_cleanly() {
        val base = PerAppGraphicsRule(packageName = "com.tencent.ig")
        assertNull(LynxGraphicsEngineRepository.formatGameOverlayValue(base))

        val fpsOnly = base.copy(fpsUnlockPreset = "rog8", unlockOverlayFps = 120)
        assertEquals("mode=2,fps=120", LynxGraphicsEngineRepository.formatGameOverlayValue(fpsOnly))

        val scaled = fpsOnly.copy(unlockOverlayFps = 90, unlockDownscaleFactor = "0.85")
        assertEquals("mode=2,fps=90,downscaleFactor=0.85",
            LynxGraphicsEngineRepository.formatGameOverlayValue(scaled))

        val scaleOnly = base.copy(unlockDownscaleFactor = "0.75")
        assertEquals("mode=2,downscaleFactor=0.75",
            LynxGraphicsEngineRepository.formatGameOverlayValue(scaleOnly))

        assertFalse("off" in (LynxGraphicsEngineRepository.formatGameOverlayValue(fpsOnly) ?: ""))
    }
}
