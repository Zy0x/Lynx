package com.noir.lynx.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.noir.lynx.data.LynxRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LynxPowerReceiver — Automatically re-asserts fast charging & thermal bypass
 * when charger cable is plugged into the device, with zero-touch APSD recovery.
 */
open class LynxPowerReceiver : BroadcastReceiver() {
    protected open val allowCustomActions: Boolean = false
    companion object {
        const val ACTION_CHARGING_RECONNECT = "com.noir.lynx.CHARGING_RECONNECT"
        const val ACTION_APPLY_CHARGING = "com.noir.lynx.APPLY_CHARGING"
        @Volatile
        private var lastConnectedTime = 0L
        @Volatile
        private var lastDisconnectedTime = 0L
        private const val DEBOUNCE_MS = 3000L
        private const val ASYNC_TIMEOUT_MS = 4000L
        private const val HARD_DEADLINE_MS = 4500L
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return
        if (!allowCustomActions && (action == ACTION_CHARGING_RECONNECT || action == ACTION_APPLY_CHARGING)) {
            Log.w("LynxPowerReceiver", "Ignored custom action $action on exported receiver")
            return
        }
        val now = System.currentTimeMillis()

        if (action == Intent.ACTION_POWER_CONNECTED || action == ACTION_CHARGING_RECONNECT || action == ACTION_APPLY_CHARGING) {
            if (now - lastConnectedTime < DEBOUNCE_MS) {
                Log.d("LynxPowerReceiver", "Ignoring duplicate power action $action (debounced)")
                return
            }
            lastConnectedTime = now
            Log.i("LynxPowerReceiver", "Power event triggered ($action)! Verifying charging bypass & handshake state...")
            val pendingResult = goAsync()
            val finished = AtomicBoolean(false)
            var workJob: Job? = null
            val finishOnce = Runnable {
                workJob?.cancel()
                if (finished.compareAndSet(false, true)) {
                    runCatching { pendingResult.finish() }
                }
            }
            val mainHandler = Handler(Looper.getMainLooper())
            mainHandler.postDelayed(finishOnce, HARD_DEADLINE_MS)
            workJob = CoroutineScope(Dispatchers.IO).launch {
                try {
                    withTimeoutOrNull(ASYNC_TIMEOUT_MS) {
                        val daemonAlive = com.topjohnwu.superuser.Shell.cmd("pgrep -f '[l]ynxd daemon run' >/dev/null 2>&1 && echo 1 || echo 0")
                            .exec().out.firstOrNull()?.trim() == "1"
                        if (daemonAlive) {
                            Log.i("LynxPowerReceiver", "Native lynxd daemon already running; letting daemon handle $action without race.")
                        } else {
                            val state = LynxRepository.readState().charging
                            if (state.extremeChargingEnabled || state.bypassEnabled || state.chargingMode == "hyper") {
                                Log.i("LynxPowerReceiver", "Re-asserting hardware charging mode (extreme=${state.extremeChargingEnabled}, bypass=${state.bypassEnabled})...")
                                LynxRepository.applySavedChargingConfig()
                            }
                        }
                    } ?: Log.w("LynxPowerReceiver", "Power action $action timed out before ANR deadline.")
                } catch (e: Exception) {
                    Log.e("LynxPowerReceiver", "Error in power connected receiver: ${e.message}")
                } finally {
                    mainHandler.removeCallbacks(finishOnce)
                    finishOnce.run()
                }
            }
        } else if (action == Intent.ACTION_POWER_DISCONNECTED) {
            if (now - lastDisconnectedTime < DEBOUNCE_MS) {
                Log.d("LynxPowerReceiver", "Ignoring duplicate ACTION_POWER_DISCONNECTED (debounced)")
                return
            }
            lastDisconnectedTime = now
            Log.i("LynxPowerReceiver", "Charger cable unplugged! Reverting fast charging & restoring thermal baseline...")
            val pendingResult = goAsync()
            val finished = AtomicBoolean(false)
            var workJob: Job? = null
            val finishOnce = Runnable {
                workJob?.cancel()
                if (finished.compareAndSet(false, true)) {
                    runCatching { pendingResult.finish() }
                }
            }
            val mainHandler = Handler(Looper.getMainLooper())
            mainHandler.postDelayed(finishOnce, HARD_DEADLINE_MS)
            workJob = CoroutineScope(Dispatchers.IO).launch {
                try {
                    withTimeoutOrNull(ASYNC_TIMEOUT_MS) {
                        val daemonAlive = com.topjohnwu.superuser.Shell.cmd("pgrep -f '[l]ynxd daemon run' >/dev/null 2>&1 && echo 1 || echo 0")
                            .exec().out.firstOrNull()?.trim() == "1"
                        if (daemonAlive) {
                            Log.i("LynxPowerReceiver", "Native lynxd daemon already running; skipping duplicate disconnect cleanup.")
                        } else {
                            LynxRepository.handlePowerDisconnected()
                        }
                    } ?: Log.w("LynxPowerReceiver", "ACTION_POWER_DISCONNECTED timed out before ANR deadline.")
                } catch (e: Exception) {
                    Log.e("LynxPowerReceiver", "Error in power disconnected receiver: ${e.message}")
                } finally {
                    mainHandler.removeCallbacks(finishOnce)
                    finishOnce.run()
                }
            }
        }
    }
}
