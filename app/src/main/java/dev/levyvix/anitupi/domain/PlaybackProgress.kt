package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.HistoryEntry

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

    /**
     * Episode suggested by "continuar assistindo".
     * Resumes the remembered episode while it is still in progress; once it was marked
     * watched, suggests the episode after the furthest watched one.
     */
    fun continueEpisodeNumber(entry: HistoryEntry): Int = continueEpisodeNumber(entry.episodeNumber, entry.watchedEpisodes)

    fun continueEpisodeNumber(
        episodeNumber: Int,
        watchedEpisodes: List<Int>,
    ): Int {
        if (episodeNumber > 0 && episodeNumber !in watchedEpisodes) return episodeNumber
        val furthestWatched = watchedEpisodes.maxOrNull() ?: 0
        return if (furthestWatched > 0) furthestWatched + 1 else episodeNumber.coerceAtLeast(1)
    }

    fun isCompleted(entry: HistoryEntry): Boolean =
        entry.totalEpisodes > 0 && (entry.watchedEpisodes.maxOrNull() ?: 0) >= entry.totalEpisodes

    /** True when AniList progress or the local history already marked the episode watched. */
    fun isEpisodeWatched(
        episodeNumber: Int,
        anilistProgress: Int,
        localWatched: Collection<Int>,
    ): Boolean = episodeNumber <= anilistProgress || episodeNumber in localWatched

    /** True when the episode was marked watched or its saved position reached the watched threshold. */
    fun isEpisodeWatched(
        entry: HistoryEntry,
        episodeNumber: Int,
    ): Boolean {
        if (episodeNumber <= 0) return false
        if (episodeNumber in entry.watchedEpisodes) return true
        val keys = entry.episodeDurationsMs.keys + entry.episodePositionsMs.keys
        return keys.any { key ->
            key.substringAfterLast('-').toIntOrNull() == episodeNumber &&
                shouldMarkWatched(
                    entry.episodePositionsMs[key] ?: 0L,
                    entry.episodeDurationsMs[key] ?: 0L,
                )
        }
    }

    /** Playback progress inside the episode suggested for "continuar assistindo". */
    fun episodeProgress(
        entry: HistoryEntry,
        episodeNumber: Int,
    ): Float {
        val key =
            (entry.episodeDurationsMs.keys + entry.episodePositionsMs.keys)
                .firstOrNull { key -> key.substringAfterLast('-').toIntOrNull() == episodeNumber }
                ?: return 0f
        val positionMs = entry.episodePositionsMs[key] ?: 0L
        val durationMs = entry.episodeDurationsMs[key] ?: 0L
        if (positionMs <= 0L || durationMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }
}
