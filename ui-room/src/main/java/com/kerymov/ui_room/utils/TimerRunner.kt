package com.kerymov.ui_room.utils

import com.kerymov.domain_core.utils.coroutines.DefaultDispatcher
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class TimerRunnerState {
    IDLE,
    ACTIVE,
    STOPPED
}

@ViewModelScoped
class TimerRunner @Inject constructor(
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    private val coroutineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)
    private var tickJob: Job? = null

    private val _timerStateFlow = MutableStateFlow(TimerRunnerState.IDLE)
    val timerStateFlow: StateFlow<TimerRunnerState> = _timerStateFlow.asStateFlow()

    private val _timeInMillsFlow = MutableStateFlow(0L)
    val timeInMillsFlow: StateFlow<Long> = _timeInMillsFlow.asStateFlow()

    @Volatile
    private var startTimeNanos = 0L

    @Synchronized
    fun start() {
        if (_timerStateFlow.value == TimerRunnerState.ACTIVE) return

        tickJob?.cancel()
        startTimeNanos = System.nanoTime()
        _timeInMillsFlow.value = 0L
        _timerStateFlow.value = TimerRunnerState.ACTIVE

        tickJob = coroutineScope.launch {
            while (isActive && _timerStateFlow.value == TimerRunnerState.ACTIVE) {
                delay(10L)
                if (isActive && _timerStateFlow.value == TimerRunnerState.ACTIVE) {
                    val elapsedMillis = (System.nanoTime() - startTimeNanos) / NANOS_IN_MILLISECOND
                    _timeInMillsFlow.value = elapsedMillis.coerceAtLeast(0L)
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        if (_timerStateFlow.value == TimerRunnerState.ACTIVE) {
            val elapsedMillis = (System.nanoTime() - startTimeNanos) / NANOS_IN_MILLISECOND
            _timeInMillsFlow.value = elapsedMillis.coerceAtLeast(0L)
        }
        tickJob?.cancel()
        tickJob = null
        _timerStateFlow.value = TimerRunnerState.STOPPED
    }

    @Synchronized
    fun reset() {
        tickJob?.cancel()
        tickJob = null
        startTimeNanos = 0L
        _timeInMillsFlow.value = 0L
        _timerStateFlow.value = TimerRunnerState.IDLE
    }

    private companion object {
        const val NANOS_IN_MILLISECOND = 1_000_000L
    }
}
