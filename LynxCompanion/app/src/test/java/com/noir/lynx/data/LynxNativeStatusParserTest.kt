package com.noir.lynx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LynxNativeStatusParserTest {

    @Test
    fun parsesNestedCliStatusJson() {
        val raw = """{"daemon":{"running":true,"pid":18221},"profile":{"active":"balanced","status":"applied","dirty":false,"timestamp":1798536487},"runtime":{"modifier":"None","modifier_desc":"Full Base Profile","foreground_app":"com.game","temp_c":48.5,"battery_pct":31},"health":{"cpu":true,"gpu":true,"battery":true,"memory":true}}"""
        val status = LynxNativeStatusRepository.parseNativeStatusJson(raw)
        assertNotNull(status)
        assertTrue(status!!.daemonRunning)
        assertEquals(18221, status.daemonPid)
        assertEquals("balanced", status.activeProfile)
        assertEquals(48.5f, status.tempC, 0.01f)
        assertEquals(31, status.batteryPct)
    }

    @Test
    fun parsesFlatStandaloneRamSnapshotJsonWithLivePid() {
        val raw = """{"profile":"balance","modifier":"None","modifier_desc":"Full Base Profile","app":"idm.internet.download.manager.plus (Normal)","temp_c":49.3,"battery_pct":31}"""
        val running = LynxNativeStatusRepository.parseNativeStatusJson(
            raw = raw,
            fallbackPid = 18221,
            fallbackAlive = true,
            moduleInstalled = false
        )
        assertNotNull(running)
        assertTrue(running!!.daemonRunning)
        assertEquals(18221, running.daemonPid)
        assertEquals("balance", running.activeProfile)
        assertEquals("standalone", running.statusText)
        assertEquals(49.3f, running.tempC, 0.01f)
        assertEquals(31, running.batteryPct)

        val stopped = LynxNativeStatusRepository.parseNativeStatusJson(
            raw = raw,
            fallbackPid = 18221,
            fallbackAlive = false,
            moduleInstalled = false
        )
        assertNotNull(stopped)
        assertFalse(stopped!!.daemonRunning)
        assertEquals(0, stopped.daemonPid)
    }

    @Test
    fun emptySnapshotReturnsNullToTriggerCliFallback() {
        assertNull(LynxNativeStatusRepository.parseNativeStatusJson("{}"))
    }
}
