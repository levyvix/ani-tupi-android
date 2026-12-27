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
     * Resumes the remembered episode while its progress is still below 70%; once it
     * was watched (marked or saved past the threshold), suggests the episode after
     * the furthest watched one.
     */
    fun continueEpisodeNumber(entry: HistoryEntry): Int {
        val current = entry.episodeNumber
        if (current > 0 && !isEpisodeWatched(entry, current)) return current
        val furthestWatched = furthestWatchedEpisode(entry)
        return if (furthestWatched > 0) furthestWatched + 1 else current.coerceAtLeast(1)
    }

    fun continueEpisodeNumber(
        episodeNumber: Int,
        watchedEpisodes: List<Int>,
    ): Int {
        if (episodeNumber > 0 && episodeNumber !in watchedEpisodes) return episodeNumber
        val furthestWatched = watchedEpisodes.maxOrNull() ?: 0
        return if (furthestWatched > 0) furthestWatched + 1 else episodeNumber.coerceAtLeast(1)
    }

    fun isCompleted(entry: HistoryEntry): Boolean = entry.totalEpisodes > 0 && furthestWatchedEpisode(entry) >= entry.totalEpisodes

    /** Furthest episode marked watched either explicitly or by the 70% progress rule. */
    fun furthestWatchedEpisode(entry: HistoryEntry): Int = watchedEpisodeNumbers(entry).maxOrNull() ?: 0

    private fun watchedEpisodeNumbers(entry: HistoryEntry): Set<Int> {
        val explicit = entry.watchedEpisodes.filter { it > 0 }
        val progress =
            (entry.episodeDurationsMs.keys + entry.episodePositionsMs.keys).mapNotNull { key ->
                val number =
                    key.substringAfterLast('-').toIntOrNull()?.takeIf { it > 0 }
                        ?: return@mapNotNull null
                val positionMs = entry.episodePositionsMs[key] ?: 0L
                val durationMs = entry.episodeDurationsMs[key] ?: 0L
                number.takeIf { shouldMarkWatched(positionMs, durationMs) }
            }
        return (explicit + progress).toSet()
    }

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
        return episodeNumber in watchedEpisodeNumbers(entry)
    }

    /**
     * Collapses duplicate history entries of the same anime (e.g. watched through
     * different sources) into one card for "continuar assistindo". Completed anime
     * are removed entirely, and the entry with the furthest progress wins.
     */
    fun continueWatching(
        entries: List<HistoryEntry>,
        completedAnilistIds: Set<Int> = emptySet(),
        knownTotalsByAnilistId: Map<Int, Int> = emptyMap(),
    ): List<HistoryEntry> {
        if (entries.isEmpty()) return emptyList()
        val idByTitle =
            entries
                .mapNotNull { entry ->
                    val id = entry.anilistId ?: return@mapNotNull null
                    val titleKey = continueTitleKey(entry.animeTitle)
                    titleKey.takeIf { it.isNotEmpty() }?.let { it to id }
                }.toMap()
        val groups = LinkedHashMap<String, MutableList<HistoryEntry>>()
        for (entry in entries) {
            val titleKey = continueTitleKey(entry.animeTitle)
            val id = entry.anilistId ?: idByTitle[titleKey]
            val key =
                id?.let { "id:$it" }
                    ?: titleKey.takeIf { it.isNotEmpty() }?.let { "title:$it" }
                    ?: "entry:${entry.key}"
            groups.getOrPut(key) { mutableListOf() }.add(entry)
        }
        return groups.values
            .filterNot { group ->
                isGroupCompleted(group, completedAnilistIds, knownTotalsByAnilistId)
            }.mapNotNull { group ->
                group.maxWithOrNull(
                    compareBy<HistoryEntry> { continueEpisodeNumber(it) }
                        .thenBy { episodeProgress(it, continueEpisodeNumber(it)) }
                        .thenBy { it.updatedAt },
                )
            }.sortedByDescending { it.updatedAt }
    }

    private fun isGroupCompleted(
        group: List<HistoryEntry>,
        completedAnilistIds: Set<Int>,
        knownTotalsByAnilistId: Map<Int, Int>,
    ): Boolean {
        if (group.any { entry -> entry.anilistId?.let { it in completedAnilistIds } == true }) {
            return true
        }
        val knownTotal =
            group.firstNotNullOfOrNull { entry ->
                entry.anilistId?.let { knownTotalsByAnilistId[it] }?.takeIf { it > 0 }
            }
        val total =
            knownTotal
                ?: group.map { it.totalEpisodes }.filter { it > 0 }.maxOrNull()
                ?: return false
        return group.any { furthestWatchedEpisode(it) >= total }
    }

    private fun continueTitleKey(title: String): String =
        TextUtils.normalizeQuery(
            TextUtils.canonicalizeSeasonTitle(TextUtils.stripAudioSuffix(title)),
        )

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
