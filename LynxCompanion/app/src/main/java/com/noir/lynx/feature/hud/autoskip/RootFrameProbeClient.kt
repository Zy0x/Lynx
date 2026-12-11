package com.noir.lynx.feature.hud.autoskip

import com.noir.lynx.data.LynxRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedWriter
import java.io.InputStream
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit

/**
 * Persistent low-priority (`nice -n 15`) root frame capture client using `/dev` tmpfs staging
 * so Auto-Skip / Auto-Pickup never forks a new `su` process per probe and produces 0 `/data` flash I/O.
 */
internal class RootFrameProbeClient(private val scope: CoroutineScope) {

    companion object {
        private const val SENTINEL_PREFIX = "__LYNX_FRAME__:"
        private val CAPTURE_CMD =
            """f="/dev/lynx_sc_${'$'}${'$'}.raw"; nice -n 15 screencap > "${'$'}f" 2>/dev/null; sz=${'$'}(stat -c %s "${'$'}f" 2>/dev/null || wc -c < "${'$'}f" 2>/dev/null || echo 0); echo "__LYNX_FRAME__:${'$'}sz"; [ "${'$'}sz" -gt 16 ] && dd if="${'$'}f" bs=1048576 2>/dev/null; rm -f "${'$'}f""""
    }

    private class BoundedRawInputStream(
        private val upstream: InputStream,
        private val totalBytes: Long
    ) : InputStream() {
        private var consumed: Long = 0L

        override fun read(): Int {
            if (consumed >= totalBytes) return -1
            val b = upstream.read()
            if (b >= 0) consumed++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val remaining = totalBytes - consumed
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = upstream.read(b, off, toRead)
            if (n > 0) consumed += n
            return n
        }

        override fun skip(n: Long): Long {
            val remaining = totalBytes - consumed
            if (remaining <= 0L || n <= 0L) return 0L
            val toSkip = minOf(n, remaining)
            val skipped = upstream.skip(toSkip)
            if (skipped > 0L) consumed += skipped
            return skipped
        }

        fun drainRemaining(): Boolean {
            if (consumed >= totalBytes) return true
            val scratch = ByteArray(16384)
            while (consumed < totalBytes) {
                val r = read(scratch, 0, scratch.size)
                if (r <= 0) return false
            }
            return true
        }
    }

    private val lock = Any()
    private var proc: Process? = null
    private var writer: BufferedWriter? = null
    private var stream: BufferedInputStream? = null

    private fun ensureOpenLocked(): Boolean {
        val existing = proc
        if (existing != null && existing.isAlive && writer != null && stream != null) {
            return true
        }
        closeLocked()
        return try {
            val suBin = LynxRepository.getSuBinary()
            val p = ProcessBuilder(suBin).start()
            proc = p
            writer = BufferedWriter(OutputStreamWriter(p.outputStream))
            stream = BufferedInputStream(p.inputStream, 65536)
            true
        } catch (_: Throwable) {
            closeLocked()
            false
        }
    }

    private fun closeLocked() {
        val prevProc = proc
        proc = null
        runCatching { writer?.close() }
        runCatching { stream?.close() }
        writer = null
        stream = null
        runCatching { prevProc?.destroy() }
    }

    fun closeAsync() {
        scope.launch(Dispatchers.IO) {
            synchronized(lock) { closeLocked() }
        }
    }

    /** Captures a raw `screencap` frame over the persistent pipe (falling back to one-shot `su` if broken). */
    fun <T> captureFrame(consumer: (InputStream) -> T): T? {
        synchronized(lock) {
            val persistentResult = tryCapturePersistentLocked(consumer)
            if (persistentResult != null) return persistentResult
        }
        // Clean one-shot fallback (only runs if persistent shell died unexpectedly)
        var oneShot: Process? = null
        return try {
            val suBin = LynxRepository.getSuBinary()
            oneShot = ProcessBuilder(suBin, "-c", "exec nice -n 15 screencap").start()
            val bis = BufferedInputStream(oneShot.inputStream, 65536)
            consumer(bis)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching {
                oneShot?.let {
                    it.destroy()
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        it.waitFor(50, TimeUnit.MILLISECONDS)
                    }
                }
            }
        }
    }

    private fun <T> tryCapturePersistentLocked(consumer: (InputStream) -> T): T? {
        if (!ensureOpenLocked()) return null
        val w = writer ?: return null
        val s = stream ?: return null
        return try {
            w.write(CAPTURE_CMD)
            w.write("\n")
            w.flush()

            var frameSize = -1L
            for (attempt in 0 until 8) {
                val line = readAsciiLine(s) ?: run {
                    closeLocked()
                    return null
                }
                if (line.startsWith(SENTINEL_PREFIX)) {
                    frameSize = line.removePrefix(SENTINEL_PREFIX).trim().toLongOrNull() ?: -1L
                    break
                }
            }
            if (frameSize <= 16L) {
                closeLocked()
                return null
            }

            val bounded = BoundedRawInputStream(s, frameSize)
            try {
                val res = consumer(bounded)
                if (!bounded.drainRemaining()) {
                    closeLocked()
                }
                res
            } catch (t: Throwable) {
                closeLocked()
                if (t is java.util.concurrent.CancellationException) throw t
                null
            }
        } catch (_: Throwable) {
            closeLocked()
            null
        }
    }

    private fun readAsciiLine(input: InputStream): String? {
        val bytes = ByteArray(96)
        var len = 0
        while (true) {
            val b = input.read()
            if (b < 0) return if (len == 0) null else String(bytes, 0, len)
            if (b == '\n'.code) break
            if (b != '\r'.code && len < bytes.size) {
                bytes[len++] = b.toByte()
            }
        }
        return String(bytes, 0, len)
    }
}
