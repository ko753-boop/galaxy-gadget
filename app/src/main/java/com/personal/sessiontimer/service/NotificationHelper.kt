package com.personal.sessiontimer.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.personal.sessiontimer.MainActivity
import com.personal.sessiontimer.R
import com.personal.sessiontimer.data.SettingsRepository

object NotificationHelper {

    const val WARNING_CHANNEL_ID = "session_warning_channel"
    const val WARNING_NOTIFICATION_ID = 1001
    private const val REQUEST_CODE_OPEN_APP = 100
    private const val REQUEST_CODE_EXTEND = 101

    private val VIBRATION_PATTERN = longArrayOf(0L, 250L, 120L, 250L)

    fun ensureWarningChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(WARNING_CHANNEL_ID) != null) return

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(
            WARNING_CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_description)
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
            setSound(soundUri, audioAttributes)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(false)
        }

        nm.createNotificationChannel(channel)
    }

    fun showWarningNotification(
        context: Context,
        appLabel: String,
        elapsedMinutes: Int,
        graceSeconds: Int,
        isExtended: Boolean,
    ) {
        ensureWarningChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val extendIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_EXTEND_SESSION
        }
        val extendPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_EXTEND,
            extendIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = if (isExtended) {
            "${appLabel}の延長時間（${elapsedMinutes}分）が経過しました。${graceSeconds}秒後にホーム画面へ戻ります。"
        } else {
            "${appLabel}の視聴が${elapsedMinutes}分経過しました。${graceSeconds}秒後にホーム画面へ戻ります。"
        }

        val notification = NotificationCompat.Builder(context, WARNING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("連続利用の警告")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(VIBRATION_PATTERN)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setTimeoutAfter((graceSeconds + 2) * 1000L)
            .addAction(
                0,
                "今回だけ${SettingsRepository.EXTEND_MINUTES}分延長（一時停止）",
                extendPendingIntent
            )
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(WARNING_NOTIFICATION_ID, notification)
    }

    fun cancelWarningNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(WARNING_NOTIFICATION_ID)
    }
}
