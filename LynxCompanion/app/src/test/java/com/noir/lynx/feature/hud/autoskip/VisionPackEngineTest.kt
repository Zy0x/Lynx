package com.noir.lynx.feature.hud.autoskip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionPackEngineTest {

    private fun solidBand(
        w: Int,
        h: Int,
        r: Int,
        g: Int,
        b: Int,
        isBgra: Boolean = false
    ): ByteArray {
        val out = ByteArray(w * h * 4)
        var i = 0
        while (i + 3 < out.size) {
            out[i] = (if (isBgra) b else r).toByte()
            out[i + 1] = g.toByte()
            out[i + 2] = (if (isBgra) r else b).toByte()
            out[i + 3] = 255.toByte()
            i += 4
        }
        return out
    }

    private fun fillRect(
        band: ByteArray,
        w: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        r: Int,
        g: Int,
        b: Int
    ) {
        for (py in y0..y1) {
            val rowBase = py * w * 4
            for (px in x0..x1) {
                val i = rowBase + px * 4
                band[i] = r.toByte()
                band[i + 1] = g.toByte()
                band[i + 2] = b.toByte()
                band[i + 3] = 255.toByte()
            }
        }
    }

    @Test
    fun rejectsUnsafeSchemaTraversalAndInvalidPackages() {
        val badSchema = """{"schema_version":2,"id":"ok_pack","name":"Bad","version":"1.0","packages":["com.a.b"],"coordinate_mode":"ratio_landscape","rules":[{"id":"r1","priority":10,"scene":"skip_button","match":{"all":[{"type":"luma_band","roi":{"x":0,"y":0,"w":0.2,"h":0.2},"min_luma":0,"max_luma":0.1,"min_ratio":0.5}]},"action":{"type":"block"}}]}"""
        assertFalse(VisionPackCodec.parseAndValidate(badSchema).ok)

        val traversalPatch = """{"schema_version":1,"id":"ok_pack","name":"Bad","version":"1.0","packages":["com.a.b"],"coordinate_mode":"ratio_landscape","rules":[{"id":"r1","priority":10,"scene":"skip_button","match":{"all":[{"type":"patch_rgb","roi":{"x":0.1,"y":0.1,"w":0.2,"h":0.2},"patch_file":"../secret.png","similarity_min":85}]},"action":{"type":"block"}}]}"""
        assertFalse(VisionPackCodec.parseAndValidate(traversalPatch).ok)

        val badPkg = """{"schema_version":1,"id":"ok_pack","name":"Bad","version":"1.0","packages":["not_a_pkg"],"coordinate_mode":"ratio_landscape","rules":[{"id":"r1","priority":10,"scene":"skip_button","match":{"all":[{"type":"luma_band","roi":{"x":0,"y":0,"w":0.2,"h":0.2},"min_luma":0,"max_luma":0.1,"min_ratio":0.5}]},"action":{"type":"block"}}]}"""
        assertFalse(VisionPackCodec.parseAndValidate(badPkg).ok)
    }

    @Test
    fun excludeWhenBlocksHigherPriorityMatch() {
        val json = """
            {
              "schema_version": 1,
              "id": "guard_test",
              "name": "Guard Test",
              "version": "1.0.0",
              "packages": ["com.example.game"],
              "coordinate_mode": "ratio_landscape",
              "anchors": { "skip": { "x": 0.9, "y": 0.1 } },
              "exclude_when": [
                {
                  "id": "white_loading",
                  "match": {
                    "all": [{ "type": "luma_band", "roi": { "x": 0, "y": 0, "w": 1, "h": 1 }, "min_luma": 0.9, "max_luma": 1.0, "min_ratio": 0.8 }]
                  }
                }
              ],
              "rules": [
                {
                  "id": "always_white",
                  "priority": 100,
                  "scene": "skip_button",
                  "match": {
                    "all": [{ "type": "color_ratio", "roi": { "x": 0, "y": 0, "w": 1, "h": 1 }, "min_r": 200, "max_r": 255, "min_g": 200, "max_g": 255, "min_b": 200, "max_b": 255, "min_ratio": 0.5 }]
                  },
                  "action": { "type": "tap", "anchor": "skip" }
                }
              ]
            }
        """.trimIndent()
        val res = VisionPackCodec.parseAndValidate(json)
        assertTrue(res.ok)
        val pack = res.pack!!
        val w = 320; val h = 240
        val span = VisionBandSpan(w, h, 0, h - 1, 16L, 16L + w.toLong() * h.toLong() * 4L)
        val eval = VisionPackEvaluator.evaluateBand(pack, solidBand(w, h, 250, 250, 250), span, false, emptyMap())
        assertEquals("white_loading", eval.blockedByExcludeId)
        assertNull(eval.matchedRule)
    }

    @Test
    fun evaluatesPriorityAndPillStackAndPatchRgb() {
        val w = 320; val h = 240
        val argb = IntArray(w * h) { 0xFF2080E0.toInt() }
        val sig = VisionPackEvaluator.sampleSignatureFromArgbPixels(argb, w, h)
        val sigHex = AutoSkipBetaCodec.encodeSignatureHex(sig)
        val json = """
            {
              "schema_version": 1,
              "id": "priority_test",
              "name": "Priority Test",
              "version": "1.0.0",
              "packages": ["com.example.rpg"],
              "coordinate_mode": "ratio_landscape",
              "anchors": { "confirm": { "x": 0.5, "y": 0.5 }, "skip": { "x": 0.9, "y": 0.1 } },
              "rules": [
                {
                  "id": "low_patch",
                  "priority": 40,
                  "scene": "skip_button",
                  "match": {
                    "all": [{ "type": "patch_rgb", "roi": { "x": 0.0, "y": 0.0, "w": 0.5, "h": 0.5 }, "signature_hex": "$sigHex", "similarity_min": 90 }]
                  },
                  "action": { "type": "tap", "anchor": "skip" }
                },
                {
                  "id": "high_pills",
                  "priority": 100,
                  "scene": "choice_list",
                  "match": {
                    "all": [{ "type": "pill_stack", "roi": { "x": 0.5, "y": 0.2, "w": 0.45, "h": 0.6 }, "min_luma": 0.12, "max_luma": 0.35, "min_pills": 2, "max_pills": 4, "min_row_width_ratio": 0.6 }]
                  },
                  "action": { "type": "tap", "anchor": "confirm" }
                }
              ]
            }
        """.trimIndent()
        val pack = VisionPackCodec.parseAndValidate(json).pack!!
        val band = solidBand(w, h, 32, 128, 224)
        // Draw 2 stacked dark-gray pills inside x=[160..304], y=[48..192]
        fillRect(band, w, 170, 68, 290, 92, 55, 55, 55)
        fillRect(band, w, 170, 120, 290, 144, 55, 55, 55)
        val span = VisionBandSpan(w, h, 0, h - 1, 16L, 16L + w.toLong() * h.toLong() * 4L)
        val eval = VisionPackEvaluator.evaluateBand(pack, band, span, false, emptyMap())
        assertNull(eval.blockedByExcludeId)
        assertNotNull(eval.matchedRule)
        assertEquals("high_pills", eval.matchedRule!!.id)
    }

    @Test
    fun safe16By9CentersCoordinatesOnUltrawide() {
        val (fullX, fullY) = VisionPackCodec.resolvePointPx(0f, 0.5f, 2460, 1080, VisionCoordinateMode.RATIO_LANDSCAPE)
        assertEquals(0, fullX)
        assertEquals(540, fullY)

        // 16:9 box inside 2460×1080 has width 1920 -> left offset (2460 - 1920)/2 = 270
        val (safeX, safeY) = VisionPackCodec.resolvePointPx(0f, 0.5f, 2460, 1080, VisionCoordinateMode.SAFE_16_9)
        assertEquals(270, safeX)
        assertEquals(540, safeY)
    }
}
