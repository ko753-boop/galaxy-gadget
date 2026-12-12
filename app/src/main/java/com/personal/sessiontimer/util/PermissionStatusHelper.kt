package com.personal.sessiontimer.util

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.personal.sessiontimer.service.NotificationHelper
import com.personal.sessiontimer.service.SessionMonitorService

data class NotificationPermissionState(
    val hasRuntimePermission: Boolean,
    val areNotificationsEnabled: Boolean,
    val isWarningChannelHighImportance: Boolean,
) {
    val isReady: Boolean
        get() = hasRuntimePermission && areNotificationsEnabled && isWarningChannelHighImportance
}

data class SystemSetupState(
    val isAccessibilityEnabled: Boolean = false,
    val notificationState: NotificationPermissionState = NotificationPermissionState(
        hasRuntimePermission = false,
        areNotificationsEnabled = false,
        isWarningChannelHighImportance = false,
    ),
    val isBatteryOptimizationIgnored: Boolean = false,
) {
    val isAllReady: Boolean
        get() = isAccessibilityEnabled && notificationState.isReady && isBatteryOptimizationIgnored
}

object PermissionStatusHelper {

    fun checkAll(context: Context): SystemSetupState {
        // チャンネルの重要度を正確に判定するため先に作成しておく
        NotificationHelper.ensureWarningChannel(context)
        return SystemSetupState(
            isAccessibilityEnabled = isAccessibilityServiceEnabled(context),
            notificationState = getNotificationPermissionState(context),
            isBatteryOptimizationIgnored = isIgnoringBatteryOptimizations(context),
        )
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expectedComponent = ComponentName(context, SessionMonitorService::class.java)
        val flattened = expectedComponent.flattenToString()
        val shortFlattened = expectedComponent.flattenToShortString()

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
        if (!enabledServices.isNullOrBlank()) {
            val matchedInSettings = enabledServices
                .split(':')
                .any { entry ->
                    entry.equals(flattened, ignoreCase = true) ||
                        entry.equals(shortFlattened, ignoreCase = true)
                }
            if (matchedInSettings) return true
        }

        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val runningServices = am?.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        ).orEmpty()

        return runningServices.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
            serviceInfo.packageName == context.packageName &&
                serviceInfo.name == SessionMonitorService::class.java.name
        }
    }

    fun getNotificationPermissionState(context: Context): NotificationPermissionState {
        val hasRuntimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val areEnabled = nm.areNotificationsEnabled()
        val channel = nm.getNotificationChannel(NotificationHelper.WARNING_CHANNEL_ID)
        val isHighImportance = channel != null &&
            channel.importance >= NotificationManager.IMPORTANCE_HIGH

        return NotificationPermissionState(
            hasRuntimePermission = hasRuntimePermission,
            areNotificationsEnabled = areEnabled,
            isWarningChannelHighImportance = isHighImportance,
        )
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivitySafely(context, intent)
    }

    fun openNotificationChannelSettings(context: Context) {
        NotificationHelper.ensureWarningChannel(context)
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, NotificationHelper.WARNING_CHANNEL_ID)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startActivitySafely(context, intent)) {
            openAppNotificationSettings(context)
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startActivitySafely(context, intent)) {
            openAppDetailsSettings(context)
        }
    }

    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(context: Context) {
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!startActivitySafely(context, directIntent)) {
            val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (!startActivitySafely(context, listIntent)) {
                openAppDetailsSettings(context)
            }
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivitySafely(context, intent)
    }

    private fun startActivitySafely(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
