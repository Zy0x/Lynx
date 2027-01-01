package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.data.HudPerGameConfig
import com.noir.lynx.feature.hud.data.computeTouchSampleMetrics
import com.noir.lynx.feature.hud.touch.ZoneTouchHardwareEngine
import com.noir.lynx.feature.hud.touch.ZoneTouchProfile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneTouchHardwareEngineTest {

    @Test
    fun applyScriptEnforcesRawInputSurgicalThreadsAndInfinixRealKnobs() {
        val profile = ZoneTouchProfile(
            tapBoostLevel = 2,
            swipeGainLevel = 4,
            microAccuracyLevel = 0,
            edgeGuardPx = 32
        )
        val script = ZoneTouchHardwareEngine.buildApplyScript(esports = true, sampling = false, profile = profile)
        val execLines = script.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n")

        assertTrue(execLines.contains("\"ro.input.resampling\" \"false\""))
        assertFalse(execLines.contains("\"ro.input.resampling\" \"1\""))

        // Real hardware controls: Game Mode IC, MTK usrtch + dynamic tb_freq, micro gain, edge guard, jitter/smooth
        assertTrue(execLines.contains("/proc/nvt_game_mode"))
        assertTrue(execLines.contains("eas_boost 100"))
        assertTrue(execLines.contains("touch_opp 0"))
        assertTrue(execLines.contains("duration 300000000"))
        assertTrue(execLines.contains("/proc/perfmgr/tchbst/kernel/tb_freq"))
        assertTrue(execLines.contains("zt_snap_write /proc/nvt_micro_gain 4"))
        assertTrue(execLines.contains("zt_snap_write /proc/nvt_edge_guard 32"))
        assertTrue(execLines.contains("zt_nvt_send_filter 0x0C 0x00"))
        assertTrue(execLines.contains("zt_nvt_send_filter 0x0D 0x00"))
        assertTrue(execLines.contains("qos="))
        assertTrue(execLines.contains("ret=0"))

        val with120 = ZoneTouchHardwareEngine.buildApplyScript(esports = true, sampling = false, profile = profile, boostDisplayHz = 120)
        assertTrue(with120.contains(ZoneTouchHardwareEngine.ORIG_REFRESH))
        assertTrue(with120.contains("120.0"))
        assertTrue(with120.contains("user_refresh_rate"))

        // Honest change vs already-active counters
        assertTrue(execLines.contains("ZT_CHANGED="))
        assertTrue(execLines.contains("ZT_ALREADY="))

        // Surgical threads ONLY (fast single-grep scan)
        assertTrue(execLines.contains("^(InputReader|InputDispatcher)"))
        assertFalse(execLines.contains("android.anim"))
        assertFalse(execLines.contains("RenderThread"))
        assertFalse(execLines.contains("pidof surfaceflinger"))

        // Sampling-only nodes NOT touched when sampling=false
        assertFalse(execLines.contains("zt_snap_write /proc/touch_report_rate 240"))
    }

    @Test
    fun applyScriptGatesSamplingAndVerifiesSpiReadback() {
        val disabled = ZoneTouchHardwareEngine.buildApplyScript(esports = false, sampling = true)
        assertTrue(disabled.contains("ZT_RESTORED="))
        assertFalse(disabled.contains("ZT_OK="))

        val both = ZoneTouchHardwareEngine.buildApplyScript(esports = true, sampling = true)
        assertTrue(both.contains("zt_snap_write /proc/touch_report_rate 240"))
        assertTrue(both.contains("/proc/nvt_spi_speed"))
        assertTrue(both.contains("ZT_SPI_LOCKED=1"))
    }

    @Test
    fun restoreScriptRestoresFiltersNodesAndProtectsActiveGame() {
        val restore = ZoneTouchHardwareEngine.buildRestoreScript()
        assertTrue(restore.contains(ZoneTouchHardwareEngine.LYNX_ACTIVE_GAME_FLAG))
        assertTrue(restore.contains(ZoneTouchHardwareEngine.HUD_TOUCH_ACTIVE_FLAG))
        assertTrue(restore.contains(ZoneTouchHardwareEngine.ORIG_NVT_FILTER))
        assertTrue(restore.contains(ZoneTouchHardwareEngine.ORIG_REFRESH))
        assertTrue(restore.contains("zt_nvt_send_filter 0x0C"))
        assertTrue(restore.contains("zt_nvt_send_filter 0x0D"))
        assertTrue(restore.contains("IFS='|' read -r nf_jit nf_sm"))
        assertTrue(restore.contains("IFS='|' read -r fb_camel fb_lower"))
        assertTrue(restore.contains("IFS='|' read -r rns rk rval"))
        assertTrue(restore.contains("</dev/null"))
        assertFalse(restore.contains("%%|*"))
        assertFalse(restore.contains("#*|"))
        assertTrue(restore.contains("live_comm"))
        assertTrue(restore.contains(ZoneTouchHardwareEngine.ORIG_NODES))
        assertTrue(restore.contains("zt_set_nice"))
        assertTrue(restore.contains("INCREMENT"))
        assertFalse(restore.contains("renice -n \"\$nice_val\""))
    }

    @Test
    fun parseProbeLinesDetectsCapabilitiesAndLockedSpiHonestly() {
        val lines = listOf(
            "ROOT=1",
            "ZT_FLAG=1",
            "SPI_LOCKED=1",
            "NVT_PRESENT=1",
            "IC_LABEL=Novatek NT36672C",
            "GM_SUP=1",
            "GM_NODE=/proc/nvt_game_mode",
            "GM_ACTIVE=1",
            "GAIN_SUP=1",
            "GAIN_VAL=2",
            "EG_SUP=1",
            "EG_VAL=32",
            "FILTER_SUP=1",
            "NVT_SPI=spi_hz=4800000 req=4800000",
            "NVT_STATS=awake=1 pid=0x6243 fw_ver=0x06 compat=0 hop_fix=0 jitter=1(0x00) smooth=1(0x01) spi_err=0 csum_err=0 dt_us(last/avg/min/max)=8099/8335/6469/18261 hz_avg=119.9",
            "NVT_IRQ_BIG=1",
            "USRTCH_PRESENT=1",
            "USRTCH_EN=1",
            "USRTCH_EAS=100",
            "USRTCH_OPP=0",
            "USRTCH_DUR_NS=300000000",
            "TBF_SUP=1",
            "TBF_HZ=1860000",
            "BIG_MAX=2050000",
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
        assertTrue(state.swipeGainSupported)
        assertEquals(2, state.swipeGainLevel)
        assertTrue(state.edgeGuardSupported)
        assertEquals(32, state.edgeGuardPx)
        assertTrue(state.microFilterSupported)
        assertEquals(0, state.nvtJitterLevel)
        assertEquals(1, state.nvtSmoothLevel)
        assertFalse(state.nvtHopFixActive)
        assertFalse(state.tapThresholdSupported)
        assertEquals(false, state.spiBoostSupported)
        assertTrue(state.honestSpiLabel.contains("Tidak Support"))
        assertTrue(state.tbFreqSupported)
        assertEquals(1_860_000, state.tbFreqHz)
        assertEquals(300, state.usrtchDurationMs)
    }

    @Test
    fun perGameConfigInheritsGlobalForLegacyAutoSkipEntries() {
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
        assertNull(parsed.touchEsportsEnabled)
        assertNull(parsed.touchSamplingBoost)
        assertNull(parsed.touchSwipeGain)

        val explicit = parsed.copy(touchEsportsEnabled = false, touchSwipeGain = 2, touchMicroAccuracy = 1, touchTapBoostLevel = 1)
        val roundTripped = HudPerGameConfig.fromJson(
            explicit.packageName,
            JSONObject(explicit.toJson().toString())
        )
        assertEquals(false, roundTripped.touchEsportsEnabled)
        assertEquals(2, roundTripped.touchSwipeGain)
        assertEquals(1, roundTripped.touchMicroAccuracy)
        assertEquals(1, roundTripped.touchTapBoostLevel)
    }

    @Test
    fun computeTouchSampleMetricsReportsPeakAndJitterAccurately() {
        val sample = computeTouchSampleMetrics(
            deltasMs = listOf(8.0, 4.0, 8.0, 12.0),
            activeFingers = 2,
            previousMaxFingers = 1
        )
        assertEquals(125, sample.rateHz)
        assertEquals(250, sample.peakHz)
        assertEquals(4.0, sample.minIntervalMs!!, 0.001)
        assertEquals(12.0, sample.maxIntervalMs!!, 0.001)
        assertEquals(4.0, sample.jitterMs!!, 0.001)
        assertEquals(4, sample.sampleCount)
        assertNotNull(sample.intervalMs)
    }
}
