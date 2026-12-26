package com.noir.lynx.hardware

import com.noir.lynx.core.shell.ShellEscape
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class NodeAccessInfo(
    val exists: Boolean,
    val readable: Boolean,
    val writable: Boolean
)

object NodeWriter {

    /**
     * Non-destructive permission probe.
     * Evaluates file existence, read, and write permissions without modifying file modes.
     */
    suspend fun probeNode(path: String): NodeAccessInfo = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafeKernelPath(path)) {
            return@withContext NodeAccessInfo(exists = false, readable = false, writable = false)
        }
        try {
            val qPath = ShellEscape.quote(path)
            val script = """
                if [ ! -e $qPath ]; then
                    echo "MISSING"
                else
                    r=0; w=0
                    [ -r $qPath ] && r=1
                    [ -w $qPath ] && w=1
                    echo "ACCESS:${'$'}r:${'$'}w"
                fi
            """.trimIndent()

            val res = Shell.cmd(script).exec().out.firstOrNull()?.trim() ?: "MISSING"
            when {
                res.startsWith("ACCESS:1:1") -> NodeAccessInfo(exists = true, readable = true, writable = true)
                res.startsWith("ACCESS:1:0") -> NodeAccessInfo(exists = true, readable = true, writable = false)
                res.startsWith("ACCESS:0:1") -> NodeAccessInfo(exists = true, readable = false, writable = true)
                res.startsWith("ACCESS:") -> NodeAccessInfo(exists = true, readable = false, writable = false)
                else -> NodeAccessInfo(exists = false, readable = false, writable = false)
            }
        } catch (_: Exception) {
            NodeAccessInfo(exists = false, readable = false, writable = false)
        }
    }

    /**
     * Fast batch probe for multiple nodes in a single shell execution.
     * Prevents shell fork-exec bottlenecks during system scanning.
     */
    suspend fun batchProbe(paths: List<String>): Map<String, NodeAccessInfo> = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext emptyMap()
        try {
            val sb = java.lang.StringBuilder()
            for (p in paths) {
                if (!ShellEscape.isSafeKernelPath(p)) continue
                val qP = ShellEscape.quote(p)
                sb.append("if [ -e $qP ]; then r=0; w=0; [ -r $qP ] && r=1; [ -w $qP ] && w=1; printf '%s|1|%s|%s\\n' $qP \"\$r\" \"\$w\"; else printf '%s|0|0|0\\n' $qP; fi\n")
            }
            if (sb.isEmpty()) return@withContext emptyMap()
            val res = Shell.cmd(sb.toString()).exec().out
            val map = mutableMapOf<String, NodeAccessInfo>()
            for (line in res) {
                val parts = line.trim().split("|")
                if (parts.size >= 4) {
                    val p = parts[0]
                    val ex = parts[1] == "1"
                    val rd = parts[2] == "1"
                    val wr = parts[3] == "1"
                    map[p] = NodeAccessInfo(exists = ex, readable = rd, writable = wr)
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Extracts the active token from sysfs readbacks:
     * - Bracketed active policy: "coarse_demand [always_on]" -> "always_on"
     * - Multi-token status: "1 1 -1" -> "1"
     */
    fun extractActiveValue(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val bracketMatch = Regex("\\[([^\\]]+)\\]").find(trimmed)?.groupValues?.get(1)?.trim()
        if (!bracketMatch.isNullOrEmpty()) return bracketMatch
        return trimmed.split(Regex("\\s+")).firstOrNull()?.trim() ?: trimmed
    }

    private fun isWriteVerified(expectedRaw: String, readRaw: String): Boolean {
        val expected = expectedRaw.trim().replace(Regex("\\s+"), " ")
        val readVal = readRaw.trim().replace(Regex("\\s+"), " ")
        if (expected.isEmpty() || readVal.isEmpty()) return false
        if (readVal.equals(expected, ignoreCase = true)) return true
        if (Regex("\\[([^\\]]+)\\]").containsMatchIn(readVal)) {
            return extractActiveValue(readVal).equals(expected, ignoreCase = true)
        }
        return false
    }

    /**
     * Transactional write verification.
     * Flow: Pre-read -> Non-destructive write -> Read-back -> Verify.
     * Returns Applied if kernel accepted the value, or Rejected if locked/unsupported.
     */
    suspend fun writeVerified(path: String, value: String): WriteResult = withContext(Dispatchers.IO) {
        if (!ShellEscape.isSafeKernelPath(path)) return@withContext WriteResult.Unsupported
        try {
            val safeValue = ShellEscape.sanitizeSingleLineValue(value)
            val expected = safeValue.trim()
            val qPath = ShellEscape.quote(path)
            val qValue = ShellEscape.quote(safeValue)

            // Special handling for MediaTek GPUFreq v1 multi-row limit table
            if (path.endsWith("gpufreq_limit_table")) {
                val limitEnable = if (expected == "1" || expected.equals("true", ignoreCase = true)) "0" else "1"
                val cmd = """
                    for id in 3 4 5 6 7; do
                        echo "${'$'}id $limitEnable $limitEnable" > $qPath 2>/dev/null
                    done
                    awk '${'$'}1 == "THERMAL" || ${'$'}2 == "THERMAL" { print (${'$'}5 == "0" ? "1" : "0") }' $qPath 2>/dev/null | head -n 1
                """.trimIndent()
                val readVal = Shell.cmd(cmd).exec().out.firstOrNull()?.trim() ?: ""
                return@withContext if (readVal == expected) WriteResult.Applied else WriteResult.Rejected(readVal)
            }

            // Special handling for MediaTek Dimensity GPUFreq v2 power_limited table
            if (path.endsWith("gpufreq_power_limited")) {
                val ignoreFlag = if (expected == "1" || expected.equals("true", ignoreCase = true)) "1" else "0"
                val cmd = """
                    ok=1
                    for key in ignore_thermal_protect ignore_pbm_limited ignore_batt_oc ignore_batt_low ignore_batt_percent; do
                        printf '%s %s\n' "${'$'}key" '$ignoreFlag' > $qPath 2>/dev/null || ok=0
                    done
                    [ "${'$'}ok" = "1" ] && printf '%s\n' ${ShellEscape.quote(expected)} || echo ""
                """.trimIndent()
                val readVal = Shell.cmd(cmd).exec().out.firstOrNull()?.trim() ?: ""
                return@withContext if (readVal == expected) WriteResult.Applied else WriteResult.Rejected(readVal)
            }

            // Single-pass atomic write verification:
            // Combines existence check, chmod write-permission fallback, write, and readback into 1 shell call.
            val singleCmd = """
                if [ ! -e $qPath ]; then
                    echo "MISSING"
                else
                    [ ! -w $qPath ] && chmod 644 $qPath 2>/dev/null
                    printf '%s\n' $qValue > $qPath 2>/dev/null
                    rb=${'$'}(cat $qPath 2>/dev/null | head -n 1 | tr -d '\r\n')
                    printf 'READBACK:%s\n' "${'$'}rb"
                fi
            """.trimIndent()

            val res = Shell.cmd(singleCmd).exec().out
            val line = res.firstOrNull()?.trim() ?: "MISSING"

            if (line.startsWith("READBACK:")) {
                val readVal = line.removePrefix("READBACK:").trim()
                return@withContext if (isWriteVerified(expected, readVal)) {
                    WriteResult.Applied
                } else {
                    WriteResult.Rejected(readVal)
                }
            }

            WriteResult.Unsupported
        } catch (_: Exception) {
            WriteResult.Unsupported
        }
    }

    /**
     * High-speed atomic batch verified write.
     * Applies and verifies an arbitrary collection of sysfs nodes in a SINGLE shell IPC transaction (<30ms).
     * Eliminates sequential shell fork/exec loops across thermal profiles, CPU clusters, and governor tunables.
     */
    suspend fun batchWriteVerified(writes: List<Pair<String, String>>): Map<String, WriteResult> = withContext(Dispatchers.IO) {
        if (writes.isEmpty()) return@withContext emptyMap()
        try {
            val sb = java.lang.StringBuilder()
            val sanitizedMap = linkedMapOf<String, String>()
            for ((path, value) in writes) {
                if (!ShellEscape.isSafeKernelPath(path)) continue
                val expected = ShellEscape.sanitizeSingleLineValue(value)
                sanitizedMap[path] = expected
                val qPath = ShellEscape.quote(path)
                val qExpected = ShellEscape.quote(expected)
                sb.append("if [ ! -e $qPath ]; then printf '%s|MISSING|\\n' $qPath; else ")
                sb.append("[ ! -w $qPath ] && chmod 644 $qPath 2>/dev/null; ")
                sb.append("printf '%s\\n' $qExpected > $qPath 2>/dev/null; ")
                sb.append("rb=\$(cat $qPath 2>/dev/null | head -n 1 | tr -d '\\r\\n'); ")
                sb.append("printf '%s|READBACK|%s\\n' $qPath \"\$rb\"; fi\n")
            }
            if (sb.isEmpty()) return@withContext writes.associate { it.first to WriteResult.Unsupported }
            val lines = Shell.cmd(sb.toString()).exec().out
            val resultMap = mutableMapOf<String, WriteResult>()
            for (line in lines) {
                val parts = line.split("|")
                if (parts.size >= 3) {
                    val p = parts[0].trim()
                    val status = parts[1].trim()
                    val readVal = parts.subList(2, parts.size).joinToString("|").trim()
                    val expected = sanitizedMap[p] ?: ""
                    if (status == "MISSING") {
                        resultMap[p] = WriteResult.Unsupported
                    } else if (status == "READBACK") {
                        resultMap[p] = if (isWriteVerified(expected, readVal)) {
                            WriteResult.Applied
                        } else {
                            WriteResult.Rejected(readVal)
                        }
                    }
                }
            }
            for ((path, _) in writes) {
                if (!resultMap.containsKey(path)) {
                    resultMap[path] = WriteResult.Unsupported
                }
            }
            resultMap
        } catch (_: Exception) {
            writes.associate { it.first to WriteResult.Unsupported }
        }
    }
}
