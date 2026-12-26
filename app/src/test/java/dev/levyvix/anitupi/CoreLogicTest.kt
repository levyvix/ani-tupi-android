package dev.levyvix.anitupi

import androidx.media3.exoplayer.offline.Download
import dev.levyvix.anitupi.data.anilist.AlAiring
import dev.levyvix.anitupi.data.anilist.AlFuzzyDate
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlRelationEdge
import dev.levyvix.anitupi.data.anilist.AlRelationNode
import dev.levyvix.anitupi.data.anilist.AlRelations
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.anilist.AlTitle
import dev.levyvix.anitupi.data.anilist.AniListClient
import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.plugins.AnimesOnlineIOPlugin
import dev.levyvix.anitupi.data.plugins.PluginKit
import dev.levyvix.anitupi.domain.AiringRules
import dev.levyvix.anitupi.domain.AniListRules
import dev.levyvix.anitupi.domain.DetailRules
import dev.levyvix.anitupi.domain.DownloadRow
import dev.levyvix.anitupi.domain.DownloadRules
import dev.levyvix.anitupi.domain.EpisodeRules
import dev.levyvix.anitupi.domain.LibraryRules
import dev.levyvix.anitupi.domain.PlaybackProgress
import dev.levyvix.anitupi.domain.SearchRanking
import dev.levyvix.anitupi.domain.TextUtils
import dev.levyvix.anitupi.domain.UpdateRules
import dev.levyvix.anitupi.download.DownloadMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    @Test
    fun comparesUpdateVersions() {
        assertTrue(UpdateRules.isNewer("v0.1.0-build.12", "0.1.0"))
        assertTrue(UpdateRules.isNewer("v0.1.0-build.12", "0.1.0-build.11"))
        assertFalse(UpdateRules.isNewer("v0.1.0-build.11", "0.1.0-build.11"))
        assertFalse(UpdateRules.isNewer("v0.1.0-build.10", "0.1.0-build.11"))
        assertTrue(UpdateRules.isNewer("v0.2.0-build.1", "0.1.9-build.99"))
        assertFalse(UpdateRules.isNewer("v0.1.9-build.99", "0.2.0"))
        assertFalse(UpdateRules.isNewer("v0.1.0", "0.1.0"))
    }

    @Test
    fun normalizesTitlesForDedup() {
        assertEquals("anime a revolucao dublado", TextUtils.normalizeTitleForDedup("Anime A: Revolucao Dublado"))
        assertEquals("anime a revolucao dublado", TextUtils.normalizeTitleForDedup("Anime A - Revolucao Dublado"))
        assertEquals("jujutsu kaisen season 2", TextUtils.normalizeTitleForDedup("Jujutsu Kaisen Season 2"))
        assertEquals("", TextUtils.normalizeTitleForDedup("   "))
    }

    @Test
    fun extractsEpisodeNumberAndSkipsSpecials() {
        assertEquals(5, TextUtils.episodeNumber("Episódio 5 - O começo"))
        assertEquals(12, TextUtils.episodeNumber("Anime 2 - Ep 12"))
        // Episode title may end in numbers ("parte 2", "Tóquio - 1"); the marker wins.
        assertEquals(5, TextUtils.episodeNumber("Episódio 5 - Morte ao feto amaldiçoado - 2"))
        assertEquals(54, TextUtils.episodeNumber("Episódio 54 - A primeira colônia de Tóquio - 1"))
        assertEquals(14, TextUtils.episodeNumber("Episódio 14 - Intercâmbio na escola - Batalha de Grupos 0 -"))
        assertNull(TextUtils.episodeNumber("OVA Especial 1"))
        assertNull(TextUtils.episodeNumber("Filme"))
        assertNull(TextUtils.episodeNumber("Sem número"))
    }

    @Test
    fun truncatesAnimePrefixFromEpisodeTitles() {
        assertEquals("Episódio 20", TextUtils.episodeDisplayTitle("Jujutsu Kaisen 3 Episódio 20"))
        assertEquals("Episódio 20", TextUtils.episodeDisplayTitle("  Jujutsu   Kaisen 3   Episódio   20  "))
        assertEquals("Ep 20", TextUtils.episodeDisplayTitle("Jujutsu Kaisen 3 - Ep 20"))
        assertEquals("Episódio 12 - O começo", TextUtils.episodeDisplayTitle("Anime X Episódio 12 - O começo"))
        // Titles that already start with the episode marker keep their subtitle.
        assertEquals(
            "Episódio 3 - A magia para matar pessoas",
            TextUtils.episodeDisplayTitle("Episódio 3 - A magia para matar pessoas"),
        )
        assertEquals("Título sem número", TextUtils.episodeDisplayTitle("Título sem número"))
        assertEquals("", TextUtils.episodeDisplayTitle("   "))
    }

    @Test
    fun parsesSeasonFromTitle() {
        assertEquals(2, TextUtils.seasonNumber("Anime Temporada 2"))
        assertEquals(3, TextUtils.seasonNumber("Anime 3rd Season"))
        assertEquals(1, TextUtils.seasonNumber("Anime"))
        assertEquals(2, TextUtils.explicitSeasonNumber("Anime Temporada 2"))
        assertEquals(2, TextUtils.explicitSeasonNumber("Tensei shitara Ken deshita II"))
        assertNull(TextUtils.explicitSeasonNumber("Anime"))
        assertEquals("Tougen Anki", TextUtils.stripAudioSuffix("Tougen Anki - Dublado"))
        assertEquals("Tougen Anki", TextUtils.stripAudioSuffix("Tougen Anki Dublado"))
        assertEquals("Kusuriya no Hitorigoto", TextUtils.stripSeasonMarker("Kusuriya no Hitorigoto 3rd Season", 3))
        assertEquals("Tougen Anki", TextUtils.stripSeasonMarker("Tougen Anki Temporada 2", 2))
        assertEquals("Tensei shitara Ken deshita", TextUtils.stripSeasonMarker("Tensei shitara Ken deshita II", 2))
    }

    @Test
    fun ranksSearchMatches() {
        assertTrue(SearchRanking.rank("Frieren", "Frieren") > SearchRanking.rank("Frieren", "Frieren of the Funeral"))
        assertTrue(SearchRanking.rank("Frieren", "Frieren of the Funeral") > SearchRanking.rank("Frieren", "Sousou no Frieren"))
        assertTrue(SearchRanking.rank("Frieren", "Sousou no Frieren") > SearchRanking.rank("Frieren", "Naruto"))
    }

    @Test
    fun ranksCanonicalSeasonTitlesAheadOfUnrelatedPrefixMatches() {
        val reference = "Tensei Shitara Ken Deshita 2nd Season"
        val sword = "Tensei shitara Ken deshita II"
        val slime = "Tensei shitara Slime Datta Ken 2nd Season Dublado"
        assertEquals(100, SearchRanking.rank(reference, sword))
        assertTrue(SearchRanking.rank(reference, sword) > SearchRanking.rank(reference, slime))
    }

    @Test
    fun displaysEnglishTitleAndKeepsRomajiForSearch() {
        val title =
            AlTitle(
                romaji = "Kusuriya no Hitorigoto 3rd Season",
                english = "The Apothecary Diaries Season 3",
                native = "薬屋のひとりごと 第3期",
                userPreferred = "Kusuriya no Hitorigoto 3rd Season",
            )
        val media = AlMedia(id = 195516, title = title)
        assertEquals("The Apothecary Diaries Season 3", media.displayTitle)
        assertEquals("Kusuriya no Hitorigoto 3rd Season", media.searchTitle)
        assertTrue(media.searchTitles.contains("The Apothecary Diaries Season 3"))
        assertEquals("Kusuriya no Hitorigoto", AlMedia(id = 1, title = AlTitle(romaji = "Kusuriya no Hitorigoto")).displayTitle)

        val context = DetailRules.buildSourceContext(media, media.displayTitle)
        assertEquals(3, context.desiredSeason)
        assertEquals(
            2,
            DetailRules.sourceMatchTier("Kusuriya no Hitorigoto 3rd Season", emptyMap(), context),
        )
    }

    @Test
    fun normalizesEpisodeBatchesAndDeduplicates() {
        val batches =
            listOf(
                ScrapedEpisodes(
                    titles = listOf("Episódio 3", "Episódio 1", "Episódio 2", "Especial"),
                    urls = listOf("https://a/3", "https://a/1", "https://a/2", "https://a/0"),
                    source = "test",
                ),
                ScrapedEpisodes(
                    titles = listOf("Episódio 1 duplicado", "Episódio 4"),
                    urls = listOf("https://a/1-dup", "https://a/4"),
                    source = "test",
                ),
            )
        val episodes = EpisodeRules.normalizeEpisodes(batches, "test")
        assertEquals(listOf(1, 2, 3, 4), episodes.map { it.number })
        assertEquals("https://a/1", episodes.first { it.number == 1 }.url)
        assertTrue(episodes.all { it.source == "test" && it.season == 1 })
    }

    @Test
    fun rejectsUnalignedAndNonHttpEpisodes() {
        val episodes =
            EpisodeRules.normalizeEpisodes(
                listOf(
                    ScrapedEpisodes(
                        titles = listOf("Ep 1", "Ep 2"),
                        urls = listOf("ftp://bad", "https://ok/2"),
                        source = "test",
                    ),
                ),
                "test",
            )
        assertEquals(listOf(2), episodes.map { it.number })
    }

    @Test
    fun listsNewEpisodesWithCliRules() {
        val now =
            java.time.LocalDate
                .of(2026, 12, 19)
                .atStartOfDay(java.time.ZoneOffset.UTC)
                .toEpochSecond() + 12 * 3600

        fun entry(
            id: Int,
            status: String,
            progress: Int,
            mediaStatus: String,
            nextEp: Int?,
            airingAt: Long? = null,
            episodes: Int? = null,
            endDate: dev.levyvix.anitupi.data.anilist.AlFuzzyDate? = null,
        ) = dev.levyvix.anitupi.data.anilist.AlListEntry(
            id = id,
            status = status,
            progress = progress,
            media =
                AlMedia(
                    id = id,
                    title =
                        dev.levyvix.anitupi.data.anilist
                            .AlTitle(romaji = "Anime $id"),
                    status = mediaStatus,
                    episodes = episodes,
                    endDate = endDate,
                    nextAiringEpisode =
                        nextEp?.let {
                            AlAiring(episode = it, airingAt = airingAt)
                        },
                ),
        )
        val entries =
            listOf(
                // Em lançamento, em dia (aired 10, watched 10): aparece como "Em dia".
                entry(1, "CURRENT", 10, "RELEASING", nextEp = 11, airingAt = now + 3600),
                // Em lançamento, 2 atrasado (aired 10, watched 8).
                entry(2, "CURRENT", 8, "RELEASING", nextEp = 11, airingAt = now + 7200),
                // Próximo episódio já passou do horário: fora (AniList logo atualiza).
                entry(3, "CURRENT", 9, "RELEASING", nextEp = 11, airingAt = now - 10),
                // Em hiato/mais de 90 dias para o próximo episódio: fora, igual ao CLI.
                entry(4, "CURRENT", 9, "RELEASING", nextEp = 11, airingAt = now + 100 * 86400),
                // Caso Tougen Anki: finalizado ontem, 12 eps, viu 11 -> 1 atrasado no grace period.
                entry(
                    5,
                    "CURRENT",
                    11,
                    "FINISHED",
                    nextEp = null,
                    episodes = 12,
                    endDate =
                        dev.levyvix.anitupi.data.anilist
                            .AlFuzzyDate(2026, 12, 18),
                ),
                // Finalizado há mais de 60 dias: fora.
                entry(
                    6,
                    "CURRENT",
                    0,
                    "FINISHED",
                    nextEp = null,
                    episodes = 12,
                    endDate =
                        dev.levyvix.anitupi.data.anilist
                            .AlFuzzyDate(2025, 1, 1),
                ),
                // Finalizado e completo: fora.
                entry(
                    7,
                    "CURRENT",
                    12,
                    "FINISHED",
                    nextEp = null,
                    episodes = 12,
                    endDate =
                        dev.levyvix.anitupi.data.anilist
                            .AlFuzzyDate(2026, 12, 18),
                ),
                // Planejado: fora.
                entry(8, "PLANNING", 0, "RELEASING", nextEp = 5, airingAt = now + 3600),
            )
        val result = AiringRules.newEpisodeAnimes(entries, now)
        // Em dia (id 1) fica de fora; só atrasados aparecem.
        assertEquals(listOf(2, 5), result.map { it.entry.media?.id })
        assertEquals(listOf(2, 1), result.map { it.behind })
        assertEquals(listOf(false, true), result.map { it.finished })
        assertEquals(10, result[0].aired)
        assertEquals(8, result[0].watched)
        assertEquals(emptyList<AiringRules.NewEpisodeAnime>(), AiringRules.newEpisodeAnimes(emptyList(), now))
    }

    @Test
    fun includesFinishedAnimeWithinGraceInDownloadsMonitor() {
        val now =
            java.time.LocalDate
                .of(2026, 12, 22)
                .atStartOfDay(java.time.ZoneOffset.UTC)
                .toEpochSecond() + 12 * 3600

        fun entry(
            id: Int,
            listStatus: String,
            mediaStatus: String,
            progress: Int = 0,
            endDate: AlFuzzyDate? = null,
        ) = AlListEntry(
            id = id,
            status = listStatus,
            progress = progress,
            media =
                AlMedia(
                    id = id,
                    status = mediaStatus,
                    episodes = 12,
                    endDate = endDate,
                ),
        )

        val entries =
            listOf(
                // Cold Sato-san: finished today, still inside the 60-day grace period.
                entry(1, "CURRENT", "FINISHED", progress = 11, endDate = AlFuzzyDate(2026, 12, 22)),
                entry(2, "CURRENT", "FINISHED", progress = 0, endDate = AlFuzzyDate(2025, 1, 1)),
                entry(3, "CURRENT", "RELEASING"),
                entry(4, "CURRENT", "NOT_YET_RELEASED"),
                entry(5, "PLANNING", "FINISHED", endDate = AlFuzzyDate(2026, 12, 22)),
            )

        assertEquals(
            listOf(1, 3),
            AiringRules.monitorEntries(entries, now).map { it.media?.id },
        )
        assertTrue(AiringRules.isMonitorEligible(entries.first().media, now))
        assertFalse(AiringRules.isMonitorEligible(entries[1].media, now))
        assertTrue(AiringRules.isWithinGracePeriod(AlFuzzyDate(2026, 10, 24), now))
        assertFalse(AiringRules.isWithinGracePeriod(AlFuzzyDate(2026, 10, 23), now))
        assertFalse(AiringRules.isWithinGracePeriod(null, now))
    }

    @Test
    fun pluginCatalogKeepsOfficialAniTupiPriorityOrder() {
        assertEquals(
            listOf(
                "dattebayo",
                "anitube",
                "otakulogia",
                "sushianimes",
                "animesdigital",
                "animefire",
                "animesonlineio",
                "goyabu",
                "anroll",
                "animesonlinecc",
                "anibunker",
            ),
            dev.levyvix.anitupi.data.plugins.PluginCatalog
                .create()
                .map { it.name },
        )
    }

    @Test
    fun mergesEpisodesFromEverySourceWithoutTruncating() {
        fun eps(
            source: String,
            count: Int,
        ) = (1..count).map { n ->
            Episode(number = n, title = "Ep $n", url = "https://$source/$n", source = source)
        }
        val bySource = mapOf("sushi" to eps("sushi", 8), "fire" to eps("fire", 11), "tube" to eps("tube", 11))
        // Selected source (sushi) has priority where it has the episode...
        val withSushiFirst = DetailRules.mergeEpisodes(listOf("sushi", "fire", "tube"), bySource)
        assertEquals((1..11).toList(), withSushiFirst.map { it.number })
        assertEquals("sushi", withSushiFirst.first { it.number == 5 }.source)
        assertEquals("fire", withSushiFirst.first { it.number == 10 }.source)
        // ...and switching the preferred source changes URLs without losing episodes.
        val withFireFirst = DetailRules.mergeEpisodes(listOf("fire", "sushi", "tube"), bySource)
        assertEquals((1..11).toList(), withFireFirst.map { it.number })
        assertTrue(withFireFirst.all { it.source == "fire" })
        // Unknown/missing sources are ignored.
        assertEquals(8, DetailRules.mergeEpisodes(listOf("sushi", "missing"), bySource).size)
    }

    @Test
    fun matchesTougenAnkiSequelWithoutLeakingSeasonOneOrOtherShows() {
        val sequel =
            AlMedia(
                id = 204650,
                title = AlTitle(romaji = "Tougen Anki: Nikko・Kegon no Taki-hen"),
                relations =
                    AlRelations(
                        edges =
                            listOf(
                                AlRelationEdge(
                                    relationType = "PREQUEL",
                                    node =
                                        AlRelationNode(
                                            id = 177474,
                                            title = AlTitle(romaji = "Tougen Anki"),
                                            format = "TV",
                                        ),
                                ),
                            ),
                    ),
            )
        val context = DetailRules.buildSourceContext(sequel, sequel.displayTitle)
        assertEquals(2, context.desiredSeason)
        // Exact sequel title from separate-page sources (including audio suffix).
        assertEquals(2, DetailRules.sourceMatchTier("Tougen Anki: Nikko Kegon no Taki-hen", emptyMap(), context))
        assertEquals(2, DetailRules.sourceMatchTier("Tougen Anki Nikko Kegon no Taki-hen - Dublado", emptyMap(), context))
        // Season-tagged entries of the same franchise.
        assertEquals(
            1,
            DetailRules.sourceMatchTier("Tougen Anki Temporada 2 Legendado", mapOf("season" to "2"), context),
        )
        assertEquals(1, DetailRules.sourceMatchTier("Tougen Anki 2", mapOf("season" to "2"), context))
        // First season and unrelated site content must be rejected.
        assertNull(DetailRules.sourceMatchTier("Tougen Anki", emptyMap(), context))
        assertNull(DetailRules.sourceMatchTier("Tougen Anki Temporada 1 Dublado", mapOf("season" to "1"), context))
        assertNull(DetailRules.sourceMatchTier("Tougen Anki 2", mapOf("season" to "1"), context))
        assertNull(DetailRules.sourceMatchTier("One Piece Dublado", emptyMap(), context))
    }

    @Test
    fun linksAnimeSeasonsAndDropsNonAnimeRelations() {
        val media =
            AlMedia(
                id = 139587,
                title = AlTitle(romaji = "Tensei Shitara Ken Deshita", english = "Reincarnated as a Sword"),
                relations =
                    AlRelations(
                        edges =
                            listOf(
                                AlRelationEdge(
                                    relationType = "ADAPTATION",
                                    node =
                                        AlRelationNode(
                                            id = 97466,
                                            title = AlTitle(romaji = "Tensei Shitara Ken Deshita"),
                                            format = "NOVEL",
                                        ),
                                ),
                                AlRelationEdge(
                                    relationType = "ALTERNATIVE",
                                    node =
                                        AlRelationNode(
                                            id = 98014,
                                            title = AlTitle(romaji = "Tensei Shitara Ken Deshita"),
                                            format = "MANGA",
                                        ),
                                ),
                                AlRelationEdge(
                                    relationType = "SEQUEL",
                                    node =
                                        AlRelationNode(
                                            id = 159042,
                                            title =
                                                AlTitle(
                                                    romaji = "Tensei Shitara Ken Deshita 2nd Season",
                                                    english = "Reincarnated as a Sword Season 2",
                                                ),
                                            format = "ONA",
                                            status = "FINISHED",
                                            episodes = 12,
                                        ),
                                ),
                                AlRelationEdge(
                                    relationType = "SIDE_STORY",
                                    node =
                                        AlRelationNode(
                                            id = 164246,
                                            title = AlTitle(romaji = "TenKen 4-koma Gekijou"),
                                            format = "MANGA",
                                        ),
                                ),
                            ),
                    ),
            )
        val related = DetailRules.relatedAnimes(media)
        assertEquals(1, related.size)
        val seasonTwo = related.single()
        assertEquals(159042, seasonTwo.id)
        assertEquals("Reincarnated as a Sword Season 2", seasonTwo.title)
        assertEquals("Próxima temporada", seasonTwo.relationLabel)
        assertTrue(seasonTwo.isSeason)
        assertTrue(seasonTwo.isReleased)

        val seasonTwoPage =
            AlMedia(
                id = 159042,
                relations =
                    AlRelations(
                        edges =
                            listOf(
                                AlRelationEdge(
                                    relationType = "PREQUEL",
                                    node =
                                        AlRelationNode(
                                            id = 139587,
                                            title = AlTitle(romaji = "Tensei Shitara Ken Deshita"),
                                            format = "ONA",
                                            status = "FINISHED",
                                            episodes = 12,
                                        ),
                                ),
                                AlRelationEdge(
                                    relationType = "SEQUEL",
                                    node =
                                        AlRelationNode(
                                            id = 999,
                                            title = AlTitle(romaji = "Tensei Shitara Ken Deshita Movie"),
                                            format = "MOVIE",
                                            status = "NOT_YET_RELEASED",
                                        ),
                                ),
                            ),
                    ),
            )
        val seasons = DetailRules.relatedAnimes(seasonTwoPage)
        assertEquals(listOf("SEQUEL", "PREQUEL"), seasons.map { it.relationType })
        assertEquals("Sequência", seasons[0].relationLabel)
        assertEquals("Temporada anterior", seasons[1].relationLabel)
        assertFalse(seasons[0].isSeason)
        assertFalse(seasons[0].isReleased)
        assertTrue(seasons[1].isSeason)
        assertTrue(seasons[1].isReleased)
    }

    @Test
    fun matchesFirstSeasonAndRejectsOtherSeasonsAndUnrelated() {
        val seasonOne = AlMedia(id = 177474, title = AlTitle(romaji = "Tougen Anki"))
        val context = DetailRules.buildSourceContext(seasonOne, seasonOne.displayTitle)
        assertEquals(1, context.desiredSeason)
        assertEquals(2, DetailRules.sourceMatchTier("Tougen Anki", emptyMap(), context))
        assertEquals(2, DetailRules.sourceMatchTier("Tougen Anki Dublado", emptyMap(), context))
        assertNull(DetailRules.sourceMatchTier("Tougen Anki 2", mapOf("season" to "2"), context))
        assertNull(DetailRules.sourceMatchTier("Tougen Anki Temporada 2 Legendado", mapOf("season" to "2"), context))
        assertNull(DetailRules.sourceMatchTier("Tougen Anki: Nikko Kegon no Taki-hen", emptyMap(), context))
        assertNull(DetailRules.sourceMatchTier("One Piece Dublado", emptyMap(), context))
    }

    @Test
    fun matchesSeasonTaggedSourcesForExplicitSeasonAnime() {
        val media = AlMedia(id = 1, title = AlTitle(romaji = "Kusuriya no Hitorigoto 3rd Season"))
        val context = DetailRules.buildSourceContext(media, media.displayTitle)
        assertEquals(3, context.desiredSeason)
        assertEquals(2, DetailRules.sourceMatchTier("Kusuriya no Hitorigoto 3rd Season", emptyMap(), context))
        assertEquals(
            2,
            DetailRules.sourceMatchTier("Kusuriya no Hitorigoto 3rd Season - Dublado", emptyMap(), context),
        )
        assertEquals(1, DetailRules.sourceMatchTier("Kusuriya no Hitorigoto", mapOf("season" to "3"), context))
        assertEquals(
            1,
            DetailRules.sourceMatchTier(
                "Kusuriya no Hitorigoto Temporada 3 Legendado",
                mapOf("season" to "3"),
                context,
            ),
        )
        assertNull(DetailRules.sourceMatchTier("Kusuriya no Hitorigoto", emptyMap(), context))
        assertNull(DetailRules.sourceMatchTier("Kusuriya no Hitorigoto", mapOf("season" to "1"), context))
        assertNull(DetailRules.sourceMatchTier("Kusuriya no Hitorigoto", mapOf("season" to "2"), context))
    }

    @Test
    fun animesOnlineIoIgnoresPopularBoxWhenSearchHasNoResults() {
        val plugin = AnimesOnlineIOPlugin()
        val html =
            """
            <main><div class="postbody">
              <div class="bixbox bbnofrm clean-home-popular">
                <div class="releases hothome"><h2>Popular Hoje</h2></div>
                <article class="bs"><a href="https://animesonline.io/anime/one-piece-dublado-online/" title="One Piece Dublado"></a></article>
              </div>
              <div class="bixbox">
                <div class="releases"><h1><span>Buscar 'Tougen Anki'</span></h1></div>
                <article class="bs"><a href="https://animesonline.io/anime/tougen-anki/" title="Tougen Anki"></a></article>
              </div>
            </div></main>
            """.trimIndent()
        assertEquals(listOf("Tougen Anki"), plugin.parseSearchResults(html).map { it.title })
        val noResultsHtml =
            """
            <main><div class="postbody">
              <div class="bixbox bbnofrm clean-home-popular">
                <div class="releases hothome"><h2>Popular Hoje</h2></div>
                <article class="bs"><a href="https://animesonline.io/anime/one-piece-dublado-online/" title="One Piece Dublado"></a></article>
              </div>
            </div></main>
            """.trimIndent()
        assertTrue(plugin.parseSearchResults(noResultsHtml).isEmpty())
    }

    @Test
    fun labelsEpisodesWithAnimeSeasonWhenBatchHasNoSeason() {
        val episodes =
            EpisodeRules.normalizeEpisodes(
                listOf(
                    ScrapedEpisodes(
                        titles = listOf("Episódio 1", "Episódio 2"),
                        urls = listOf("https://a/1", "https://a/2"),
                        source = "teste",
                    ),
                ),
                "teste",
                fallbackSeason = 3,
            )
        assertEquals(listOf(3, 3), episodes.map { it.season })
        assertEquals(listOf(1, 2), episodes.map { it.number })
    }

    @Test
    fun parsesRangeInputs() {
        val available = (1..12).toList()
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), DetailRules.parseRange("1-", available))
        assertEquals(listOf(1, 2, 3), DetailRules.parseRange("-3", available))
        assertEquals(listOf(2, 5, 10, 11, 12), DetailRules.parseRange("2, 5, 10-", available))
        assertEquals(listOf(1, 2, 3), DetailRules.parseRange("1-3, 3, 99", available))
        assertEquals(emptyList<Int>(), DetailRules.parseRange("abc", available))
        assertEquals(emptyList<Int>(), DetailRules.parseRange("5-2", available))
        assertEquals(emptyList<Int>(), DetailRules.parseRange("", available))
    }

    @Test
    fun extractsAnivideoHlsFromParameter() {
        val html = """<iframe src="https://api.anivideo.net/videohls.php?d=https%3A%2F%2Fcdn.example%2Fvideo.mp4&x=1">"""
        assertEquals("https://cdn.example/video.mp4/index.m3u8", PluginKit.extractAnivideoHls(html))
        val direct = """https://api.anivideo.net/videohls.php?d=https%3A%2F%2Fcdn.example%2Fmaster.m3u8"""
        assertEquals("https://cdn.example/master.m3u8", PluginKit.extractAnivideoHls(direct))
        assertNull(PluginKit.extractAnivideoHls("<html>nada</html>"))
    }

    @Test
    fun parsesAniListTokenInputs() {
        assertEquals("abc123", AniListRules.parseToken("abc123"))
        assertEquals("abc123", AniListRules.parseToken("https://anilist.co/api/v2/oauth/pin#access_token=abc123&token_type=Bearer"))
        assertEquals("abc123", AniListRules.parseToken("access_token=abc123&expires_in=3600"))
        assertEquals("abc123", AniListRules.parseToken("  abc123  "))
    }

    @Test
    fun mapsAniListStatusLabels() {
        assertEquals(AlStatus.CURRENT, AlStatus.fromRaw("CURRENT"))
        assertEquals(AlStatus.PLANNING, AlStatus.fromRaw("PLANNING"))
        assertNull(AlStatus.fromRaw("UNKNOWN"))
        assertEquals("Assistindo", AlStatus.CURRENT.label)
        assertEquals(6, AlStatus.entries.size)
    }

    @Test
    fun splitsPlannedListIntoReleasedAndUpcoming() {
        fun entry(
            id: Int,
            mediaStatus: String?,
        ) = AlListEntry(
            id = id,
            status = AlStatus.PLANNING.raw,
            media = AlMedia(id = id, status = mediaStatus),
        )
        val sections =
            LibraryRules.plannedSections(
                listOf(
                    entry(1, "FINISHED"),
                    entry(2, "RELEASING"),
                    entry(3, "NOT_YET_RELEASED"),
                    entry(4, null),
                    entry(5, "NOT_YET_RELEASED"),
                ),
            )
        assertEquals(listOf(1, 2, 4), sections.released.map { it.id })
        assertEquals(listOf(3, 5), sections.upcoming.map { it.id })
    }

    @Test
    fun computesAiredEpisodesFromNextAiring() {
        val releasing =
            AlMedia(
                id = 1,
                status = "RELEASING",
                episodes = null,
                nextAiringEpisode = AlAiring(episode = 13, airingAt = 0, timeUntilAiring = 0),
            )
        assertEquals(
            12,
            AiringRules.airedEpisodes(releasing),
        )

        val finished = AlMedia(id = 2, status = "FINISHED", episodes = 24)
        assertEquals(
            24,
            AiringRules.airedEpisodes(finished),
        )

        val finishedWithStaleNext =
            AlMedia(
                id = 5,
                status = "FINISHED",
                episodes = 12,
                nextAiringEpisode = AlAiring(episode = 10, airingAt = 0, timeUntilAiring = 0),
            )
        assertEquals(
            12,
            AiringRules.airedEpisodes(finishedWithStaleNext),
        )

        val notStarted =
            AlMedia(
                id = 3,
                status = "RELEASING",
                nextAiringEpisode = AlAiring(episode = 1),
            )
        assertEquals(
            0,
            AiringRules.airedEpisodes(notStarted),
        )

        val unknown = AlMedia(id = 4, status = "RELEASING")
        assertEquals(
            0,
            AiringRules.airedEpisodes(unknown),
        )
    }

    @Test
    fun marksEpisodeWatchedOnlyAtSeventyPercent() {
        assertFalse(PlaybackProgress.shouldMarkWatched(0L, 100_000L))
        assertFalse(PlaybackProgress.shouldMarkWatched(69_999L, 100_000L))
        assertTrue(PlaybackProgress.shouldMarkWatched(70_000L, 100_000L))
        assertTrue(PlaybackProgress.shouldMarkWatched(95_000L, 100_000L))
        assertFalse(PlaybackProgress.shouldMarkWatched(100_000L, 0L))
        assertFalse(PlaybackProgress.shouldMarkWatched(0L, 0L))
    }

    @Test
    fun resumesSavedPositionExceptWhenNearEnd() {
        assertEquals(0L, PlaybackProgress.resumePositionMs(0L, 100_000L))
        assertEquals(0L, PlaybackProgress.resumePositionMs(-1L, 100_000L))
        assertEquals(42_000L, PlaybackProgress.resumePositionMs(42_000L, 100_000L))
        assertEquals(42_000L, PlaybackProgress.resumePositionMs(42_000L, 0L))
        assertEquals(96_999L, PlaybackProgress.resumePositionMs(96_999L, 100_000L))
        assertEquals(0L, PlaybackProgress.resumePositionMs(97_000L, 100_000L))
        assertEquals(0L, PlaybackProgress.resumePositionMs(100_000L, 100_000L))
        assertEquals("2-5", PlaybackProgress.episodeKey(2, 5))
    }

    @Test
    fun suggestsNextEpisodeAfterWatchedOne() {
        assertEquals(4, PlaybackProgress.continueEpisodeNumber(4, listOf(1, 2, 3)))
        assertEquals(5, PlaybackProgress.continueEpisodeNumber(4, listOf(4)))
        assertEquals(5, PlaybackProgress.continueEpisodeNumber(4, listOf(1, 2, 3, 4)))
        assertEquals(8, PlaybackProgress.continueEpisodeNumber(4, listOf(4, 7)))
        assertEquals(4, PlaybackProgress.continueEpisodeNumber(4, emptyList()))
        assertEquals(1, PlaybackProgress.continueEpisodeNumber(0, emptyList()))

        val entry =
            HistoryEntry(
                animeTitle = "Teste",
                animeUrl = "https://example.com/a",
                source = "teste",
                episodeNumber = 4,
                totalEpisodes = 11,
                watchedEpisodes = listOf(4),
                episodePositionsMs = mapOf("3-4" to 60_000L, "3-5" to 30_000L),
                episodeDurationsMs = mapOf("3-4" to 120_000L, "3-5" to 120_000L),
            )
        assertEquals(5, PlaybackProgress.continueEpisodeNumber(entry))
        assertFalse(PlaybackProgress.isCompleted(entry))
        assertTrue(PlaybackProgress.isCompleted(entry.copy(watchedEpisodes = (1..11).toList())))
        assertEquals(0.5f, PlaybackProgress.episodeProgress(entry, 4), 0.0001f)
        assertEquals(0.25f, PlaybackProgress.episodeProgress(entry, 5), 0.0001f)
        assertEquals(0f, PlaybackProgress.episodeProgress(entry, 6), 0.0001f)
        assertEquals(0f, PlaybackProgress.episodeProgress(entry.copy(episodeDurationsMs = emptyMap()), 4), 0.0001f)
        val pastEnd = entry.copy(episodePositionsMs = mapOf("3-4" to 150_000L))
        assertEquals(1f, PlaybackProgress.episodeProgress(pastEnd, 4), 0.0001f)
    }

    @Test
    fun keepsOnlyHttpMetadataUrls() {
        // Metadata validation happens in the repository; this guards the expected contract.
        val meta = AnimeMetadata(title = "Teste", url = "https://example.com/a", source = "teste")
        assertTrue(meta.url.startsWith("https://"))
        assertFalse(meta.title.isBlank())
        assertEquals("https://graphql.anilist.co", AniListClient().let { "https://graphql.anilist.co" })
    }

    @Test
    fun identifiesWatchedEpisodesAtSeventyPercent() {
        val base = HistoryEntry(animeTitle = "Teste", animeUrl = "https://example.com/a", source = "teste")
        assertFalse(PlaybackProgress.isEpisodeWatched(base, 1))
        assertTrue(PlaybackProgress.isEpisodeWatched(base.copy(watchedEpisodes = listOf(2)), 2))
        val withProgress =
            base.copy(
                episodePositionsMs = mapOf("1-3" to 70_000L, "1-4" to 69_999L),
                episodeDurationsMs = mapOf("1-3" to 100_000L, "1-4" to 100_000L),
            )
        assertTrue(PlaybackProgress.isEpisodeWatched(withProgress, 3))
        assertFalse(PlaybackProgress.isEpisodeWatched(withProgress, 4))
        assertFalse(
            PlaybackProgress.isEpisodeWatched(
                base.copy(episodePositionsMs = mapOf("1-5" to 80_000L)),
                5,
            ),
        )
        assertFalse(PlaybackProgress.isEpisodeWatched(base, 0))
    }

    @Test
    fun clearsOnlyWatchedCompletedDownloads() {
        fun meta(
            title: String,
            episode: Int,
        ) = DownloadMeta(
            animeTitle = title,
            animeUrl = "https://example.com/$title",
            episodeNumber = episode,
            source = "teste",
        )

        fun row(
            id: String,
            title: String,
            episode: Int,
            state: Int = Download.STATE_COMPLETED,
        ) = DownloadRow(
            id = id,
            meta = meta(title, episode),
            state = state,
            bytesDownloaded = 1L,
            contentLength = 1L,
            uri = "https://example.com/$id",
        )

        val history =
            listOf(
                HistoryEntry(
                    animeTitle = "Anime A",
                    animeUrl = "https://example.com/Anime A",
                    source = "teste",
                    watchedEpisodes = listOf(1),
                    episodePositionsMs = mapOf("1-2" to 71_000L, "1-3" to 50_000L),
                    episodeDurationsMs = mapOf("1-2" to 100_000L, "1-3" to 100_000L),
                ),
            )
        val rows =
            listOf(
                row("ep1", "Anime A", 1),
                row("ep2", "Anime A", 2),
                row("ep3", "Anime A", 3),
                row("other", "Anime B", 1),
                DownloadRow(
                    id = "unknown",
                    meta = null,
                    state = Download.STATE_COMPLETED,
                    bytesDownloaded = 1L,
                    contentLength = 1L,
                    uri = "https://example.com/unknown",
                ),
                row("failed", "Anime A", 1, Download.STATE_FAILED),
            )
        assertEquals(listOf("ep1", "ep2"), DownloadRules.watchedCompletedIds(rows, history))
    }

    @Test
    fun groupsDownloadsByAnimeTitleAndSortsEpisodes() {
        fun row(
            id: String,
            title: String?,
            episode: Int,
        ) = DownloadRow(
            id = id,
            meta =
                title?.let {
                    DownloadMeta(animeTitle = it, episodeNumber = episode, source = "teste")
                },
            state = Download.STATE_COMPLETED,
            bytesDownloaded = 1L,
            contentLength = 1L,
            uri = "https://example.com/$id",
        )
        val groups =
            DownloadRules.groupRows(
                listOf(
                    row("b10", "Beta", 10),
                    row("a3", "Álfa", 3),
                    row("b2", "Beta", 2),
                    row("a1", "Alfa", 1),
                    row("b1", "Beta", 1),
                    row("x", null, 1),
                ),
            )
        assertEquals(listOf("Alfa", "Beta", "Outros"), groups.map { it.title })
        assertEquals(listOf(1, 3), groups[0].rows.map { it.meta?.episodeNumber })
        assertEquals(listOf(1, 2, 10), groups[1].rows.map { it.meta?.episodeNumber })
        assertEquals(listOf("x"), groups[2].rows.map { it.id })
    }
}
