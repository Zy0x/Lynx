package com.noir.lynx.feature.hud.autoskip

import android.os.Build
import android.os.SystemClock
import com.noir.lynx.data.LynxRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal object InputEventTouchParser {
    const val EV_KEY = 1
    const val EV_ABS = 3
    const val BTN_TOUCH = 330
    const val ABS_MT_TRACKING_ID = 57

    data class TouchState(
        var fingerDown: Boolean = false,
        var activeSlots: Int = 0,
        var sawBtnTouch: Boolean = false,
        var lastEventUptimeMs: Long = 0L,
        var lastFingerUpUptimeMs: Long = 0L
    )

    data class ParseOutcome(
        val sawLift: Boolean,
        val fingerDown: Boolean
    )

    fun eventSizeBytes(is64Bit: Boolean): Int = if (is64Bit) 24 else 16

    fun parseBatch(
        buf: ByteArray,
        length: Int,
        is64Bit: Boolean,
        state: TouchState,
        nowUptimeMs: Long = SystemClock.uptimeMillis()
    ): ParseOutcome {
        val evSize = eventSizeBytes(is64Bit)
        val fieldOffset = if (is64Bit) 16 else 8
        var pos = 0
        var sawLift = false
        while (pos + evSize <= length) {
            val type = readLeU16(buf, pos + fieldOffset)
            val code = readLeU16(buf, pos + fieldOffset + 2)
            val value = readLeI32(buf, pos + fieldOffset + 4)

            if (type == EV_KEY && code == BTN_TOUCH) {
                state.sawBtnTouch = true
                state.lastEventUptimeMs = nowUptimeMs
                if (value != 0) {
                    state.fingerDown = true
                } else {
                    if (state.fingerDown) {
                        sawLift = true
                    }
                    state.fingerDown = false
                    state.activeSlots = 0
                    state.lastFingerUpUptimeMs = nowUptimeMs
                }
            } else if (type == EV_ABS && code == ABS_MT_TRACKING_ID) {
                state.lastEventUptimeMs = nowUptimeMs
                if (value >= 0) {
                    state.activeSlots = (state.activeSlots + 1).coerceAtMost(10)
                    if (!state.sawBtnTouch) {
                        state.fingerDown = true
                    }
                } else {
                    state.activeSlots = (state.activeSlots - 1).coerceAtLeast(0)
                    if (!state.sawBtnTouch && state.activeSlots == 0) {
                        if (state.fingerDown) {
                            sawLift = true
                        }
                        state.fingerDown = false
                        state.lastFingerUpUptimeMs = nowUptimeMs
                    }
                }
            }
            pos += evSize
        }
        return ParseOutcome(sawLift = sawLift, fingerDown = state.fingerDown)
    }

    private fun readLeU16(buf: ByteArray, off: Int): Int =
        (buf[off].toInt() and 0xFF) or ((buf[off + 1].toInt() and 0xFF) shl 8)

    private fun readLeI32(buf: ByteArray, off: Int): Int =
        (buf[off].toInt() and 0xFF) or
            ((buf[off + 1].toInt() and 0xFF) shl 8) or
            ((buf[off + 2].toInt() and 0xFF) shl 16) or
            ((buf[off + 3].toInt() and 0xFF) shl 24)
}

/**
 * Zero-allocation, kernel-blocking physical touchscreen watcher (`nice -n 15 cat /dev/input/eventX`).
 * Only spawned while Auto-Pickup Touch-Yield is active; stops immediately on Pause/Disable.
 */
internal class RootTouchWatcher(private val scope: CoroutineScope) {

