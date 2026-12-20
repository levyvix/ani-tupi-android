package dev.levyvix.anitupi.data.model

import dev.levyvix.anitupi.data.anilist.AlListEntry
import java.text.Normalizer
import java.util.Locale

enum class LibrarySortMode {
    DEFAULT,
    TITLE,
    PROGRESS,
    SCORE,
    UPDATED,
}

/** Ordenação da lista do AniList, sem alterar a lista original. */
object LibrarySort {
    private val combiningMarks = Regex("\\p{M}+")
    private val spaces = Regex("\\s+")

    private val titleComparator =
        compareBy<AlListEntry>(
            { titleKey(it) },
            { it.id },
        )

    private val progressComparator =
        compareByDescending<AlListEntry> { it.progress ?: 0 }
            .then(titleComparator)

    private val scoreComparator =
        Comparator<AlListEntry> { a, b -> compareNullableDescending(a.score, b.score) }
            .then(titleComparator)

    private val updatedComparator =
        Comparator<AlListEntry> { a, b -> compareNullableDescending(a.updatedAt, b.updatedAt) }
            .then(titleComparator)

    fun sort(
        entries: List<AlListEntry>,
        mode: LibrarySortMode,
    ): List<AlListEntry> =
        when (mode) {
            LibrarySortMode.DEFAULT -> entries.toList()
            LibrarySortMode.TITLE -> entries.sortedWith(titleComparator)
            LibrarySortMode.PROGRESS -> entries.sortedWith(progressComparator)
            LibrarySortMode.SCORE -> entries.sortedWith(scoreComparator)
            LibrarySortMode.UPDATED -> entries.sortedWith(updatedComparator)
        }

    private fun <T : Comparable<T>> compareNullableDescending(
        a: T?,
        b: T?,
    ): Int =
        when {
            a == null && b == null -> 0
            a == null -> 1
            b == null -> -1
            else -> b.compareTo(a)
        }

    private fun titleKey(entry: AlListEntry): String {
        val title = entry.media?.displayTitle.orEmpty()
        val decomposed = Normalizer.normalize(title.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed.replace(combiningMarks, "").replace(spaces, " ").trim()
    }
}
