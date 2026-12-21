package com.noir.lynx.data

import android.util.Log
import com.noir.lynx.LynxApp
import com.topjohnwu.superuser.Shell
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAG = "LynxKernelPackageRepository"

/** Boot image backup, kernel package flashing, and module package installation actions. */
object LynxKernelPackageRepository {
    suspend fun backupBoot(): String = withContext(Dispatchers.IO) {
        try {
            val result = Shell.cmd("'$LYNXD_PATH' flasher backup 2>&1").exec()
            result.out.joinToString("\n").ifBlank { "Proses backup selesai." }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    suspend fun listBackups(): List<BootBackupInfo> = withContext(Dispatchers.IO) {
        try {
            val result = Shell.cmd("'$LYNXD_PATH' flasher list_backups 2>/dev/null").exec()
            if (!result.isSuccess || result.out.isEmpty()) return@withContext emptyList()
            val raw = result.out.joinToString("").trim()
            val json = JSONObject(raw)
            val arr = json.optJSONArray("backups") ?: return@withContext emptyList()
            val list = mutableListOf<BootBackupInfo>()
            for (i in 0 until arr.length()) {
                val b = arr.getJSONObject(i)
                list.add(
                    BootBackupInfo(
                        name = b.optString("name", "boot.img"),
                        path = b.optString("path", ""),
                        size = b.optLong("size", 0L),
                        date = b.optString("date", ""),
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun restoreBoot(backupPath: String): String = withContext(Dispatchers.IO) {
        try {
            val result = Shell.cmd("'$LYNXD_PATH' flasher restore '$backupPath' 2>&1").exec()
            result.out.joinToString("\n").ifBlank { "Restore selesai." }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    suspend fun flashKernel(zipPath: String): String = withContext(Dispatchers.IO) {
        try {
            val result = Shell.cmd("'$LYNXD_PATH' flasher flash '$zipPath' 2>&1").exec()
            result.out.joinToString("\n").ifBlank { "Flashing selesai." }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    /**
     * Resolves an installable Lynx module ZIP from explicit path, bundled asset,
     * /data/local/tmp/Lynx.zip, or the newest Lynx*.zip in /sdcard/Download.
     */
    private fun resolveModuleZip(zipPath: String): String? {
        val candidates = mutableListOf<String>()
        if (zipPath.isNotBlank()) candidates.add(zipPath.trim())
        candidates.add("/data/local/tmp/Lynx.zip")

        for (candidate in candidates) {
            val safe = candidate.replace("'", "'\\''")
            val exists = Shell.cmd("[ -s '$safe' ] && echo 1 || echo 0").exec()
                .out.firstOrNull()?.trim() == "1"
            if (exists) return candidate
        }

        // Try extracting bundled assets/Lynx.zip if present in APK
        try {
            val cacheFile = File(LynxApp.instance.cacheDir, "Lynx.zip")
            LynxApp.instance.assets.open("Lynx.zip").use { input ->
                cacheFile.outputStream().use { output -> input.copyTo(output) }
            }
            if (cacheFile.length() > 0L) {
                val staged = "/data/local/tmp/Lynx.zip"
                val safeSrc = cacheFile.absolutePath.replace("'", "'\\''")
                Shell.cmd("cp -f '$safeSrc' '$staged' && chmod 644 '$staged'").exec()
                cacheFile.delete()
                val ok = Shell.cmd("[ -s '$staged' ] && echo 1 || echo 0").exec()
                    .out.firstOrNull()?.trim() == "1"
                if (ok) return staged
            }
        } catch (_: Exception) {
            // Optional asset not bundled in APK; continue searching storage.
        }

        // Search newest Lynx*.zip in Download folders
        val found = Shell.cmd(
            "ls -1t /sdcard/Download/Lynx*.zip /sdcard/Download/lynx*.zip /storage/emulated/0/Download/Lynx*.zip 2>/dev/null | head -n 1"
        ).exec().out.firstOrNull()?.trim().orEmpty()
        return found.takeIf { it.isNotBlank() }
    }

    suspend fun installLynxModule(zipPath: String = ""): String = withContext(Dispatchers.IO) {
        try {
            // Fast path: when no explicit ZIP is supplied, install/sync directly from bundled
            // APK module assets (MountX-style self-contained zero-reboot installation).
            if (zipPath.isBlank()) {
                val ctx = LynxRepository.appContext ?: runCatching { LynxApp.instance }.getOrNull()
                if (ctx != null && LynxModuleManager.hasBundledModule(ctx)) {
                    val directResult = LynxModuleManager.installModuleDirectly(ctx)
                    if (directResult.isSuccess) {
                        return@withContext directResult.getOrNull().orEmpty()
                    }
                    Log.w(TAG, "Direct bundled module install failed, falling back to ZIP: ${directResult.exceptionOrNull()?.message}")
                }
            }

            val targetPath = resolveModuleZip(zipPath)
                ?: return@withContext "Error: Berkas modul Lynx.zip tidak ditemukan. Salin ZIP modul ke /sdcard/Download/ atau /data/local/tmp/Lynx.zip terlebih dahulu."

            val safeZip = targetPath.replace("'", "'\\''")
            // Stage to world-readable temp path if needed so ksud/apd/magisk can always open it
            val installZip = if (targetPath.startsWith("/data/local/tmp/")) {
                Shell.cmd("chmod 644 '$safeZip' 2>/dev/null").exec()
                targetPath
            } else {
                val staged = "/data/local/tmp/Lynx_install.zip"
                val cpOk = Shell.cmd("cp -f '$safeZip' '$staged' && chmod 644 '$staged'").exec().isSuccess
                if (cpOk) staged else targetPath
            }
            val safeInstallZip = installZip.replace("'", "'\\''")

            val installScript = """
                touch /data/local/tmp/lynx_auto_install 2>/dev/null || true
                RC=127
                if [ -x /data/adb/ksu/bin/ksud ]; then
                    echo "[*] Installing via KernelSU (ksud)..."
                    /data/adb/ksu/bin/ksud module install '$safeInstallZip' 2>&1
                    RC=${'$'}?
                elif command -v ksud >/dev/null 2>&1; then
                    echo "[*] Installing via KernelSU (ksud)..."
                    ksud module install '$safeInstallZip' 2>&1
                    RC=${'$'}?
                elif [ -x /data/adb/ap/bin/apd ]; then
                    echo "[*] Installing via APatch (apd)..."
                    /data/adb/ap/bin/apd module install '$safeInstallZip' 2>&1
                    RC=${'$'}?
                elif command -v apd >/dev/null 2>&1; then
                    echo "[*] Installing via APatch (apd)..."
                    apd module install '$safeInstallZip' 2>&1
                    RC=${'$'}?
                elif [ -x /data/adb/magisk/magisk ]; then
                    echo "[*] Installing via Magisk..."
                    /data/adb/magisk/magisk --install-module '$safeInstallZip' 2>&1
                    RC=${'$'}?
                elif [ -x /sbin/magisk ]; then
                    echo "[*] Installing via Magisk..."
                    /sbin/magisk --install-module '$safeInstallZip' 2>&1
                    RC=${'$'}?
                elif command -v magisk >/dev/null 2>&1; then
                    echo "[*] Installing via Magisk..."
                    magisk --install-module '$safeInstallZip' 2>&1
                    RC=${'$'}?
                else
                    echo "ERROR: Root manager CLI (ksud/apd/magisk) not found."
                fi
                if [ "${'$'}RC" -ne 0 ]; then
                    rm -f /data/local/tmp/lynx_auto_install 2>/dev/null || true
                fi
                rm -f /data/local/tmp/Lynx_install.zip 2>/dev/null || true
                exit "${'$'}RC"
            """.trimIndent()

            val result = Shell.cmd(installScript).exec()
            LynxRepository.invalidateModuleInstalledCache()
            val output = result.out.joinToString("\n").trim()
            if (result.isSuccess) {
                output.ifBlank { "Instalasi modul berhasil! Reboot perangkat untuk mengaktifkan." }
            } else {
                val detail = output.ifBlank { "Exit code ${result.code}" }
                if (detail.startsWith("Error", ignoreCase = true)) detail else "Error: $detail"
            }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }


}
