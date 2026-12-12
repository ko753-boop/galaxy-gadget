package com.personal.sessiontimer

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.sessiontimer.data.InstalledApp
import com.personal.sessiontimer.data.InstalledAppsLoader
import com.personal.sessiontimer.data.SettingsRepository
import com.personal.sessiontimer.service.NotificationHelper
import com.personal.sessiontimer.service.SessionRuntimeState
import com.personal.sessiontimer.ui.MainScreen
import com.personal.sessiontimer.ui.theme.SessionTimerTheme
import com.personal.sessiontimer.util.PermissionStatusHelper
import com.personal.sessiontimer.util.SystemSetupState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        settingsRepository = SettingsRepository.getInstance(applicationContext)
        NotificationHelper.ensureWarningChannel(applicationContext)

        setContent {
            SessionTimerTheme {
                val settings by settingsRepository.settings.collectAsStateWithLifecycle()
                val sessionPhase by SessionRuntimeState.phase.collectAsStateWithLifecycle()
                val isServiceConnected by SessionRuntimeState.isServiceConnected.collectAsStateWithLifecycle()

                var setupState by remember {
                    mutableStateOf(PermissionStatusHelper.checkAll(this))
                }
                var installedApps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
                var isLoadingApps by remember { mutableStateOf(true) }
                var hasRequestedNotificationPermission by remember { mutableStateOf(false) }

                val refreshSetupState = remember {
                    {
                        setupState = PermissionStatusHelper.checkAll(this@MainActivity)
                    }
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    refreshSetupState()
                }

                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    refreshSetupState()
                }

                LaunchedEffect(Unit) {
                    val apps = withContext(Dispatchers.IO) {
                        InstalledAppsLoader.loadLaunchableApps(applicationContext)
                    }
                    installedApps = apps
                    isLoadingApps = false
                }

                MainScreen(
                    settings = settings,
                    setupState = setupState,
                    sessionPhase = sessionPhase,
                    isServiceConnected = isServiceConnected,
                    installedApps = installedApps,
                    isLoadingApps = isLoadingApps,
                    onToggleMasterSwitch = settingsRepository::setServiceEnabled,
                    onLimitMinutesChange = settingsRepository::setLimitMinutes,
                    onGraceSecondsChange = settingsRepository::setGraceSeconds,
                    onToggleMonitoredPackage = settingsRepository::togglePackage,
                    onOpenAccessibilitySettings = {
                        PermissionStatusHelper.openAccessibilitySettings(this)
                    },
                    onResolveNotificationSetup = {
                        val notif = setupState.notificationState
                        when {
                            !notif.hasRuntimePermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                                val canShowRationale = shouldShowRequestPermissionRationale(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                                if (!hasRequestedNotificationPermission || canShowRationale) {
                                    hasRequestedNotificationPermission = true
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    PermissionStatusHelper.openAppNotificationSettings(this)
                                }
                            }

                            !notif.areNotificationsEnabled -> {
                                PermissionStatusHelper.openAppNotificationSettings(this)
                            }

                            else -> {
                                PermissionStatusHelper.openNotificationChannelSettings(this)
                            }
                        }
                    },
                    onRequestBatteryOptimizationExclusion = {
                        PermissionStatusHelper.requestIgnoreBatteryOptimizations(this)
                    },
                    onOpenAppDetailsSettings = {
                        PermissionStatusHelper.openAppDetailsSettings(this)
                    },
                    onRefreshStatus = refreshSetupState,
                )
            }
        }
    }
}
