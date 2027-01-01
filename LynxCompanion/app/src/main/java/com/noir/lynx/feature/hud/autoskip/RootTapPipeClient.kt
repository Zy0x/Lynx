package com.noir.lynx.feature.hud.autoskip

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Dedicated synchronous root shell pipe for synthetic touch injection.
 * Isolates tap execution from shared `libsu` queues and guarantees zero-backlog delivery.
 */
internal class RootTapPipeClient(private val scope: CoroutineScope) {
    companion object {
        private const val TAP_SENTINEL = "__LYNX_TAP_OK__"
    }

    private val tapLock = Any()
    private var tapProc: Process? = null
    private var tapWriter: BufferedWriter? = null
    private var tapReader: BufferedReader? = null

    @Volatile
    var tapInFlight: Boolean = false
        private set

    @Volatile
    var lastTapStartedMs: Long = 0L
        private set

    @Volatile
    var lastTapEndedMs: Long = 0L
        private set

    private fun ensureTapPipe(): Boolean {
        synchronized(tapLock) {
            val existing = tapProc
            if (existing != null && existing.isAlive && tapWriter != null && tapReader != null) {
                return true
            }
            closeLocked()
            return try {
                val suBin = com.noir.lynx.data.LynxRepository.getSuBinary()
                val proc = ProcessBuilder(suBin).redirectErrorStream(true).start()
                tapProc = proc
                tapWriter = BufferedWriter(OutputStreamWriter(proc.outputStream))
                tapReader = BufferedReader(InputStreamReader(proc.inputStream))
                true
            } catch (_: Throwable) {
                closeLocked()
                false
            }
        }
    }

    private fun closeLocked() {
        runCatching { tapWriter?.close() }
        runCatching { tapReader?.close() }
        runCatching { tapProc?.destroy() }
        tapWriter = null
        tapReader = null
        tapProc = null
    }

    fun closeAsync() {
        scope.launch(Dispatchers.IO) {
            synchronized(tapLock) { closeLocked() }
        }
    }

    fun executeSingleTapSync(tapBin: String, x: Int, y: Int): Long =
        executeCommandSync("$tapBin $x $y")

    /** Executes an exact hold (`swipe x y x y durMs`) when [holdMs] >= 100ms, else a fast tap. */
    fun executeTapOrHoldSync(apiLevel: Int, x: Int, y: Int, holdMs: Long): Long {
        val safeHold = holdMs.coerceIn(0L, 15_000L)
        val cmd = if (safeHold >= 100L) {
            if (apiLevel >= 29) "cmd input swipe $x $y $x $y $safeHold"
            else "input swipe $x $y $x $y $safeHold"
        } else {
            if (apiLevel >= 29) "cmd input tap $x $y"
            else "input tap $x $y"
        }
        return executeCommandSync(cmd)
    }

    fun executeCommandSync(command: String): Long {
        val start = SystemClock.uptimeMillis()
        lastTapStartedMs = start
        tapInFlight = true
        try {
            if (!ensureTapPipe()) return 0L
            synchronized(tapLock) {
                val writer = tapWriter ?: return 0L
                val reader = tapReader ?: return 0L
                writer.write("$command >/dev/null 2>&1; echo $TAP_SENTINEL\n")
                writer.flush()
                while (true) {
                    val line = reader.readLine() ?: run {
                        closeLocked()
                        return 0L
                    }
                    if (line.contains(TAP_SENTINEL)) break
                }
            }
        } catch (_: Throwable) {
            synchronized(tapLock) { closeLocked() }
        } finally {
            tapInFlight = false
            lastTapEndedMs = SystemClock.uptimeMillis()
        }
        return (lastTapEndedMs - start).coerceAtLeast(0L)
    }
}
