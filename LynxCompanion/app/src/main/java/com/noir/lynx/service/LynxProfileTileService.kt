package com.noir.lynx.service

import com.noir.lynx.core.locale.AppLocale

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.noir.lynx.data.LynxRepository
import com.noir.lynx.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile to cycle through Lynx Kernel profiles:
 * Balance -> Performance -> Extreme -> Powersave -> Balance
 */
@RequiresApi(Build.VERSION_CODES.N)
class LynxProfileTileService : TileService() {

    private val scopeJob = kotlinx.coroutines.SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.Main + scopeJob)

    override fun onDestroy() {
        super.onDestroy()
        scopeJob.cancel()
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        scope.launch(Dispatchers.IO) {
            val state = LynxRepository.readState()
            val nextProfile = when (state.activeProfile.lowercase()) {
                "auto" -> "balance"
                "balance", "dormant" -> "performance"
                "performance" -> "powersave"
                // Never jump silently into unrestricted 'extreme' from QS Tile without disclaimer confirmation
                "extreme" -> "balance"
                else -> "balance"
            }
            val activeGamePkg = com.topjohnwu.superuser.Shell.cmd("cat /dev/lynx_active_game 2>/dev/null")
                .exec().out.firstOrNull()?.trim().orEmpty()
            val applied = if (activeGamePkg.isNotEmpty() && com.noir.lynx.core.shell.ShellEscape.isSafePackageName(activeGamePkg)) {
                // Format expected by lynxd runner: "<pkg>|<profile>"
                val payload = com.noir.lynx.core.shell.ShellEscape.quote("$activeGamePkg|$nextProfile")
                val res = com.topjohnwu.superuser.Shell.cmd(
                    "printf '%s\\n' $payload > /dev/lynx_hud_override && chmod 644 /dev/lynx_hud_override 2>/dev/null"
                ).exec()
                res.isSuccess
            } else {
                LynxRepository.setProfile(nextProfile)
            }
            if (applied) {
                val toastIntent = android.content.Intent("com.noir.lynx.PROFILE_CHANGED").apply {
                    setPackage(packageName)
                    putExtra("profile", nextProfile)
                    putExtra("reason", AppLocale.getString(this@LynxProfileTileService, R.string.tile_profile_label))
                }
                sendBroadcast(toastIntent)
            }
            launch(Dispatchers.Main) {
                updateTileState()
            }
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        scope.launch(Dispatchers.IO) {
            val state = LynxRepository.readState()
            val profile = state.activeProfile.lowercase()
            launch(Dispatchers.Main) {
                tile.state = if (profile == "dormant") Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
                val profileName = AppLocale.getString(this@LynxProfileTileService, when (profile) {
                    "auto" -> R.string.profile_name_auto
                    "performance" -> R.string.profile_name_performance
                    "extreme" -> R.string.profile_name_extreme
                    "powersave" -> R.string.profile_name_powersave
                    else -> R.string.profile_name_balance
                })
                tile.label = AppLocale.getString(this@LynxProfileTileService, R.string.tile_profile_label_format, profileName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = AppLocale.getString(this@LynxProfileTileService, when (profile) {
                        "auto" -> R.string.tile_profile_auto
                        "performance" -> R.string.tile_profile_performance
                        "extreme" -> R.string.tile_profile_extreme
                        "powersave" -> R.string.tile_profile_powersave
                        else -> R.string.tile_profile_balance
                    })
                }
                tile.updateTile()
            }
        }
    }
}
