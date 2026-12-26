package com.noir.lynx.service

import com.noir.lynx.core.locale.AppLocale

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.noir.lynx.R

/**
 * Quick Settings Tile to toggle Real-time Floating Game HUD & Telemetry.
 */
@RequiresApi(Build.VERSION_CODES.N)
class LynxHudTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, AppLocale.getString(this@LynxHudTileService, R.string.toast_overlay_permission_required), Toast.LENGTH_SHORT).show()
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    android.app.PendingIntent.getActivity(
                        this,
                        0,
                        intent,
                        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }

        val isRunning = LynxFloatingHudService.isRunning
        val targetEnabled = !isRunning
        // Persist user pin state so :hud and Main stay synchronized across restarts
        runCatching {
            getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
                .edit()
                .putBoolean("hud_user_enabled", targetEnabled)
                .apply()
        }
        val intent = Intent(this, LynxFloatingHudService::class.java).apply {
            action = if (isRunning) LynxFloatingHudService.ACTION_STOP else LynxFloatingHudService.ACTION_START
        }
        val started = runCatching {
            if (isRunning) {
                startService(intent)
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }
            }
        }.isSuccess
        if (!started && targetEnabled) {
            runCatching {
                getSharedPreferences("lynx_hud_prefs", MODE_PRIVATE)
                    .edit()
                    .putBoolean("hud_user_enabled", false)
                    .apply()
            }
            updateTileState(false)
            return
        }
        updateTileState(targetEnabled)
    }

    private fun updateTileState(overrideActive: Boolean? = null) {
        val tile = qsTile ?: return
        val active = overrideActive ?: LynxFloatingHudService.isRunning
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = AppLocale.getString(this@LynxHudTileService, R.string.tile_hud_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = AppLocale.getString(this@LynxHudTileService, if (active) R.string.tile_hud_overlay_active else R.string.tile_hud_off)
        }
        tile.updateTile()
    }
}
