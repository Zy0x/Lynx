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
        val activePresets = LynxGraphicsEngineRepository.GAME_UNLOCK_PRESETS
            .filter { it.id != "none" && it.id != "custom" }
        assertTrue("Expected at least 14 flagship presets", activePresets.size >= 14)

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
            assertTrue("Missing gpuVendor on ${preset.id}", preset.gpuVendor.isNotBlank())
            assertTrue("Missing gpuRenderer on ${preset.id}", preset.gpuRenderer.isNotBlank())
        }
    }

    @Test
    fun quick_profiles_map_to_valid_presets() {
        val quick = LynxGraphicsEngineRepository.POPULAR_GAME_QUICK_PROFILES
        val pubg = quick.firstOrNull { it.packageName == "com.tencent.ig" }
        assertNotNull(pubg)
        assertEquals("s24u", pubg!!.defaultPreset)
        assertEquals("x200pro", pubg.maliPresetId)
        assertEquals(2, pubg.defaultTier)
        for (pkg in listOf("com.tencent.ig", "com.activision.callofduty.shooter", "com.garena.game.codm", "com.mobile.legends", "com.levelinfinite.sgameGlobal")) {
            val item = quick.firstOrNull { it.packageName == pkg }
            assertNotNull("Missing quick profile for $pkg", item)
            assertEquals("Expected Tier 2 default for $pkg", 2, item!!.defaultTier)
        }
        for (q in quick) {
            assertNotNull("Preset ${q.defaultPreset} for ${q.packageName} not found",
                LynxGraphicsEngineRepository.findUnlockPreset(q.defaultPreset))
        }
    }

    @Test
    fun conf_line_roundtrip_handles_v3_tiers_custom_and_legacy() {
        val preset = LynxGraphicsEngineRepository.findUnlockPreset("rog8")!!

        // Tier 2: Deep Native + MainProcOnly (1 | 2 | 8 = 11)
        val ruleDeep = PerAppGraphicsRule(
            packageName = "com.tencent.ig",
            appName = "PUBG Mobile",
            fpsUnlockPreset = "rog8",
            unlockDeepProps = true,
            unlockGpuSpoof = false,
            unlockMainProcessOnly = true
        )
        val encodedDeep = LynxGraphicsEngineRepository.formatUnlockerConfLine(ruleDeep, preset)
        val colsDeep = encodedDeep.split("|")
        assertEquals(14, colsDeep.size)
        assertEquals("com.tencent.ig", colsDeep[0])
        assertEquals("rog8", colsDeep[1])
        assertEquals("SM8650", colsDeep[10])
        assertEquals("11", colsDeep[12])
        assertEquals("", colsDeep[13])

        val parsedDeepV3 = LynxGraphicsEngineRepository.parseUnlockerConfLineV3(encodedDeep)!!
        assertTrue(parsedDeepV3.deepProps)
        assertFalse(parsedDeepV3.gpuSpoof)
        assertTrue(parsedDeepV3.mainProcessOnly)
        assertEquals("com.tencent.ig" to ("rog8" to true), LynxGraphicsEngineRepository.parseUnlockerConfLine(encodedDeep))

        // Tier 1: Ultra-Stealth Java-Only + MainProcOnly (1 | 8 = 9)
        val ruleStealth = ruleDeep.copy(unlockDeepProps = false)
        val encodedStealth = LynxGraphicsEngineRepository.formatUnlockerConfLine(ruleStealth, preset)
        assertEquals("9", encodedStealth.split("|")[12])
        assertEquals("com.tencent.ig" to ("rog8" to false), LynxGraphicsEngineRepository.parseUnlockerConfLine(encodedStealth))

        // Tier 3: Full + GPU GL_RENDERER + MainProcOnly (1 | 2 | 4 | 8 = 15)
        val ruleGpu = ruleDeep.copy(unlockGpuSpoof = true, unlockGpuRendererOverride = "ARM::Immortalis-G925 MC12")
        val encodedGpu = LynxGraphicsEngineRepository.formatUnlockerConfLine(ruleGpu, preset)
        val colsGpu = encodedGpu.split("|")
        assertEquals("15", colsGpu[12])
        assertEquals("ARM::Immortalis-G925 MC12", colsGpu[13])
        val parsedGpu = LynxGraphicsEngineRepository.parseUnlockerConfLineV3(encodedGpu)!!
        assertTrue(parsedGpu.gpuSpoof)
        assertEquals("ARM::Immortalis-G925 MC12", parsedGpu.gpuRenderer)

        // Custom preset with pipe/newline sanitization
        val customRule = PerAppGraphicsRule(
            packageName = "com.test.game",
            fpsUnlockPreset = "custom",
            unlockDeepProps = true,
            unlockGpuSpoof = true,
            unlockMainProcessOnly = true,
            customManufacturer = "Vivo|Test",
            customBrand = "vivo\n",
            customModel = "V2405A|Mod",
            customDevice = "PD2405",
            customSocModel = "MT6991",
            customGpuRenderer = "ARM::Immortalis-G925 MC12"
        )
        val encodedCustom = LynxGraphicsEngineRepository.formatUnlockerConfLine(customRule, null)
        val colsCustom = encodedCustom.split("|")
        assertEquals(14, colsCustom.size)
        assertEquals("custom", colsCustom[1])
        assertEquals("Vivo_Test", colsCustom[2])
        assertEquals("V2405A_Mod", colsCustom[4])
        assertEquals("MediaTek", colsCustom[9])

        // Legacy v1 (7 cols) & v2 (flags=3)
        val legacyV1 = "com.mobile.legends|xiaomi14|Xiaomi|Xiaomi|23116PN5BC|shennong|shennong"
        val parsedV1 = LynxGraphicsEngineRepository.parseUnlockerConfLine(legacyV1)
        assertEquals("com.mobile.legends" to ("xiaomi14" to false), parsedV1)

        assertNull(LynxGraphicsEngineRepository.parseUnlockerConfLine("# comment"))
        assertNull(LynxGraphicsEngineRepository.parseUnlockerConfLine(""))
    }

    @Test
    fun hook_event_parser_handles_valid_and_malformed_lines() {
        val valid = LynxGraphicsEngineRepository.parseUnlockerHookEventLine(
            "1796725200|12345|com.tencent.ig|rog8|ASUS_AI2401|9|1|"
        )
        assertNotNull(valid)
        assertEquals(1796725200L, valid!!.epochSec)
        assertEquals(12345, valid.pid)
        assertEquals("com.tencent.ig", valid.packageName)
        assertTrue(valid.dlclosed)
        assertEquals("", valid.gpuRenderer)

        val validGpu = LynxGraphicsEngineRepository.parseUnlockerHookEventLine(
            "1796725210|23456|com.mobile.legends|x200pro|V2405A|15|0|ARM::Immortalis-G925 MC12"
        )
        assertNotNull(validGpu)
        assertFalse(validGpu!!.dlclosed)
        assertEquals("ARM::Immortalis-G925 MC12", validGpu.gpuRenderer)

        assertNull(LynxGraphicsEngineRepository.parseUnlockerHookEventLine(""))
        assertNull(LynxGraphicsEngineRepository.parseUnlockerHookEventLine("bad|line"))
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

    @Test
    fun zygisk_probe_detects_all_variants_and_missing_so_honestly() {
        // Zygisk Next with zn-daemon / enabled module and .so present
        val zn = LynxGraphicsEngineRepository.parseUnlockerEngineHealthOutput(
            listOf(
                "MOD_VAR=Zygisk Next",
                "MOD_UPDATE=0",
                "PROC_VAR=Zygisk",
                "MAGISK_ZYGISK=0",
                "ZYG_MAPS=0",
                "SO=1",
                "WD=1",
                "MASTER=1",
                "DBG=0",
                "---LOG---"
            )
        )
        assertTrue(zn.zygiskRuntimeActive)
        assertTrue(zn.zygiskActive)
        assertFalse(zn.zygiskNeedsReboot)
        assertEquals("Zygisk Next", zn.zygiskVariant)

        // Zygisk Next active but Lynx zygisk/*.so missing -> runtime true, full active false
        val missingSo = LynxGraphicsEngineRepository.parseUnlockerEngineHealthOutput(
            listOf(
                "MOD_VAR=Zygisk Next",
                "MOD_UPDATE=0",
                "PROC_VAR=Zygisk Next",
                "MAGISK_ZYGISK=0",
                "ZYG_MAPS=0",
                "SO=0",
                "---LOG---"
            )
        )
        assertTrue(missingSo.zygiskRuntimeActive)
        assertFalse(missingSo.zygiskActive)
        assertFalse(missingSo.moduleSoPresent)
        assertEquals("Zygisk Next", missingSo.zygiskVariant)

        // Magisk built-in Zygisk enabled via sqlite even when DenyList is off / lazy zygiskd
        val magisk = LynxGraphicsEngineRepository.parseUnlockerEngineHealthOutput(
            listOf(
                "MOD_VAR=",
                "MOD_UPDATE=0",
                "PROC_VAR=",
                "MAGISK_ZYGISK=1",
                "ZYG_MAPS=0",
                "SO=1",
                "---LOG---"
            )
        )
        assertTrue(magisk.zygiskRuntimeActive)
        assertTrue(magisk.zygiskActive)
        assertEquals("Magisk Zygisk", magisk.zygiskVariant)

        // Pending reboot after installing/updating module with no live process yet
        val pending = LynxGraphicsEngineRepository.parseUnlockerEngineHealthOutput(
            listOf(
                "MOD_VAR=ReZygisk",
                "MOD_UPDATE=1",
                "PROC_VAR=",
                "MAGISK_ZYGISK=0",
                "ZYG_MAPS=0",
                "SO=1",
                "---LOG---"
            )
        )
        assertFalse(pending.zygiskRuntimeActive)
        assertFalse(pending.zygiskActive)
        assertTrue(pending.zygiskNeedsReboot)
        assertEquals("ReZygisk", pending.zygiskVariant)

        // Disabled / absent Zygisk stays inactive
        val off = LynxGraphicsEngineRepository.parseUnlockerEngineHealthOutput(
            listOf(
                "MOD_VAR=",
                "MOD_UPDATE=0",
                "PROC_VAR=",
                "MAGISK_ZYGISK=0",
                "ZYG_MAPS=0",
                "SO=1",
                "---LOG---"
            )
        )
        assertFalse(off.zygiskRuntimeActive)
        assertFalse(off.zygiskActive)
        assertFalse(off.zygiskNeedsReboot)
        assertEquals("Tidak Aktif", off.zygiskVariant)

        // Ensure shell probe avoids ps/grep self-matching on its own script text
        assertFalse(LynxGraphicsEngineRepository.ZYGISK_PROBE_SHELL.contains("ps -ef"))
        assertTrue(LynxGraphicsEngineRepository.ZYGISK_PROBE_SHELL.contains("/proc/[0-9]*/comm"))
    }
}
