package dev.levyvix.anitupi.ui

import android.app.Application
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import dev.levyvix.anitupi.AppContainer
import dev.levyvix.anitupi.airing.AiringScheduler
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.anilist.BrowseFilters
import dev.levyvix.anitupi.data.anilist.BrowsePaging
import dev.levyvix.anitupi.data.anilist.BrowsePreset
import dev.levyvix.anitupi.data.anilist.BrowseSort
import dev.levyvix.anitupi.data.anilist.MediaFormat
import dev.levyvix.anitupi.data.anilist.MediaSeason
import dev.levyvix.anitupi.data.anilist.MediaStatus
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AniListToken
import dev.levyvix.anitupi.data.model.AppSettings
import dev.levyvix.anitupi.data.model.DownloadedEpisode
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.IntroSkip
import dev.levyvix.anitupi.data.model.SearchHistory
import dev.levyvix.anitupi.data.model.SearchHit
import dev.levyvix.anitupi.data.model.TextUtils
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.data.plugins.ScraperPlugin
import dev.levyvix.anitupi.download.DownloadMeta
import dev.levyvix.anitupi.download.Downloads
import dev.levyvix.anitupi.playback.PlaybackProgress
import dev.levyvix.anitupi.playback.PlaybackRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeViewModel(
    private val container: AppContainer,
) : ViewModel() {
    data class State(
        val loading: Boolean = true,
        val refreshing: Boolean = false,
        val error: String? = null,
        val trending: List<AlMedia> = emptyList(),
        val seasonal: List<AlMedia> = emptyList(),
        val airing: List<AlMedia> = emptyList(),
        val randomPick: AlMedia? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val history: StateFlow<List<HistoryEntry>> = container.history.state
    val token: StateFlow<AniListToken?> = container.auth.state
    val updateState: StateFlow<dev.levyvix.anitupi.data.update.UpdateState> = container.updates.state
    val lists: StateFlow<Map<AlStatus, List<AlListEntry>>> = container.anilistRepo.lists
    val listsLoading: StateFlow<Boolean> = container.anilistRepo.loading

    data class NewEpisodeAnime(
        val entry: AlListEntry,
        val nextEpisode: Int,
        val aired: Int,
        val watched: Int,
        val airingAt: Long?,
        val finished: Boolean,
    ) {
        val behind: Int get() = (aired - watched).coerceAtLeast(0)
    }

    init {
        container.updates.silentCheckIfDue()
        refresh()
    }

    companion object {
        private const val NINETY_DAYS_SECONDS = 90L * 24 * 60 * 60
        private const val FINISHED_GRACE_DAYS = 60L
        private const val SECONDS_PER_DAY = 24L * 60 * 60

        /**
         * "Novos episódios" igual à aba do CLI, mas mostrando só os atrasados: animes
         * da lista Assistindo com próximo episódio agendado para os próximos 90 dias
         * que têm episódio já exibido não assistido, e animes finalizados há menos de
         * 60 dias que ainda não foram completados. Ordena do mais atrasado para o
         * menos atrasado; empates pelo próximo episódio a sair.
         */
        fun newEpisodeAnimes(
            entries: List<AlListEntry>,
            nowSeconds: Long = System.currentTimeMillis() / 1000,
        ): List<NewEpisodeAnime> =
            entries
                .filter { it.status == AlStatus.CURRENT.raw }
                .mapNotNull { entry ->
                    val media = entry.media ?: return@mapNotNull null
                    val watched = entry.progress ?: 0
                    val next = media.nextAiringEpisode
                    if (media.status == "RELEASING" && next != null) {
                        val airingAt = next.airingAt ?: return@mapNotNull null
                        if (airingAt <= nowSeconds || airingAt >= nowSeconds + NINETY_DAYS_SECONDS) {
                            return@mapNotNull null
                        }
                        val nextEpisode = next.episode ?: return@mapNotNull null
                        if (nextEpisode <= 0) return@mapNotNull null
                        val aired = (nextEpisode - 1).coerceAtLeast(0)
                        NewEpisodeAnime(
                            entry = entry,
                            nextEpisode = nextEpisode,
                            aired = aired,
                            watched = watched,
                            airingAt = airingAt,
                            finished = false,
                        )
                    } else if (media.status == "FINISHED") {
                        val total = media.episodes ?: return@mapNotNull null
                        if (watched >= total) return@mapNotNull null
                        val endDate = media.endDate ?: return@mapNotNull null
                        val year = endDate.year ?: return@mapNotNull null
                        val endEpoch =
                            runCatching {
                                java.time.LocalDate
                                    .of(year, endDate.month ?: 1, endDate.day ?: 1)
                                    .atStartOfDay(java.time.ZoneOffset.UTC)
                                    .toEpochSecond()
                            }.getOrNull() ?: return@mapNotNull null
                        val daysSinceEnd = (nowSeconds - endEpoch) / SECONDS_PER_DAY
                        if (daysSinceEnd >= FINISHED_GRACE_DAYS) return@mapNotNull null
                        NewEpisodeAnime(
                            entry = entry,
                            nextEpisode = total,
                            aired = total,
                            watched = watched,
                            airingAt = null,
                            finished = true,
                        )
                    } else {
                        null
                    }
                }.filter { it.behind > 0 }
                .sortedWith(
                    compareByDescending<NewEpisodeAnime> { it.behind }
                        .thenBy { it.airingAt ?: Long.MAX_VALUE }
                        .thenBy {
                            it.entry.media
                                ?.displayTitle
                                .orEmpty()
                        },
                )
    }

    fun refresh() {
        if (_state.value.refreshing) return
        _state.value = _state.value.copy(refreshing = true, error = null)
        viewModelScope.launch {
            try {
                val result =
                    withContext(Dispatchers.IO) {
                        // The three AniList feeds are independent; fetch them concurrently.
                        val trending = async { container.anilist.trending() }
                        val seasonal = async { container.anilist.popularThisSeason() }
                        val airing = async { container.anilist.airingNow() }
                        Triple(trending.await(), seasonal.await(), airing.await())
                    }
                _state.value =
                    _state.value.copy(
                        loading = false,
                        refreshing = false,
                        trending = result.first,
                        seasonal = result.second,
                        airing = result.third,
                    )
            } catch (e: Exception) {
                _state.value =
                    _state.value.copy(
                        loading = false,
                        refreshing = false,
                        error = e.message ?: "Não foi possível falar com o AniList",
                    )
            }
            if (container.anilistRepo.isLoggedIn) container.anilistRepo.refresh()
        }
    }

    /** Retries pending watch progress when the home screen becomes visible again. */
    fun syncPendingProgress() {
        if (!container.anilistRepo.isLoggedIn || !container.anilistRepo.hasPendingSync()) return
        viewModelScope.launch { container.anilistRepo.syncPending() }
    }

    fun surpriseMe(): AlMedia? {
        val pool = (_state.value.trending + _state.value.seasonal).distinctBy { it.id }
        if (pool.isEmpty()) return null
        val pick = pool.random()
        _state.value = _state.value.copy(randomPick = pick)
        return pick
    }

    fun clearRandomPick() {
        _state.value = _state.value.copy(randomPick = null)
    }
}

class BrowseViewModel(
    private val container: AppContainer,
    preset: BrowsePreset,
) : ViewModel() {
    data class State(
        val filters: BrowseFilters,
        val items: List<AlMedia> = emptyList(),
        val page: Int = 1,
        val hasNext: Boolean = false,
        val loading: Boolean = true,
        val loadingMore: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State(filters = BrowseFilters.forPreset(preset)))
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null
    private var generation = 0

    init {
        load(reset = true)
    }

    fun setSort(sort: BrowseSort) = updateFilters { it.copy(sort = sort) }

    fun setSeason(season: MediaSeason?) = updateFilters { it.withSeason(season, MediaSeason.currentYear()) }

    fun setYear(year: Int?) = updateFilters { it.withYear(year) }

    fun setFormat(format: MediaFormat?) = updateFilters { it.copy(format = format) }

    fun setStatus(status: MediaStatus?) = updateFilters { it.copy(status = status) }

    fun setGenre(genre: String?) = updateFilters { it.copy(genre = genre) }

    fun clearFilters() = updateFilters { BrowseFilters(sort = it.sort) }

    fun retry() {
        val current = _state.value
        if (current.loading || current.loadingMore) return
        if (current.items.isEmpty()) load(reset = true) else load(reset = false)
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.error != null || !current.hasNext) return
        load(reset = false)
    }

    private fun updateFilters(transform: (BrowseFilters) -> BrowseFilters) {
        val next = transform(_state.value.filters)
        if (next == _state.value.filters) return
        _state.value = _state.value.copy(filters = next)
        load(reset = true)
    }

    private fun load(reset: Boolean) {
        val filters = _state.value.filters
        val page = if (reset) 1 else _state.value.page + 1
        val requestGeneration =
            if (reset) {
                job?.cancel()
                generation += 1
                generation
            } else {
                generation
            }
        _state.value =
            if (reset) {
                _state.value.copy(
                    items = emptyList(),
                    page = 1,
                    hasNext = false,
                    loading = true,
                    loadingMore = false,
                    error = null,
                )
            } else {
                _state.value.copy(loadingMore = true, error = null)
            }
        job =
            viewModelScope.launch {
                val result = container.anilistRepo.browse(filters, page)
                if (requestGeneration != generation) return@launch
                result.fold(
                    onSuccess = { pageData ->
                        val current = _state.value
                        val items =
                            if (reset) {
                                pageData.items
                            } else {
                                BrowsePaging.append(current.items, pageData.items)
                            }
                        _state.value =
                            current.copy(
                                items = items,
                                page = page,
                                hasNext = pageData.hasNextPage,
                                loading = false,
                                loadingMore = false,
                                error = null,
                            )
                    },
                    onFailure = { error ->
                        _state.value =
                            _state.value.copy(
                                loading = false,
                                loadingMore = false,
                                error = error.message ?: "Não foi possível carregar o catálogo",
                            )
                    },
                )
            }
    }
}

