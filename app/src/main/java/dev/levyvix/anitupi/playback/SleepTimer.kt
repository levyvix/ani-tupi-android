package dev.levyvix.anitupi.playback

import java.util.Locale

/** Pure sleep-timer rules shared by the player and unit tests. */
object SleepTimer {
    val OPTIONS_MINUTES = listOf(15, 30, 45, 60)

    fun label(minutes: Int): String = "$minutes min"

    fun deadlineFromNow(
        nowMs: Long,
        minutes: Int,
    ): Long = nowMs + minutes * 60_000L

    fun remainingMs(
        deadlineMs: Long,
        nowMs: Long,
    ): Long = (deadlineMs - nowMs).coerceAtLeast(0L)

    /**
     * Compact countdown like "14:59". Seconds are rounded up so "00:00" only appears
     * once the timer expired; durations of one hour or more keep counting minutes ("60:00").
     */
    fun formatRemaining(remainingMs: Long): String {
        if (remainingMs <= 0L) return "00:00"
        val totalSeconds = (remainingMs - 1L) / 1000L + 1L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
