package dev.levyvix.anitupi.playback

import dev.levyvix.anitupi.data.model.HistoryEntry

/** Pure formatting rules for the local watch-history screen. */
object HistorySummary {
    fun statusLabel(entry: HistoryEntry): String =
        if (PlaybackProgress.isCompleted(entry)) {
            "Concluído"
        } else {
            "Continuar no EP ${PlaybackProgress.continueEpisodeNumber(entry)}"
        }

    fun watchedLabel(entry: HistoryEntry): String? {
        val watched =
            entry.watchedEpisodes
                .filter { it > 0 }
                .distinct()
                .size
        val total = entry.totalEpisodes
        return when {
            total > 0 -> "$watched de $total ${episodeNoun(total)}"
            watched > 0 -> "$watched ${episodeNoun(watched)}"
            else -> null
        }
    }

    fun countLabel(count: Int): String = if (count == 1) "1 anime no histórico" else "$count animes no histórico"

    private fun episodeNoun(count: Int): String = if (count == 1) "episódio assistido" else "episódios assistidos"
}
