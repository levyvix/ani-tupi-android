package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.Episode

/**
 * Pure helpers for audio variants in an episode list, mirroring [SearchFilter] for
 * sources. Keeps variant selection logic testable without the ViewModel.
 */
object EpisodeFilter {
    fun audioOf(episode: Episode): String? = AudioTrack.normalize(episode.audio)

    /** Distinct audio variants present, legendado first then dublado. */
    fun available(episodes: List<Episode>): List<String> {
        val present = episodes.mapNotNull { audioOf(it) }.toSet()
        if (present.isEmpty()) return emptyList()
        return AudioTrack.OPTIONS.filter { it in present } +
            present.filterNot { it in AudioTrack.OPTIONS }.sorted()
    }

    fun hasDualAudio(available: Collection<String>): Boolean {
        val normalized = available.mapNotNull { AudioTrack.normalize(it) }.toSet()
        return AudioTrack.LEGENDADO in normalized && AudioTrack.DUBLADO in normalized
    }

    /**
     * Effective audio for [available]: keeps [preferred] when still offered, otherwise
     * falls back to legendado and then to the first variant.
     */
    fun preferred(
        available: List<String>,
        preferred: String?,
    ): String? {
        if (available.isEmpty()) return null
        val wanted = AudioTrack.normalize(preferred)
        if (wanted != null && wanted in available) return wanted
        return if (AudioTrack.LEGENDADO in available) AudioTrack.LEGENDADO else available.first()
    }

    /** Keeps only episodes of [audio]; null audio returns the list unchanged. */
    fun byAudio(
        episodes: List<Episode>,
        audio: String?,
    ): List<Episode> {
        val wanted = AudioTrack.normalize(audio) ?: return episodes
        return episodes.filter { audioOf(it) == wanted }
    }
}
