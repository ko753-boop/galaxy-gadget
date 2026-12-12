package com.personal.sessiontimer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.sessiontimer.data.SettingsRepository

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            ACTION_EXTEND_SESSION -> {
                NotificationHelper.cancelWarningNotification(context)
                SessionMonitorService.requestExtendSession()
            }

            ACTION_PAUSE_MONITORING -> {
                SettingsRepository.getInstance(context).setServiceEnabled(false)
                NotificationHelper.cancelAllNotifications(context)
                SessionMonitorService.requestPauseMonitoring()
            }
        }
    }

    companion object {
        const val ACTION_EXTEND_SESSION = "com.personal.sessiontimer.action.EXTEND_SESSION"
        const val ACTION_PAUSE_MONITORING = "com.personal.sessiontimer.action.PAUSE_MONITORING"
    }
}
