package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.AudioTrack
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.download.DownloadActions
import dev.levyvix.anitupi.download.DownloadMeta
import dev.levyvix.anitupi.download.Downloads
import dev.levyvix.anitupi.download.toDownloadedEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadAudioTest {
    private fun meta(
        audio: String? = null,
        animeUrl: String = "https://example.com/anime/jujutsu-kaisen/",
        episodeTitle: String = "Episódio 1",
    ) = DownloadMeta(
        animeTitle = "Jujutsu Kaisen",
        animeUrl = animeUrl,
        episodeNumber = 1,
        episodeTitle = episodeTitle,
        source = "animefire",
        audio = audio,
    )

    @Test
    fun matchesOnlyTheRequestedAudio() {
        val dubbed = meta(audio = AudioTrack.DUBLADO)
        assertTrue(Downloads.matchesAudio(dubbed, AudioTrack.DUBLADO))
        assertFalse(Downloads.matchesAudio(dubbed, AudioTrack.LEGENDADO))

        val subbed = meta(audio = AudioTrack.LEGENDADO)
        assertTrue(Downloads.matchesAudio(subbed, AudioTrack.LEGENDADO))
        assertFalse(Downloads.matchesAudio(subbed, AudioTrack.DUBLADO))
    }

    @Test
    fun legacyDownloadWithoutAudioDoesNotMatchDubbedPlayback() {
        val legacy = meta(audio = null)
        assertEquals(AudioTrack.LEGENDADO, Downloads.effectiveAudio(legacy))
        assertTrue(Downloads.matchesAudio(legacy, AudioTrack.LEGENDADO))
        assertFalse(Downloads.matchesAudio(legacy, AudioTrack.DUBLADO))
    }

    @Test
    fun infersLegacyAudioFromUrlOrTitle() {
        val legacyDubbed = meta(audio = null, animeUrl = "https://example.com/anime/one-piece-dublado-online/")
        assertEquals(AudioTrack.DUBLADO, Downloads.effectiveAudio(legacyDubbed))
        assertTrue(Downloads.matchesAudio(legacyDubbed, AudioTrack.DUBLADO))
        assertFalse(Downloads.matchesAudio(legacyDubbed, AudioTrack.LEGENDADO))

        val legacyByTitle = meta(audio = null, episodeTitle = "Episódio 1 - Legendado")
        assertEquals(AudioTrack.LEGENDADO, Downloads.effectiveAudio(legacyByTitle))
    }

    @Test
    fun missingRequestedAudioKeepsLegacyLookupBehavior() {
        assertTrue(Downloads.matchesAudio(meta(audio = AudioTrack.DUBLADO), null))
    }

    @Test
    fun downloadIdSeparatesAudioVariantsOfSameEpisode() {
        val dubbed = DownloadActions.downloadId("Jujutsu Kaisen", 1, "animefire", AudioTrack.DUBLADO)
        val subbed = DownloadActions.downloadId("Jujutsu Kaisen", 1, "animefire", AudioTrack.LEGENDADO)
        assertNotEquals(dubbed, subbed)
        assertTrue(dubbed.endsWith("-dublado"))
        assertTrue(subbed.endsWith("-legendado"))
        assertEquals("ep-animefire-${"Jujutsu Kaisen".hashCode()}-1", DownloadActions.downloadId("Jujutsu Kaisen", 1, "animefire"))
    }

    @Test
    fun serializationKeepsAudioAndAcceptsLegacyMeta() {
        val encoded = Http.json.encodeToString(DownloadMeta.serializer(), meta(audio = AudioTrack.DUBLADO))
        val decoded = Http.json.decodeFromString(DownloadMeta.serializer(), encoded)
        assertEquals(AudioTrack.DUBLADO, decoded.audio)
        assertEquals(AudioTrack.DUBLADO, decoded.toDownloadedEpisode().audio)

        val legacyJson =
            """{"animeTitle":"Jujutsu Kaisen","animeUrl":"https://example.com/a","episodeNumber":1,""" +
                """"episodeTitle":"Episódio 1","source":"animefire"}"""
        val legacy = Http.json.decodeFromString(DownloadMeta.serializer(), legacyJson)
        assertNull(legacy.audio)
        assertEquals("Episódio 1", legacy.episodeTitle)
        assertEquals("Jujutsu Kaisen", legacy.toDownloadedEpisode().animeTitle)
    }
}
