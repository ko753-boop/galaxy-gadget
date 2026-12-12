package com.personal.sessiontimer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_EXTEND_SESSION) {
            NotificationHelper.cancelWarningNotification(context)
            SessionMonitorService.requestExtendSession()
        }
    }

    companion object {
        const val ACTION_EXTEND_SESSION = "com.personal.sessiontimer.action.EXTEND_SESSION"
    }
}