class SearchViewModel(
    private val container: AppContainer,
) : ViewModel() {
    val pluginNames: Map<String, String> = container.plugins.all.associate { it.name to it.displayName }

    data class State(
        val query: String = "",
        val loading: Boolean = false,
        val searched: Boolean = false,
        val pluginsDone: Boolean = false,
        val anilistLoading: Boolean = false,
        val pluginResults: List<SearchHit> = emptyList(),
        val anilistResults: List<AlMedia> = emptyList(),
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val recentSearches: StateFlow<List<String>> =
        container.settings.state
            .map { it.recentSearches }
            .stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                container.settings.state.value.recentSearches,
            )
    private var searchJob: Job? = null

    fun onQueryChange(value: String) {
        _state.value = _state.value.copy(query = value)
        if (value.isBlank()) {
            searchJob?.cancel()
            _state.value = State()
        }
    }

    fun search() {
        val query = _state.value.query.trim()
        if (query.isEmpty()) return
        container.settings.update { it.copy(recentSearches = SearchHistory.record(it.recentSearches, query)) }
        searchJob?.cancel()
        _state.value =
            _state.value.copy(
                loading = true,
                searched = true,
                error = null,
                pluginsDone = false,
                anilistLoading = true,
                pluginResults = emptyList(),
                anilistResults = emptyList(),
            )
        searchJob =
            viewModelScope.launch {
                // AniList and each plugin are independent: the UI receives whatever answers first.
                launch {
                    val result = withContext(Dispatchers.IO) { container.anilistRepo.search(query) }
                    _state.value =
                        _state.value.copy(
                            anilistLoading = false,
                            anilistResults = result.getOrDefault(emptyList()),
                            error = result.exceptionOrNull()?.message,
                        )
                }
                launch {
                    val hits =
                        container.anime.searchIncremental(query) { partial ->
                            _state.value =
                                _state.value.copy(
                                    pluginResults = partial,
                                    loading = false,
                                )
                        }
                    _state.value =
                        _state.value.copy(
                            pluginResults = hits,
                            pluginsDone = true,
                            loading = false,
                        )
                }
            }
    }

    fun removeRecentSearch(query: String) {
        container.settings.update { it.copy(recentSearches = SearchHistory.remove(it.recentSearches, query)) }
    }

    fun clearRecentSearches() {
        container.settings.update { it.copy(recentSearches = emptyList()) }
    }
}

