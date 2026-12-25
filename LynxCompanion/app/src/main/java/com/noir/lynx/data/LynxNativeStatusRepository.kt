package com.noir.lynx.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.noir.lynx.LynxApp
import com.noir.lynx.hardware.NodeWriter
import com.noir.lynx.hardware.WriteResult
import com.noir.lynx.hardware.gpu.GpuBackendManager
import com.noir.lynx.service.LynxAppAutomationService
import com.topjohnwu.superuser.Shell
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

private const val NATIVE_STATUS_TAG = "LynxRepository"

internal object LynxNativeStatusRepository {
    suspend fun readNativeStatus(): NativeEngineStatus? = withContext(Dispatchers.IO) {
        try {
            // Zero-fork fast-path: read daemon RAM snapshot directly when fresh (<= 15s)
            val snapRes = Shell.cmd("cat /dev/lynxd_status.json 2>/dev/null || cat /data/local/tmp/lynxd_status.json 2>/dev/null").exec()
            if (snapRes.isSuccess && snapRes.out.isNotEmpty()) {
                val rawSnap = snapRes.out.joinToString("\n").trim()
                if (rawSnap.startsWith("{")) {
                    val tsSec = runCatching { JSONObject(rawSnap).optLong("timestamp", 0L) }.getOrDefault(0L)
                    val nowSec = System.currentTimeMillis() / 1000L
                    if (tsSec <= 0L || abs(nowSec - tsSec) <= 15L) {
                        val parsed = parseNativeStatusJson(rawSnap)
                        if (parsed != null) return@withContext parsed
                    }
                }
            }

            val moduleInstalled = LynxRepository.isModuleInstalled()
            val lynxdPath = LynxRepository.getLynxdPath()
            if (moduleInstalled) {
                val cmd = "[ -x '$lynxdPath' ] && '$lynxdPath' status --json 2>/dev/null"
                val res = Shell.cmd(cmd).exec()
                if (res.isSuccess && res.out.isNotEmpty()) {
                    val raw = res.out.joinToString("\n").trim()
                    if (raw.startsWith("{")) {
                        return@withContext parseNativeStatusJson(raw)
                    }
                }
            }

            // Standalone fallback: detect active lynxd daemon even when module folder is absent
            val probeRes = Shell.cmd(
                "if [ -x '$lynxdPath' ]; then '$lynxdPath' status --json 2>/dev/null; fi; " +
                    "echo \"__MODE__:\$(getprop lynx.mode 2>/dev/null)\"; " +
                    "echo \"__PID__:\$(pidof lynxd 2>/dev/null || pgrep -f 'lynxd' 2>/dev/null | head -n1)\""
            ).exec()
            if (probeRes.out.isNotEmpty()) {
                val lines = probeRes.out
                val jsonLine = lines.firstOrNull { it.trimStart().startsWith("{") }?.trim()
                if (jsonLine != null) {
                    val parsed = parseNativeStatusJson(jsonLine)
                    if (parsed != null) return@withContext parsed
                }
                val modeLine = lines.firstOrNull { it.startsWith("__MODE__:") }
                    ?.removePrefix("__MODE__:")
                    ?.trim()
                    .orEmpty()
                val pidLine = lines.lastOrNull { it.startsWith("__PID__:") }
                    ?.removePrefix("__PID__:")
                    ?.trim()
                    .orEmpty()
                val firstPid = pidLine.split(Regex("\\s+")).firstOrNull { it.toIntOrNull() != null }?.toIntOrNull() ?: 0
                if (firstPid > 0) {
                    return@withContext NativeEngineStatus(
                        isNativeActive = true,
                        daemonRunning = true,
                        daemonPid = firstPid,
                        activeProfile = modeLine.ifBlank { "balance" },
                        statusText = if (moduleInstalled) "running" else "standalone",
                        isDirty = false,
                        timestamp = System.currentTimeMillis() / 1000L,
                        modifier = if (moduleInstalled) "None" else "Standalone",
                        modifierDesc = if (moduleInstalled) "Full Base Profile" else "Standalone Daemon",
                        foregroundApp = "",
                        tempC = 0f,
                        batteryPct = 0,
                        cpuHealth = true,
                        gpuHealth = true,
                        batteryHealth = true,
                        memoryHealth = true
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(NATIVE_STATUS_TAG, "readNativeStatus error: ${e.message}")
        }
        null
    }

    private fun parseNativeStatusJson(raw: String): NativeEngineStatus? = runCatching {
        val root = JSONObject(raw)
        val daemon = root.optJSONObject("daemon")
        val profile = root.optJSONObject("profile")
        val runtime = root.optJSONObject("runtime")
        val health = root.optJSONObject("health")
        NativeEngineStatus(
            isNativeActive = true,
            daemonRunning = daemon?.optBoolean("running", false) ?: false,
            daemonPid = daemon?.optInt("pid", 0) ?: 0,
            activeProfile = profile?.optString("active", "dormant") ?: "dormant",
            statusText = profile?.optString("status", "applied") ?: "applied",
            isDirty = profile?.optBoolean("dirty", false) ?: false,
            timestamp = profile?.optLong("timestamp", 0L) ?: 0L,
            modifier = runtime?.optString("modifier", "None") ?: "None",
            modifierDesc = runtime?.optString("modifier_desc", "Full Base Profile") ?: "Full Base Profile",
            foregroundApp = runtime?.optString("foreground_app", "") ?: "",
            tempC = runtime?.optDouble("temp_c", 0.0)?.toFloat() ?: 0f,
            batteryPct = runtime?.optInt("battery_pct", 0) ?: 0,
            cpuHealth = health?.optBoolean("cpu", true) ?: true,
            gpuHealth = health?.optBoolean("gpu", true) ?: true,
            batteryHealth = health?.optBoolean("battery", true) ?: true,
            memoryHealth = health?.optBoolean("memory", true) ?: true,
        )
    }.getOrNull()

    // Authoritative registry of user-locked cluster policies: policyId -> Pair(minFreq, maxFreq)
}
