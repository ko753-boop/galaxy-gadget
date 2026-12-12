package com.personal.sessiontimer.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SessionPhase {
    data object Idle : SessionPhase
    data class Monitoring(
        val packageName: String,
        val appLabel: String,
        val isExtended: Boolean,
        val triggerAtElapsedRealtimeMs: Long,
    ) : SessionPhase

    data class Warning(
        val packageName: String,
        val appLabel: String,
        val returnHomeAtElapsedRealtimeMs: Long,
    ) : SessionPhase
}

object SessionRuntimeState {
    private val _phase = MutableStateFlow<SessionPhase>(SessionPhase.Idle)
    val phase: StateFlow<SessionPhase> = _phase.asStateFlow()

    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    fun updatePhase(newPhase: SessionPhase) {
        _phase.value = newPhase
    }

    fun updateServiceConnected(connected: Boolean) {
        _isServiceConnected.value = connected
        if (!connected) {
            _phase.value = SessionPhase.Idle
        }
    }
}
