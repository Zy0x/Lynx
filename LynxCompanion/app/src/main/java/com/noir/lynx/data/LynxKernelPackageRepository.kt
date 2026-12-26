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
    private const val STAGING_DIR = "/data/adb/lynx/staging"

    suspend fun backupBoot(): String = withContext(Dispatchers.IO) {
        try {
            val qBin = com.noir.lynx.core.shell.ShellEscape.quote(LynxRepository.getLynxdPath())
            val result = Shell.cmd("$qBin flasher backup 2>&1").exec()
            result.out.joinToString("\n").ifBlank { "Proses backup selesai." }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    suspend fun listBackups(): List<BootBackupInfo> = withContext(Dispatchers.IO) {
        try {
            val qBin = com.noir.lynx.core.shell.ShellEscape.quote(LynxRepository.getLynxdPath())
            val result = Shell.cmd("$qBin flasher list_backups 2>/dev/null").exec()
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
            val qBin = com.noir.lynx.core.shell.ShellEscape.quote(LynxRepository.getLynxdPath())
            val qPath = com.noir.lynx.core.shell.ShellEscape.quote(backupPath)
            val result = Shell.cmd("$qBin flasher restore $qPath 2>&1").exec()
            result.out.joinToString("\n").ifBlank { "Restore selesai." }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    suspend fun flashKernel(zipPath: String): String = withContext(Dispatchers.IO) {
        try {
            val qBin = com.noir.lynx.core.shell.ShellEscape.quote(LynxRepository.getLynxdPath())
            val qPath = com.noir.lynx.core.shell.ShellEscape.quote(zipPath)
            val result = Shell.cmd("$qBin flasher flash $qPath 2>&1").exec()
            result.out.joinToString("\n").ifBlank { "Flashing selesai." }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    /**
     * Resolves an installable Lynx module ZIP from explicit path, root-only staging dir,
     * bundled asset, or the newest Lynx*.zip in /sdcard/Download (rejecting symlinks).
     */
    private fun resolveModuleZip(zipPath: String): String? {
        val candidates = mutableListOf<String>()
        if (zipPath.isNotBlank()) candidates.add(zipPath.trim())
        candidates.add("$STAGING_DIR/Lynx.zip")

        for (candidate in candidates) {
            val qCand = com.noir.lynx.core.shell.ShellEscape.quote(candidate)
            val exists = Shell.cmd("[ -f $qCand ] && [ ! -L $qCand ] && [ -s $qCand ] && echo 1 || echo 0").exec()
                .out.firstOrNull()?.trim() == "1"
            if (exists) return candidate
        }

        // Try extracting bundled assets/Lynx.zip if present in APK into root-only staging dir
        try {
            val cacheFile = File(LynxApp.instance.cacheDir, "Lynx.zip")
            LynxApp.instance.assets.open("Lynx.zip").use { input ->
                cacheFile.outputStream().use { output -> input.copyTo(output) }
            }
            if (cacheFile.length() > 0L) {
                val staged = "$STAGING_DIR/Lynx.zip"
                val qSrc = com.noir.lynx.core.shell.ShellEscape.quote(cacheFile.absolutePath)
                val qStageDir = com.noir.lynx.core.shell.ShellEscape.quote(STAGING_DIR)
                val qStaged = com.noir.lynx.core.shell.ShellEscape.quote(staged)
                Shell.cmd("mkdir -p $qStageDir && chmod 700 $qStageDir && cp -f $qSrc $qStaged && chown 0:0 $qStaged && chmod 600 $qStaged").exec()
                cacheFile.delete()
                val ok = Shell.cmd("[ -f $qStaged ] && [ ! -L $qStaged ] && [ -s $qStaged ] && echo 1 || echo 0").exec()
                    .out.firstOrNull()?.trim() == "1"
                if (ok) return staged
            }
        } catch (_: Exception) {
            // Optional asset not bundled in APK; continue searching storage.
        }

        // Search newest non-symlink Lynx*.zip in Download folders
        val found = Shell.cmd(
            "ls -1t /sdcard/Download/Lynx*.zip /sdcard/Download/lynx*.zip /storage/emulated/0/Download/Lynx*.zip 2>/dev/null | head -n 1"
        ).exec().out.firstOrNull()?.trim().orEmpty()
        if (found.isNotBlank()) {
            val qFound = com.noir.lynx.core.shell.ShellEscape.quote(found)
            val isRegular = Shell.cmd("[ -f $qFound ] && [ ! -L $qFound ] && [ -s $qFound ] && echo 1 || echo 0").exec()
                .out.firstOrNull()?.trim() == "1"
            if (isRegular) return found
        }
        return null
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
                ?: return@withContext "Error: Berkas modul Lynx.zip tidak ditemukan. Salin ZIP modul ke /sdcard/Download/ terlebih dahulu."

            if (targetPath.contains("..") || targetPath.contains('\u0000')) {
                return@withContext "Error: Path ZIP modul tidak valid."
            }

            val qZip = com.noir.lynx.core.shell.ShellEscape.quote(targetPath)
            val stagedZip = "$STAGING_DIR/Lynx_install.zip"
            val qStageDir = com.noir.lynx.core.shell.ShellEscape.quote(STAGING_DIR)
            val qStagedZip = com.noir.lynx.core.shell.ShellEscape.quote(stagedZip)

            // Reject symlinks and copy into root-owned 0700 staging directory (mode 0600) so untrusted apps cannot tamper mid-install
            val stageOk = Shell.cmd(
                "[ -f $qZip ] && [ ! -L $qZip ] && [ -s $qZip ] && " +
                    "mkdir -p $qStageDir && chown 0:0 $qStageDir && chmod 700 $qStageDir && " +
                    "cp -f $qZip $qStagedZip && chown 0:0 $qStagedZip && chmod 600 $qStagedZip && " +
                    "sha256sum $qZip $qStagedZip 2>/dev/null | awk '{print \$1}' | sort -u | wc -l | grep -q '^1$'"
            ).exec().isSuccess
            if (!stageOk) {
                Shell.cmd("rm -f $qStagedZip 2>/dev/null || true").exec()
                return@withContext "Error: Gagal memverifikasi dan menyalin berkas ZIP ke direktori staging aman."
            }

            val installScript = """
                mkdir -p /data/adb/lynx 2>/dev/null && chmod 700 /data/adb/lynx 2>/dev/null || true
                touch /data/adb/lynx/auto_install 2>/dev/null && chmod 600 /data/adb/lynx/auto_install 2>/dev/null || true
                RC=127
                if [ -x /data/adb/ksu/bin/ksud ]; then
                    echo "[*] Installing via KernelSU (ksud)..."
                    /data/adb/ksu/bin/ksud module install $qStagedZip 2>&1
                    RC=${'$'}?
                elif command -v ksud >/dev/null 2>&1; then
                    echo "[*] Installing via KernelSU (ksud)..."
                    ksud module install $qStagedZip 2>&1
                    RC=${'$'}?
                elif [ -x /data/adb/ap/bin/apd ]; then
                    echo "[*] Installing via APatch (apd)..."
                    /data/adb/ap/bin/apd module install $qStagedZip 2>&1
                    RC=${'$'}?
                elif command -v apd >/dev/null 2>&1; then
                    echo "[*] Installing via APatch (apd)..."
                    apd module install $qStagedZip 2>&1
                    RC=${'$'}?
                elif [ -x /data/adb/magisk/magisk ]; then
                    echo "[*] Installing via Magisk..."
                    /data/adb/magisk/magisk --install-module $qStagedZip 2>&1
                    RC=${'$'}?
                elif [ -x /sbin/magisk ]; then
                    echo "[*] Installing via Magisk..."
                    /sbin/magisk --install-module $qStagedZip 2>&1
                    RC=${'$'}?
                elif command -v magisk >/dev/null 2>&1; then
                    echo "[*] Installing via Magisk..."
                    magisk --install-module $qStagedZip 2>&1
                    RC=${'$'}?
                else
                    echo "ERROR: Root manager CLI (ksud/apd/magisk) not found."
                fi
                rm -f /data/adb/lynx/auto_install $qStagedZip 2>/dev/null || true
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
