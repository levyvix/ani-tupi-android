package dev.levyvix.anitupi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.levyvix.anitupi.AniTupiApp
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.playback.PlaybackRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val container = (application as AniTupiApp).container

    data class State(
        val request: PlaybackRequest? = null,
        val episodeIndex: Int = 0,
        val episode: Episode? = null,
        val sources: List<PlayerSource> = emptyList(),
        val sourceIndex: Int = 0,
        val loading: Boolean = false,
        val error: String? = null,
        val notice: String? = null,
        val attempt: Int = 0,
        val playbackSpeed: Float = 1f,
    ) {
        val currentSource: PlayerSource? get() = sources.getOrNull(sourceIndex)
        val hasNext: Boolean get() = request != null && episodeIndex < request.episodes.lastIndex
        val hasPrev: Boolean get() = episodeIndex > 0
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            container.playback.request.collect { request ->
                if (request != null) start(request)
            }
        }
    }

    private fun start(request: PlaybackRequest) {
        val index = request.startIndex.coerceIn(0, (request.episodes.size - 1).coerceAtLeast(0))
        _state.value = State(request = request, episodeIndex = index)
        loadCurrent()
    }

    private fun loadCurrent() {
        val s = _state.value
        val request = s.request ?: return
        val episode = request.episodes.getOrNull(s.episodeIndex) ?: return
        loadJob?.cancel()
        _state.value =
            s.copy(
                episode = episode,
                loading = true,
                error = null,
                sources = emptyList(),
                sourceIndex = 0,
                attempt = s.attempt + 1,
            )
        viewModelScope.launch {
            // History + AniList progress update run alongside source resolution.
            launch(Dispatchers.IO) { updateProgress(request, episode) }
            try {
                val sources =
                    if (request.offline) {
                        listOf(PlayerSource(episode.url))
                    } else {
                        withContext(Dispatchers.IO) {
                            val key = "${episode.season}-${episode.number}"
                            val candidates =
                                request.episodeCandidates[key]?.takeIf { it.isNotEmpty() }
                                    ?: listOf(episode)
                            val collected = mutableListOf<PlayerSource>()
                            // Same fallback as ani-tupi: try each source that has this episode,
                            // in the official priority order, until one yields a playable URL.
                            for (candidate in candidates) {
                                try {
                                    val found = container.anime.playerSources(candidate.source, candidate.url)
                                    if (found.isNotEmpty()) {
                                        collected.addAll(
                                            found.map { source ->
                                                if (source.mimeType != null || source.url.contains("m3u8")) {
                                                    source
                                                } else {
                                                    source.copy(mimeType = Http.detectMimeType(source.url, source.headers))
                                                }
                                            },
                                        )
                                        break
                                    }
                                } catch (_: Exception) {
                                    // try the next source in priority order
                                }
                            }
                            collected
                        }
                    }
                if (sources.isEmpty()) {
                    _state.value =
                        _state.value.copy(
                            loading = false,
                            error = "Nenhuma fonte reproduzível encontrada para este episódio",
                        )
                } else {
                    _state.value =
                        _state.value.copy(
                            loading = false,
                            sources = sources,
                            sourceIndex = 0,
                            error = null,
                        )
                }
            } catch (e: Exception) {
                _state.value =
                    _state.value.copy(
                        loading = false,
                        error = e.message ?: "Falha ao extrair o vídeo",
                    )
            }
        }
    }

    private suspend fun updateProgress(
        request: PlaybackRequest,
        episode: Episode,
    ) {
        val existing = container.history.find(request.source, request.animeUrl)
        val watched = ((existing?.watchedEpisodes ?: emptyList()) + episode.number).distinct().sorted()
        container.history.upsert(
            HistoryEntry(
                animeTitle = request.animeTitle,
                animeUrl = request.animeUrl,
                source = request.source,
                anilistId = request.anilistId,
                cover = request.cover,
                episodeNumber = episode.number,
                episodeTitle = episode.title,
                episodeUrl = episode.url,
                totalEpisodes = request.totalEpisodes,
                watchedEpisodes = watched,
            ),
        )
        val anilistId = request.anilistId ?: return
        container.anilistRepo.recordWatched(
            mediaId = anilistId,
            episode = episode.number,
            totalEpisodes = request.totalEpisodes.takeIf { it > 0 },
        )
    }

    fun retry() = loadCurrent()

    fun nextEpisode() {
        val s = _state.value
        val request = s.request ?: return
        if (s.episodeIndex >= request.episodes.lastIndex) {
            _state.value = s.copy(notice = "Você chegou ao último episódio disponível")
            return
        }
        _state.value = s.copy(episodeIndex = s.episodeIndex + 1)
        loadCurrent()
    }

    fun previousEpisode() {
        val s = _state.value
        if (s.episodeIndex <= 0) return
        _state.value = s.copy(episodeIndex = s.episodeIndex - 1)
        loadCurrent()
    }

    fun playEpisodeAt(index: Int) {
        val s = _state.value
        val request = s.request ?: return
        if (index !in request.episodes.indices) return
        _state.value = s.copy(episodeIndex = index)
        loadCurrent()
    }

    fun tryNextSource() {
        val s = _state.value
        if (s.sourceIndex + 1 < s.sources.size) {
            _state.value =
                s.copy(
                    sourceIndex = s.sourceIndex + 1,
                    error = null,
                    attempt = s.attempt + 1,
                    notice = "Tentando fonte alternativa…",
                )
        } else if (s.hasNext) {
            nextEpisode()
        } else {
            _state.value = s.copy(error = "Nenhuma outra fonte disponível para este episódio")
        }
    }

    fun onPlayerError(message: String) {
        val s = _state.value
        if (s.sourceIndex + 1 < s.sources.size) {
            _state.value =
                s.copy(
                    sourceIndex = s.sourceIndex + 1,
                    attempt = s.attempt + 1,
                    notice = "Falha na fonte, tentando a próxima…",
                    error = null,
                )
        } else {
            _state.value = s.copy(error = message)
        }
    }

    fun clearNotice() {
        _state.value = _state.value.copy(notice = null)
    }

    fun showNotice(text: String) {
        _state.value = _state.value.copy(notice = text)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        _state.value = _state.value.copy(playbackSpeed = clamped)
    }

    companion object {
        const val MIN_SPEED = 1f
        const val MAX_SPEED = 2.5f
        val SPEED_OPTIONS = listOf(1f, 1.25f, 1.5f, 1.75f, 2f, 2.25f, 2.5f)
    }

    fun clearErrorAndRetry() {
        _state.value = _state.value.copy(error = null)
        loadCurrent()
    }
}
