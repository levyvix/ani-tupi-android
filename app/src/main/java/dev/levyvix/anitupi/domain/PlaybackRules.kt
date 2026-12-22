package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.playback.PlaybackRequest

/** Pure player queue rules shared by the player ViewModel and tests. */
object PlaybackRules {
    /**
     * Merges an online episode catalog with the episodes that are already downloaded,
     * keeping the clicked episode at its sorted position. Returns the updated request
     * and the new episode index, or null when the catalog belongs to another anime or
     * no longer contains the episode.
     */
    fun mergeOfflineCatalog(
        currentRequest: PlaybackRequest,
        request: PlaybackRequest,
        resolvedEpisode: Episode,
        catalog: List<Episode>,
    ): Pair<PlaybackRequest, Int>? {
        if (currentRequest.source != request.source || currentRequest.animeUrl != request.animeUrl) return null
        val mergedByNumber = LinkedHashMap<Int, Episode>()
        for (catalogEpisode in catalog) mergedByNumber[catalogEpisode.number] = catalogEpisode
        val currentByNumber = currentRequest.episodes.associateBy { it.number }
        for (number in request.offlineEpisodeNumbers) {
            currentByNumber[number]?.let { mergedByNumber[number] = it }
        }
        val merged = mergedByNumber.values.sortedBy { it.number }
        val index = merged.indexOfFirst { it.number == resolvedEpisode.number }
        if (index < 0) return null
        return currentRequest.copy(episodes = merged) to index
    }
}
