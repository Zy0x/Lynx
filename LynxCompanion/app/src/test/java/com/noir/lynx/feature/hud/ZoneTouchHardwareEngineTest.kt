package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.data.HudPerGameConfig
import com.noir.lynx.feature.hud.data.computeTouchSampleMetrics
import com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneTouchHardwareEngineTest {

    @Test
    fun applyScriptEnforcesRawInputAndSurgicalThreadsWithoutSfPollution() {
        val script = ZoneTouchHardwareEngine.buildApplyScript(esports = true, sampling = false)
        val execLines = script.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n")

        // MUST disable resampling prediction (false), NOT enable it (1/true)
        assertTrue(execLines.contains("\"ro.input.resampling\" \"false\""))
        assertFalse(execLines.contains("\"ro.input.resampling\" \"1\""))

        // MUST drive real Novatek NT36672C game mode node and MTK usrtch
        assertTrue(execLines.contains("/proc/nvt_game_mode"))
        assertTrue(execLines.contains("eas_boost 100"))
        assertTrue(execLines.contains("touch_opp 0"))
        assertTrue(execLines.contains("PPM_POLICY_SYS_BOOST"))

        // MUST ONLY elevate InputReader/InputDispatcher, NEVER android.anim, RenderThread, or SurfaceFlinger workers
        assertTrue(execLines.contains("InputReader*|InputDispatcher*"))
        assertFalse(execLines.contains("android.anim"))
        assertFalse(execLines.contains("RenderThread"))
        assertFalse(execLines.contains("pidof surfaceflinger"))

        // Sampling-only nodes must NOT be boosted when sampling=false
        assertFalse(execLines.contains("echo \"15000000\" > /proc/nvt_spi_speed"))
        assertFalse(execLines.contains("zt_snap_write /proc/touch_report_rate 240"))
    }

    @Test
    fun applyScriptGatesSamplingStrictlyOnEsportsMaster() {
        val disabled = ZoneTouchHardwareEngine.buildApplyScript(esports = false, sampling = true)
        assertTrue(disabled.contains("ZT_RESTORED="))
        assertFalse(disabled.contains("ZT_OK="))

        val both = ZoneTouchHardwareEngine.buildApplyScript(esports = true, sampling = true)
        assertTrue(both.contains("zt_snap_write /proc/touch_report_rate 240"))
        assertTrue(both.contains("zt_snap_write /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval 4"))
        assertTrue(both.contains("/proc/nvt_spi_speed"))
        assertTrue(both.contains("15000000"))
    }

    @Test
    fun restoreScriptProtectsActiveGameAndTouchSessionOwnership() {
        val restore = ZoneTouchHardwareEngine.buildRestoreScript()
        assertTrue(restore.contains(ZoneTouchHardwareEngine.LYNX_ACTIVE_GAME_FLAG))
        assertTrue(restore.contains(ZoneTouchHardwareEngine.HUD_TOUCH_ACTIVE_FLAG))
        assertTrue(restore.contains("live_comm"))
        assertTrue(restore.contains("ORIG_NODES") || restore.contains(ZoneTouchHardwareEngine.ORIG_NODES))
        // MUST use Toybox-safe zt_set_nice helper (not bare renice -n which is relative INCREMENT on Android)
        assertTrue(restore.contains("zt_set_nice"))
        assertTrue(restore.contains("INCREMENT"))
        assertFalse(restore.contains("renice -n \"\$nice_val\""))
        // Must NOT hardcode OEM debounce/interval resets
        assertFalse(restore.contains("echo 4 > /sys/module/tpd_setting/parameters/tpd_em_debounce_time"))
        assertFalse(restore.contains("echo 10 > /sys/module/tpd_setting/parameters/tpd_em_auto_time_interval"))
    }

    @Test
    fun parseProbeLinesDecodesRealX698HardwareSnapshot() {
        val lines = listOf(
            "ROOT=1",
            "ZT_FLAG=1",
            "NVT_PRESENT=1",
            "IC_LABEL=Novatek NT36672C",
            "GM_SUP=1",
            "GM_NODE=/proc/nvt_game_mode",
            "GM_ACTIVE=1",
            "NVT_SPI=spi_hz=4800000 req=4800000",
            "NVT_STATS=awake=1 pid=0x6243 fw_ver=0x06 spi_err=0 csum_err=0 dt_us(last/avg/min/max)=8099/8335/6469/18261 hz_avg=119.9",
            "NVT_IRQ_BIG=1",
            "USRTCH_PRESENT=1",
            "USRTCH_EN=1",
            "USRTCH_EAS=100",
            "USRTCH_OPP=0",
            "KTCH_EN=1",
            "QCOM_PRESENT=0",
            "RESAMP_SUP=1",
            "RESAMP_VAL=false",
            "HIGH_POLL=1",
            "TOUCH_GM_SET=1",
            "TOUCH_HAL=running",
            "IR_NICE=-20",
            "ID_NICE=-20"
        )
        val state = ZoneTouchHardwareEngine.parseProbeLines(lines, hasRoot = true)
        assertTrue(state.probed)
        assertTrue(state.hasRoot)
        assertTrue(state.nvtPresent)
        assertTrue(state.gameModeActive)
        assertTrue(state.isRawInputActive)
        assertTrue(state.isKernelBoostActive)
        assertTrue(state.isInputThreadsBoosted)
        assertEquals(4_800_000, state.nvtSpiHz)
        assertEquals("119.9", state.nvtHzAvg)
        assertEquals(8335, state.nvtDtAvgUs)
        assertEquals(18261, state.nvtDtMaxUs)
        assertEquals(-20, state.inputReaderNice)
        assertEquals(-20, state.inputDispatcherNice)
        assertTrue(state.zoneTouchFlagActive)
    }

    @Test
    fun perGameConfigInheritsGlobalForLegacyAutoSkipEntries() {
        // Simulates legacy JSON created when user only customized Auto-Skip pin in Honkai: Star Rail
        val legacyJson = JSONObject(
            """
            {
              "pkg": "com.hoyoverse.hkrpgoversea",
              "touch_esports": false,
              "touch_sampling": false,
              "autoskip_p1x": 0.90
            }
            """.trimIndent()
        )
        val parsed = HudPerGameConfig.fromJson("com.hoyoverse.hkrpgoversea", legacyJson)
        assertNull("Legacy default false without explicit override must inherit global", parsed.touchEsportsEnabled)
        assertNull("Legacy default false without explicit override must inherit global", parsed.touchSamplingBoost)

        // Explicit per-game disable MUST be preserved once saved by ZoneTouch manager
        val explicitOff = parsed.copy(touchEsportsEnabled = false, touchSamplingBoost = false)
        val roundTripped = HudPerGameConfig.fromJson(
            explicitOff.packageName,
            JSONObject(explicitOff.toJson().toString())
        )
        assertEquals(false, roundTripped.touchEsportsEnabled)
        assertEquals(false, roundTripped.touchSamplingBoost)
    }

    @Test
    fun computeTouchSampleMetricsReportsPeakAndJitterAccurately() {
        val sample = computeTouchSampleMetrics(
            deltasMs = listOf(8.0, 4.0, 8.0, 12.0),
            activeFingers = 2,
            previousMaxFingers = 1
        )
        assertEquals(125, sample.rateHz) // avg = 8.0ms -> 125Hz
        assertEquals(250, sample.peakHz) // min = 4.0ms -> 250Hz
        assertEquals(4.0, sample.minIntervalMs!!, 0.001)
        assertEquals(12.0, sample.maxIntervalMs!!, 0.001)
        assertEquals(4.0, sample.jitterMs!!, 0.001) // (|4-8|+|8-4|+|12-8|)/3 = 4.0ms
        assertEquals(4, sample.sampleCount)
        assertNotNull(sample.intervalMs)
    }
}