class LibraryViewModel(
    private val container: AppContainer,
) : ViewModel() {
    val viewer = container.anilistRepo.viewer
    val lists = container.anilistRepo.lists
    val loading = container.anilistRepo.loading
    val error = container.anilistRepo.error
    val token = container.auth.state

    private val _selected = MutableStateFlow(AlStatus.CURRENT)
    val selected: StateFlow<AlStatus> = _selected.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    private val _loggingIn = MutableStateFlow(false)
    val loggingIn: StateFlow<Boolean> = _loggingIn.asStateFlow()

    fun login(rawToken: String) {
        if (_loggingIn.value) return
        _loggingIn.value = true
        _loginError.value = null
        viewModelScope.launch {
            val result = container.anilistRepo.login(rawToken)
            _loggingIn.value = false
            result.onFailure { _loginError.value = it.message ?: "Não foi possível entrar" }
        }
    }

    fun clearLoginError() {
        _loginError.value = null
    }

    fun restoreBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val ok =
                withContext(Dispatchers.IO) {
                    container.auth.restoreFromBackupUri(uri)
                }
            if (ok) {
                _loginError.value = null
                container.anilistRepo.refresh()
            } else {
                _loginError.value = "Arquivo de backup inválido ou sem permissão de leitura"
            }
        }
    }

    fun select(status: AlStatus) {
        _selected.value = status
    }

    fun refresh() {
        viewModelScope.launch { container.anilistRepo.refresh() }
    }

    fun updateEntry(
        entry: AlListEntry,
        status: AlStatus,
        progress: Int,
        score: Double?,
    ) {
        viewModelScope.launch {
            val result =
                container.anilistRepo.saveEntry(
                    mediaId = entry.media?.id ?: return@launch,
                    status = status,
                    progress = progress.coerceAtLeast(0),
                    score = score,
                )
            _message.value = result.exceptionOrNull()?.message
                ?: "${entry.media.displayTitle.orEmpty()} atualizado"
        }
    }

    fun removeEntry(entry: AlListEntry) {
        viewModelScope.launch {
            val result = container.anilistRepo.deleteEntry(entry.id)
            _message.value = result.exceptionOrNull()?.message ?: "Removido da lista"
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    data class PlannedSections(
        val released: List<AlListEntry>,
        val upcoming: List<AlListEntry>,
    )

    companion object {
        private const val NOT_YET_RELEASED = "NOT_YET_RELEASED"

        fun plannedSections(entries: List<AlListEntry>): PlannedSections {
            val (upcoming, released) = entries.partition { it.media?.status == NOT_YET_RELEASED }
            return PlannedSections(released = released, upcoming = upcoming)
        }
    }
}

@OptIn(UnstableApi::class)
class DownloadsViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val container = (application as dev.levyvix.anitupi.AniTupiApp).container
    val settings: StateFlow<AppSettings> = container.settings.state
    val downloaded: StateFlow<List<DownloadedEpisode>> = container.downloads.state
    val bindings: StateFlow<List<AiringBinding>> = container.airing.state
    val lists = container.anilistRepo.lists
    val token = container.auth.state

    data class Row(
        val id: String,
        val meta: DownloadMeta?,
        val state: Int,
        val bytesDownloaded: Long,
        val contentLength: Long,
        val uri: String,
    )

    data class DownloadGroup(
        val key: String,
        val title: String,
        val cover: String?,
        val anilistId: Int?,
        val rows: List<Row>,
    )

    private val _rows = MutableStateFlow<List<Row>>(emptyList())
    val rows: StateFlow<List<Row>> = _rows.asStateFlow()

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var pollJob: Job? = null

    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob =
            viewModelScope.launch {
                while (isActive) {
                    refreshNow()
                    // Poll quickly only while something is moving; idle screens don't need 1 Hz DB reads.
                    val active = _rows.value.any { Downloads.isActiveState(it.state) }
                    delay(if (active) 1_000L else 3_000L)
                }
            }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun refresh() {
        viewModelScope.launch { refreshNow() }
    }

    private suspend fun refreshNow() {
        try {
            val (rows, paused) =
                withContext(Dispatchers.IO) {
                    val manager = Downloads.manager(getApplication())
                    val rows =
                        manager.downloadIndex.getDownloads().use { cursor ->
                            buildList {
                                while (cursor.moveToNext()) {
                                    val download = cursor.download
                                    val meta =
                                        runCatching {
                                            Http.json.decodeFromString(
                                                DownloadMeta.serializer(),
                                                String(download.request.data),
                                            )
                                        }.getOrNull()
                                    add(
                                        Row(
                                            id = download.request.id,
                                            meta = meta,
                                            state = download.state,
                                            bytesDownloaded = download.bytesDownloaded,
                                            contentLength = download.contentLength,
                                            uri = download.request.uri.toString(),
                                        ),
                                    )
                                }
                            }
                        }
                    rows.sortedByDescending { it.state == Download.STATE_DOWNLOADING } to manager.downloadsPaused
                }
            _paused.value = paused
            _rows.value = rows
        } catch (_: Exception) {
            // ignore transient errors
        }
    }

    fun togglePause() {
        viewModelScope.launch {
            val paused =
                withContext(Dispatchers.IO) {
                    val manager = Downloads.manager(getApplication())
                    if (manager.downloadsPaused) manager.resumeDownloads() else manager.pauseDownloads()
                    manager.downloadsPaused
                }
            _paused.value = paused
        }
    }

    fun remove(id: String) {
        Downloads.remove(getApplication(), id)
    }

    fun retry(id: String) {
        viewModelScope.launch {
            val retried =
                withContext(Dispatchers.IO) {
                    runCatching { Downloads.retry(getApplication(), id) }.getOrDefault(false)
                }
            if (retried) {
                _message.value = "Tentando novamente…"
                refresh()
            } else {
                _message.value = "Não foi possível repetir o download"
            }
        }
    }

    fun clearCompleted() {
        viewModelScope.launch {
            val ids = watchedCompletedIds(_rows.value, container.history.state.value)
            ids.forEach { Downloads.remove(getApplication(), it) }
        }
    }

    fun restoreDownloads(treeUri: android.net.Uri) {
        viewModelScope.launch {
            _message.value = "Restaurando downloads do backup…"
            val restored =
                withContext(Dispatchers.IO) {
                    Downloads.restoreFromBackupTree(getApplication(), treeUri)
                }
            _message.value =
                if (restored > 0) {
                    "$restored download(s) restaurado(s) do backup"
                } else {
                    "Nenhum download novo encontrado nessa pasta"
                }
            refresh()
        }
    }

    fun toggleAutoDownload(enabled: Boolean) {
        container.settings.update { it.copy(airingAutoDownload = enabled) }
        val app = getApplication<Application>()
        if (enabled) {
            AiringScheduler.schedule(app, container.settings.state.value.airingPollMinutes)
            AiringScheduler.runNow(app)
        } else {
            AiringScheduler.cancel(app)
        }
    }

    fun setNotifications(enabled: Boolean) {
        container.settings.update { it.copy(airingNotifications = enabled) }
    }

    fun setPollMinutes(minutes: Int) {
        container.settings.update { it.copy(airingPollMinutes = minutes) }
        if (container.settings.state.value.airingAutoDownload) {
            AiringScheduler.schedule(getApplication(), minutes)
        }
    }

    fun runAiringNow() {
        AiringScheduler.runNow(getApplication())
        _message.value = "Verificando episódios em lançamento…"
    }

    fun setBindingEnabled(
        binding: AiringBinding,
        enabled: Boolean,
    ) {
        container.airing.upsert(binding.copy(enabled = enabled))
    }

    fun clearMessage() {
        _message.value = null
    }

    companion object {
        private const val UNKNOWN_GROUP_KEY = "\u0000outros"

        /** Completed downloads whose episode was already watched (at least 70%) in local history. */
        fun watchedCompletedIds(
            rows: List<Row>,
            history: List<HistoryEntry>,
        ): List<String> =
            rows
                .filter { row ->
                    val meta = row.meta ?: return@filter false
                    row.state == Download.STATE_COMPLETED &&
                        history.any { entry ->
                            Downloads.matchesDownloadedAnime(meta, entry.animeTitle, entry.animeUrl, entry.anilistId) &&
                                PlaybackProgress.isEpisodeWatched(entry, meta.episodeNumber)
                        }
                }.map { it.id }

        /**
         * Builds the offline playback queue from the completed downloads of the same anime and
         * audio plus online slots up to the known episode count, so the player can offer
         * previous/next even when the next episode still needs to be extracted online.
         */
        fun offlinePlaybackRequest(
            rows: List<Row>,
            clicked: Row,
        ): PlaybackRequest? {
            val meta = clicked.meta ?: return null
            val clickedAudio = Downloads.effectiveAudio(meta, clicked.uri)
            val candidates =
                (listOf(clicked) + rows)
                    .distinctBy { it.id }
                    .filter { it.state == Download.STATE_COMPLETED }
                    .mapNotNull { row -> row.meta?.let { row to it } }
                    .filter { (row, candidateMeta) ->
                        Downloads.matchesDownloadedAnime(
                            candidateMeta,
                            animeTitle = meta.animeTitle,
                            animeUrl = meta.animeUrl,
                            anilistId = meta.anilistId,
                        ) &&
                            Downloads.effectiveAudio(candidateMeta, row.uri) == clickedAudio
                    }
            val selected =
                candidates
                    .groupBy { it.second.episodeNumber }
                    .toSortedMap()
                    .values
                    .map { sameEpisode ->
                        sameEpisode.firstOrNull { it.first.id == clicked.id }
                            ?: sameEpisode.firstOrNull { it.second.source == meta.source }
                            ?: sameEpisode.first()
                    }
            val downloadedByNumber = selected.associateBy { it.second.episodeNumber }
            val maxDownloaded =
                downloadedByNumber.keys.maxOrNull()
                    ?: meta.episodeNumber.coerceAtLeast(1)
            val declaredTotal = meta.totalEpisodes.coerceAtLeast(0)
            val lastNumber =
                if (declaredTotal > 0) {
                    maxOf(declaredTotal, maxDownloaded)
                } else {
                    maxDownloaded + 1
                }
            val episodes =
                (1..lastNumber).map { number ->
                    val downloaded = downloadedByNumber[number]
                    if (downloaded != null) {
                        val (row, rowMeta) = downloaded
                        Episode(
                            number = rowMeta.episodeNumber,
                            title = rowMeta.episodeTitle.ifBlank { "Episódio ${rowMeta.episodeNumber}" },
                            url = row.uri,
                            source = rowMeta.source,
                            season = rowMeta.season.coerceAtLeast(1),
                            audio = clickedAudio,
                        )
                    } else {
                        Episode(
                            number = number,
                            title = "Episódio $number",
                            url = "",
                            source = meta.source,
                            season = meta.season.coerceAtLeast(1),
                            audio = clickedAudio,
                        )
                    }
                }
            val startIndex =
                episodes
                    .indexOfFirst { it.number == meta.episodeNumber }
                    .takeIf { it >= 0 }
                    ?: 0
            return PlaybackRequest(
                animeTitle = meta.animeTitle,
                animeUrl = meta.animeUrl,
                source = meta.source,
                episodes = episodes,
                startIndex = startIndex,
                anilistId = meta.anilistId,
                cover = meta.cover,
                totalEpisodes = meta.totalEpisodes,
                offline = true,
                sourceParams = meta.sourceParams,
                offlineEpisodeNumbers = downloadedByNumber.keys,
            )
        }

        /** Groups rows by anime title, sorts groups alphabetically and episodes by number. */
        fun groupRows(rows: List<Row>): List<DownloadGroup> =
            rows
                .groupBy { row ->
                    row.meta
                        ?.animeTitle
                        ?.let(TextUtils::normalizeTitleForDedup)
                        ?.takeIf { it.isNotBlank() }
                        ?: UNKNOWN_GROUP_KEY
                }.map { (key, grouped) ->
                    val sorted =
                        grouped.sortedWith(
                            compareBy<Row>(
                                { it.meta?.episodeNumber ?: Int.MAX_VALUE },
                                { it.meta?.source.orEmpty() },
                                { it.id },
                            ),
                        )
                    DownloadGroup(
                        key = key,
                        title = sorted.firstNotNullOfOrNull { it.meta?.animeTitle } ?: "Outros",
                        cover = sorted.firstNotNullOfOrNull { it.meta?.cover },
                        anilistId = sorted.firstNotNullOfOrNull { it.meta?.anilistId },
                        rows = sorted,
                    )
                }.sortedWith(compareBy({ it.key == UNKNOWN_GROUP_KEY }, { it.key }))
    }
}

class SettingsViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val container = (application as dev.levyvix.anitupi.AniTupiApp).container
    val settings: StateFlow<AppSettings> = container.settings.state
    val plugins: List<ScraperPlugin> = container.plugins.all
    val token = container.auth.state
    val viewer = container.anilistRepo.viewer
    val updateState: StateFlow<dev.levyvix.anitupi.data.update.UpdateState> = container.updates.state
    val currentVersion: String = container.updates.currentVersion

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun checkForUpdates() {
        viewModelScope.launch { container.updates.check() }
    }

    fun downloadUpdate(info: dev.levyvix.anitupi.data.update.UpdateInfo) {
        viewModelScope.launch { container.updates.download(info) }
    }

    fun installUpdate(filePath: String) {
        val installed = container.updates.install(java.io.File(filePath))
        if (!installed && container.updates.state.value !is dev.levyvix.anitupi.data.update.UpdateState.Failed) {
            _message.value = "Permita instalar apps desconhecidos; ao voltar, a instalação continua sozinha"
        }
    }

    fun onAppResumed() {
        container.updates.retryPendingInstallIfAllowed()
    }

    fun setGithubToken(token: String) {
        container.settings.update { it.copy(githubToken = token.trim().ifBlank { null }) }
        _message.value = if (token.isBlank()) "Token do GitHub removido" else "Token do GitHub salvo"
    }

    fun setTheme(theme: String) {
        container.settings.update { it.copy(theme = theme) }
    }

    fun setAutoNext(enabled: Boolean) {
        container.settings.update { it.copy(autoNext = enabled) }
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        val coerced = speed.coerceIn(PlayerViewModel.MIN_SPEED, PlayerViewModel.MAX_SPEED)
        container.settings.update { it.copy(defaultPlaybackSpeed = coerced) }
    }

    fun setIntroSkipSeconds(seconds: Int) {
        val sanitized = IntroSkip.sanitize(seconds)
        container.settings.update { it.copy(introSkipSeconds = sanitized) }
    }

    fun setPlayerOrientation(orientation: String) {
        if (orientation !in listOf("auto", "portrait", "landscape")) return
        container.settings.update { it.copy(playerOrientation = orientation) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        container.settings.update { it.copy(keepScreenOn = enabled) }
    }

    fun setIncognito(enabled: Boolean) {
        container.settings.update { it.copy(incognito = enabled) }
    }

    fun togglePlugin(
        name: String,
        enabled: Boolean,
    ) {
        container.settings.setPluginEnabled(name, enabled, container.plugins.names)
    }

    fun setMaxParallel(value: Int) {
        val coerced = value.coerceIn(1, 8)
        container.settings.update { it.copy(maxParallelDownloads = coerced) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                Downloads.setMaxParallel(getApplication(), coerced)
            }
        }
    }

    fun setDownloadWifiOnly(enabled: Boolean) {
        container.settings.update { it.copy(downloadWifiOnly = enabled) }
        Downloads.setWifiOnly(getApplication(), enabled)
    }

    fun logout() {
        container.anilistRepo.logout()
        _message.value = "Conta do AniList desconectada"
    }

    fun refreshProfile() {
        viewModelScope.launch { container.anilistRepo.refreshProfile() }
    }

    fun clearHistory() {
        container.history.clear()
        _message.value = "Histórico local limpo"
    }

    fun clearMessage() {
        _message.value = null
    }
}
