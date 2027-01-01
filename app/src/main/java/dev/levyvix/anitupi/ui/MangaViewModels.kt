package dev.levyvix.anitupi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.levyvix.anitupi.AniTupiApp
import dev.levyvix.anitupi.AppContainer
import dev.levyvix.anitupi.data.manga.MangaChapter
import dev.levyvix.anitupi.data.manga.MangaException
import dev.levyvix.anitupi.data.manga.MangaHistoryEntry
import dev.levyvix.anitupi.data.manga.MangaSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private fun Throwable.friendlyMessage(fallback: String): String = (this as? MangaException)?.message?.takeIf { it.isNotBlank() } ?: fallback

class MangaViewModel(
    private val container: AppContainer,
) : ViewModel() {
    data class State(
        val loading: Boolean = true,
        val error: String? = null,
        val popular: List<MangaSummary> = emptyList(),
        val query: String = "",
        val searching: Boolean = false,
        val searched: Boolean = false,
        val results: List<MangaSummary> = emptyList(),
        val searchError: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val mangaHistory: StateFlow<List<MangaHistoryEntry>> = container.mangaHistory.state

    private var popularJob: Job? = null
    private var searchJob: Job? = null

    init {
        loadPopular()
    }

    fun loadPopular() {
        popularJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        popularJob =
            viewModelScope.launch {
                try {
                    val popular = container.manga.popular()
                    _state.update { it.copy(loading = false, popular = popular) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update {
                        it.copy(
                            loading = false,
                            error = e.friendlyMessage("Não foi possível carregar os mangás populares."),
                        )
                    }
                }
            }
    }

    fun onQueryChange(value: String) {
        if (value.isBlank()) {
            searchJob?.cancel()
            _state.update {
                it.copy(
                    query = value,
                    searching = false,
                    searched = false,
                    results = emptyList(),
                    searchError = null,
                )
            }
        } else {
            _state.update { it.copy(query = value) }
        }
    }

    fun search() {
        val query = _state.value.query.trim()
        if (query.isEmpty()) {
            searchJob?.cancel()
            _state.update {
                it.copy(
                    searched = false,
                    searching = false,
                    results = emptyList(),
                    searchError = null,
                )
            }
            return
        }
        searchJob?.cancel()
        _state.update {
            it.copy(
                query = query,
                searching = true,
                searched = true,
                searchError = null,
            )
        }
        searchJob =
            viewModelScope.launch {
                try {
                    val results = container.manga.search(query)
                    _state.update { current ->
                        if (current.query.trim() == query) {
                            current.copy(searching = false, results = results)
                        } else {
                            current
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update { current ->
                        if (current.query.trim() == query) {
                            current.copy(
                                searching = false,
                                results = emptyList(),
                                searchError = e.friendlyMessage("Não foi possível buscar os mangás."),
                            )
                        } else {
                            current
                        }
                    }
                }
            }
    }
}

class MangaDetailViewModel(
    application: Application,
    val mangaId: String,
) : AndroidViewModel(application) {
    private val container = (application as AniTupiApp).container

    data class State(
        val loading: Boolean = true,
        val error: String? = null,
        val detail: MangaSummary? = null,
        val chapters: List<MangaChapter> = emptyList(),
        val chaptersLoading: Boolean = true,
        val chaptersError: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val history: StateFlow<List<MangaHistoryEntry>> = container.mangaHistory.state

    private var loadJob: Job? = null

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        loadJob?.cancel()
        _state.value = State(loading = true, chaptersLoading = true)
        loadJob =
            viewModelScope.launch {
                // Detail and chapter feed are independent endpoints; request them together.
                val chaptersDeferred =
                    async {
                        try {
                            Result.success(container.manga.chapters(mangaId))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }
                val detail =
                    try {
                        container.manga.detail(mangaId)
                    } catch (e: CancellationException) {
                        chaptersDeferred.cancel()
                        throw e
                    } catch (e: Exception) {
                        chaptersDeferred.cancel()
                        _state.value =
                            State(
                                loading = false,
                                chaptersLoading = false,
                                error = e.friendlyMessage("Não foi possível carregar o mangá."),
                            )
                        return@launch
                    }
                _state.update { it.copy(loading = false, detail = detail) }
                val chaptersResult = chaptersDeferred.await()
                chaptersResult.fold(
                    onSuccess = { chapters ->
                        _state.update { it.copy(chapters = chapters, chaptersLoading = false) }
                    },
                    onFailure = { e ->
                        _state.update {
                            it.copy(
                                chapters = emptyList(),
                                chaptersLoading = false,
                                chaptersError = e.friendlyMessage("Não foi possível carregar os capítulos."),
                            )
                        }
                    },
                )
            }
    }

    fun openChapter(chapter: MangaChapter) {
        val detail = _state.value.detail ?: return
        container.mangaHistory.record(
            MangaHistoryEntry(
                mangaId = detail.id,
                title = detail.title,
                englishTitle = detail.englishTitle,
                coverUrl = detail.coverUrl,
                chapterId = chapter.id,
                chapterNumber = chapter.number,
                chapterTitle = chapter.title,
            ),
        )
    }
}

class MangaReaderViewModel(
    application: Application,
    private val chapterId: String,
) : AndroidViewModel(application) {
    private val container = (application as AniTupiApp).container

    data class State(
        val loading: Boolean = true,
        val error: String? = null,
        val pages: List<String> = emptyList(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        loadJob?.cancel()
        _state.value = State(loading = true)
        loadJob =
            viewModelScope.launch {
                try {
                    val pages = container.manga.pages(chapterId).urls
                    _state.value = State(loading = false, pages = pages)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.value =
                        State(
                            loading = false,
                            error = e.friendlyMessage("Não foi possível carregar as páginas do capítulo."),
                        )
                }
            }
    }
}
