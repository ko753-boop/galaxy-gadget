package com.personal.sessiontimer.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.personal.sessiontimer.data.InstalledAppsLoader
import com.personal.sessiontimer.data.SettingsRepository
import com.personal.sessiontimer.data.TimerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SessionMonitorService : AccessibilityService() {

    private enum class State {
        IDLE,
        MONITORING,
        WARNING,
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var settingsRepository: SettingsRepository

    private var state: State = State.IDLE
    private var activeTargetPackage: String? = null
    private var activeTargetLabel: String = ""
    private var isExtendedSession: Boolean = false
    private var currentSessionMinutes: Int = SettingsRepository.DEFAULT_LIMIT_MINUTES
    private var lastEventPackage: String? = null
    private var isScreenReceiverRegistered: Boolean = false

    private val limitReachedRunnable = Runnable {
        onLimitTimeReached()
    }

    private val graceExpiredRunnable = Runnable {
        onGracePeriodExpired()
    }

    private val nonTargetDebounceRunnable = Runnable {
        onNonTargetDebounceExpired()
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    // 画面オフ時はデバウンス無しで即座にキャンセル・リセット
                    mainHandler.post {
                        lastEventPackage = null
                        resetSession()
                    }
                }

                Intent.ACTION_USER_PRESENT -> {
                    // ロック解除直後に監視対象アプリが表示されたままなら新規セッションを開始
                    mainHandler.post {
                        val settings = settingsRepository.current
                        if (!settings.isServiceEnabled) return@post
                        val foregroundPkg = resolveForegroundPackage(fallbackToLastEvent = false)
                        if (foregroundPkg != null && foregroundPkg in settings.monitoredPackages) {
                            handleTargetPackageForeground(foregroundPkg, settings)
                        }
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        settingsRepository = SettingsRepository.getInstance(applicationContext)
        NotificationHelper.ensureWarningChannel(applicationContext)
        SessionRuntimeState.updateServiceConnected(true)

        registerScreenStateReceiver()
        observeSettingsChanges()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val eventPkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        lastEventPackage = eventPkg

        val settings = settingsRepository.current
        if (!settings.isServiceEnabled) {
            if (state != State.IDLE) {
                resetSession()
            }
            return
        }

        if (!isScreenInteractive()) {
            resetSession()
            return
        }

        if (eventPkg in settings.monitoredPackages) {
            handleTargetPackageForeground(eventPkg, settings)
        } else {
            handleNonTargetPackageEvent()
        }
    }

    override fun onInterrupt() {
        // サービス中断時は進行中タイマーを安全にリセット
        mainHandler.post { resetSession() }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun observeSettingsChanges() {
        serviceScope.launch {
            settingsRepository.settings.collect { settings ->
                if (!settings.isServiceEnabled) {
                    resetSession()
                } else {
                    val currentTarget = activeTargetPackage
                    if (currentTarget != null && currentTarget !in settings.monitoredPackages) {
                        resetSession()
                    }
                }
            }
        }
    }

    private fun registerScreenStateReceiver() {
        if (isScreenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isScreenReceiverRegistered = true
    }

    private fun unregisterScreenStateReceiver() {
        if (!isScreenReceiverRegistered) return
        runCatching { unregisterReceiver(screenStateReceiver) }
        isScreenReceiverRegistered = false
    }

    private fun handleTargetPackageForeground(packageName: String, settings: TimerSettings) {
        // 非対象遷移の1.5秒デバウンスが動いていればキャンセル
        mainHandler.removeCallbacks(nonTargetDebounceRunnable)

        val appLabel = InstalledAppsLoader.resolveAppLabel(applicationContext, packageName)
        activeTargetPackage = packageName
        activeTargetLabel = appLabel

        if (state == State.IDLE) {
            startMonitoringTimer(
                packageName = packageName,
                appLabel = appLabel,
                durationMinutes = settings.limitMinutes,
                isExtended = false,
            )
        }
        // MONITORING または WARNING 中に対象アプリへ戻った場合はセッションを維持
    }

    private fun handleNonTargetPackageEvent() {
        if (state == State.IDLE) return

        // 音量バーや通知シェードの一時的な割り込みで誤リセットしないよう1.5秒のデバウンス
        mainHandler.removeCallbacks(nonTargetDebounceRunnable)
        mainHandler.postDelayed(
            nonTargetDebounceRunnable,
            SettingsRepository.NON_TARGET_DEBOUNCE_MS
        )
    }

    private fun onNonTargetDebounceExpired() {
        if (state == State.IDLE) return

        if (!isScreenInteractive()) {
            resetSession()
            return
        }

        val settings = settingsRepository.current
        if (!settings.isServiceEnabled) {
            resetSession()
            return
        }

        // 1.5秒経過時点で実際に画面最前面にいるアプリを確認し、対象外が続いていればリセット確定
        val foregroundPkg = resolveForegroundPackage(fallbackToLastEvent = true)
        if (foregroundPkg == null || foregroundPkg !in settings.monitoredPackages) {
            resetSession()
        }
    }

    private fun startMonitoringTimer(
        packageName: String,
        appLabel: String,
        durationMinutes: Int,
        isExtended: Boolean,
    ) {
        mainHandler.removeCallbacks(limitReachedRunnable)
        mainHandler.removeCallbacks(graceExpiredRunnable)
        mainHandler.removeCallbacks(nonTargetDebounceRunnable)
        NotificationHelper.cancelWarningNotification(applicationContext)

        val durationMs = durationMinutes * 60_000L
        state = State.MONITORING
        activeTargetPackage = packageName
        activeTargetLabel = appLabel
        isExtendedSession = isExtended
        currentSessionMinutes = durationMinutes

        val triggerAt = SystemClock.elapsedRealtime() + durationMs
        SessionRuntimeState.updatePhase(
            SessionPhase.Monitoring(
                packageName = packageName,
                appLabel = appLabel,
                isExtended = isExtended,
                triggerAtElapsedRealtimeMs = triggerAt,
            )
        )

        mainHandler.postDelayed(limitReachedRunnable, durationMs)
    }

    private fun onLimitTimeReached() {
        if (state != State.MONITORING) return

        val settings = settingsRepository.current
        if (!settings.isServiceEnabled || !isScreenInteractive()) {
            resetSession()
            return
        }

        val foregroundPkg = resolveForegroundPackage(fallbackToLastEvent = true)
        if (foregroundPkg == null || foregroundPkg !in settings.monitoredPackages) {
            resetSession()
            return
        }

        val appLabel = InstalledAppsLoader.resolveAppLabel(applicationContext, foregroundPkg)
        activeTargetPackage = foregroundPkg
        activeTargetLabel = appLabel

        val graceSeconds = settings.graceSeconds
        val graceMs = graceSeconds * 1000L
        state = State.WARNING

        NotificationHelper.showWarningNotification(
            context = applicationContext,
            appLabel = appLabel,
            elapsedMinutes = currentSessionMinutes,
            graceSeconds = graceSeconds,
            isExtended = isExtendedSession,
        )

        val returnHomeAt = SystemClock.elapsedRealtime() + graceMs
        SessionRuntimeState.updatePhase(
            SessionPhase.Warning(
                packageName = foregroundPkg,
                appLabel = appLabel,
                returnHomeAtElapsedRealtimeMs = returnHomeAt,
            )
        )

        mainHandler.removeCallbacks(graceExpiredRunnable)
        mainHandler.postDelayed(graceExpiredRunnable, graceMs)
    }

    private fun onGracePeriodExpired() {
        if (state != State.WARNING) return

        val settings = settingsRepository.current
        val shouldGoHome = settings.isServiceEnabled &&
            isScreenInteractive() &&
            isForegroundMonitored(settings)

        if (shouldGoHome) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

        resetSession()
    }

    private fun extendActiveSession() {
        val settings = settingsRepository.current
        if (!settings.isServiceEnabled || !isScreenInteractive()) {
            resetSession()
            return
        }

        val targetPkg = activeTargetPackage
            ?: resolveForegroundPackage(fallbackToLastEvent = true)?.takeIf {
                it in settings.monitoredPackages
            }

        if (targetPkg == null || targetPkg !in settings.monitoredPackages) {
            resetSession()
            return
        }

        val appLabel = InstalledAppsLoader.resolveAppLabel(applicationContext, targetPkg)
        startMonitoringTimer(
            packageName = targetPkg,
            appLabel = appLabel,
            durationMinutes = SettingsRepository.EXTEND_MINUTES,
            isExtended = true,
        )
    }

    private fun resetSession() {
        mainHandler.removeCallbacks(limitReachedRunnable)
        mainHandler.removeCallbacks(graceExpiredRunnable)
        mainHandler.removeCallbacks(nonTargetDebounceRunnable)

        NotificationHelper.cancelWarningNotification(applicationContext)

        state = State.IDLE
        activeTargetPackage = null
        activeTargetLabel = ""
        isExtendedSession = false
        SessionRuntimeState.updatePhase(SessionPhase.Idle)
    }

    private fun isForegroundMonitored(settings: TimerSettings): Boolean {
        val foregroundPkg = resolveForegroundPackage(fallbackToLastEvent = true)
        return foregroundPkg != null && foregroundPkg in settings.monitoredPackages
    }

    /**
     * 画面最前面にあるアクティブウィンドウのパッケージ名を取得する。
     * 音量バーやIMEなどフォーカスを奪わないオーバーレイ表示時は背後の対象アプリが維持され、
     * 通知シェードを引き下げたままの場合や別アプリ・ホーム遷移時は対象外パッケージが返る。
     */
    private fun resolveForegroundPackage(fallbackToLastEvent: Boolean): String? {
        val activeRootPkg = runCatching {
            rootInActiveWindow?.packageName?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()

        if (activeRootPkg != null) {
            return activeRootPkg
        }

        return if (fallbackToLastEvent) lastEventPackage else null
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isInteractive
    }

    private fun cleanup() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            resetSession()
        } else {
            mainHandler.post { resetSession() }
        }
        unregisterScreenStateReceiver()
        serviceScope.cancel()
        SessionRuntimeState.updateServiceConnected(false)
        if (instance === this) {
            instance = null
        }
    }

    companion object {
        @Volatile
        private var instance: SessionMonitorService? = null

        fun requestExtendSession() {
            val service = instance ?: return
            service.mainHandler.post {
                service.extendActiveSession()
            }
        }
    }
}
