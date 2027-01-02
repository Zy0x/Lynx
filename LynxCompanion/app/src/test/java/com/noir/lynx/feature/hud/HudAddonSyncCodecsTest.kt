package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.addins.HudTapPoint
import com.noir.lynx.feature.hud.addins.MagicPointCodec
import com.noir.lynx.feature.hud.combo.ExecutionMode
import com.noir.lynx.feature.hud.combo.MacroCombo
import com.noir.lynx.feature.hud.combo.MacroComboCodec
import com.noir.lynx.feature.hud.combo.RecordedTouch
import com.noir.lynx.feature.hud.data.DEFAULT_TIMER_PRESETS
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.formatTimerPresetLabel
import com.noir.lynx.feature.hud.data.parseTimerPresetsCsv
import com.noir.lynx.feature.hud.ui.countActiveAddons
import org.junit.Assert.*
import org.junit.Test

class HudAddonSyncCodecsTest {

    @Test
    fun macroComboCodecRoundTripsAndFallsBackGracefully() {
        val sample = listOf(
            MacroCombo(
                id = "c1",
                name = "Burst Combo",
                enabled = true,
                executionMode = ExecutionMode.HOLD_LOOP,
                triggerXRatio = 0.85f,
                triggerYRatio = 0.42f,
                loopDelayMs = 240L,
                taps = listOf(RecordedTouch(0.30f, 0.70f, 50L))
            )
        )
        val encoded = MacroComboCodec.encodeList(sample)
        val decoded = MacroComboCodec.parseList(encoded)
        assertEquals(1, decoded.size)
        assertEquals("Burst Combo", decoded.first().name)
        assertEquals(ExecutionMode.HOLD_LOOP, decoded.first().executionMode)
        assertEquals(240L, decoded.first().loopDelayMs)
        assertTrue(decoded.first().enabled)
        assertEquals(1, decoded.first().taps.size)

        // Blank or malformed payload recovers safely to default combo
        assertEquals(MacroComboCodec.defaultCombos().size, MacroComboCodec.parseList(null).size)
        assertEquals(MacroComboCodec.defaultCombos().size, MacroComboCodec.parseList("{broken").size)
    }

    @Test
    fun magicPointCodecRoundTripsAndClampsCoordinates() {
        val pts = listOf(HudTapPoint(x = 25, y = 75, delayMs = 300L), HudTapPoint(x = 80, y = 40, delayMs = 600L))
        val encoded = MagicPointCodec.encodePoints(pts)
        val decoded = MagicPointCodec.parsePoints(encoded)
        assertEquals(2, decoded.size)
        assertEquals(25, decoded[0].x)
        assertEquals(75, decoded[0].y)
        assertEquals(80, decoded[1].x)
        assertEquals(40, decoded[1].y)

        val fallback = MagicPointCodec.parsePoints("invalid_json")
        assertEquals(1, fallback.size)
        assertEquals(50, fallback[0].x)
    }

    @Test
    fun timerPresetsCsvParsesClampsAndFormatsLabels() {
        assertEquals(DEFAULT_TIMER_PRESETS, parseTimerPresetsCsv(null))
        assertEquals(DEFAULT_TIMER_PRESETS, parseTimerPresetsCsv("30,60")) // incomplete slots
        assertEquals(listOf(5, 45, 120, 1800), parseTimerPresetsCsv("1, 45, 120, 9999"))
        assertEquals("30s", formatTimerPresetLabel(30))
        assertEquals("2m", formatTimerPresetLabel(120))
        assertEquals("1m30s", formatTimerPresetLabel(90))
    }

    @Test
    fun countActiveAddonsReflectsConfiguredSessionToggles() {
        val base = HudPreferences(
            floatingEnabled = false,
            autoSkipEnabled = false,
            glowEnabled = false,
            touchEsportsEnabled = false,
            netTurboEnabled = false,
            focusAutoSession = false,
            awakeAutoSession = false,
            brightnessLockAutoSession = false
        )
        assertEquals(0, countActiveAddons(base, hasNotifAccess = true))

        val enabled = base.copy(
            autoSkipEnabled = true,
            glowEnabled = true,
            touchEsportsEnabled = true,
            netTurboEnabled = true,
            focusAutoSession = true,
            awakeAutoSession = true
        )
        assertEquals(6, countActiveAddons(enabled, hasNotifAccess = true))
        assertEquals(5, countActiveAddons(enabled, hasNotifAccess = false))
        assertEquals(8, countActiveAddons(enabled.copy(floatingEnabled = true), hasNotifAccess = true, unlockerActive = true))
    }
}
