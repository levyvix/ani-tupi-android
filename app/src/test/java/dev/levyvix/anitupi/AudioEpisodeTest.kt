package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.AudioTrack
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.EpisodeFilter
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.plugins.AnimeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEpisodeTest {
    private fun ep(
        number: Int,
        audio: String?,
        source: String = "teste",
    ) = Episode(
        number = number,
        title = "Episódio $number",
        url = "https://example.com/$source/$number/${audio ?: "none"}",
        source = source,
        audio = audio,
    )

    @Test
    fun normalizesAndDetectsAudioMarkers() {
        assertEquals(AudioTrack.DUBLADO, AudioTrack.normalize("Dublado"))
        assertEquals(AudioTrack.DUBLADO, AudioTrack.normalize("DUB"))
        assertEquals(AudioTrack.LEGENDADO, AudioTrack.normalize("LEG"))
        assertNull(AudioTrack.normalize(""))
        assertNull(AudioTrack.normalize(null))

        assertEquals(AudioTrack.DUBLADO, AudioTrack.detect("One Piece - Dublado"))
        assertEquals(AudioTrack.LEGENDADO, AudioTrack.detect("One Piece (Legendado)"))
        assertEquals(AudioTrack.DUBLADO, AudioTrack.detect("https://site/anime/one-piece-dublado-online/"))
        assertNull(AudioTrack.detect("One Piece"))

        assertEquals("Dublado", AudioTrack.label(AudioTrack.DUBLADO))
        assertEquals("Legendado", AudioTrack.label(AudioTrack.LEGENDADO))
        assertNull(AudioTrack.label("outro"))
    }

    @Test
    fun exposesOnlyAudioVariantsPresentInTheList() {
        val legendadoOnly = listOf(ep(1, AudioTrack.LEGENDADO))
        assertEquals(listOf(AudioTrack.LEGENDADO), EpisodeFilter.available(legendadoOnly))
        assertFalse(EpisodeFilter.hasDualAudio(EpisodeFilter.available(legendadoOnly)))

        val both = listOf(ep(1, AudioTrack.LEGENDADO), ep(2, AudioTrack.DUBLADO))
        assertEquals(listOf(AudioTrack.LEGENDADO, AudioTrack.DUBLADO), EpisodeFilter.available(both))
        assertTrue(EpisodeFilter.hasDualAudio(EpisodeFilter.available(both)))
        assertTrue(EpisodeFilter.available(emptyList()).isEmpty())
    }

    @Test
    fun prefersRequestedAudioAndFallsBackToLegendado() {
        val both = listOf(AudioTrack.LEGENDADO, AudioTrack.DUBLADO)
        assertEquals(AudioTrack.DUBLADO, EpisodeFilter.preferred(both, AudioTrack.DUBLADO))
        assertEquals(AudioTrack.LEGENDADO, EpisodeFilter.preferred(both, null))
        assertEquals(AudioTrack.LEGENDADO, EpisodeFilter.preferred(both, "desconhecido"))
        assertEquals(AudioTrack.DUBLADO, EpisodeFilter.preferred(listOf(AudioTrack.DUBLADO), null))
        assertNull(EpisodeFilter.preferred(emptyList(), AudioTrack.DUBLADO))
    }

    @Test
    fun filtersEpisodesBySelectedAudio() {
        val episodes =
            listOf(
                ep(1, AudioTrack.LEGENDADO),
                ep(1, AudioTrack.DUBLADO),
                ep(2, AudioTrack.LEGENDADO),
                ep(2, AudioTrack.DUBLADO),
            )
        assertEquals(
            listOf(AudioTrack.LEGENDADO, AudioTrack.LEGENDADO),
            EpisodeFilter.byAudio(episodes, AudioTrack.LEGENDADO).map { it.audio },
        )
        assertEquals(
            listOf(AudioTrack.DUBLADO, AudioTrack.DUBLADO),
            EpisodeFilter.byAudio(episodes, AudioTrack.DUBLADO).map { it.audio },
        )
        assertEquals(episodes, EpisodeFilter.byAudio(episodes, null))
    }

    @Test
    fun normalizeEpisodesKeepsBothAudioBatchesForSameNumber() {
        val batches =
            listOf(
                ScrapedEpisodes(
                    titles = listOf("Episódio 1", "Episódio 2"),
                    urls = listOf("https://a/leg/1", "https://a/leg/2"),
                    source = "teste",
                    audio = AudioTrack.LEGENDADO,
                ),
                ScrapedEpisodes(
                    titles = listOf("Episódio 1", "Episódio 2"),
                    urls = listOf("https://a/dub/1", "https://a/dub/2"),
                    source = "teste",
                    audio = AudioTrack.DUBLADO,
                ),
            )
        val episodes = AnimeRepository.normalizeEpisodes(batches, "teste")
        assertEquals(listOf(1, 1, 2, 2), episodes.map { it.number })
        assertEquals(
            listOf(AudioTrack.LEGENDADO, AudioTrack.DUBLADO, AudioTrack.LEGENDADO, AudioTrack.DUBLADO),
            episodes.map { it.audio },
        )
        assertEquals("https://a/leg/1", episodes.first { it.number == 1 && it.audio == AudioTrack.LEGENDADO }.url)
        assertEquals("https://a/dub/1", episodes.first { it.number == 1 && it.audio == AudioTrack.DUBLADO }.url)
    }

    @Test
    fun normalizeEpisodesFallsBackToSourceAudio() {
        val episodes =
            AnimeRepository.normalizeEpisodes(
                listOf(
                    ScrapedEpisodes(
                        titles = listOf("Episódio 1"),
                        urls = listOf("https://a/1"),
                        source = "teste",
                    ),
                ),
                "teste",
                fallbackAudio = AudioTrack.DUBLADO,
            )
        assertEquals(AudioTrack.DUBLADO, episodes.single().audio)
    }
}
