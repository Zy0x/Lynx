package com.noir.lynx.feature.hud.data

import android.app.ActivityManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Same-UID, package-scoped preference sync keeping the UI process and `:hud` process coherent.
 * - Live writes publish single-key patches immediately in both directions.
 * - On `:hud` startup, the UI process replies with ONE atomic snapshot (including removals)
 *   so `:hud` never holds stale or deleted keys and never clobbers UI changes.
 */
internal object HudPreferenceSync {
    private const val ACTION = "com.noir.lynx.HUD_PREFERENCE_PATCH"
    private const val REQUEST = "com.noir.lynx.HUD_PREFERENCE_SNAPSHOT_REQUEST"
    private const val SNAPSHOT = "com.noir.lynx.HUD_PREFERENCE_SNAPSHOT"
    private var connected = false
    private var receiving = false
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun isHudProcess(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            Application.getProcessName().endsWith(":hud")
        } else {
            val pid = Process.myPid()
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName?.endsWith(":hud") == true
        }
    }.getOrDefault(false)

    private fun encodeEntry(value: Any?): JSONObject? {
        val obj = JSONObject()
        when (value) {
            null -> obj.put("type", "remove")
            is Boolean -> obj.put("type", "boolean").put("value", value)
            is Int -> obj.put("type", "int").put("value", value)
            is Long -> obj.put("type", "long").put("value", value)
            is Float -> obj.put("type", "float").put("value", value.toDouble())
            is String -> obj.put("type", "string").put("value", value)
            is Set<*> -> obj.put("type", "set").put("value", JSONArray(value.toList()))
            else -> return null
        }
        return obj
    }

    private fun applyEntry(editor: SharedPreferences.Editor, key: String, entry: JSONObject) {
        when (entry.optString("type")) {
            "boolean" -> editor.putBoolean(key, entry.getBoolean("value"))
            "int" -> editor.putInt(key, entry.getInt("value"))
            "long" -> editor.putLong(key, entry.getLong("value"))
            "float" -> editor.putFloat(key, entry.getDouble("value").toFloat())
            "string" -> editor.putString(key, entry.getString("value"))
            "set" -> entry.getJSONArray("value").let { values ->
                editor.putStringSet(key, (0 until values.length()).map { values.getString(it) }.toSet())
            }
            "remove" -> editor.remove(key)
        }
    }

    @Synchronized fun connect(context: Context, preferences: SharedPreferences) {
        if (connected) return
        val app = context.applicationContext
        val inHud = isHudProcess(app)
        val publish: (String) -> Unit = publish@ { key ->
            val patch = encodeEntry(preferences.all[key]) ?: return@publish
            patch.put("key", key)
            app.sendBroadcast(
                Intent(ACTION).setPackage(app.packageName)
                    .putExtra("origin", Process.myPid())
                    .putExtra("patch", patch.toString())
            )
        }
        val publishSnapshot: () -> Unit = {
            val entries = JSONObject()
            preferences.all.forEach { (key, value) ->
                if (allowed(key)) {
                    encodeEntry(value)?.let { entries.put(key, it) }
                }
            }
            app.sendBroadcast(
                Intent(SNAPSHOT).setPackage(app.packageName)
                    .putExtra("origin", Process.myPid())
                    .putExtra("snapshot", entries.toString())
            )
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra("origin", -1) == Process.myPid()) return
                when (intent.action) {
                    REQUEST -> {
                        // Only the UI process replies authoritatively so stale :hud state never overwrites UI prefs.
                        if (!inHud) publishSnapshot()
                    }
                    SNAPSHOT -> {
                        if (!inHud) return
                        val entries = runCatching {
                            JSONObject(intent.getStringExtra("snapshot") ?: return)
                        }.getOrNull() ?: return
                        receiving = true
                        try {
                            val editor = preferences.edit()
                            val currentAllowed = preferences.all.keys.filter { allowed(it) }
                            currentAllowed.forEach { key ->
                                if (!entries.has(key)) editor.remove(key)
                            }
                            entries.keys().forEach { key ->
                                if (allowed(key)) {
                                    entries.optJSONObject(key)?.let { applyEntry(editor, key, it) }
                                }
                            }
                            editor.apply()
                        } catch (_: Exception) {
                            // Malformed local snapshots leave current preferences intact.
                        } finally {
                            receiving = false
                        }
                    }
                    ACTION -> {
                        val patch = runCatching {
                            JSONObject(intent.getStringExtra("patch") ?: return)
                        }.getOrNull() ?: return
                        val key = patch.optString("key")
                        if (!allowed(key)) return
                        receiving = true
                        try {
                            val editor = preferences.edit()
                            applyEntry(editor, key, patch)
                            editor.apply()
                        } catch (_: Exception) {
                            // Malformed local patches leave the current preferences intact.
                        } finally {
                            receiving = false
                        }
                    }
                }
            }
        }
        val filter = IntentFilter(ACTION).apply {
            addAction(REQUEST)
            addAction(SNAPSHOT)
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (!receiving && key != null && allowed(key)) publish(key)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        connected = true
        // Only :hud requests the authoritative snapshot from the UI process on startup.
        if (inHud) {
            app.sendBroadcast(
                Intent(REQUEST).setPackage(app.packageName)
                    .putExtra("origin", Process.myPid())
            )
        }
    }

    private fun allowed(key: String) = key == "pin_mini_fps" || key == "mini_metrics_v1" ||
        key.startsWith("hud_") || key.startsWith("autoskip_")
}
