package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.AnimeSource
import dev.levyvix.anitupi.data.model.SearchHit

/**
 * Pure helpers for filtering grouped search results by source, without touching how
 * results are collected or merged.
 */
object SearchFilter {
    /**
     * Returns [hits] unchanged when [source] is null or blank. Otherwise keeps only hits
     * that have at least one linked [AnimeSource] whose `source` matches [source].
     * Order is preserved and the input is never mutated.
     */
    fun bySource(
        hits: List<SearchHit>,
        source: String?,
    ): List<SearchHit> {
        if (source.isNullOrBlank()) return hits
        return hits.filter { hit -> hit.sources.any { it.source == source } }
    }

    /**
     * Distinct source names present in [hits], ordered by first appearance across hits
     * (and within each hit's sources). Deterministic for a given input list.
     */
    fun availableSources(hits: List<SearchHit>): List<String> {
        val seen = LinkedHashSet<String>()
        hits.forEach { hit -> hit.sources.forEach { source -> seen.add(source.source) } }
        return seen.toList()
    }
}
