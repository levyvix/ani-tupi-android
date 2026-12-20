package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.playback.HistorySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistorySummaryTest {
    private fun entry(
        episodeNumber: Int = 1,
        totalEpisodes: Int = 0,
        watchedEpisodes: List<Int> = emptyList(),
    ) = HistoryEntry(
        animeTitle = "Anime Teste",
        animeUrl = "https://example.com/anime",
        source = "teste",
        episodeNumber = episodeNumber,
        totalEpisodes = totalEpisodes,
        watchedEpisodes = watchedEpisodes,
    )

    @Test
    fun showsCompletedLabelWhenAllEpisodesWatched() {
        val completed = entry(totalEpisodes = 12, watchedEpisodes = (1..12).toList())
        assertEquals("Concluído", HistorySummary.statusLabel(completed))
        assertEquals("12 de 12 episódios assistidos", HistorySummary.watchedLabel(completed))
    }

    @Test
    fun suggestsContinuationEpisodeWhenInProgress() {
        val inProgress = entry(episodeNumber = 4, totalEpisodes = 12, watchedEpisodes = listOf(1, 2, 3))
        assertEquals("Continuar no EP 4", HistorySummary.statusLabel(inProgress))
        assertEquals("3 de 12 episódios assistidos", HistorySummary.watchedLabel(inProgress))
    }

    @Test
    fun suggestsNextEpisodeAfterWatchedReminder() {
        val watchedReminder = entry(episodeNumber = 3, totalEpisodes = 12, watchedEpisodes = listOf(1, 2, 3))
        assertEquals("Continuar no EP 4", HistorySummary.statusLabel(watchedReminder))
    }

    @Test
    fun formatsWatchedCountWithoutTotalEpisodes() {
        assertEquals("1 episódio assistido", HistorySummary.watchedLabel(entry(watchedEpisodes = listOf(1))))
        assertEquals(
            "2 episódios assistidos",
            HistorySummary.watchedLabel(entry(watchedEpisodes = listOf(1, 2, 2))),
        )
        assertNull(HistorySummary.watchedLabel(entry()))
    }

    @Test
    fun formatsEntryCount() {
        assertEquals("0 animes no histórico", HistorySummary.countLabel(0))
        assertEquals("1 anime no histórico", HistorySummary.countLabel(1))
        assertEquals("3 animes no histórico", HistorySummary.countLabel(3))
    }
}
