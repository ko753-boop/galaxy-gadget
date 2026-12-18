package com.personal.sessiontimer.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.personal.sessiontimer.R
import com.personal.sessiontimer.util.PermissionStatusHelper

class SessionTimerTileService : TileService() {

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTileState()
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        if (SessionMonitorService.requestDisableSelf(applicationContext)) {
            updateTileUi(isActive = false)
            return
        }

        if (isLocked) {
            unlockAndRun {
                openAccessibilitySettings()
            }
        } else {
            openAccessibilitySettings()
        }
    }

    private fun refreshTileState() {
        val isActive = when {
            SessionMonitorService.isServiceRunning() -> true
            SessionMonitorService.isSelfDisabling() -> false
            else -> PermissionStatusHelper.isAccessibilityServiceEnabled(this)
        }
        updateTileUi(isActive = isActive)
    }

    private fun updateTileUi(isActive: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.qs_tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_timer)
        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = getString(
            if (isActive) {
                R.string.qs_tile_subtitle_active
            } else {
                R.string.qs_tile_subtitle_inactive
            }
        )
        tile.updateTile()
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                REQUEST_CODE_OPEN_ACCESSIBILITY,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        private const val REQUEST_CODE_OPEN_ACCESSIBILITY = 201

        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, SessionTimerTileService::class.java)
                )
            }
        }
    }
}
