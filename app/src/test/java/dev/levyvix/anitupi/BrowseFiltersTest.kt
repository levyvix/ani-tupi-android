package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.BrowseFilters
import dev.levyvix.anitupi.data.anilist.BrowsePaging
import dev.levyvix.anitupi.data.anilist.BrowsePreset
import dev.levyvix.anitupi.data.anilist.BrowseSort
import dev.levyvix.anitupi.data.anilist.MediaFormat
import dev.levyvix.anitupi.data.anilist.MediaSeason
import dev.levyvix.anitupi.data.anilist.MediaStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BrowseFiltersTest {
    @Test
    fun seasonFollowsAniListCalendar() {
        assertEquals(MediaSeason.WINTER, MediaSeason.forMonth(1))
        assertEquals(MediaSeason.WINTER, MediaSeason.forMonth(3))
        assertEquals(MediaSeason.SPRING, MediaSeason.forMonth(4))
        assertEquals(MediaSeason.SPRING, MediaSeason.forMonth(6))
        assertEquals(MediaSeason.SUMMER, MediaSeason.forMonth(7))
        assertEquals(MediaSeason.SUMMER, MediaSeason.forMonth(9))
        assertEquals(MediaSeason.FALL, MediaSeason.forMonth(10))
        assertEquals(MediaSeason.FALL, MediaSeason.forMonth(12))
    }

    @Test
    fun presetsMapToExpectedFilters() {
        val date = LocalDate.of(2026, 12, 22)
        assertEquals(
            BrowseFilters(sort = BrowseSort.TRENDING),
            BrowseFilters.forPreset(BrowsePreset.TRENDING, date),
        )
        assertEquals(
            BrowseFilters(
                sort = BrowseSort.POPULARITY,
                season = MediaSeason.FALL,
                year = 2026,
            ),
            BrowseFilters.forPreset(BrowsePreset.SEASONAL, date),
        )
        assertEquals(
            BrowseFilters(
                sort = BrowseSort.POPULARITY,
                status = MediaStatus.RELEASING,
            ),
            BrowseFilters.forPreset(BrowsePreset.AIRING, date),
        )
        assertEquals(
            BrowseFilters(sort = BrowseSort.POPULARITY),
            BrowseFilters.forPreset(BrowsePreset.EXPLORE, date),
        )
    }

    @Test
    fun presetParsingFallsBackToExplore() {
        assertEquals(BrowsePreset.TRENDING, BrowsePreset.fromRoute("trending"))
        assertEquals(BrowsePreset.SEASONAL, BrowsePreset.fromRoute("seasonal"))
        assertEquals(BrowsePreset.AIRING, BrowsePreset.fromRoute("airing"))
        assertEquals(BrowsePreset.EXPLORE, BrowsePreset.fromRoute("explore"))
        assertEquals(BrowsePreset.EXPLORE, BrowsePreset.fromRoute(null))
        assertEquals(BrowsePreset.EXPLORE, BrowsePreset.fromRoute("desconhecido"))
    }

    @Test
    fun selectingSeasonDefaultsToCurrentYear() {
        val filters = BrowseFilters().withSeason(MediaSeason.SPRING, currentYear = 2026)
        assertEquals(MediaSeason.SPRING, filters.season)
        assertEquals(2026, filters.year)
    }

    @Test
    fun selectingSeasonKeepsChosenYear() {
        val filters = BrowseFilters(season = MediaSeason.WINTER, year = 2020)
        val changed = filters.withSeason(MediaSeason.SUMMER, currentYear = 2026)
        assertEquals(MediaSeason.SUMMER, changed.season)
        assertEquals(2020, changed.year)
        assertEquals(null, filters.withSeason(null, currentYear = 2026).season)
    }

    @Test
    fun clearingYearAlsoClearsSeason() {
        val filters =
            BrowseFilters(
                season = MediaSeason.FALL,
                year = 2026,
                format = MediaFormat.TV,
                status = MediaStatus.RELEASING,
                genre = "Action",
            )
        val changed = filters.withYear(null)
        assertEquals(null, changed.year)
        assertEquals(null, changed.season)
        assertEquals(MediaFormat.TV, changed.format)
        assertEquals(MediaStatus.RELEASING, changed.status)
        assertEquals("Action", changed.genre)
        assertEquals(
            BrowseFilters(year = 2026, format = MediaFormat.TV),
            BrowseFilters(format = MediaFormat.TV).withYear(2026),
        )
    }

    @Test
    fun activeFiltersFlagIgnoresSort() {
        assertFalse(BrowseFilters(sort = BrowseSort.TRENDING).hasActiveFilters)
        assertTrue(BrowseFilters(year = 2026).hasActiveFilters)
        assertTrue(BrowseFilters(format = MediaFormat.MOVIE).hasActiveFilters)
        assertTrue(BrowseFilters(status = MediaStatus.FINISHED).hasActiveFilters)
        assertTrue(BrowseFilters(genre = "Comedy").hasActiveFilters)
    }

    @Test
    fun summaryDescribesSelectedFilters() {
        assertEquals("Todos os animes", BrowseFilters().summary())
        assertEquals(
            "Outono 2026 · TV · Em lançamento · Ação",
            BrowseFilters(
                season = MediaSeason.FALL,
                year = 2026,
                format = MediaFormat.TV,
                status = MediaStatus.RELEASING,
                genre = "Action",
            ).summary(),
        )
        assertEquals("2020 · Aventura", BrowseFilters(year = 2020, genre = "Adventure").summary())
    }

    @Test
    fun pagingAppendsNewItemsAndDropsDuplicates() {
        val first = listOf(media(1), media(2), media(3))
        val second = listOf(media(3), media(4), media(5))
        assertEquals(
            listOf(1, 2, 3, 4, 5),
            BrowsePaging.append(first, second).map { it.id },
        )
    }

    @Test
    fun pagingDeduplicatesIncomingWhenListStartsEmpty() {
        assertEquals(
            listOf(1, 2),
            BrowsePaging.append(emptyList(), listOf(media(1), media(1), media(2))).map { it.id },
        )
    }

    private fun media(id: Int) = AlMedia(id = id)
}
