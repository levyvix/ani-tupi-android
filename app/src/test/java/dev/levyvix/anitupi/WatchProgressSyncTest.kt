package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.anilist.AlTitle
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.PendingAniListProgress
import dev.levyvix.anitupi.playback.WatchProgressSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchProgressSyncTest {
    private fun listEntry(
        id: Int = 10,
        progress: Int = 8,
        status: String = "CURRENT",
        updatedAt: Long = 1_000L,
        episodes: Int = 12,
        title: String = "Anime Teste",
    ) = AlListEntry(
        id = 1,
        status = status,
        progress = progress,
        updatedAt = updatedAt,
        media =
            AlMedia(
                id = id,
                title = AlTitle(romaji = title),
                episodes = episodes,
            ),
    )

    private fun history(
        anilistId: Int? = 10,
        watched: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12),
        updatedAt: Long = 2_000_000L,
        total: Int = 12,
        title: String = "Anime Teste",
    ) = HistoryEntry(
        animeTitle = title,
        animeUrl = "https://example.com/anime",
        source = "teste",
        anilistId = anilistId,
        totalEpisodes = total,
        updatedAt = updatedAt,
        watchedEpisodes = watched,
    )

    @Test
    fun localWatchedUsesFurthestWatchedEpisode() {
        assertEquals(12, WatchProgressSync.localWatched(history(watched = listOf(1, 2, 12))))
        assertEquals(0, WatchProgressSync.localWatched(history(watched = emptyList())))
    }

    @Test
    fun matchesHistoryByIdOrNormalizedTitleWhenIdMissing() {
        val remote = listEntry(id = 10, title = "The Apothecary Diaries Season 3")
        assertTrue(WatchProgressSync.matchesHistory(remote, history(anilistId = 10)))
        assertFalse(WatchProgressSync.matchesHistory(remote, history(anilistId = 11)))
        assertTrue(
            WatchProgressSync.matchesHistory(
                remote,
                history(anilistId = null, title = "The Apothecary Diaries Season 3 - Legendado"),
            ),
        )
        assertFalse(
            WatchProgressSync.matchesHistory(
                remote,
                history(anilistId = null, title = "Outro Anime"),
            ),
        )
    }

    @Test
    fun queuesOnlyWhenLocalProgressIsAheadAndNewerThanRemote() {
        val remote = listEntry(progress = 8, updatedAt = 1_000L)
        assertTrue(WatchProgressSync.shouldQueue(12, localUpdatedAt = 2_000_000L, remote = remote))
        assertFalse(WatchProgressSync.shouldQueue(8, localUpdatedAt = 2_000_000L, remote = remote))
        assertFalse(WatchProgressSync.shouldQueue(0, localUpdatedAt = 2_000_000L, remote = remote))
        // A newer manual edit on AniList wins over older local history.
        assertFalse(WatchProgressSync.shouldQueue(12, localUpdatedAt = 500_000L, remote = remote))
        assertTrue(WatchProgressSync.shouldQueue(12, localUpdatedAt = 0L, remote = remote))
    }

    @Test
    fun targetProgressAdvancesAndClampsToTotal() {
        assertEquals(12, WatchProgressSync.targetProgress(8, 12, 12))
        assertEquals(9, WatchProgressSync.targetProgress(8, 9, 12))
        assertEquals(10, WatchProgressSync.targetProgress(10, 9, 12))
        assertEquals(12, WatchProgressSync.targetProgress(0, 99, 12))
        assertEquals(9, WatchProgressSync.targetProgress(0, 9, 0))
    }

    @Test
    fun targetStatusCompletesLastEpisodeAndKeepsCompleted() {
        assertEquals(AlStatus.COMPLETED, WatchProgressSync.targetStatus("CURRENT", 12, 12))
        assertEquals(AlStatus.COMPLETED, WatchProgressSync.targetStatus("COMPLETED", 10, 12))
        assertEquals(AlStatus.CURRENT, WatchProgressSync.targetStatus("CURRENT", 11, 12))
        assertEquals(AlStatus.CURRENT, WatchProgressSync.targetStatus("PLANNING", 1, 12))
    }

    @Test
    fun updatesFromHistoryFixesStaleAniListProgressWithoutRewatching() {
        val remote = listEntry(id = 10, progress = 8, updatedAt = 1_000L, episodes = 12)
        val completedLocally =
            history(
                anilistId = 10,
                watched = (1..12).toList(),
                updatedAt = 2_000_000L,
                total = 12,
            )
        assertEquals(
            listOf(PendingAniListProgress(anilistId = 10, episode = 12, totalEpisodes = 12)),
            WatchProgressSync.updatesFromHistory(listOf(remote), listOf(completedLocally)),
        )
        // Already synced or older than a manual AniList edit: nothing to push.
        assertTrue(
            WatchProgressSync
                .updatesFromHistory(
                    listOf(remote),
                    listOf(completedLocally.copy(watchedEpisodes = (1..8).toList())),
                ).isEmpty(),
        )
        assertTrue(
            WatchProgressSync
                .updatesFromHistory(
                    listOf(remote),
                    listOf(completedLocally.copy(updatedAt = 500_000L)),
                ).isEmpty(),
        )
        // Legacy history without an AniList ID matches the list entry by normalized title.
        val legacy = completedLocally.copy(anilistId = null, animeTitle = "Anime Teste - Legendado")
        assertEquals(10, WatchProgressSync.updatesFromHistory(listOf(remote), listOf(legacy)).single().anilistId)
    }

    @Test
    fun needsUpdateSkipsCompletedOrAlreadyAdvancedEntries() {
        assertTrue(WatchProgressSync.needsUpdate(null, 1))
        assertFalse(WatchProgressSync.needsUpdate(null, 0))
        assertTrue(WatchProgressSync.needsUpdate(listEntry(progress = 8), 9))
        assertFalse(WatchProgressSync.needsUpdate(listEntry(progress = 8), 8))
        assertFalse(WatchProgressSync.needsUpdate(listEntry(progress = 8, status = "COMPLETED"), 12))
        assertTrue(WatchProgressSync.needsUpdate(listEntry(progress = 0, status = "PLANNING"), 1))
    }
}
