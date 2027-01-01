package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.manga.MangaClient
import dev.levyvix.anitupi.domain.MangaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaFormatTest {
    @Test
    fun extractTitlePrefersPortugueseAltTitleThenEnglishThenAny() {
        assertEquals(
            "Jogador solo",
            MangaFormat.extractTitle(
                title = mapOf("ko-ro" to "Na Honjaman Level-Up"),
                altTitles = listOf(mapOf("en" to "Solo Leveling"), mapOf("pt-br" to "Jogador solo")),
            ),
        )
        assertEquals(
            "Solo Leveling",
            MangaFormat.extractTitle(
                title = mapOf("ko-ro" to "Na Honjaman Level-Up"),
                altTitles = listOf(mapOf("en" to "Solo Leveling")),
            ),
        )
        assertEquals("Título Original", MangaFormat.extractTitle(mapOf("ko" to "Título Original")))
        assertEquals("Mangá sem título", MangaFormat.extractTitle(emptyMap()))
    }

    @Test
    fun extractsEnglishTitleFromTitleOrAltTitles() {
        assertEquals(
            "Solo Leveling",
            MangaFormat.extractEnglishTitle(
                title = mapOf("ko-ro" to "Na Honjaman Level-Up"),
                altTitles = listOf(mapOf("pt-br" to "Jogador solo"), mapOf("en" to "Solo Leveling")),
            ),
        )
        assertEquals("English Canonical", MangaFormat.extractEnglishTitle(mapOf("en" to " English Canonical ")))
        assertNull(MangaFormat.extractEnglishTitle(mapOf("pt-br" to "Jogador solo")))
    }

    @Test
    fun buildsCoverUrlsAndRejectsMissingData() {
        assertEquals(
            "https://uploads.mangadex.org/covers/abc/file.jpg.512.jpg",
            MangaFormat.coverUrl("abc", "file.jpg"),
        )
        assertEquals(
            "https://uploads.mangadex.org/covers/abc/file.jpg.256.jpg",
            MangaFormat.coverUrl("abc", "file.jpg", "256"),
        )
        assertNull(MangaFormat.coverUrl("", "file.jpg"))
        assertNull(MangaFormat.coverUrl("abc", "  "))
    }

    @Test
    fun buildsPageUrlsForDataAndDataSaver() {
        assertEquals(
            "https://uploads.mangadex.org/data/hash/1.png",
            MangaFormat.pageUrl("https://uploads.mangadex.org/", "hash", "1.png"),
        )
        assertEquals(
            "https://uploads.mangadex.org/data-saver/hash/1.jpg",
            MangaFormat.pageUrl("https://uploads.mangadex.org", "hash", "1.jpg", dataSaver = true),
        )
        assertNull(MangaFormat.pageUrl("", "hash", "1.png"))
        assertNull(MangaFormat.pageUrl("https://uploads.mangadex.org", "", "1.png"))
    }

    @Test
    fun cleansMarkdownDescriptionPreservingParagraphs() {
        val raw =
            """
            # Sinopse

            Veja o [site oficial](https://example.com) para **mais detalhes** e __novidades__.
            > Uma citação ~~antiga~~.



            Fim da descrição.
            """.trimIndent()

        assertEquals(
            "Sinopse\n\nVeja o site oficial para mais detalhes e novidades.\nUma citação antiga.\n\nFim da descrição.",
            MangaFormat.cleanDescription(raw),
        )
        assertEquals("Texto simples sem markdown.", MangaFormat.cleanDescription("Texto simples sem markdown."))
        assertEquals("Linha 1\nLinha 2", MangaFormat.cleanDescription("Linha 1\nLinha 2"))
        assertNull(MangaFormat.cleanDescription(null))
        assertNull(MangaFormat.cleanDescription("   "))
    }

    @Test
    fun formatsChapterLabelsWithFallbacks() {
        assertEquals("Cap. 12.5 · O reencontro", MangaFormat.chapterLabel("12.5", "O reencontro"))
        assertEquals("Cap. 12.5", MangaFormat.chapterLabel(" 12.5 ", "  "))
        assertEquals("Prólogo", MangaFormat.chapterLabel(null, "Prólogo"))
        assertEquals("Capítulo sem número", MangaFormat.chapterLabel(null, null))

        assertEquals("Cap. 3", MangaFormat.chapterShortLabel(" 3 "))
        assertEquals("Capítulo", MangaFormat.chapterShortLabel(null))
        assertEquals("Continuar no Cap. 3", MangaFormat.continueLabel("3"))
        assertEquals("Continuar lendo", MangaFormat.continueLabel(""))
        assertEquals("Em andamento", MangaFormat.statusLabel("ongoing"))
        assertEquals("Concluído", MangaFormat.statusLabel("completed"))
        assertNull(MangaFormat.statusLabel(null))
    }

    @Test
    fun parsesMangaListJson() {
        val json =
            """
            {
              "result": "ok",
              "data": [
                {
                  "id": "manga-1",
                  "attributes": {
                    "title": {"ko-ro": "Original"},
                    "altTitles": [{"pt-br": "Título em Português"}, {"en": "English Title"}],
                    "description": {"en": "English description", "pt-br": "Descrição em português"},
                    "status": "ongoing",
                    "year": 2024,
                    "tags": [{"attributes": {"name": {"en": "Action"}}}]
                  },
                  "relationships": [
                    {"type": "cover_art", "attributes": {"fileName": "capa.jpg"}}
                  ]
                },
                {
                  "id": "manga-2",
                  "attributes": {
                    "title": {"en": "Only English"},
                    "altTitles": []
                  }
                }
              ]
            }
            """.trimIndent()

        val list = MangaClient.parseMangaList(json)
        assertEquals(2, list.size)
        val manga = list.first()
        assertEquals("manga-1", manga.id)
        assertEquals("Título em Português", manga.title)
        assertEquals("English Title", manga.englishTitle)
        assertEquals("Descrição em português", manga.description)
        assertEquals("ongoing", manga.status)
        assertEquals(2024, manga.year)
        assertEquals("https://uploads.mangadex.org/covers/manga-1/capa.jpg.256.jpg", manga.coverUrl)
        assertEquals(listOf("Action"), manga.tags)
        assertEquals("Only English", list[1].title)
        assertNull(list[1].englishTitle)
    }

    @Test
    fun parsesChaptersSkippingExternalAndEmptyPages() {
        val json =
            """
            {
              "data": [
                {
                  "id": "cap-1",
                  "attributes": {
                    "chapter": "1",
                    "title": "O começo",
                    "pages": 20,
                    "translatedLanguage": "pt-br"
                  }
                },
                {
                  "id": "cap-2",
                  "attributes": {
                    "chapter": null,
                    "title": null,
                    "pages": 12,
                    "externalUrl": "https://example.com"
                  }
                },
                {
                  "id": "cap-3",
                  "attributes": {"chapter": "2.5", "pages": 0}
                },
                {
                  "id": "cap-4",
                  "attributes": {"chapter": "3", "volume": "1", "pages": 15}
                }
              ]
            }
            """.trimIndent()

        val chapters = MangaClient.parseChapters(json, "manga-1")
        assertEquals(listOf("cap-1", "cap-4"), chapters.map { it.id })
        assertEquals("1", chapters.first().number)
        assertEquals("O começo", chapters.first().title)
        assertEquals("manga-1", chapters.first().mangaId)
        assertNull(chapters.last().title)
        assertEquals("1", chapters.last().volume)
        assertTrue(chapters.all { it.pages == null || it.pages!! > 0 })
    }

    @Test
    fun parsesAtHomeWithDataSaverFallback() {
        val normal =
            """
            {
              "baseUrl": "https://uploads.mangadex.org",
              "chapter": {
                "hash": "abc",
                "data": ["1.png", "2.png"],
                "dataSaver": ["1.jpg"]
              }
            }
            """.trimIndent()
        val pages = MangaClient.parseAtHome(normal, "cap-1")
        assertEquals(
            listOf(
                "https://uploads.mangadex.org/data/abc/1.png",
                "https://uploads.mangadex.org/data/abc/2.png",
            ),
            pages.urls,
        )

        val fallback =
            """
            {
              "baseUrl": "https://uploads.mangadex.org/",
              "chapter": {"hash": "abc", "data": [], "dataSaver": ["1.jpg", "2.jpg"]}
            }
            """.trimIndent()
        val saverPages = MangaClient.parseAtHome(fallback, "cap-2")
        assertEquals(2, saverPages.urls.size)
        assertTrue(saverPages.urls.first().contains("/data-saver/abc/1.jpg"))
        assertFalse(saverPages.urls.isEmpty())
    }

    @Test
    fun buildsApiUrls() {
        assertTrue(MangaClient.popularUrl().contains("availableTranslatedLanguage[]=pt-br"))
        assertTrue(MangaClient.searchUrl("One Piece").contains("title=One%20Piece"))
        assertTrue(MangaClient.detailUrl("m1").contains("/manga/m1?"))
        assertTrue(MangaClient.chaptersUrl("m1").contains("/manga/m1/feed?"))
        assertTrue(MangaClient.atHomeUrl("c1").endsWith("/at-home/server/c1"))
    }
}
