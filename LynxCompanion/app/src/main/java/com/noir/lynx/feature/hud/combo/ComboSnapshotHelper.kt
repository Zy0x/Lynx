package com.noir.lynx.feature.hud.combo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Local snapshot & visual-patch helper for Kombo Sentuh Per Game.
 * Computes the compact 16x12x3 RGB patch signature straight from the saved game screenshot
 * in < 2 ms — zero extra `screencap` fork during live recording.
 */
internal object ComboSnapshotHelper {
    private const val DIR_NAME = "combo_snapshots"

    fun snapshotDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    /** Computes an AutoSkip-compatible 16x12x3 RGB hex signature directly from a saved JPEG/PNG. */
    fun computeSignatureFromImage(
        imagePath: String?,
        xRatio: Float,
        yRatio: Float
    ): String {
        if (imagePath.isNullOrBlank()) return ""
        val file = File(imagePath)
        if (!file.exists() || file.length() <= 0L) return ""
        val bmp = runCatching {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull() ?: return ""
        return try {
            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            val s = minOf(w, h).toFloat() / 1080f
            val patchW = (AutoSkipBetaCodec.BASE_PATCH_W * s).roundToInt().coerceIn(24, minOf(220, w))
            val patchH = (AutoSkipBetaCodec.BASE_PATCH_H * s).roundToInt().coerceIn(18, minOf(160, h))
            val cx = (w * xRatio.coerceIn(0.01f, 0.99f)).roundToInt().coerceIn(0, w - 1)
            val cy = (h * yRatio.coerceIn(0.01f, 0.99f)).roundToInt().coerceIn(0, h - 1)
            val x0 = (cx - patchW / 2).coerceIn(0, w - 1)
            val x1 = (x0 + patchW - 1).coerceIn(x0, w - 1)
            val y0 = (cy - patchH / 2).coerceIn(0, h - 1)
            val y1 = (y0 + patchH - 1).coerceIn(y0, h - 1)
            val boxW = (x1 - x0 + 1).coerceAtLeast(1)
            val boxH = (y1 - y0 + 1).coerceAtLeast(1)

            val pixels = IntArray(boxW * boxH)
            bmp.getPixels(pixels, 0, boxW, x0, y0, boxW, boxH)
            val sig = ByteArray(AutoSkipBetaCodec.SIG_BYTES)
            var idx = 0
            for (row in 0 until AutoSkipBetaCodec.SIG_ROWS) {
                val ryStart = (row * boxH) / AutoSkipBetaCodec.SIG_ROWS
                val ryEnd = max(ryStart + 1, ((row + 1) * boxH) / AutoSkipBetaCodec.SIG_ROWS).coerceAtMost(boxH)
                for (col in 0 until AutoSkipBetaCodec.SIG_COLS) {
                    val rxStart = (col * boxW) / AutoSkipBetaCodec.SIG_COLS
                    val rxEnd = max(rxStart + 1, ((col + 1) * boxW) / AutoSkipBetaCodec.SIG_COLS).coerceAtMost(boxW)
                    var sumR = 0L
                    var sumG = 0L
                    var sumB = 0L
                    var cnt = 0L
                    for (py in ryStart until ryEnd) {
                        val rowBase = py * boxW
                        for (px in rxStart until rxEnd) {
                            val argb = pixels[rowBase + px]
                            sumR += (argb ushr 16) and 0xFF
                            sumG += (argb ushr 8) and 0xFF
                            sumB += argb and 0xFF
                            cnt++
                        }
                    }
                    if (cnt > 0L) {
                        sig[idx] = (sumR / cnt).toInt().toByte()
                        sig[idx + 1] = (sumG / cnt).toInt().toByte()
                        sig[idx + 2] = (sumB / cnt).toInt().toByte()
                    }
                    idx += 3
                }
            }
            AutoSkipBetaCodec.encodeSignatureHex(sig)
        } finally {
            bmp.recycle()
        }
    }

    /** Removes orphaned snapshot files not referenced by any saved combo (e.g. after a crash/cancel). */
    fun purgeOrphanSnapshots(context: Context, mapJson: String?) {
        runCatching {
            val dir = File(context.filesDir, DIR_NAME)
            if (!dir.exists() || !dir.isDirectory) return
            val referenced = MacroComboCodec.readAllGames(mapJson)
                .values
                .flatMap { it.combos }
                .mapNotNull { it.screenshotPath }
                .map { File(it).canonicalPath }
                .toSet()
            val cutoffMs = System.currentTimeMillis() - 10 * 60_000L
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoffMs && file.canonicalPath !in referenced) {
                    file.delete()
                }
            }
        }
    }
}
