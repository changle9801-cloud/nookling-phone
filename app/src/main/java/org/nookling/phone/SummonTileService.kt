package org.nookling.phone

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Android Quick Settings Tile ("呼唤小窝"):
 * Lets the owner summon her back onto the screen (or tuck her away) with a single tap from the notification shade
 * from ANY app, even if she was permanently hidden earlier!
 */
class SummonTileService : TileService() {

    companion object {
        fun requestRefresh(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, SummonTileService::class.java))
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(this, 70, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }

        PetService.send(this, PetService.ACTION_TILE_TOGGLE)
        // Optimistically flip tile state right away; PetService will also requestListeningState once applied.
        val tile = qsTile ?: return
        val willShow = !PetService.isVisibleOnScreen
        tile.state = if (willShow) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = if (willShow) "出来陪你" else "先藏边上"
        }
        tile.updateTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val prefs = Prefs(this)
        val visible = PetService.isVisibleOnScreen
        tile.label = "呼唤${prefs.herName}"
        tile.state = if (visible) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when {
                visible -> "正在屏幕上"
                prefs.appearanceMode == Prefs.MODE_HIDDEN -> "在屋里 · 点此喊出"
                PetService.running -> "半隐藏 · 点此探头"
                else -> "点此开启陪伴"
            }
        }
        tile.updateTile()
    }
}
