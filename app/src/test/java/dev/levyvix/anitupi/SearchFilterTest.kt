package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.AnimeSource
import dev.levyvix.anitupi.data.model.SearchFilter
import dev.levyvix.anitupi.data.model.SearchHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilterTest {
    private fun hit(
        title: String,
        vararg sources: String,
    ) = SearchHit(
        title = title,
        normalizedTitle = title.lowercase(),
        sources = sources.map { AnimeSource(url = "https://example.com/$title/$it", source = it) },
    )

    @Test
    fun nullOrBlankSourceReturnsHitsUnchanged() {
        val hits = listOf(hit("Frieren", "sourceA"), hit("Dandadan", "sourceB"))
        assertSame(hits, SearchFilter.bySource(hits, null))
        assertSame(hits, SearchFilter.bySource(hits, ""))
        assertSame(hits, SearchFilter.bySource(hits, "   "))
        assertTrue(SearchFilter.bySource(emptyList(), "sourceA").isEmpty())
    }

    @Test
    fun filtersSingleSourceHits() {
        val hits = listOf(hit("Frieren", "sourceA"), hit("Dandadan", "sourceB"))
        val result = SearchFilter.bySource(hits, "sourceA")
        assertEquals(listOf("Frieren"), result.map { it.title })
    }

    @Test
    fun keepsMultiSourceHitsMatchingAnyLinkedSource() {
        val hits =
            listOf(
                hit("Frieren", "sourceA", "sourceB"),
                hit("Dandadan", "sourceB"),
                hit("Bleach", "sourceC"),
            )
        assertEquals(listOf("Frieren"), SearchFilter.bySource(hits, "sourceA").map { it.title })
        assertEquals(listOf("Frieren", "Dandadan"), SearchFilter.bySource(hits, "sourceB").map { it.title })
        assertEquals(listOf("Bleach"), SearchFilter.bySource(hits, "sourceC").map { it.title })
    }

    @Test
    fun returnsEmptyWhenNoHitMatchesSource() {
        val hits = listOf(hit("Frieren", "sourceA"), hit("Dandadan", "sourceB"))
        assertTrue(SearchFilter.bySource(hits, "sourceZ").isEmpty())
    }

    @Test
    fun preservesOrderAndDoesNotMutateInput() {
        val hits = listOf(hit("Zoro", "sourceA"), hit("Alpha", "sourceA"), hit("Mid", "sourceB"))
        val snapshot = hits.toList()
        assertEquals(listOf("Zoro", "Alpha"), SearchFilter.bySource(hits, "sourceA").map { it.title })
        assertEquals(snapshot, hits)
    }

    @Test
    fun availableSourcesDeduplicatesAndKeepsFirstAppearanceOrder() {
        val hits =
            listOf(
                hit("Frieren", "sourceB", "sourceA"),
                hit("Dandadan", "sourceA", "sourceC"),
                hit("Bleach", "sourceB"),
            )
        assertEquals(listOf("sourceB", "sourceA", "sourceC"), SearchFilter.availableSources(hits))
        // Same input produces the same order every time.
        assertEquals(
            SearchFilter.availableSources(hits),
            SearchFilter.availableSources(hits),
        )
    }

    @Test
    fun availableSourcesOnEmptyListIsEmpty() {
        assertTrue(SearchFilter.availableSources(emptyList()).isEmpty())
    }
}
