package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlTitle
import dev.levyvix.anitupi.data.model.LibraryFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFilterTest {
    private fun entry(
        id: Int,
        romaji: String? = null,
        english: String? = null,
        native: String? = null,
    ) = AlListEntry(
        id = id,
        media =
            AlMedia(
                id = id,
                title =
                    if (romaji == null && english == null && native == null) {
                        null
                    } else {
                        AlTitle(romaji = romaji, english = english, native = native)
                    },
            ),
    )

    @Test
    fun blankQueryReturnsEntriesUnchanged() {
        val entries = listOf(entry(1, romaji = "Frieren"), entry(2, romaji = "Dandadan"))
        assertSame(entries, LibraryFilter.filter(entries, ""))
        assertSame(entries, LibraryFilter.filter(entries, "   "))
        assertTrue(LibraryFilter.filter(emptyList(), "   ").isEmpty())
    }

    @Test
    fun matchesCaseInsensitively() {
        val entries = listOf(entry(1, romaji = "Jujutsu Kaisen"), entry(2, romaji = "Frieren"))
        val result = LibraryFilter.filter(entries, "  JUJUTSU  ")
        assertEquals(listOf(1), result.map { it.id })
    }

    @Test
    fun foldsAccentsInQueryAndTitles() {
        val entries = listOf(entry(1, romaji = "Pokémon"), entry(2, romaji = "Frieren"))
        assertEquals(listOf(1), LibraryFilter.filter(entries, "pokemon").map { it.id })
        assertEquals(listOf(1), LibraryFilter.filter(entries, "POKÉMON").map { it.id })
    }

    @Test
    fun matchesAlternateTitleVariants() {
        val entries =
            listOf(
                entry(
                    id = 1,
                    romaji = "Shingeki no Kyojin",
                    english = "Attack on Titan",
                    native = "進撃の巨人",
                ),
                entry(
                    id = 2,
                    romaji = "Sousou no Frieren",
                    english = "Frieren: Beyond Journey's End",
                ),
            )
        assertEquals(listOf(1), LibraryFilter.filter(entries, "attack").map { it.id })
        assertEquals(listOf(2), LibraryFilter.filter(entries, "frieren").map { it.id })
        assertEquals(listOf(1), LibraryFilter.filter(entries, "進撃").map { it.id })
    }

    @Test
    fun missingMediaOrTitleNeverMatchesNonBlankQuery() {
        val entries =
            listOf(
                AlListEntry(id = 1, media = null),
                AlListEntry(id = 2, media = AlMedia(id = 2, title = null)),
                AlListEntry(id = 3, media = AlMedia(id = 3, title = AlTitle(romaji = " ", english = ""))),
            )
        assertTrue(LibraryFilter.filter(entries, "frieren").isEmpty())
        assertSame(entries, LibraryFilter.filter(entries, "  "))
    }

    @Test
    fun preservesOriginalOrder() {
        val entries =
            listOf(
                entry(1, romaji = "Kaguya-sama"),
                entry(2, romaji = "Frieren"),
                entry(3, romaji = "Kaguya-sama: Ultra Romantic"),
                entry(4, romaji = "Dandadan"),
            )
        val result = LibraryFilter.filter(entries, "kaguya")
        assertEquals(listOf(1, 3), result.map { it.id })
        assertEquals(listOf(entries[0], entries[2]), result)
    }

    @Test
    fun returnsEmptyWhenNothingMatches() {
        val entries = listOf(entry(1, romaji = "Frieren"), entry(2, romaji = "Dandadan"))
        assertTrue(LibraryFilter.filter(entries, "one piece").isEmpty())
    }
}
