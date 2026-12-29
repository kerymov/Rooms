package com.kerymov.ui_room.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerRunnerTest {

    @Test
    fun `start stop start cycle transitions states and restarts cleanly after stop`() = runBlocking {
        val runner = TimerRunner(Dispatchers.Default)

        assertEquals(TimerRunnerState.IDLE, runner.timerStateFlow.value)

        runner.start()
        assertEquals(TimerRunnerState.ACTIVE, runner.timerStateFlow.value)
        delay(35L)

        runner.stop()
        assertEquals(TimerRunnerState.STOPPED, runner.timerStateFlow.value)
        val firstRunTime = runner.timeInMillsFlow.value
        assertTrue("Expected positive elapsed time, got $firstRunTime", firstRunTime > 0L)

        // Starting again directly after stop() must work (coroutineScope was not permanently cancelled)
        runner.start()
        assertEquals(TimerRunnerState.ACTIVE, runner.timerStateFlow.value)
        delay(35L)
        val secondRunTime = runner.timeInMillsFlow.value
        assertTrue("Expected timer ticks to advance on second start, got $secondRunTime", secondRunTime > 0L)

        runner.stop()
        assertEquals(TimerRunnerState.STOPPED, runner.timerStateFlow.value)
    }

    @Test
    fun `duplicate start while active is ignored without resetting elapsed time`() = runBlocking {
        val runner = TimerRunner(Dispatchers.Default)

        runner.start()
        delay(40L)
        val elapsedBeforeDuplicateStart = runner.timeInMillsFlow.value
        assertTrue(elapsedBeforeDuplicateStart > 0L)

        // Duplicate start while already ACTIVE must be a no-op
        runner.start()
        assertEquals(TimerRunnerState.ACTIVE, runner.timerStateFlow.value)
        assertTrue(runner.timeInMillsFlow.value >= elapsedBeforeDuplicateStart)

        runner.reset()
    }

    @Test
    fun `reset stops timer and resets elapsed time and state to IDLE`() = runBlocking {
        val runner = TimerRunner(Dispatchers.Default)

        runner.start()
        delay(30L)
        assertTrue(runner.timeInMillsFlow.value > 0L)

        runner.reset()
        assertEquals(TimerRunnerState.IDLE, runner.timerStateFlow.value)
        assertEquals(0L, runner.timeInMillsFlow.value)
    }
}
