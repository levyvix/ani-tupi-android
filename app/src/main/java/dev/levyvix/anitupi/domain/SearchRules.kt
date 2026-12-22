package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.AnimeSource
import dev.levyvix.anitupi.data.model.SearchHit

/** Pure rules for merging multi-source search results. */
object SearchRules {
    fun mergeHits(
        query: String,
        perPlugin: List<Pair<String, List<AnimeMetadata>>>,
    ): List<SearchHit> {
        // Iterate in plugin priority order so sources of the first plugin come first.
        val merged = LinkedHashMap<String, MutableList<AnimeMetadata>>()
        val titles = HashMap<String, String>()
        for ((_, metas) in perPlugin) {
            for (meta in metas) {
                if (meta.title.isBlank() || !meta.url.startsWith("http")) continue
                val key = TextUtils.normalizeTitleForDedup(meta.title)
                if (key.isEmpty()) continue
                val enriched =
                    meta.copy(
                        audio =
                            AudioTrack.resolve(
                                audio = meta.audio,
                                params = meta.params,
                                title = meta.title,
                                url = meta.url,
                            ),
                    )
                merged.getOrPut(key) { mutableListOf() }.add(enriched)
                if (key !in titles) titles[key] = meta.title
            }
        }
        return merged
            .map { (key, entries) ->
                val dedup = entries.distinctBy { Triple(it.source, it.url, it.audio) }
                SearchHit(
                    title = titles[key] ?: entries.first().title,
                    normalizedTitle = key,
                    sources = dedup.map { AnimeSource(it.url, it.source, it.params, it.audio) },
                )
            }.sortedByDescending { SearchRanking.rank(query, it.title) }
    }
}
