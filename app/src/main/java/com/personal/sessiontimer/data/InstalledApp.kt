package com.personal.sessiontimer.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

data class InstalledApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isFeatured: Boolean,
)

object InstalledAppsLoader {

    fun loadLaunchableApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val featuredOrder = SettingsRepository.FEATURED_APPS
            .mapIndexed { index, app -> app.packageName to index }
            .toMap()

        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        }

        val seenPackages = HashSet<String>()
        val result = ArrayList<InstalledApp>(resolveInfos.size)

        for (info in resolveInfos) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == selfPackage || !seenPackages.add(pkg)) continue

            val label = runCatching { info.loadLabel(pm).toString() }
                .getOrDefault(pkg)
                .ifBlank { pkg }
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()

            result.add(
                InstalledApp(
                    packageName = pkg,
                    label = label,
                    icon = icon,
                    isFeatured = pkg in featuredOrder,
                )
            )
        }

        return result.sortedWith(
            compareBy<InstalledApp>(
                { featuredOrder[it.packageName] ?: Int.MAX_VALUE },
                { it.label.lowercase() }
            )
        )
    }

    fun resolveAppLabel(context: Context, packageName: String): String {
        val pm = context.packageManager
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()

        return appInfo?.let {
            runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
        }?.takeIf { it.isNotBlank() }
            ?: SettingsRepository.FEATURED_APPS.firstOrNull { it.packageName == packageName }?.fallbackLabel
            ?: packageName
    }
}
