package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlTitle
import dev.levyvix.anitupi.data.model.LibrarySort
import dev.levyvix.anitupi.data.model.LibrarySortMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySortTest {
    private fun entry(
        id: Int,
        english: String? = null,
        romaji: String? = null,
        progress: Int? = null,
        score: Double? = null,
        updatedAt: Long? = null,
        hasMedia: Boolean = true,
    ) = AlListEntry(
        id = id,
        progress = progress,
        score = score,
        updatedAt = updatedAt,
        media =
            if (hasMedia) {
                AlMedia(
                    id = id,
                    title =
                        if (english == null && romaji == null) {
                            null
                        } else {
                            AlTitle(romaji = romaji, english = english)
                        },
                )
            } else {
                null
            },
    )

    @Test
    fun defaultPreservesOriginalOrderWithoutMutatingInput() {
        val entries =
            listOf(
                entry(id = 3, english = "Zebra"),
                entry(id = 1, english = "Alpha"),
                entry(id = 2, english = "Meio"),
            )
        val original = entries.toList()
        val result = LibrarySort.sort(entries, LibrarySortMode.DEFAULT)
        assertEquals(listOf(3, 1, 2), result.map { it.id })
        assertNotSame(entries, result)
        assertEquals(original, entries)
    }

    @Test
    fun emptyListReturnsEmptyForEveryMode() {
        LibrarySortMode.entries.forEach { mode ->
            assertTrue(LibrarySort.sort(emptyList(), mode).isEmpty())
        }
    }

    @Test
    fun titleSortsCaseAndAccentInsensitivelyWithIdTieBreak() {
        val entries =
            listOf(
                entry(id = 10, english = "Zebra"),
                entry(id = 12, english = "Eclair"),
                entry(id = 13, english = "banana"),
                entry(id = 11, english = "éclair"),
            )
        val result = LibrarySort.sort(entries, LibrarySortMode.TITLE)
        assertEquals(listOf(13, 11, 12, 10), result.map { it.id })
        assertEquals(listOf(10, 12, 13, 11), entries.map { it.id })
    }

    @Test
    fun missingMediaAndBlankTitlesSortFirstByNormalizedTitleThenId() {
        val entries =
            listOf(
                entry(id = 3, english = "Alpha"),
                entry(id = 2, hasMedia = false),
                entry(id = 1, english = "   "),
            )
        val result = LibrarySort.sort(entries, LibrarySortMode.TITLE)
        assertEquals(listOf(1, 2, 3), result.map { it.id })
    }

    @Test
    fun progressSortsDescendingWithNullsAsZeroAndTitleTieBreak() {
        val entries =
            listOf(
                entry(id = 1, english = "B", progress = 5),
                entry(id = 2, english = "Zeta", progress = null),
                entry(id = 3, english = "Z", progress = 10),
                entry(id = 4, english = "A", progress = 5),
                entry(id = 5, english = "Alpha", progress = 0),
            )
        val result = LibrarySort.sort(entries, LibrarySortMode.PROGRESS)
        assertEquals(listOf(3, 4, 1, 5, 2), result.map { it.id })
    }

    @Test
    fun scoreSortsDescendingWithNullsLastAndTitleTieBreak() {
        val entries =
            listOf(
                entry(id = 1, english = "B", score = 8.0),
                entry(id = 2, english = "A", score = null),
                entry(id = 3, english = "Z", score = 9.0),
                entry(id = 4, english = "A", score = 8.0),
                entry(id = 5, english = "B", score = null),
            )
        val result = LibrarySort.sort(entries, LibrarySortMode.SCORE)
        assertEquals(listOf(3, 4, 1, 2, 5), result.map { it.id })
    }

    @Test
    fun updatedSortsDescendingWithNullsLastAndTitleTieBreak() {
        val entries =
            listOf(
                entry(id = 1, english = "B", updatedAt = 200L),
                entry(id = 2, english = "A", updatedAt = null),
                entry(id = 3, english = "Z", updatedAt = 300L),
                entry(id = 4, english = "A", updatedAt = 200L),
                entry(id = 5, english = "B", updatedAt = null),
            )
        val result = LibrarySort.sort(entries, LibrarySortMode.UPDATED)
        assertEquals(listOf(3, 4, 1, 2, 5), result.map { it.id })
    }

    @Test
    fun equalScoreAndTitleTieBreakById() {
        val entries =
            listOf(
                entry(id = 8, english = "Empate", score = 7.0),
                entry(id = 2, english = "empate", score = 7.0),
                entry(id = 5, hasMedia = false, score = 7.0),
            )
        val result = LibrarySort.sort(entries, LibrarySortMode.SCORE)
        assertEquals(listOf(5, 2, 8), result.map { it.id })
    }
}
