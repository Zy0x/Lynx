package com.noir.lynx.feature.hud.autoskip

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSkipBetaRecorderTest {

    @Test
    fun rgbSimilarityHandlesIdenticalInvertedAndMinorShift() {
        val base = ByteArray(AutoSkipBetaCodec.SIG_BYTES) { if (it % 2 == 0) 20.toByte() else 235.toByte() }
        assertEquals(100, AutoSkipBetaCodec.computeRgbSimilarityPct(base, base))

        val inverted = ByteArray(AutoSkipBetaCodec.SIG_BYTES) { (255 - (base[it].toInt() and 0xFF)).toByte() }
        assertTrue(AutoSkipBetaCodec.computeRgbSimilarityPct(base, inverted) < 25)

        val shifted = ByteArray(AutoSkipBetaCodec.SIG_BYTES) {
            val v = (base[it].toInt() and 0xFF)
            (v + if (v < 245) 8 else -8).toByte()
        }
        val sim = AutoSkipBetaCodec.computeRgbSimilarityPct(base, shifted)
        assertTrue("Expected high similarity for minor lighting shift, got $sim", sim >= 95)
    }

    @Test
    fun hexCodecRoundTripsFullSignature() {
        val raw = ByteArray(AutoSkipBetaCodec.SIG_BYTES) { ((it * 37) and 0xFF).toByte() }
        val hex = AutoSkipBetaCodec.encodeSignatureHex(raw)
        assertEquals(AutoSkipBetaCodec.SIG_BYTES * 2, hex.length)
        assertArrayEquals(raw, AutoSkipBetaCodec.decodeSignatureHex(hex))
    }

    @Test
    fun patchSamplerRespectsRgbaAndBgraChannelOrder() {
        val w = 320
        val h = 320
        val spec = AutoSkipBetaCodec.calculatePatchBandSpec(w, h, 0.5f, 0.5f)
        val band = ByteArray(spec.bandBytes)
        var i = 0
        while (i + 3 < band.size) {
            band[i] = 200.toByte()     // ch0: R in RGBA, B in BGRA
            band[i + 1] = 100.toByte() // G
            band[i + 2] = 40.toByte()  // ch2: B in RGBA, R in BGRA
            band[i + 3] = 255.toByte()
            i += 4
        }
        val rgba = AutoSkipBetaCodec.samplePatchSignatureFromBand(band, spec, isBgra = false)
        assertEquals(200, rgba[0].toInt() and 0xFF)
        assertEquals(100, rgba[1].toInt() and 0xFF)
        assertEquals(40, rgba[2].toInt() and 0xFF)

        val bgra = AutoSkipBetaCodec.samplePatchSignatureFromBand(band, spec, isBgra = true)
        assertEquals(40, bgra[0].toInt() and 0xFF)
        assertEquals(100, bgra[1].toInt() and 0xFF)
        assertEquals(200, bgra[2].toInt() and 0xFF)
    }

    @Test
    fun profileJsonEnforcesMaxStepsAndDefaultsMatchEnabledAt85() {
        val many = (1..12).map { i ->
            AutoSkipBetaStep(label = "Step $i", xRatio = 0.8f, yRatio = 0.15f, delayBeforeMs = 250L)
        }
        val mapJson = AutoSkipBetaCodec.upsertProfileForPackage(
            mapJson = "{}",
            packageName = "com.HoYoverse.hkrpgoversea",
            data = AutoSkipBetaProfileData(steps = many)
        )
        val loaded = AutoSkipBetaCodec.readProfileForPackage(mapJson, "com.hoyoverse.hkrpgoversea")
        assertEquals(AutoSkipBetaCodec.MAX_STEPS, loaded.steps.size)
        assertEquals(true, loaded.matchPatch)
        assertEquals(AutoSkipBetaCodec.DEFAULT_SIMILARITY_PCT, loaded.similarityPct)
        assertEquals("Step 1", loaded.steps.first().label)
        assertEquals(250L, loaded.steps.first().delayBeforeMs)
    }
}
