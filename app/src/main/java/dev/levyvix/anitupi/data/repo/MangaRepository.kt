package dev.levyvix.anitupi.data.repo

import android.content.SharedPreferences
import dev.levyvix.anitupi.data.manga.MangaHistoryEntry
import kotlinx.serialization.builtins.ListSerializer

/** Local "Continuar lendo" history for manga chapters. */
class MangaRepository(
    prefs: SharedPreferences,
) : JsonStore<List<MangaHistoryEntry>>(
        prefs,
        "manga_history",
        ListSerializer(MangaHistoryEntry.serializer()),
        emptyList(),
    ) {
    companion object {
        const val MAX_ENTRIES = 30
    }

    @Synchronized
    fun record(entry: MangaHistoryEntry) {
        val updated = entry.copy(updatedAt = System.currentTimeMillis())
        val next =
            (state.value.filterNot { it.mangaId == updated.mangaId } + updated)
                .sortedByDescending { it.updatedAt }
                .take(MAX_ENTRIES)
        save(next)
    }

    fun find(mangaId: String): MangaHistoryEntry? = state.value.firstOrNull { it.mangaId == mangaId }

    @Synchronized
    fun remove(entry: MangaHistoryEntry) = save(state.value.filterNot { it.mangaId == entry.mangaId })

    @Synchronized
    fun clear() = save(emptyList())
}
