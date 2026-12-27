package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.HistoryEntry

/** Pure local watch-history mutation rules shared by the repository and tests. */
object HistoryRules {
    const val MAX_ENTRIES = 100

    fun upsert(
        existing: List<HistoryEntry>,
        entry: HistoryEntry,
        nowMs: Long,
    ): List<HistoryEntry> {
        val updated = entry.copy(updatedAt = nowMs)
        return (existing.filterNot { it.key == updated.key } + updated)
            .sortedByDescending { it.updatedAt }
            .take(MAX_ENTRIES)
    }

    fun savePosition(
        existing: HistoryEntry,
        episodeKey: String,
        positionMs: Long,
        durationMs: Long,
    ): HistoryEntry? {
        val clamped = positionMs.coerceAtLeast(0L)
        val nextDuration =
            durationMs.takeIf { it > 0L }
                ?: existing.episodeDurationsMs[episodeKey]
                ?: 0L
        if (existing.episodePositionsMs[episodeKey] == clamped &&
            (existing.episodeDurationsMs[episodeKey] ?: 0L) == nextDuration
        ) {
            return null
        }
        return existing.copy(
            episodePositionsMs = existing.episodePositionsMs + (episodeKey to clamped),
            episodeDurationsMs =
                if (nextDuration > 0L) {
                    existing.episodeDurationsMs + (episodeKey to nextDuration)
                } else {
                    existing.episodeDurationsMs
                },
        )
    }

    fun markWatched(
        existing: HistoryEntry,
        episode: Int,
    ): HistoryEntry? {
        if (episode in existing.watchedEpisodes) return null
        return existing.copy(watchedEpisodes = (existing.watchedEpisodes + episode).distinct().sorted())
    }

    fun updateTitle(
        entries: List<HistoryEntry>,
        anilistId: Int?,
        source: String?,
        animeUrl: String?,
        title: String,
    ): List<HistoryEntry> {
        val normalizedTitle = title.trim()
        if (normalizedTitle.isEmpty()) return entries
        return entries.map { entry ->
            val matches =
                (anilistId != null && entry.anilistId == anilistId) ||
                    (source != null && animeUrl != null && entry.source == source && entry.animeUrl == animeUrl)
            if (matches && entry.animeTitle != normalizedTitle) {
                entry.copy(animeTitle = normalizedTitle)
            } else {
                entry
            }
        }
    }

    /** Audio variant remembered for an anime, used when reopening it or continuing from history. */
    fun rememberedAudio(
        entries: List<HistoryEntry>,
        anilistId: Int?,
        source: String?,
        animeUrl: String?,
        title: String?,
    ): String? {
        val normalizedTitle = title?.trim().orEmpty()
        val entry =
            entries.firstOrNull { entry ->
                (anilistId != null && entry.anilistId == anilistId) ||
                    (source != null && animeUrl != null && entry.source == source && entry.animeUrl == animeUrl) ||
                    (normalizedTitle.isNotEmpty() && entry.animeTitle == normalizedTitle)
            }
        return entry?.let { AudioTrack.normalize(it.audio) }
    }
}
