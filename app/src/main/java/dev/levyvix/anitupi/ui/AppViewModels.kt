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
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AniListToken
import dev.levyvix.anitupi.data.model.AppNotification
import dev.levyvix.anitupi.data.model.AppSettings
import dev.levyvix.anitupi.data.model.DownloadedEpisode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.SearchHit
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.data.plugins.ScraperPlugin
import dev.levyvix.anitupi.domain.BrowseFilters
import dev.levyvix.anitupi.domain.BrowsePaging
import dev.levyvix.anitupi.domain.BrowsePreset
import dev.levyvix.anitupi.domain.BrowseSort
import dev.levyvix.anitupi.domain.DownloadQuality
import dev.levyvix.anitupi.domain.DownloadRow
import dev.levyvix.anitupi.domain.DownloadRules
import dev.levyvix.anitupi.domain.IntroSkip
import dev.levyvix.anitupi.domain.MediaFormat
import dev.levyvix.anitupi.domain.MediaSeason
import dev.levyvix.anitupi.domain.MediaStatus
import dev.levyvix.anitupi.domain.SearchHistory
import dev.levyvix.anitupi.domain.SettingsRules
import dev.levyvix.anitupi.download.DownloadMeta
import dev.levyvix.anitupi.download.Downloads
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
    val notifications: StateFlow<List<AppNotification>> = container.notifications.state
    val token: StateFlow<AniListToken?> = container.auth.state
    val updateState: StateFlow<dev.levyvix.anitupi.data.update.UpdateState> = container.updates.state
    val lists: StateFlow<Map<AlStatus, List<AlListEntry>>> = container.anilistRepo.lists
    val listsLoading: StateFlow<Boolean> = container.anilistRepo.loading

    init {
        container.updates.silentCheckIfDue()
        refresh()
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

    private val _rows = MutableStateFlow<List<DownloadRow>>(emptyList())
    val rows: StateFlow<List<DownloadRow>> = _rows.asStateFlow()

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
                    val active = _rows.value.any { DownloadRules.isActiveState(it.state) }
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
                                        DownloadRow(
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
            val ids = DownloadRules.watchedCompletedIds(_rows.value, container.history.state.value)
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

    fun backupCompleted() {
        viewModelScope.launch {
            _message.value = "Salvando backups dos downloads…"
            val created =
                withContext(Dispatchers.IO) {
                    Downloads.backupCompleted(getApplication())
                }
            _message.value =
                if (created > 0) {
                    "$created download(s) exportado(s) para Downloads/ani-tupi/downloads"
                } else {
                    "Nenhum backup novo criado"
                }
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
        val coerced = SettingsRules.clampSpeed(speed)
        container.settings.update { it.copy(defaultPlaybackSpeed = coerced) }
    }

    fun setIntroSkipSeconds(seconds: Int) {
        val sanitized = IntroSkip.sanitize(seconds)
        container.settings.update { it.copy(introSkipSeconds = sanitized) }
    }

    fun setPlayerOrientation(orientation: String) {
        if (!SettingsRules.isValidOrientation(orientation)) return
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
        val coerced = DownloadRules.clampMaxParallel(value)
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

    fun setDownloadAutoBackup(enabled: Boolean) {
        container.settings.update { it.copy(downloadAutoBackup = enabled) }
        Downloads.setAutoBackup(enabled)
    }

    fun setDownloadQuality(value: String) {
        val quality = DownloadQuality.normalize(value)
        container.settings.update { it.copy(downloadQuality = quality) }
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
