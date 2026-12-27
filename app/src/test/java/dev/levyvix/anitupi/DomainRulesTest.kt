package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.anilist.AlTitle
import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.AppSettings
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.PendingAniListProgress
import dev.levyvix.anitupi.domain.AiringRules
import dev.levyvix.anitupi.domain.AniListRules
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.DetailRules
import dev.levyvix.anitupi.domain.DownloadQuality
import dev.levyvix.anitupi.domain.HistoryRules
import dev.levyvix.anitupi.domain.PendingProgressRules
import dev.levyvix.anitupi.domain.SearchRules
import dev.levyvix.anitupi.domain.SettingsRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainRulesTest {
    @Test
    fun formatsAniListStatusesAndProgress() {
        assertEquals("Em lançamento", AniListRules.statusLabel("RELEASING"))
        assertEquals("Finalizado", AniListRules.statusLabel("FINISHED"))
        assertEquals("Em breve", AniListRules.statusLabel("NOT_YET_RELEASED"))
        assertEquals("Desconhecido", AniListRules.statusLabel("Desconhecido"))
        assertEquals(12, AniListRules.progressForStatus(AlStatus.COMPLETED, 5, 12))
        assertEquals(5, AniListRules.progressForStatus(AlStatus.CURRENT, 5, 12))
        assertEquals(12, AniListRules.defaultProgressForStatus(AlStatus.COMPLETED, 12))
        assertNull(AniListRules.defaultProgressForStatus(AlStatus.CURRENT, 12))
        assertEquals(
            "abc123",
            AniListRules.parseToken("https://anilist.co/api/v2/oauth/pin#access_token=abc123&token_type=Bearer"),
        )
    }

    @Test
    fun groupsAniListEntriesByStatusAndUpdatedAt() {
        val entries =
            listOf(
                AlListEntry(
                    id = 1,
                    status = "CURRENT",
                    updatedAt = 10,
                    media =
                        dev.levyvix.anitupi.data.anilist
                            .AlMedia(id = 1),
                ),
                AlListEntry(
                    id = 2,
                    status = "CURRENT",
                    updatedAt = 20,
                    media =
                        dev.levyvix.anitupi.data.anilist
                            .AlMedia(id = 2),
                ),
                AlListEntry(
                    id = 3,
                    status = "CURRENT",
                    updatedAt = 30,
                    media = null,
                ),
            )
        val grouped = AniListRules.groupLists(entries)
        assertEquals(listOf(2, 1), grouped[AlStatus.CURRENT]?.map { it.id })
        assertEquals(emptyList<AlListEntry>(), grouped[AlStatus.PLANNING])
    }

    @Test
    fun validatesPlayerSettings() {
        assertEquals(1f, SettingsRules.clampSpeed(0.5f))
        assertEquals(2.5f, SettingsRules.clampSpeed(3f))
        assertEquals(1.75f, SettingsRules.clampSpeed(1.75f))
        assertTrue(SettingsRules.isValidOrientation(SettingsRules.ORIENTATION_PORTRAIT))
        assertFalse(SettingsRules.isValidOrientation("diagonal"))
    }

    @Test
    fun keepsAutoBackupDisabledByDefault() {
        val settings = AppSettings()
        assertFalse(settings.downloadAutoBackup)
        assertEquals(DownloadQuality.DEFAULT, DownloadQuality.normalize(settings.downloadQuality))
    }

    @Test
    fun mergesSearchHitsByNormalizedTitle() {
        val dubbed =
            AnimeMetadata(
                title = "Anime A",
                url = "https://a.example/1",
                source = "a",
                audio = "DUB",
            )
        val subbed =
            AnimeMetadata(
                title = "Anime A!",
                url = "https://b.example/1",
                source = "b",
                audio = "Legendado",
            )
        val hits = SearchRules.mergeHits("Anime A", listOf("a" to listOf(dubbed), "b" to listOf(subbed)))
        assertEquals(1, hits.size)
        assertEquals(listOf("a", "b"), hits.single().sources.map { it.source })
        assertEquals(AudioTrack.DUBLADO, hits.single().sources[0].audio)
        assertEquals(AudioTrack.LEGENDADO, hits.single().sources[1].audio)
    }

    @Test
    fun coalescesPendingAniListProgress() {
        val queued = PendingProgressRules.enqueue(emptyList(), 1, 2, 12)
        assertEquals(listOf(PendingAniListProgress(1, 2, 12)), queued)
        assertEquals(listOf(PendingAniListProgress(1, 4, 12)), PendingProgressRules.enqueue(queued, 1, 4, 12))
        assertEquals(emptyList<PendingAniListProgress>(), PendingProgressRules.acknowledge(queued, 1, 2))
        val newer = PendingProgressRules.enqueue(queued, 1, 3, 12)
        assertEquals(newer, PendingProgressRules.acknowledge(newer, 1, 2))
    }

    @Test
    fun appliesHistoryMutationRules() {
        val entry =
            HistoryEntry(
                animeTitle = "Anime A",
                animeUrl = "https://example.com/a",
                source = "test",
                episodeNumber = 1,
            )
        val watched = HistoryRules.markWatched(entry, 1) ?: error("expected update")
        assertEquals(listOf(1), watched.watchedEpisodes)
        assertNull(HistoryRules.markWatched(watched, 1))
        val positioned = HistoryRules.savePosition(watched, "1-1", 42_000L, 100_000L) ?: error("expected update")
        assertEquals(42_000L, positioned.episodePositionsMs["1-1"])
        assertNull(HistoryRules.savePosition(positioned, "1-1", 42_000L, 100_000L))
        val upserted = HistoryRules.upsert(emptyList(), positioned, 123L)
        assertEquals(123L, upserted.single().updatedAt)
    }

    @Test
    fun remembersAudioVariantFromHistory() {
        val dubbed =
            HistoryEntry(
                animeTitle = "Anime A",
                animeUrl = "https://example.com/a",
                source = "test",
                anilistId = 7,
                audio = AudioTrack.DUBLADO,
            )
        val legacy =
            HistoryEntry(
                animeTitle = "Anime B",
                animeUrl = "https://example.com/b",
                source = "test",
            )
        val entries = listOf(dubbed, legacy)
        assertEquals(
            AudioTrack.DUBLADO,
            HistoryRules.rememberedAudio(entries, 7, null, null, null),
        )
        assertEquals(
            AudioTrack.DUBLADO,
            HistoryRules.rememberedAudio(entries, null, "test", "https://example.com/a", null),
        )
        assertEquals(
            AudioTrack.DUBLADO,
            HistoryRules.rememberedAudio(entries, null, null, null, "Anime A"),
        )
        assertNull(HistoryRules.rememberedAudio(entries, 8, "test", "https://example.com/b", "Anime B"))
        assertNull(HistoryRules.rememberedAudio(entries, 8, null, null, "Outro"))
    }

    @Test
    fun togglesPluginsFromSettings() {
        val settings = AppSettings()
        assertTrue(SettingsRules.isPluginEnabled(settings, "a"))
        val disabled = SettingsRules.togglePlugin(null, "a", enabled = false, allPlugins = listOf("a", "b"))
        assertEquals(listOf("b"), disabled)
        assertFalse(SettingsRules.isPluginEnabled(AppSettings(enabledPlugins = disabled), "a"))
    }

    @Test
    fun filtersPendingAiringEpisodesBySeasonAudioAndRange() {
        val episodes =
            listOf(
                Episode(1, "Ep 1", "u1", "s", season = 2, audio = "legendado"),
                Episode(12, "Ep 12", "u12", "s", season = 2, audio = "legendado"),
                Episode(12, "Ep 12 dub", "u12d", "s", season = 2, audio = "dublado"),
                Episode(12, "Ep 12 s1", "u12s", "s", season = 1, audio = "legendado"),
                Episode(13, "Ep 13", "u13", "s", season = 2, audio = "legendado"),
            )
        val pending = AiringRules.pendingEpisodes(episodes, season = 2, audio = "legendado", floor = 11, aired = 12)
        assertEquals(listOf("u12"), pending.map { it.url })
    }

    @Test
    fun matchesSeasonTwoSourceTitlesForAutoBind() {
        val media =
            AlMedia(
                id = 159042,
                title =
                    AlTitle(
                        romaji = "Tensei Shitara Ken Deshita 2nd Season",
                        english = "Reincarnated as a Sword Season 2",
                    ),
            )
        val context = DetailRules.buildSourceContext(media, media.displayTitle)
        assertEquals(2, context.desiredSeason)
        assertEquals(2, DetailRules.sourceMatchTier("Tensei Shitara Ken Deshita 2nd Season", emptyMap(), context))
        assertEquals(
            1,
            DetailRules.sourceMatchTier(
                "Tensei Shitara Ken Deshita Temporada 2 Legendado",
                emptyMap(),
                context,
            ),
        )
        assertEquals(
            1,
            DetailRules.sourceMatchTier(
                "Tensei shitara Ken deshita II",
                emptyMap(),
                context,
            ),
        )
        val romanMedia =
            AlMedia(
                id = 159042,
                title =
                    AlTitle(
                        romaji = "Tensei Shitara Ken Deshita II",
                        english = "Reincarnated as a Sword Season 2",
                    ),
            )
        val romanContext = DetailRules.buildSourceContext(romanMedia, romanMedia.displayTitle)
        assertEquals(2, romanContext.desiredSeason)
        assertEquals(
            1,
            DetailRules.sourceMatchTier(
                "Tensei Shitara Ken Deshita Temporada 2 Legendado",
                emptyMap(),
                romanContext,
            ),
        )
    }
}
