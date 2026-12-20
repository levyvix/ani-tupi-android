package dev.levyvix.anitupi

import dev.levyvix.anitupi.playback.SleepTimer
import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerTest {
    @Test
    fun exposesOptionsAndLabels() {
        assertEquals(listOf(15, 30, 45, 60), SleepTimer.OPTIONS_MINUTES)
        SleepTimer.OPTIONS_MINUTES.forEach { minutes ->
            assertEquals("$minutes min", SleepTimer.label(minutes))
        }
    }

    @Test
    fun clampsZeroAndNegativeToZero() {
        assertEquals("00:00", SleepTimer.formatRemaining(0L))
        assertEquals("00:00", SleepTimer.formatRemaining(-1L))
        assertEquals("00:00", SleepTimer.formatRemaining(-60_000L))
    }

    @Test
    fun roundsSubSecondValuesUp() {
        assertEquals("00:01", SleepTimer.formatRemaining(1L))
        assertEquals("00:01", SleepTimer.formatRemaining(999L))
        assertEquals("00:01", SleepTimer.formatRemaining(1000L))
        assertEquals("00:02", SleepTimer.formatRemaining(1001L))
    }

    @Test
    fun formatsExactMinutes() {
        assertEquals("15:00", SleepTimer.formatRemaining(15 * 60_000L))
        assertEquals("14:59", SleepTimer.formatRemaining(15 * 60_000L - 1000L))
        assertEquals("30:00", SleepTimer.formatRemaining(30 * 60_000L))
        assertEquals("45:00", SleepTimer.formatRemaining(45 * 60_000L))
    }

    @Test
    fun keepsCountingMinutesAboveOneHour() {
        assertEquals("60:00", SleepTimer.formatRemaining(60 * 60_000L))
        assertEquals("61:01", SleepTimer.formatRemaining(60 * 60_000L + 61_000L))
        assertEquals("59:59", SleepTimer.formatRemaining(60 * 60_000L - 1000L))
    }

    @Test
    fun computesDeadlineAndRemainingTime() {
        val now = 5_000L
        val deadline = SleepTimer.deadlineFromNow(now, 15)
        assertEquals(905_000L, deadline)
        assertEquals(900_000L, SleepTimer.remainingMs(deadline, now))
        assertEquals(0L, SleepTimer.remainingMs(deadline, deadline + 1_000L))
    }
}
