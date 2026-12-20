package dev.levyvix.anitupi.playback

import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.RelatedAnime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackRequest(
    val animeTitle: String,
    val animeUrl: String,
    val source: String,
    val episodes: List<Episode>,
    val startIndex: Int,
    val anilistId: Int? = null,
    val cover: String? = null,
    val totalEpisodes: Int = 0,
    val offline: Boolean = false,
    /** Episode candidates per "season-number", ordered by the official source priority. */
    val episodeCandidates: Map<String, List<Episode>> = emptyMap(),
    /** Anime sequels offered when the last available episode finishes. */
    val sequels: List<RelatedAnime> = emptyList(),
)

/** Hand-off between the detail screen and the player screen. */
class PlaybackSession {
    private val _request = MutableStateFlow<PlaybackRequest?>(null)
    val request: StateFlow<PlaybackRequest?> = _request.asStateFlow()

    fun play(request: PlaybackRequest) {
        _request.value = request
    }

    fun clear() {
        _request.value = null
    }
}
