package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.PendingAniListProgress

/** Pure rules for coalescing pending AniList progress updates. */
object PendingProgressRules {
    fun enqueue(
        existing: List<PendingAniListProgress>,
        anilistId: Int,
        episode: Int,
        totalEpisodes: Int?,
    ): List<PendingAniListProgress> {
        if (anilistId <= 0 || episode <= 0) return existing
        val current = existing.firstOrNull { it.anilistId == anilistId }
        val merged =
            PendingAniListProgress(
                anilistId = anilistId,
                episode = maxOf(current?.episode ?: 0, episode),
                totalEpisodes = maxOf(current?.totalEpisodes ?: 0, totalEpisodes ?: 0),
            )
        if (merged == current) return existing
        return existing.filterNot { it.anilistId == anilistId } + merged
    }

    /** Drops the pending entry only when no newer episode was queued in the meantime. */
    fun acknowledge(
        existing: List<PendingAniListProgress>,
        anilistId: Int,
        episode: Int,
    ): List<PendingAniListProgress> = existing.filterNot { it.anilistId == anilistId && it.episode <= episode }
}
