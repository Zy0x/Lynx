package com.noir.lynx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Ensures unhydrated/empty subsystem configs never default switches to active (true),
 * preventing ON-then-OFF toggle flashes when entering Kernel & TCP or Audio screens.
 */
class LynxStateParserDefaultsTest {
    @Test
    fun networkAudioAndDisplayDefaultsStartInactiveUntilHydrated() {
        val state = LynxUiState()
        val net = state.state.network
        val audio = state.state.audio
        val display = state.state.displayTouch

        assertFalse(net.wifiPingStabilizer)
        assertFalse(net.fqCodelEnabled)
        assertFalse(net.tcpBuffers16m)
        assertFalse(net.tcpFastOpen)
        assertFalse(net.antiJitterScan)
        assertFalse(net.mtkHardwareAggregation)
        assertFalse(net.tetherHardwareOffload)
        assertEquals("", net.qdisc)
        assertEquals("", net.tcpCongestion)

        assertFalse(audio.lowLatencyMmap)
        assertFalse(audio.fastTrackEnabled)
        assertFalse(audio.btCrackleGuard)
        assertFalse(audio.deepBufferBypass)
        assertFalse(audio.directDacOffload)

        assertFalse(display.touchboost)
        assertFalse(state.isPrintkSilent)
        assertFalse(state.wifiTelemetry.hasPingResult)
        assertFalse(state.isNetworkHydrated)
        assertFalse(state.isAudioHydrated)
    }

    @Test
    fun parseStateJsonUsesSafeInactiveDefaultsWhenKeysAreMissing() {
        val parsed = LynxStateParser.parseStateJson("{}", "qcom", "balance")

        assertFalse(parsed.network.wifiPingStabilizer)
        assertFalse(parsed.network.fqCodelEnabled)
        assertFalse(parsed.network.tcpBuffers16m)
        assertFalse(parsed.network.tcpFastOpen)
        assertFalse(parsed.network.antiJitterScan)
        assertFalse(parsed.network.mtkHardwareAggregation)
        assertFalse(parsed.network.tetherHardwareOffload)

        assertFalse(parsed.audio.lowLatencyMmap)
        assertFalse(parsed.audio.fastTrackEnabled)
        assertFalse(parsed.audio.btCrackleGuard)
        assertFalse(parsed.audio.deepBufferBypass)
        assertFalse(parsed.audio.directDacOffload)

        assertFalse(parsed.displayTouch.touchboost)
    }
}
