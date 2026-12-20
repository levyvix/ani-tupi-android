package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.model.SearchHistory
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {
    @Test
    fun recordsLatestFirst() {
        val history = SearchHistory.record(listOf("Frieren", "Dandadan"), "One Piece")
        assertEquals(listOf("One Piece", "Frieren", "Dandadan"), history)
    }

    @Test
    fun trimsQueryAndIgnoresBlank() {
        assertEquals(listOf("Frieren"), SearchHistory.record(emptyList(), "  Frieren  "))
        assertEquals(listOf("Frieren"), SearchHistory.record(listOf("Frieren"), "   "))
        assertEquals(emptyList<String>(), SearchHistory.record(emptyList(), ""))
    }

    @Test
    fun deduplicatesCaseInsensitivelyKeepingNewestCasing() {
        val history = SearchHistory.record(listOf("Frieren", "Dandadan", "One Piece"), "frieren")
        assertEquals(listOf("frieren", "Dandadan", "One Piece"), history)
    }

    @Test
    fun capsAtLimit() {
        val existing = (1..8).map { "Anime $it" }
        val history = SearchHistory.record(existing, "Novo")
        assertEquals(8, history.size)
        assertEquals("Novo", history.first())
        assertEquals("Anime 7", history.last())
        assertEquals(listOf("C", "A"), SearchHistory.record(listOf("A", "B"), "C", limit = 2))
        assertEquals(listOf("Novo"), SearchHistory.record(listOf("A"), "Novo", limit = 1))
    }

    @Test
    fun removesCaseInsensitively() {
        val existing = listOf("Frieren", "Dandadan", "One Piece")
        assertEquals(listOf("Dandadan", "One Piece"), SearchHistory.remove(existing, "frieren"))
        assertEquals(existing, SearchHistory.remove(existing, "inexistente"))
        assertEquals(existing, SearchHistory.remove(existing, "  "))
    }
}
