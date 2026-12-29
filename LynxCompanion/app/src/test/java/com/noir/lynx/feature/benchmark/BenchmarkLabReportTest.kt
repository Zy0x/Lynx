package com.noir.lynx.feature.benchmark

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkLabReportTest {

    @Test
    fun timestatsHistogramPreservesTrueWeightedDistribution() {
        // Old bug capped every bucket at 10 points (giving fake 20.0ms avg).
        // True weighted avg of 16ms*29086 + 24ms*42531 = 20.75ms (~48.2 FPS).
        val parsed = BenchmarkSessionManager.parseTimestatsHistogramWeighted("16ms=29086 24ms=42531 48ms=800")
        assertEquals(72417, parsed.totalFrames)
        assertTrue("Chart samples must be bounded", parsed.chartSamples.size <= 200)

        val stats = BenchmarkSessionManager.computeWeightedHistogramStats(parsed.buckets)
        assertEquals(72417, stats.totalFrames)
        assertEquals(800, stats.jankyCount)
        assertTrue("True weighted avgMs should exceed 20.9ms, got ${stats.avgMs}", stats.avgMs > 20.9f && stats.avgMs < 21.2f)
        assertEquals("p50 must be 24ms bucket", 24f, stats.p50Ms, 0.01f)
        assertEquals("p99 must be 48ms bucket", 48f, stats.p99Ms, 0.01f)
    }

    @Test
    fun dmesgCursorFiltersDuplicatesAndMatchesTargetPkg() {
        val batch1 = listOf(
            "[ 10.500] unrelated: hello world",
            "[ 12.100] thermal: zone0 temp=43500 throttled",
            "[ 14.200] customapp: pipeline hitch"
        )
        val (f1, c1) = BenchmarkSessionManager.filterNewDmesgLines(batch1, -1.0, "com.example.customapp")
        assertEquals(2, f1.size)
        assertEquals(14.2, c1, 0.001)

        val batch2 = listOf(
            "[ 14.200] customapp: pipeline hitch",
            "[ 18.750] lmkd: killing pid 1234"
        )
        val (f2, c2) = BenchmarkSessionManager.filterNewDmesgLines(batch2, c1, "com.example.customapp")
        assertEquals(1, f2.size)
        assertTrue(f2.first().contains("lmkd"))
        assertEquals(18.75, c2, 0.001)
    }

    @Test
    fun shaderSnapshotDiffCalculatesDeltaHonestly() {
        val start = BenchmarkSessionManager.parseShaderCacheOutput(
            listOf("DIR|/data/user/0/com.example.app/cache|10240|12", "DIR|/data/user/0/com.example.app/code_cache|2048|3")
        )
        val end = BenchmarkSessionManager.parseShaderCacheOutput(
            listOf("DIR|/data/user/0/com.example.app/cache|14336|18", "DIR|/data/user/0/com.example.app/code_cache|3072|5")
        )
        assertTrue(start.available && end.available)
        val (sMb, eMb, dFiles) = BenchmarkSessionManager.computeShaderDiffMb(start, end)
        assertEquals(12.0f, sMb, 0.01f)
        assertEquals(17.0f, eMb, 0.01f)
        assertEquals(8, dFiles)
    }

    @Test
    fun reportListsTenArchiveFilesAndHonestUnavailableValues() {
        val session = SavedBenchmarkSession(
            id = "s1",
            sessionNumber = 7,
            timestampMs = 1_700_000_000_000L,
            dateFormatted = "30 Des 2026, 02:00",
            appPackage = "",
            appName = "",
            durationSeconds = 60,
            sampledFrames = 1800,
            averageFps = 58.2f,
            medianFrametimeMs = 16.9f,
            averageFrametimeMs = 17.2f,
            minFrametimeMs = 15.1f,
            maxFrametimeMs = 38.4f,
            frametimeJitterMs = 1.9f,
            fps1PercentLow = 45.0f,
            fps01PercentLow = 34.2f,
            jankyFramesCount = 12,
            jankyFramesPercent = 2.1f,
            avgCpuClockMhz = 0,
            avgGpuClockMhz = 0,
            avgGpuLoadPct = 0,
            avgBatteryTempC = 38.5f,
            avgBatteryWatt = 0f,
            activeProfile = "",
            stabilityGrade = "Mulus",
            summary = "test"
        )
        val txt = BenchmarkSessionManager.buildReportText(session, english = false)
        assertTrue("Must honestly report unavailable fields", txt.contains("Tidak tersedia"))
        assertFalse("Must never hardcode Honkai", txt.contains("hkrpgoversea", ignoreCase = true))
        for (fileName in listOf(
            "report.txt", "metadata.json", "frames.csv", "events.jsonl",
            "app_logcat.log", "crashes_anr.log", "dmesg_session.log",
            "shader_blob_diff.json", "process_mem.csv", "settings_snapshot.json"
        )) {
            assertTrue("Missing archive entry $fileName", txt.contains(fileName))
        }
    }

    @Test
    fun csvAndJsonlBuildersEmitExpectedSchemas() {
        val framesCsv = BenchmarkSessionManager.buildFramesCsv(
            listOf(BenchmarkFrameSample(1, 1000L, 16.7f, 1800, 680, 72, 39.2f, 4.1f, 60))
        )
        assertTrue(framesCsv.startsWith("elapsed_sec,timestamp_ms,frame_duration_ms,cpu_mhz,gpu_mhz,gpu_load_pct,temp_c,watt,display_hz"))
        val procCsv = BenchmarkSessionManager.buildProcessMemCsv(
            listOf(BenchmarkProcessSample(4, 4000L, 1234, 1500.5f, 42, 120, 0, 2100L, 300L))
        )
        assertTrue(procCsv.startsWith("elapsed_sec,timestamp_ms,pid,rss_mb,threads,fd_count,oom_score_adj,mem_available_mb,swap_used_mb"))
        val evJsonl = BenchmarkSessionManager.buildEventsJsonl(
            listOf(BenchmarkEvent(2, 2000L, "Shader", "4 pipelines", "warn"))
        )
        assertTrue(evJsonl.contains("\"source\":\"Shader\"") && evJsonl.contains("\"severity\":\"warn\""))
    }
}
