package com.noir.lynx.sync

import android.os.Build
import android.os.FileObserver
import java.io.File

/**
 * StateFileObserver: Watches /data/adb/modules/Lynx/ for config.json changes
 * via Linux inotify (CLOSE_WRITE | MOVED_TO events).
 *
 * Uses the File(File, Int) constructor on API 29+ and falls back to the
 * legacy FileObserver(String, Int) constructor on API 26-28 to avoid
 * NoSuchMethodError crashes on Android 8/9 devices.
 */
class StateFileObserver(
    private val configPath: String = "/data/adb/modules/Lynx/config.json",
    private val onStateChanged: () -> Unit
) {
    private val targetFile = File(configPath)
    private val watchDir = targetFile.parentFile ?: File("/data/adb/modules/Lynx")
    private val targetFileName = targetFile.name

    @Suppress("DEPRECATION")
    private val delegate: FileObserver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        object : FileObserver(watchDir, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null && path == targetFileName) {
                    onStateChanged()
                }
            }
        }
    } else {
        object : FileObserver(watchDir.absolutePath, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null && path == targetFileName) {
                    onStateChanged()
                }
            }
        }
    }

    fun startWatching() = delegate.startWatching()
    fun stopWatching() = delegate.stopWatching()
}
