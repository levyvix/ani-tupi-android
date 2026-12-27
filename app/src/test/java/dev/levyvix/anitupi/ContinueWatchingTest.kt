package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.domain.PlaybackProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueWatchingTest {
    private fun entry(
        source: String,
        episode: Int,
        watched: List<Int> = emptyList(),
        positionMs: Long = 0L,
        durationMs: Long = 100_000L,
        total: Int = 12,
        anilistId: Int? = 1,
        title: String = "Anime Teste",
        updatedAt: Long = 0L,
    ) = HistoryEntry(
        animeTitle = title,
        animeUrl = "https://example.com/$source",
        source = source,
        anilistId = anilistId,
        episodeNumber = episode,
        totalEpisodes = total,
        updatedAt = updatedAt,
        watchedEpisodes = watched,
        episodePositionsMs = if (positionMs > 0L) mapOf("1-$episode" to positionMs) else emptyMap(),
        episodeDurationsMs = if (positionMs > 0L) mapOf("1-$episode" to durationMs) else emptyMap(),
    )

    @Test
    fun deduplicatesSameAnimeKeepingEntryWithFurthestProgress() {
        val older =
            entry(
                source = "fonte-a",
                episode = 3,
                watched = listOf(1, 2),
                positionMs = 50_000L,
                updatedAt = 100L,
            )
        val newer =
            entry(
                source = "fonte-b",
                episode = 5,
                watched = listOf(1, 2, 3, 4),
                positionMs = 20_000L,
                updatedAt = 200L,
            )

        val result = PlaybackProgress.continueWatching(listOf(older, newer))

        assertEquals(1, result.size)
        assertEquals("fonte-b", result.single().source)
        assertEquals(5, PlaybackProgress.continueEpisodeNumber(result.single()))
    }

    @Test
    fun usesSeventyPercentThresholdForCurrentEpisode() {
        val below =
            entry(
                source = "a",
                episode = 5,
                watched = listOf(1, 2, 3, 4),
                positionMs = 69_999L,
            )
        assertEquals(5, PlaybackProgress.continueEpisodeNumber(below))

        val atThreshold =
            entry(
                source = "a",
                episode = 5,
                watched = listOf(1, 2, 3, 4),
                positionMs = 70_000L,
            )
        assertEquals(6, PlaybackProgress.continueEpisodeNumber(atThreshold))
    }

    @Test
    fun prefersInProgressEpisodeWhenBothEntriesTargetSameEpisode() {
        val inProgress =
            entry(
                source = "a",
                episode = 3,
                watched = listOf(1, 2),
                positionMs = 50_000L,
                updatedAt = 100L,
            )
        val justFinishedPrevious =
            entry(
                source = "b",
                episode = 2,
                watched = listOf(1, 2),
                updatedAt = 200L,
            )

        val result = PlaybackProgress.continueWatching(listOf(inProgress, justFinishedPrevious))

        assertEquals(1, result.size)
        assertEquals("a", result.single().source)
        assertEquals(3, PlaybackProgress.continueEpisodeNumber(result.single()))
    }

    @Test
    fun removesCompletedAnimeEvenWhenStaleDuplicateExists() {
        val completed =
            entry(
                source = "a",
                episode = 12,
                watched = (1..12).toList(),
                updatedAt = 200L,
            )
        val stale =
            entry(
                source = "b",
                episode = 5,
                watched = listOf(1, 2, 3, 4),
                positionMs = 20_000L,
                updatedAt = 100L,
            )

        assertTrue(PlaybackProgress.continueWatching(listOf(completed, stale)).isEmpty())
    }

    @Test
    fun removesCompletedAnimeWhenLastEpisodeStoppedAtSeventyPercent() {
        val lastEpisode =
            entry(
                source = "a",
                episode = 12,
                watched = (1..11).toList(),
                positionMs = 70_000L,
            )

        assertTrue(PlaybackProgress.continueWatching(listOf(lastEpisode)).isEmpty())
    }

    @Test
    fun removesAnimeCompletedInAniList() {
        val entry = entry(source = "a", episode = 5, watched = listOf(1, 2, 3, 4), anilistId = 7)

        assertTrue(
            PlaybackProgress
                .continueWatching(listOf(entry), completedAnilistIds = setOf(7))
                .isEmpty(),
        )
    }

    @Test
    fun usesAniListTotalWhenHistoryTotalIsMissing() {
        val entry =
            entry(
                source = "a",
                episode = 8,
                watched = (1..8).toList(),
                total = 0,
                anilistId = 9,
            )

        assertTrue(
            PlaybackProgress
                .continueWatching(
                    listOf(entry),
                    knownTotalsByAnilistId = mapOf(9 to 8),
                ).isEmpty(),
        )
    }

    @Test
    fun groupsEntriesWithoutAniListIdByCanonicalSeasonTitle() {
        val roman =
            entry(
                source = "a",
                episode = 4,
                watched = listOf(1, 2, 3),
                anilistId = null,
                title = "Tensei shitara Ken deshita II",
            )
        val portuguese =
            entry(
                source = "b",
                episode = 2,
                watched = listOf(1),
                anilistId = null,
                title = "Tensei Shitara Ken Deshita Temporada 2 Legendado",
            )

        val result = PlaybackProgress.continueWatching(listOf(roman, portuguese))

        assertEquals(1, result.size)
        assertEquals("a", result.single().source)
        assertEquals(4, PlaybackProgress.continueEpisodeNumber(result.single()))
    }

    @Test
    fun keepsDifferentAnimesSeparateAndOrdersByMostRecent() {
        val older = entry(source = "a", episode = 2, anilistId = 1, title = "Anime A", updatedAt = 10L)
        val newer = entry(source = "b", episode = 3, anilistId = 2, title = "Anime B", updatedAt = 20L)

        val result = PlaybackProgress.continueWatching(listOf(older, newer))

        assertEquals(listOf("b", "a"), result.map { it.source })
    }
}
