package dev.levyvix.anitupi.playback

/** Pure playback-progress rules shared by the player and unit tests. */
object PlaybackProgress {
    /** Percentage of the episode that must be watched before marking it as watched. */
    const val WATCHED_PERCENT = 70

    /** Saved positions this close to the end restart the episode from the beginning. */
    const val NEAR_END_TOLERANCE_MS = 3_000L

    fun episodeKey(
        season: Int,
        number: Int,
    ): String = "$season-$number"

    fun shouldMarkWatched(
        positionMs: Long,
        durationMs: Long,
    ): Boolean = durationMs > 0L && positionMs > 0L && positionMs * 100L >= durationMs * WATCHED_PERCENT

    fun resumePositionMs(
        savedPositionMs: Long,
        durationMs: Long,
    ): Long {
        if (savedPositionMs <= 0L) return 0L
        if (durationMs > 0L && savedPositionMs >= durationMs - NEAR_END_TOLERANCE_MS) return 0L
        return savedPositionMs
    }
}
