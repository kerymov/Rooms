package com.kerymov.ui_room.utils

import com.kerymov.domain_core.utils.coroutines.DefaultDispatcher
import dagger.hilt.android.scopes.ViewModelScoped
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

    private var coroutineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)

    private val _timerStateFlow = MutableStateFlow(TimerRunnerState.IDLE)
    val timerStateFlow: StateFlow<TimerRunnerState> = _timerStateFlow.asStateFlow()

    private val _timeInMillsFlow = MutableStateFlow(0L)
    val timeInMillsFlow: StateFlow<Long> = _timeInMillsFlow.asStateFlow()

    private var startTimeNanos = 0L

    fun start() {
        if (_timerStateFlow.value == TimerRunnerState.ACTIVE) return

        coroutineScope.launch {
            startTimeNanos = System.nanoTime()
            _timeInMillsFlow.value = 0L
            _timerStateFlow.update { TimerRunnerState.ACTIVE }

            while (_timerStateFlow.value == TimerRunnerState.ACTIVE) {
                delay(10L)
                if (_timerStateFlow.value == TimerRunnerState.ACTIVE) {
                    val elapsedMillis = (System.nanoTime() - startTimeNanos) / NANOS_IN_MILLISECOND
                    _timeInMillsFlow.value = elapsedMillis.coerceAtLeast(0L)
                }
            }
        }
    }

    fun stop() {
        if (_timerStateFlow.value == TimerRunnerState.ACTIVE) {
            val elapsedMillis = (System.nanoTime() - startTimeNanos) / NANOS_IN_MILLISECOND
            _timeInMillsFlow.value = elapsedMillis.coerceAtLeast(0L)
        }
        coroutineScope.cancel()
        _timerStateFlow.update { TimerRunnerState.STOPPED }
    }

    fun reset() {
        coroutineScope.cancel()
        coroutineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)
        _timeInMillsFlow.value = 0L
        startTimeNanos = 0L
        _timerStateFlow.update { TimerRunnerState.IDLE }
    }

    private companion object {
        const val NANOS_IN_MILLISECOND = 1_000_000L
    }
}
