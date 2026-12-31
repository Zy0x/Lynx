package com.noir.lynx.data

import com.noir.lynx.feature.system.data.SolKernelTelemetryRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SolKernelTelemetryParserTest {
    @Test
    fun parsesNovatekFourFieldDtUsAndWatchdog() {
        val lines = listOf(
            "NVT=1",
            "NVT_IRQ_NODE=1",
            "KTCH=1",
            "GAIN=1",
            "EG=48",
            "SPI=spi_hz=4800000 req=4800000",
            "STATS=awake=1 pid=0x6243 fw_ver=0x06 irq=64180 frame=61707 spi_err=0 csum_err=0 micro_move=4964 dt_us(last/avg/min/max)=8195/8747/3605/125659 hz_avg=114.3",
            "WDT=enabled=1 recoveries=2 soft_rec=1 hard_rec=1 stuck_rel=3 stale_rel=4 fail_cnt=5",
            "FW=0x06",
            "KDUR=280",
            "KEAS=80",
            "RESAMP=0",
            "RESAMP_SUP=0",
            "IRQ_SUP=1",
            "IRQPIN=1",
            "EDGE=",
        )
        val parsed = LynxTouchPrecisionRepository.parseProbeLines(lines)
        assertTrue(parsed.nvtPresent)
        assertEquals(8195, parsed.nvtDtUsLast)
        assertEquals(8747, parsed.nvtDtUsAvg)
        assertEquals(125659, parsed.nvtDtUsMax)
        assertEquals("114.3", parsed.nvtHzAvg)
        assertTrue(parsed.nvtWatchdogPresent)
        assertEquals(2, parsed.nvtRecoveries)
        assertEquals(3, parsed.nvtStuckRel)
        assertEquals(4, parsed.nvtStaleRel)
        assertEquals(5, parsed.nvtFailCnt)
        assertEquals("0x06", parsed.nvtFwVersion)
    }

    @Test
    fun parsesSolKernelLiveTelemetryAndZramMmStat() {
        val lines = listOf(
            "KREL=4.19.325-cip121-st5-Sol-Kernel-Virtues-R1.274",
            "GPID_P=1",
            "GPID=22738",
            "GBOOST=819",
            "GCOMM=UnityMain",
            "RECL_P=1",
            "NVT_P=1",
            "NVT_STATS=awake=1 fw_ver=0x06 spi_err=1 csum_err=2 dt_us(last/avg/min/max)=8000/8500/3000/42000 hz_avg=117.6",
            "NVT_WDT=recoveries=0 stuck_rel=0",
            "ZRC_P=1",
            "ZCOMP=lzo [lz4] lz4hc zstd",
            "ZRECOMP=zstd (recomp_pages=171659)",
            "ZSTAT=756355072 151139618 158269440 0 594096128 9591 111883 2725 54867",
        )
        val parsed = SolKernelTelemetryRepository.parseProbeLines(lines)
        assertTrue(parsed.hasAnySection)
        assertTrue(parsed.solGamePresent)
        assertEquals(22738, parsed.solGamePid)
        assertEquals("UnityMain", parsed.solGameComm)
        assertEquals(819, parsed.solGameBoost)
        assertTrue(parsed.reclaimShieldPresent)
        assertEquals("117.6", parsed.touchHzAvg)
        assertEquals(8500, parsed.touchDtAvgUs)
        assertEquals(42000, parsed.touchDtMaxUs)
        assertEquals(3, parsed.touchErrors)
        assertTrue(parsed.zramDualCompPresent)
        assertEquals("lz4", parsed.zramPrimaryAlgo)
        assertEquals("zstd", parsed.zramRecompAlgo)
        assertEquals(721L, parsed.zramOrigMb)
        assertEquals(144L, parsed.zramComprMb)
        assertEquals(2725L, parsed.zramHugePages)
        assertEquals(171659L, parsed.zramRecompPages)
    }

    @Test
    fun parsesGenericKernelAsHidden() {
        val parsed = SolKernelTelemetryRepository.parseProbeLines(
            listOf(
                "KREL=6.1.75-android14",
                "GPID_P=0",
                "NVT_P=0",
                "ZRC_P=0",
            ),
        )
        assertFalse(parsed.hasAnySection)
        assertFalse(parsed.reclaimShieldPresent)
    }
}
