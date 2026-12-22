package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.ScrapedEpisodes

/** Pure rules for normalizing scraped episode batches. */
object EpisodeRules {
    fun isValid(batch: ScrapedEpisodes): Boolean =
        batch.source.isNotBlank() && batch.titles.size == batch.urls.size && batch.urls.all { it.startsWith("http") }

    fun normalizeEpisodes(
        batches: List<ScrapedEpisodes>,
        source: String,
        fallbackSeason: Int = 1,
        fallbackAudio: String? = null,
    ): List<Episode> {
        val result = LinkedHashMap<Triple<Int, Int, String?>, Episode>()
        for (batch in batches) {
            if (batch.source.isBlank()) continue
            val audio = AudioTrack.normalize(batch.audio) ?: AudioTrack.normalize(fallbackAudio)
            val size = minOf(batch.titles.size, batch.urls.size)
            for (i in 0 until size) {
                val title = batch.titles[i]
                val url = batch.urls[i]
                if (!url.startsWith("http")) continue
                val number = TextUtils.episodeNumber(title) ?: continue
                val titleSeason = TextUtils.seasonNumber(title)
                val season =
                    when {
                        batch.season > 1 -> batch.season
                        titleSeason > 1 -> titleSeason
                        else -> fallbackSeason.coerceAtLeast(1)
                    }
                val key = Triple(season, number, audio)
                if (key !in result) {
                    result[key] =
                        Episode(
                            number = number,
                            title = title.trim(),
                            url = url,
                            source = source.ifBlank { batch.source },
                            season = season,
                            audio = audio,
                        )
                }
            }
        }
        return result.values.sortedWith(compareBy({ it.season }, { it.number }))
    }
}