    companion object {
        private const val FINGER_STUCK_FAILSAFE_MS = 12_000L
        private val DISCOVERY_CMD = """
            found=""
            for sys in /sys/class/input/event*; do
                [ -e "${'$'}sys/device/name" ] || continue
                n=${'$'}(tr '[:upper:]' '[:lower:]' < "${'$'}sys/device/name" 2>/dev/null)
                case "${'$'}n" in
                    *touch*|*tpd*|*fts*|*goodix*|*synaptics*|*focaltech*|*ilitek*|*novatek*|*sec_touch*|*atmel*|*cyttsp*|*elan*|*himax*|*melfas*|*msg2xxx*|*zinitix*|*chipone*|*parade*|*wacom*|*stmicro*|*gt9xx*|*ft5x*|*hx83100*|*nt36*|*gslx680*|*ft6336*|*mxt*)
                        dev="/dev/input/${'$'}{sys##*/}"
                        [ -c "${'$'}dev" ] && { found="${'$'}dev"; break; }
                        ;;
                esac
            done
            if [ -z "${'$'}found" ]; then
                for sys in /sys/class/input/event*; do
                    [ -e "${'$'}sys/device/name" ] || continue
                    n=${'$'}(tr '[:upper:]' '[:lower:]' < "${'$'}sys/device/name" 2>/dev/null)
                    case "${'$'}n" in
                        *sensor*|*accel*|*gyro*|*mag*|*prox*|*light*|*hall*|*fingerprint*|*fp_*|*uinput*|*gpio*|*headset*|*jack*|*pwrkey*|*qpnp_pon*|*vibrator*|*haptic*) continue ;;
                    esac
                    abs=${'$'}(cat "${'$'}sys/device/capabilities/abs" 2>/dev/null | tr -d ' \n\r')
                    if [ -n "${'$'}abs" ] && [ "${'$'}abs" != "0" ]; then
                        dev="/dev/input/${'$'}{sys##*/}"
                        [ -c "${'$'}dev" ] && { found="${'$'}dev"; break; }
                    fi
                done
            fi
            [ -n "${'$'}found" ] && exec nice -n 15 cat "${'$'}found"
        """.trimIndent()
    }

    private val lock = Any()
    private var watchJob: Job? = null
    private val activeProc = AtomicReference<Process?>(null)
    private val running = AtomicBoolean(false)

    private val fingerDownFlag = AtomicBoolean(false)
    private val lastEventUptimeMs = AtomicLong(0L)
    private val lastLiftUptimeMs = AtomicLong(0L)
    private val liftGenFlow = MutableStateFlow(0L)
    val touchLiftGeneration = liftGenFlow.asStateFlow()

    fun isPhysicalFingerDown(): Boolean {
        if (!fingerDownFlag.get()) return false
        val age = SystemClock.uptimeMillis() - lastEventUptimeMs.get()
        if (age > FINGER_STUCK_FAILSAFE_MS) {
            fingerDownFlag.set(false)
            return false
        }
        return true
    }

    fun isQuietAfterTouch(quietWindowMs: Long = 220L): Boolean {
        if (isPhysicalFingerDown()) return false
        val liftedAt = lastLiftUptimeMs.get()
        if (liftedAt == 0L) return true
        return (SystemClock.uptimeMillis() - liftedAt) >= quietWindowMs
    }

    fun start() {
        synchronized(lock) {
            if (running.getAndSet(true) && watchJob?.isActive == true) return
            watchJob?.cancel()
            watchJob = scope.launch(Dispatchers.IO) { readLoop() }
        }
    }

    fun stop() {
        synchronized(lock) {
            running.set(false)
            watchJob?.cancel()
            watchJob = null
            runCatching { activeProc.getAndSet(null)?.destroy() }
            fingerDownFlag.set(false)
        }
    }

    private suspend fun readLoop() {
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        val evSize = InputEventTouchParser.eventSizeBytes(is64Bit)
        val buf = ByteArray(evSize * 32)
        val state = InputEventTouchParser.TouchState()

        while (running.get() && currentCoroutineContext().isActive) {
            var proc: Process? = null
            try {
                val suBin = LynxRepository.getSuBinary()
                proc = ProcessBuilder(suBin, "-c", DISCOVERY_CMD).start()
                activeProc.set(proc)
                val stream = BufferedInputStream(proc.inputStream, evSize * 16)
                var carry = 0
                while (running.get() && currentCoroutineContext().isActive) {
                    val read = stream.read(buf, carry, buf.size - carry)
                    if (read <= 0) break
                    val total = carry + read
                    val aligned = (total / evSize) * evSize
                    if (aligned > 0) {
                        val now = SystemClock.uptimeMillis()
                        val outcome = InputEventTouchParser.parseBatch(
                            buf = buf,
                            length = aligned,
                            is64Bit = is64Bit,
                            state = state,
                            nowUptimeMs = now
                        )
                        fingerDownFlag.set(outcome.fingerDown)
                        lastEventUptimeMs.set(state.lastEventUptimeMs)
                        if (outcome.sawLift) {
                            lastLiftUptimeMs.set(state.lastFingerUpUptimeMs)
                            liftGenFlow.value = liftGenFlow.value + 1L
                        }
                    }
                    carry = total - aligned
                    if (carry > 0 && aligned > 0) {
                        System.arraycopy(buf, aligned, buf, 0, carry)
                    }
                }
            } catch (_: Throwable) {
                // Retry calmly only if still running
            } finally {
                runCatching { proc?.destroy() }
                if (activeProc.get() === proc) activeProc.set(null)
            }
            if (running.get() && currentCoroutineContext().isActive) {
                delay(750L)
            }
        }
    }
}
