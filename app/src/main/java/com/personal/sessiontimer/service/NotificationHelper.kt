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
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.personal.sessiontimer.MainActivity
import com.personal.sessiontimer.R
import com.personal.sessiontimer.data.SettingsRepository

object NotificationHelper {

    // チャンネルA: 常駐ステータス・タイマー・停止中表示用（IMPORTANCE_MIN: 音なし・バイブなし・時計横アイコンなし）
    private const val LEGACY_STATUS_CHANNEL_ID = "session_status_channel"
    const val STATUS_CHANNEL_ID = "session_status_silent_channel"
    const val STATUS_NOTIFICATION_ID = 1002
    const val DISABLED_NOTIFICATION_ID = 1003

    // チャンネルB: 制限時間到達時の警告アラート用（音あり・バイブあり・ヘッドアップ通知あり）
    const val WARNING_CHANNEL_ID = "session_warning_channel"
    const val WARNING_NOTIFICATION_ID = 1001

    private const val REQUEST_CODE_OPEN_APP = 100
    private const val REQUEST_CODE_EXTEND = 101
    private const val REQUEST_CODE_PAUSE = 102
    private const val REQUEST_CODE_OPEN_ACCESSIBILITY = 103

    private val VIBRATION_PATTERN = longArrayOf(0L, 250L, 120L, 250L)

    fun ensureChannels(context: Context) {
        ensureStatusChannel(context)
        ensureWarningChannel(context)
    }

    fun ensureStatusChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // 旧IMPORTANCE_LOWチャンネルが残っていれば削除し、IMPORTANCE_MINチャンネルへ統一
        if (nm.getNotificationChannel(LEGACY_STATUS_CHANNEL_ID) != null) {
            nm.deleteNotificationChannel(LEGACY_STATUS_CHANNEL_ID)
        }
        if (nm.getNotificationChannel(STATUS_CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            STATUS_CHANNEL_ID,
            context.getString(R.string.notification_status_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = context.getString(R.string.notification_status_channel_description)
            enableVibration(false)
            enableLights(false)
            setSound(null, null)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(false)
        }

        nm.createNotificationChannel(channel)
    }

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

    fun showStandbyNotification(context: Context) {
        ensureStatusChannel(context)
        cancelDisabledNotification(context)
        if (!hasPostNotificationPermission(context)) return

        val notification = NotificationCompat.Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("Session Timer 監視待機中")
            .setContentText("対象アプリを開くと計測開始")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Session Timer 監視待機中（対象アプリを開くと計測開始）")
            )
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(createOpenAppPendingIntent(context))
            .addAction(
                0,
                "監視を一時停止（OFF）",
                createPausePendingIntent(context)
            )
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(STATUS_NOTIFICATION_ID, notification)
    }

    fun showMonitoringNotification(
        context: Context,
        appLabel: String,
        remainingSeconds: Long,
        elapsedSeconds: Long,
        isExtended: Boolean,
    ) {
        ensureStatusChannel(context)
        cancelDisabledNotification(context)
        if (!hasPostNotificationPermission(context)) return

        val stateLabel = if (isExtended) "延長視聴中" else "視聴中"
        val title = "${appLabel} ${stateLabel}：残り ${formatMmSs(remainingSeconds)}（経過 ${formatMmSs(elapsedSeconds)}）"
        val text = "タップして設定を開く"

        val notification = NotificationCompat.Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(createOpenAppPendingIntent(context))
            .addAction(
                0,
                "監視を一時停止（OFF）",
                createPausePendingIntent(context)
            )
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(STATUS_NOTIFICATION_ID, notification)
    }

    fun showDisabledNotification(context: Context) {
        ensureStatusChannel(context)
        cancelActiveNotifications(context)
        if (!hasPostNotificationPermission(context)) return

        val title = "Session Timer 停止中（戻し忘れ注意）"
        val text = "タップしてユーザー補助をオンに戻してください"

        val notification = NotificationCompat.Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(createOpenAccessibilitySettingsPendingIntent(context))
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(DISABLED_NOTIFICATION_ID, notification)
    }

    fun showWarningNotification(
        context: Context,
        appLabel: String,
        elapsedMinutes: Int,
        remainingGraceSeconds: Int,
        isExtended: Boolean,
        alertUser: Boolean = true,
    ) {
        ensureWarningChannel(context)
        if (!hasPostNotificationPermission(context)) return

        val safeRemaining = remainingGraceSeconds.coerceAtLeast(0)
        val shortMessage = "あと${safeRemaining}秒でホーム画面へ戻ります"
        val detailMessage = if (isExtended) {
            "${appLabel}の延長時間（${elapsedMinutes}分）が経過しました。あと${safeRemaining}秒でホーム画面へ戻ります。"
        } else {
            "${appLabel}の視聴が${elapsedMinutes}分経過しました。あと${safeRemaining}秒でホーム画面へ戻ります。"
        }

        val builder = NotificationCompat.Builder(context, WARNING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle("連続利用の警告（${appLabel}）")
            .setContentText(shortMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detailMessage))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createOpenAppPendingIntent(context))
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(!alertUser)
            .setShowWhen(false)
            .setTimeoutAfter((safeRemaining + 2) * 1000L)
            .addAction(
                0,
                "今回だけ${SettingsRepository.EXTEND_MINUTES}分延長（一時停止）",
                createExtendPendingIntent(context)
            )

        if (alertUser) {
            builder
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setVibrate(VIBRATION_PATTERN)
        } else {
            builder.setSilent(true)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(WARNING_NOTIFICATION_ID, builder.build())
    }

    fun cancelStatusNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(STATUS_NOTIFICATION_ID)
    }

    fun cancelWarningNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(WARNING_NOTIFICATION_ID)
    }

    fun cancelDisabledNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(DISABLED_NOTIFICATION_ID)
    }

    fun cancelActiveNotifications(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(STATUS_NOTIFICATION_ID)
        nm.cancel(WARNING_NOTIFICATION_ID)
    }

    fun cancelAllNotifications(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(STATUS_NOTIFICATION_ID)
        nm.cancel(WARNING_NOTIFICATION_ID)
        nm.cancel(DISABLED_NOTIFICATION_ID)
    }

    private fun hasPostNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun createOpenAppPendingIntent(context: Context): PendingIntent {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createOpenAccessibilitySettingsPendingIntent(context: Context): PendingIntent {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_ACCESSIBILITY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createExtendPendingIntent(context: Context): PendingIntent {
        val extendIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            setPackage(context.packageName)
            action = NotificationActionReceiver.ACTION_EXTEND_SESSION
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_EXTEND,
            extendIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createPausePendingIntent(context: Context): PendingIntent {
        val pauseIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            setPackage(context.packageName)
            action = NotificationActionReceiver.ACTION_PAUSE_MONITORING
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_PAUSE,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun formatMmSs(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val minutes = safe / 60L
        val seconds = safe % 60L
        return "%02d:%02d".format(minutes, seconds)
    }
}
