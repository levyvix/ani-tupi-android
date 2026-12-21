package dev.levyvix.anitupi.playback

import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.PendingAniListProgress
import dev.levyvix.anitupi.data.model.TextUtils

/** Pure rules for keeping AniList list progress in sync with local watch history. */
object WatchProgressSync {
    fun localWatched(entry: HistoryEntry): Int = entry.watchedEpisodes.maxOrNull()?.takeIf { it > 0 } ?: 0

    fun matchesHistory(
        entry: AlListEntry,
        history: HistoryEntry,
    ): Boolean {
        val media = entry.media ?: return false
        if (history.anilistId != null) return history.anilistId == media.id
        val title = TextUtils.normalizeSourceTitle(history.animeTitle)
        if (title.isBlank()) return false
        return media.searchTitles.any { TextUtils.normalizeSourceTitle(it) == title } ||
            TextUtils.normalizeSourceTitle(media.displayTitle) == title
    }

    /**
     * True when local history has more watched episodes than the AniList entry and
     * the local record was not superseded by a newer edit on AniList (e.g. progress
     * changed manually or on another device).
     */
    fun shouldQueue(
        localWatched: Int,
        localUpdatedAt: Long,
        remote: AlListEntry?,
    ): Boolean {
        if (localWatched <= 0) return false
        if (localWatched <= (remote?.progress ?: 0)) return false
        val remoteUpdatedAtMs = (remote?.updatedAt ?: 0L).takeIf { it > 0L }?.times(1000L) ?: 0L
        if (remoteUpdatedAtMs > 0L && localUpdatedAt > 0L && remoteUpdatedAtMs > localUpdatedAt) return false
        return true
    }

    fun targetProgress(
        currentProgress: Int,
        episode: Int,
        totalEpisodes: Int,
    ): Int {
        val target = maxOf(currentProgress, episode).coerceAtLeast(0)
        return if (totalEpisodes > 0) target.coerceAtMost(totalEpisodes) else target
    }

    fun targetStatus(
        existingStatus: String?,
        progress: Int,
        totalEpisodes: Int,
    ): AlStatus =
        when {
            totalEpisodes > 0 && progress >= totalEpisodes -> AlStatus.COMPLETED
            existingStatus == AlStatus.COMPLETED.raw -> AlStatus.COMPLETED
            else -> AlStatus.CURRENT
        }

    fun needsUpdate(
        existing: AlListEntry?,
        progress: Int,
    ): Boolean {
        if (progress <= 0) return false
        if (existing == null) return true
        if (existing.status == AlStatus.COMPLETED.raw) return false
        val current = existing.progress ?: 0
        return progress > current || existing.status == AlStatus.PLANNING.raw
    }

    /** Local history entries that should be pushed after refreshing the AniList lists. */
    fun updatesFromHistory(
        entries: List<AlListEntry>,
        history: List<HistoryEntry>,
    ): List<PendingAniListProgress> {
        val listed = entries.filter { it.media != null }
        return history.mapNotNull { entry ->
            val localWatched = localWatched(entry)
            if (localWatched <= 0) return@mapNotNull null
            val remote = listed.firstOrNull { matchesHistory(it, entry) } ?: return@mapNotNull null
            if (!shouldQueue(localWatched, entry.updatedAt, remote)) return@mapNotNull null
            val mediaId = remote.media?.id ?: return@mapNotNull null
            PendingAniListProgress(
                anilistId = mediaId,
                episode = localWatched,
                totalEpisodes = entry.totalEpisodes.takeIf { it > 0 } ?: 0,
            )
        }
    }
}
