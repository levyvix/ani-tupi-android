package dev.levyvix.anitupi.data.model

import dev.levyvix.anitupi.data.anilist.AlListEntry
import java.text.Normalizer
import java.util.Locale

/** Filtro de texto da biblioteca do AniList, insensível a maiúsculas e acentos. */
object LibraryFilter {
    private val combiningMarks = Regex("\\p{M}+")
    private val spaces = Regex("\\s+")

    fun filter(
        entries: List<AlListEntry>,
        query: String,
    ): List<AlListEntry> {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return entries
        return entries.filter { entry -> matches(entry, normalizedQuery) }
    }

    private fun matches(
        entry: AlListEntry,
        normalizedQuery: String,
    ): Boolean {
        val media = entry.media ?: return false
        val titles =
            buildList {
                addAll(media.searchTitles)
                val display = media.displayTitle.trim()
                if (display.isNotEmpty()) add(display)
            }
        return titles.any { normalize(it).contains(normalizedQuery) }
    }

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed.replace(combiningMarks, "").replace(spaces, " ").trim()
    }
}
