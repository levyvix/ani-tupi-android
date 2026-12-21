package dev.levyvix.anitupi.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.levyvix.anitupi.AniTupiApp
import dev.levyvix.anitupi.data.model.AppSettings
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.download.Downloads
import dev.levyvix.anitupi.playback.PlaybackProgress
import dev.levyvix.anitupi.playback.PlaybackRequest
import dev.levyvix.anitupi.playback.TrackingPolicy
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
        /** Saved position for the current episode, used when the player is (re)created. */
        val resumePositionMs: Long = 0L,
        /** Set when the last available episode ends and the anime has sequels. */
        val showSequelOffer: Boolean = false,
    ) {
        val currentSource: PlayerSource? get() = sources.getOrNull(sourceIndex)
        val hasNext: Boolean get() = request != null && episodeIndex < request.episodes.lastIndex
        val hasPrev: Boolean get() = episodeIndex > 0
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val settings: StateFlow<AppSettings> = container.settings.state

    private var loadJob: Job? = null
    private var lastKnownPositionMs = 0L
    private var lastSavedPositionMs = 0L
    private var lastSavedDurationMs = 0L
    private var lastPositionSaveAt = 0L

    init {
        viewModelScope.launch {
            container.playback.request.collect { request ->
                if (request != null) start(request)
            }
        }
    }

    private fun start(request: PlaybackRequest) {
        val index = request.startIndex.coerceIn(0, (request.episodes.size - 1).coerceAtLeast(0))
        val defaultSpeed =
            container.settings.state.value.defaultPlaybackSpeed
                .coerceIn(MIN_SPEED, MAX_SPEED)
        _state.value = State(request = request, episodeIndex = index, playbackSpeed = defaultSpeed)
        loadCurrent()
    }

    private fun loadCurrent(resumeOverrideMs: Long? = null) {
        val s = _state.value
        val request = s.request ?: return
        val episode = request.episodes.getOrNull(s.episodeIndex) ?: return
        loadJob?.cancel()
        val history = rememberCurrentEpisode(request, episode)
        val episodeKey = PlaybackProgress.episodeKey(episode.season, episode.number)
        val resumeMs =
            resumeOverrideMs?.takeIf { it > 0L }
                ?: history.episodePositionsMs[episodeKey]
                ?: 0L
        lastKnownPositionMs = resumeMs
        lastSavedPositionMs = resumeMs
        lastSavedDurationMs = history.episodeDurationsMs[episodeKey] ?: 0L
        lastPositionSaveAt = 0L
        _state.value =
            s.copy(
                episode = episode,
                loading = true,
                error = null,
                sources = emptyList(),
                sourceIndex = 0,
                attempt = s.attempt + 1,
                resumePositionMs = resumeMs,
                showSequelOffer = false,
            )
        viewModelScope.launch {
            try {
                val sources =
                    if (request.offline) {
                        listOf(PlayerSource(episode.url))
                    } else {
                        withContext(Dispatchers.IO) {
                            val offline =
                                Downloads.findCompletedEpisode(
                                    context = getApplication(),
                                    source = request.source,
                                    animeTitle = request.animeTitle,
                                    animeUrl = request.animeUrl,
                                    anilistId = request.anilistId,
                                    episodeNumber = episode.number,
                                    audio = episode.audio,
                                )
                            if (offline != null) {
                                return@withContext listOf(
                                    PlayerSource(
                                        url = offline.url,
                                        headers = offline.headers,
                                        mimeType = offline.mimeType,
                                    ),
                                )
                            }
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

    /** Remembers the episode being opened without marking it as watched yet. */
    private fun rememberCurrentEpisode(
        request: PlaybackRequest,
        episode: Episode,
    ): HistoryEntry {
        val tracking = TrackingPolicy.shouldTrack(container.settings.state.value.incognito)
        val existing = if (tracking) container.history.find(request.source, request.animeUrl) else null
        val base =
            existing ?: HistoryEntry(
                animeTitle = request.animeTitle,
                animeUrl = request.animeUrl,
                source = request.source,
            )
        val updated =
            base.copy(
                animeTitle = request.animeTitle,
                animeUrl = request.animeUrl,
                source = request.source,
                anilistId = request.anilistId ?: base.anilistId,
                cover = request.cover ?: base.cover,
                episodeNumber = episode.number,
                episodeTitle = episode.title,
                episodeUrl = episode.url,
                totalEpisodes = request.totalEpisodes.takeIf { it > 0 } ?: base.totalEpisodes,
            )
        if (tracking) container.history.upsert(updated)
        return updated
    }

    /** Called periodically by the player loop to persist progress and detect the 70% mark. */
    fun onPlaybackProgress(
        positionMs: Long,
        durationMs: Long,
    ) {
        val s = _state.value
        val request = s.request ?: return
        val episode = s.episode ?: return
        if (positionMs < 0L) return
        lastKnownPositionMs = positionMs
        if (PlaybackProgress.shouldMarkWatched(positionMs, durationMs)) {
            markWatchedIfNeeded(request, episode)
        }
        if (positionMs == lastSavedPositionMs && durationMs <= lastSavedDurationMs) return
        val now = SystemClock.elapsedRealtime()
        if (lastPositionSaveAt > 0L && now - lastPositionSaveAt < POSITION_SAVE_INTERVAL_MS) return
        savePosition(request, episode, positionMs, durationMs)
        lastSavedPositionMs = positionMs
        lastSavedDurationMs = durationMs
        lastPositionSaveAt = now
    }

    /** Immediate save for the current episode (pause, app background, back). */
    fun saveCurrentPlaybackPosition(
        positionMs: Long,
        durationMs: Long = 0L,
    ) {
        val s = _state.value
        if (s.request == null || s.episode == null || positionMs < 0L) return
        lastKnownPositionMs = positionMs
        savePosition(s.request, s.episode, positionMs, durationMs)
    }

    /** Immediate save for a specific episode; used when the player is disposed during episode changes. */
    fun savePlaybackPosition(
        request: PlaybackRequest?,
        episode: Episode?,
        positionMs: Long,
        durationMs: Long = 0L,
    ) {
        if (request == null || episode == null || positionMs < 0L) return
        savePosition(request, episode, positionMs, durationMs)
    }

    private fun savePosition(
        request: PlaybackRequest,
        episode: Episode,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (!TrackingPolicy.shouldTrack(container.settings.state.value.incognito)) return
        val key = PlaybackProgress.episodeKey(episode.season, episode.number)
        container.history.savePosition(
            source = request.source,
            animeUrl = request.animeUrl,
            episodeKey = key,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
        )
    }

    private fun markWatchedIfNeeded(
        request: PlaybackRequest,
        episode: Episode,
    ) {
        if (!TrackingPolicy.shouldTrack(container.settings.state.value.incognito)) return
        if (!container.history.markWatched(request.source, request.animeUrl, episode.number)) return
        val entry = container.history.find(request.source, request.animeUrl)
        val anilistId =
            request.anilistId
                ?: entry?.anilistId
                ?: container.anilistRepo.findMediaId(request.animeTitle)
                ?: return
        val totalEpisodes =
            request.totalEpisodes.takeIf { it > 0 }
                ?: entry?.totalEpisodes?.takeIf { it > 0 }
        container.anilistRepo.queueWatched(
            mediaId = anilistId,
            episode = episode.number,
            totalEpisodes = totalEpisodes,
        )
        container.appScope.launch {
            container.anilistRepo.syncPending()
        }
    }

    /** Marks the episode watched when playback reaches the end (e.g. duration unknown). */
    fun onPlaybackEnded() {
        val s = _state.value
        val request = s.request ?: return
        val episode = s.episode ?: return
        markWatchedIfNeeded(request, episode)
        if (container.settings.state.value.autoNext) {
            nextEpisode()
        } else {
            _state.value = s.copy(notice = "Episódio finalizado")
        }
    }

    fun retry() = loadCurrent(resumeOverrideMs = lastKnownPositionMs)

    fun nextEpisode() {
        val s = _state.value
        val request = s.request ?: return
        if (s.episodeIndex >= request.episodes.lastIndex) {
            val hasSequels = request.sequels.isNotEmpty()
            _state.value =
                s.copy(
                    showSequelOffer = hasSequels,
                    notice = if (hasSequels) null else "Você chegou ao último episódio disponível",
                )
            return
        }
        _state.value = s.copy(episodeIndex = s.episodeIndex + 1)
        loadCurrent()
    }

    fun dismissSequelOffer() {
        _state.value = _state.value.copy(showSequelOffer = false)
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
        val sameEpisode = index == s.episodeIndex
        _state.value = s.copy(episodeIndex = index)
        loadCurrent(resumeOverrideMs = if (sameEpisode) lastKnownPositionMs else null)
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
                    resumePositionMs = lastKnownPositionMs.coerceAtLeast(0L),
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
                    resumePositionMs = lastKnownPositionMs.coerceAtLeast(0L),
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
        const val POSITION_SAVE_INTERVAL_MS = 2_000L
        val SPEED_OPTIONS = listOf(1f, 1.25f, 1.5f, 1.75f, 2f, 2.25f, 2.5f)
    }

    fun clearErrorAndRetry() {
        _state.value = _state.value.copy(error = null)
        loadCurrent(resumeOverrideMs = lastKnownPositionMs)
    }
}
