package dev.levyvix.anitupi

import androidx.media3.exoplayer.offline.Download
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.DownloadRow
import dev.levyvix.anitupi.domain.DownloadRules
import dev.levyvix.anitupi.domain.PlaybackRules
import dev.levyvix.anitupi.download.DownloadMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePlaybackQueueTest {
    private fun row(
        id: String,
        episode: Int,
        title: String = "Anime A",
        animeUrl: String = "https://example.com/anime-a",
        source: String = "fonte-a",
        audio: String? = AudioTrack.LEGENDADO,
        episodeTitle: String = "Episódio $episode",
        state: Int = Download.STATE_COMPLETED,
        anilistId: Int? = null,
        totalEpisodes: Int = 0,
        season: Int = 1,
        sourceParams: Map<String, String> = emptyMap(),
    ) = DownloadRow(
        id = id,
        meta =
            DownloadMeta(
                animeTitle = title,
                animeUrl = animeUrl,
                episodeNumber = episode,
                episodeTitle = episodeTitle,
                source = source,
                anilistId = anilistId,
                audio = audio,
                totalEpisodes = totalEpisodes,
                season = season,
                sourceParams = sourceParams,
            ),
        state = state,
        bytesDownloaded = 1L,
        contentLength = 1L,
        uri = "https://cdn.example.com/$id.m3u8",
    )

    private fun episode(
        number: Int,
        source: String = "fonte-a",
    ) = Episode(
        number = number,
        title = "Episódio $number",
        url = "https://example.com/ep$number",
        source = source,
        audio = AudioTrack.LEGENDADO,
    )

    @Test
    fun buildsQueueFromCompletedDownloadsOfSameAnimeAndAudio() {
        val rows =
            listOf(
                row("ep3", episode = 3, episodeTitle = "O fim"),
                row("ep1", episode = 1, episodeTitle = ""),
                row("ep2-dub", episode = 2, audio = AudioTrack.DUBLADO),
                row("other-anime", episode = 2, title = "Anime B", animeUrl = "https://example.com/b"),
                row("ep2-failed", episode = 2, state = Download.STATE_FAILED),
                row(
                    "ep2",
                    episode = 2,
                    totalEpisodes = 6,
                    sourceParams = mapOf("anime_id" to "42"),
                ),
                row("ep4-legacy", episode = 4, audio = null),
            )
        val request = DownloadRules.offlinePlaybackRequest(rows, rows.first { it.id == "ep2" })
        assertNotNull(request)
        request!!
        assertTrue(request.offline)
        assertEquals("Anime A", request.animeTitle)
        assertEquals("https://example.com/anime-a", request.animeUrl)
        assertEquals("fonte-a", request.source)
        assertEquals(listOf(1, 2, 3, 4), request.episodes.map { it.number })
        val downloadedUrls =
            request.episodes.map { it.url.substringAfterLast('/').substringBefore('.') }
        assertEquals(listOf("ep1", "ep2", "ep3", "ep4-legacy"), downloadedUrls)
        assertEquals(setOf(1, 2, 3, 4), request.offlineEpisodeNumbers)
        assertEquals(mapOf("anime_id" to "42"), request.sourceParams)
        assertEquals(1, request.startIndex)
        assertEquals("Episódio 1", request.episodes[0].title)
        assertEquals("O fim", request.episodes[2].title)
        assertEquals(AudioTrack.LEGENDADO, request.episodes[3].audio)
        assertTrue(request.startIndex < request.episodes.lastIndex)
    }

    @Test
    fun doesNotInventNextEpisodeWhenOnlyCurrentEpisodeIsDownloaded() {
        val rows = listOf(row("ep1", episode = 1, totalEpisodes = 12))
        val request = DownloadRules.offlinePlaybackRequest(rows, rows.first())
        assertNotNull(request)
        request!!
        assertEquals(listOf(1), request.episodes.map { it.number })
        assertEquals(0, request.startIndex)
        assertEquals(setOf(1), request.offlineEpisodeNumbers)
        assertEquals(12, request.totalEpisodes)
        assertEquals(request.episodes.lastIndex, request.startIndex)
    }

    @Test
    fun doesNotInventNextSlotWhenTotalIsUnknown() {
        val rows = listOf(row("ep5", episode = 5, totalEpisodes = 0))
        val request = DownloadRules.offlinePlaybackRequest(rows, rows.first())
        assertNotNull(request)
        request!!
        assertEquals(listOf(5), request.episodes.map { it.number })
        assertEquals(0, request.startIndex)
        assertEquals(request.episodes.lastIndex, request.startIndex)
    }

    @Test
    fun doesNotMixAudioVariantsWhenBuildingQueue() {
        val rows =
            listOf(
                row("ep1", episode = 1, audio = AudioTrack.LEGENDADO, totalEpisodes = 2),
                row("ep2-dub", episode = 2, audio = AudioTrack.DUBLADO),
            )
        val request = DownloadRules.offlinePlaybackRequest(rows, rows.first())
        assertNotNull(request)
        assertEquals(listOf(1), request!!.episodes.map { it.number })
        assertEquals(0, request.startIndex)
        assertEquals(setOf(1), request.offlineEpisodeNumbers)
        assertEquals(AudioTrack.LEGENDADO, request.episodes[0].audio)
        assertFalse(request.episodes.any { it.url.contains("ep2-dub") })
    }

    @Test
    fun keepsClickedEpisodeWhenTheSameEpisodeWasDownloadedFromAnotherSource() {
        val rows =
            listOf(
                row("ep2-a", episode = 2, source = "fonte-a"),
                row("ep2-b", episode = 2, source = "fonte-b", totalEpisodes = 3),
                row("ep3-b", episode = 3, source = "fonte-b"),
            )
        val clicked = rows.first { it.id == "ep2-b" }
        val request = DownloadRules.offlinePlaybackRequest(rows, clicked)
        assertNotNull(request)
        assertEquals(listOf(2, 3), request!!.episodes.map { it.number })
        assertEquals(listOf("ep2-b", "ep3-b"), request.episodes.map { it.url.substringAfterLast('/').substringBefore('.') })
        assertEquals("fonte-b", request.episodes[0].source)
        assertEquals(setOf(2, 3), request.offlineEpisodeNumbers)
        assertEquals(0, request.startIndex)
        assertFalse(request.episodes.any { it.url.contains("ep2-a") })
    }

    @Test
    fun mergesOnlyEpisodesAvailableInTheSourceCatalog() {
        val rows = listOf(row("ep2", episode = 2, totalEpisodes = 12))
        val request = DownloadRules.offlinePlaybackRequest(rows, rows.first())!!
        val catalog = listOf(episode(1), episode(2))

        val (merged, index) =
            PlaybackRules.mergeOfflineCatalog(request, request, request.episodes.first(), catalog)!!
        assertEquals(listOf(1, 2), merged.episodes.map { it.number })
        assertEquals(1, index)
        assertEquals(merged.episodes.lastIndex, index)
        val downloadedUrl = merged.episodes[1].url
        assertEquals("ep2", downloadedUrl.substringAfterLast('/').substringBefore('.'))
    }

    @Test
    fun lastEpisodeAvailableInTheSourceDoesNotOfferNext() {
        val rows = listOf(row("ep12", episode = 12, totalEpisodes = 25))
        val request = DownloadRules.offlinePlaybackRequest(rows, rows.first())!!
        assertEquals(listOf(12), request.episodes.map { it.number })
        assertEquals(request.episodes.lastIndex, request.startIndex)

        val catalog = (1..12).map { episode(it) }
        val (merged, index) =
            PlaybackRules.mergeOfflineCatalog(request, request, request.episodes.first(), catalog)!!
        assertEquals((1..12).toList(), merged.episodes.map { it.number })
        assertEquals(11, index)
        assertEquals(merged.episodes.lastIndex, index)
    }

    @Test
    fun offersNextOnlineEpisodeOnlyWhenItExistsInTheCatalog() {
        val rows = listOf(row("ep2", episode = 2, totalEpisodes = 12))
        val request = DownloadRules.offlinePlaybackRequest(rows, rows.first())!!
        val catalog = listOf(episode(1), episode(2), episode(3))

        val (merged, index) =
            PlaybackRules.mergeOfflineCatalog(request, request, request.episodes.first(), catalog)!!
        assertEquals(listOf(1, 2, 3), merged.episodes.map { it.number })
        assertTrue(index < merged.episodes.lastIndex)
        assertEquals(3, merged.episodes[index + 1].number)
    }

    @Test
    fun clickedRowWithoutMetadataCannotBuildRequest() {
        val row =
            DownloadRow(
                id = "unknown",
                meta = null,
                state = Download.STATE_COMPLETED,
                bytesDownloaded = 1L,
                contentLength = 1L,
                uri = "https://cdn.example.com/unknown.m3u8",
            )
        assertNull(DownloadRules.offlinePlaybackRequest(listOf(row), row))
    }
}
