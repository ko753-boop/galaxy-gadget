package com.personal.sessiontimer.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FeaturedApp(
    val packageName: String,
    val fallbackLabel: String,
)

data class TimerSettings(
    val isServiceEnabled: Boolean = true,
    val limitMinutes: Int = SettingsRepository.DEFAULT_LIMIT_MINUTES,
    val graceSeconds: Int = SettingsRepository.DEFAULT_GRACE_SECONDS,
    val monitoredPackages: Set<String> = SettingsRepository.DEFAULT_MONITORED_PACKAGES,
)

class SettingsRepository private constructor(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<TimerSettings> = _settings.asStateFlow()

    val current: TimerSettings
        get() = _settings.value

    private fun loadSettings(): TimerSettings {
        val isFirstLaunch = !prefs.contains(KEY_INITIALIZED)
        val monitored = if (isFirstLaunch) {
            prefs.edit()
                .putBoolean(KEY_INITIALIZED, true)
                .putStringSet(KEY_MONITORED_PACKAGES, DEFAULT_MONITORED_PACKAGES)
                .apply()
            DEFAULT_MONITORED_PACKAGES
        } else {
            prefs.getStringSet(KEY_MONITORED_PACKAGES, emptySet())?.toSet().orEmpty()
        }

        return TimerSettings(
            isServiceEnabled = prefs.getBoolean(KEY_SERVICE_ENABLED, true),
            limitMinutes = prefs.getInt(KEY_LIMIT_MINUTES, DEFAULT_LIMIT_MINUTES)
                .coerceIn(MIN_LIMIT_MINUTES, MAX_LIMIT_MINUTES),
            graceSeconds = prefs.getInt(KEY_GRACE_SECONDS, DEFAULT_GRACE_SECONDS)
                .coerceIn(MIN_GRACE_SECONDS, MAX_GRACE_SECONDS),
            monitoredPackages = monitored,
        )
    }

    fun setServiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(isServiceEnabled = enabled)
    }

    fun setLimitMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(MIN_LIMIT_MINUTES, MAX_LIMIT_MINUTES)
        prefs.edit().putInt(KEY_LIMIT_MINUTES, clamped).apply()
        _settings.value = _settings.value.copy(limitMinutes = clamped)
    }

    fun setGraceSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(MIN_GRACE_SECONDS, MAX_GRACE_SECONDS)
        prefs.edit().putInt(KEY_GRACE_SECONDS, clamped).apply()
        _settings.value = _settings.value.copy(graceSeconds = clamped)
    }

    fun togglePackage(packageName: String, checked: Boolean) {
        val updated = _settings.value.monitoredPackages.toMutableSet()
        if (checked) {
            updated.add(packageName)
        } else {
            updated.remove(packageName)
        }
        val immutable = updated.toSet()
        prefs.edit().putStringSet(KEY_MONITORED_PACKAGES, immutable).apply()
        _settings.value = _settings.value.copy(monitoredPackages = immutable)
    }

    companion object {
        private const val PREFS_NAME = "session_timer_prefs"
        private const val KEY_INITIALIZED = "initialized"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_LIMIT_MINUTES = "limit_minutes"
        private const val KEY_GRACE_SECONDS = "grace_seconds"
        private const val KEY_MONITORED_PACKAGES = "monitored_packages"

        const val MIN_LIMIT_MINUTES = 1
        const val MAX_LIMIT_MINUTES = 60
        const val DEFAULT_LIMIT_MINUTES = 8

        const val MIN_GRACE_SECONDS = 3
        const val MAX_GRACE_SECONDS = 30
        const val DEFAULT_GRACE_SECONDS = 8

        const val EXTEND_MINUTES = 5
        const val NON_TARGET_DEBOUNCE_MS = 1500L

        const val PKG_INSTAGRAM = "com.instagram.android"
        const val PKG_SAMSUNG_INTERNET = "com.sec.android.app.sbrowser"

        val FEATURED_APPS = listOf(
            FeaturedApp(PKG_INSTAGRAM, "Instagram"),
            FeaturedApp(PKG_SAMSUNG_INTERNET, "Samsungインターネット"),
        )

        val DEFAULT_MONITORED_PACKAGES: Set<String> = setOf(
            PKG_INSTAGRAM,
            PKG_SAMSUNG_INTERNET,
        )

        @Volatile
        private var instance: SettingsRepository? = null

        fun getInstance(context: Context): SettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: SettingsRepository(context).also { instance = it }
            }
        }
    }
}
