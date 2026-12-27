package dev.levyvix.anitupi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.levyvix.anitupi.AniTupiApp
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AnimeSource
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.domain.AniListRules
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.DetailRules
import dev.levyvix.anitupi.domain.EpisodeFilter
import dev.levyvix.anitupi.domain.HistoryRules
import dev.levyvix.anitupi.domain.NotificationRules
import dev.levyvix.anitupi.domain.TextUtils
import dev.levyvix.anitupi.download.DownloadActions
import dev.levyvix.anitupi.playback.PlaybackRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DetailViewModel(
    application: Application,
    private val anilistId: Int?,
    private val initialSource: String?,
    private val initialUrl: String?,
    private val initialTitle: String?,
    private val autoPlayEpisode: Int? = null,
    private val initialAudio: String? = null,
) : AndroidViewModel(application) {
    private val container = (application as AniTupiApp).container

    data class State(
        val loading: Boolean = true,
        val error: String? = null,
        val media: AlMedia? = null,
        val title: String = "",
        val sources: List<AnimeSource> = emptyList(),
        val sourcesDone: Boolean = false,
        val selectedSource: AnimeSource? = null,
        val episodes: List<Episode> = emptyList(),
        val episodesLoading: Boolean = false,
        val episodesError: String? = null,
        val availableAudios: List<String> = emptyList(),
        val selectedAudio: String? = null,
        val message: String? = null,
        val downloading: Set<Int> = emptySet(),
        val loggedIn: Boolean = false,
        val binding: AiringBinding? = null,
        val pendingAutoPlay: Int? = null,
    )

    private val _state = MutableStateFlow(State(title = initialTitle.orEmpty()))
    val state: StateFlow<State> = _state.asStateFlow()

    // Episodes already fetched per source variant (plugin + audio), merged live.
    private val episodesBySource = mutableMapOf<AnimeSource, List<Episode>>()
    private val episodeErrors = mutableMapOf<AnimeSource, String>()
    private val loadingEpisodeSources = mutableSetOf<AnimeSource>()
    private val variantsByPlugin = LinkedHashMap<String, LinkedHashMap<String, AnimeSource>>()
    private val variantTiers = mutableMapOf<Pair<String, String>, Int>()
    private var audioPreference: String? = null
    private var matchContext: DetailRules.SourceMatchContext? = null

    // Official ani-tupi priority order: dattebayo, anitube, otakulogia, sushianimes, ...
    private val priorityOrder: List<String> = container.plugins.all.map { it.name }

    private fun priorityIndex(sourceName: String): Int = priorityOrder.indexOf(sourceName).let { if (it < 0) Int.MAX_VALUE else it }

    private fun preferredSource(): AnimeSource? {
        val s = _state.value
        val selected = s.selectedSource
        val candidates =
            if (selected != null) {
                variantsByPlugin[selected.source].orEmpty().values.toList()
            } else {
                orderedVariants()
            }
        val audio = AudioTrack.normalize(s.selectedAudio)
        val matched = candidates.firstOrNull { AudioTrack.normalize(it.audio) == audio }
        if (matched != null) return matched
        val fallback = candidates.firstOrNull()
        if (fallback != null && audio != null && AudioTrack.normalize(fallback.audio) != audio) {
            return fallback.copy(audio = audio)
        }
        return fallback
            ?: selected
            ?: s.sources.minByOrNull { priorityIndex(it.source) }
            ?: s.sources.firstOrNull()
    }

    private fun sourceForEpisode(episode: Episode): AnimeSource? {
        val audio = AudioTrack.normalizedOrLegendado(episode.audio)
        val variants = variantsByPlugin[episode.source].orEmpty().values.toList()
        val matched = variants.firstOrNull { AudioTrack.normalize(it.audio) == audio }
        if (matched != null) return matched
        val fallback = variants.firstOrNull()
        if (fallback != null) return fallback.copy(audio = audio)
        return preferredSource()
    }

    private fun orderedVariants(plugins: Set<String>? = null): List<AnimeSource> {
        val order =
            priorityOrder.filter { variantsByPlugin.containsKey(it) } +
                variantsByPlugin.keys.filter { it !in priorityOrder }
        return order
            .filter { plugins == null || it in plugins }
            .flatMap { variantsByPlugin[it].orEmpty().values }
    }

    private fun rebuildSourcesState() {
        val current = _state.value
        val selected = current.selectedSource
        val reps =
            variantsByPlugin.keys
                .sortedBy { priorityIndex(it) }
                .mapNotNull { plugin ->
                    if (selected != null && selected.source == plugin) {
                        selected
                    } else {
                        variantsByPlugin[plugin]?.values?.firstOrNull()
                    }
                }
        _state.value = current.copy(sources = reps)
    }

    val token = container.auth.state
    val history = container.history.state

    init {
        load()
    }

    fun showMessage(text: String) {
        _state.value = _state.value.copy(message = text)
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val media =
                try {
                    resolveMedia()
                } catch (_: Exception) {
                    null
                }
            val resolvedTitle =
                media?.displayTitle?.takeIf { it.isNotBlank() }
                    ?: initialTitle.orEmpty()
            container.history.updateTitle(
                anilistId = media?.id,
                source = initialSource,
                animeUrl = initialUrl,
                title = resolvedTitle,
            )
            val rememberedAudio =
                AudioTrack.normalize(initialAudio)
                    ?: HistoryRules.rememberedAudio(
                        entries = container.history.state.value,
                        anilistId = media?.id,
                        source = initialSource,
                        animeUrl = initialUrl,
                        title = resolvedTitle,
                    )
            val explicit =
                if (initialSource != null && initialUrl != null) {
                    val explicitAudio =
                        rememberedAudio ?: AudioTrack.resolve(null, title = initialTitle, url = initialUrl)
                    AnimeSource(initialUrl, initialSource, audio = explicitAudio)
                } else {
                    null
                }
            audioPreference = rememberedAudio ?: explicit?.audio
            val context = DetailRules.buildSourceContext(media, resolvedTitle)
            matchContext = context
            val initialVariant = explicit?.let { registerVariant(it, tier = 0, load = false) }
            _state.value =
                _state.value.copy(
                    loading = false,
                    media = media,
                    title = resolvedTitle,
                    sources = listOfNotNull(initialVariant),
                    selectedSource = null,
                    episodes = emptyList(),
                    loggedIn = container.anilistRepo.isLoggedIn,
                    binding = media?.let { container.airing.find(it.id) },
                    pendingAutoPlay = autoPlayEpisode,
                    selectedAudio = initialVariant?.audio,
                )
            if (initialVariant != null) loadEpisodesFor(initialVariant)
            // Sources stream in as each plugin answers; every source variant loads
            // episodes in parallel and contributes to the merged list (official priority).
            launch { discoverSources(media, resolvedTitle, context) }
        }
    }

    private suspend fun resolveMedia(): AlMedia? {
        if (anilistId != null) {
            val media = container.anilistRepo.media(anilistId)
            if (media != null) return media
        }
        val query = initialTitle?.takeIf { it.isNotBlank() } ?: return null
        val results =
            container.anilistRepo
                .search(DetailRules.cleanSearchTitle(query))
                .getOrNull()
                .orEmpty()
        return DetailRules.pickBestMedia(query, results)
    }

    private suspend fun discoverSources(
        media: AlMedia?,
        title: String,
        context: DetailRules.SourceMatchContext,
    ) {
        val primary =
            media?.searchTitle?.takeIf { it.isNotBlank() }
                ?: title.ifBlank { media?.displayTitle.orEmpty() }.trim()
        val secondary =
            buildList {
                media?.searchTitles?.forEach { if (it != primary) add(it) }
            }.distinct().filter { it != primary }
        if (primary.isBlank() && secondary.isEmpty()) {
            _state.value = _state.value.copy(sourcesDone = true)
            return
        }
        val seenPlugins = mutableSetOf<String>()

        suspend fun runQuery(query: String) {
            try {
                container.anime.searchIncremental(query) { hits ->
                    // Pick the best relevant variant per (plugin, audio): exact media-title
                    // match first, then a matching season entry. Unrelated hits (popular
                    // lists, other seasons/shows) are discarded instead of becoming a source.
                    val selected = LinkedHashMap<Pair<String, String>, Pair<AnimeSource, Int>>()
                    for (hit in hits) {
                        for (source in hit.sources) {
                            val audio =
                                AudioTrack.resolve(source.audio, source.params, hit.title, source.url)
                            val normalizedSource =
                                if (source.audio == audio) source else source.copy(audio = audio)
                            val tier = DetailRules.sourceMatchTier(hit.title, source.params, context) ?: continue
                            val key = source.source to audio
                            val current = selected[key]
                            if (current == null || tier > current.second) {
                                selected[key] = normalizedSource to tier
                            }
                        }
                    }
                    if (selected.isNotEmpty()) {
                        var changed = false
                        for (pair in selected.values) {
                            val (source, tier) = pair
                            seenPlugins.add(source.source)
                            if (registerVariant(source, tier, load = true) != null) changed = true
                        }
                        if (changed) rebuildSourcesState()
                    }
                }
            } catch (_: Exception) {
                // another query or source can still succeed
            }
        }

        // The romaji title is authoritative for source search: its results arrive
        // first and pick the right season. Alternate titles only fill gaps.
        if (primary.isNotBlank()) runQuery(primary)
        val enabledCount = container.plugins.enabled().size
        if (secondary.isNotEmpty() && (variantsByPlugin.isEmpty() || seenPlugins.size < enabledCount)) {
            coroutineScope {
                secondary.forEach { query ->
                    launch { runQuery(query) }
                }
            }
        }
        _state.value = _state.value.copy(sourcesDone = true)
    }

    /** "Todas as fontes" mode: merge every source using the official priority order. */
    fun selectAllSources() {
        _state.value = _state.value.copy(selectedSource = null, episodesError = null)
        rebuildEpisodes()
    }

    /** Filters the episode list to a specific source (playback fallback still uses all). */
    fun selectSource(source: AnimeSource) {
        _state.value = _state.value.copy(selectedSource = source, episodesError = null)
        rebuildEpisodes()
        val variants = variantsByPlugin[source.source]?.values?.toList() ?: listOf(source)
        variants.forEach { loadEpisodesFor(it) }
    }

    /** Switches the visible episode list between dubbed and subtitled when both exist. */
    fun selectAudio(audio: String) {
        val normalized = AudioTrack.normalize(audio) ?: return
        audioPreference = normalized
        rebuildEpisodes()
    }

    private fun registerVariant(
        source: AnimeSource,
        tier: Int,
        load: Boolean,
    ): AnimeSource? {
        val plugin = source.source
        val audio = AudioTrack.resolve(source.audio, source.params)
        val normalized = if (source.audio == audio) source else source.copy(audio = audio)
        val pluginMap = variantsByPlugin.getOrPut(plugin) { LinkedHashMap() }
        val key = plugin to audio
        val existing = pluginMap[audio]
        val existingTier = variantTiers[key] ?: Int.MIN_VALUE
        if (existing != null) {
            if (existing == normalized) {
                if (tier > existingTier) variantTiers[key] = tier
                return null
            }
            if (tier <= existingTier) return null
            episodesBySource.remove(existing)
            episodeErrors.remove(existing)
        }
        pluginMap[audio] = normalized
        variantTiers[key] = tier
        if (load) loadEpisodesFor(normalized)
        return normalized
    }

    private fun loadEpisodesFor(source: AnimeSource) {
        if (source in episodesBySource) {
            rebuildEpisodes()
            return
        }
        if (!loadingEpisodeSources.add(source)) return
        val animeTitle =
            _state.value.media
                ?.searchTitle
                ?.takeIf { it.isNotBlank() }
                ?: _state.value.title
        viewModelScope.launch {
            try {
                val episodes =
                    withContext(Dispatchers.IO) {
                        container.anime.episodes(
                            source = source.source,
                            animeTitle = animeTitle,
                            animeUrl = source.url,
                            params = source.params,
                            fallbackSeason = matchContext?.desiredSeason,
                            audio = source.audio,
                        )
                    }
                episodesBySource[source] = episodes
                episodeErrors.remove(source)
            } catch (e: Exception) {
                episodeErrors[source] = e.message ?: "Não foi possível carregar os episódios"
                episodesBySource[source] = emptyList()
            } finally {
                loadingEpisodeSources.remove(source)
            }
            rebuildEpisodes()
        }
    }

    /**
     * Merges episodes from every loaded source variant. The official priority order
     * decides which source URL represents each (episode, audio) pair, and the visible
     * list is filtered to the selected audio when both variants exist.
     */
    private fun rebuildEpisodes() {
        val s = _state.value
        val scopePlugins =
            s.selectedSource?.let { setOf(it.source) } ?: variantsByPlugin.keys.toSet()
        val variants = orderedVariants(scopePlugins)
        val desiredSeason = matchContext?.desiredSeason ?: TextUtils.seasonNumber(s.title)
        val maxEpisodes = s.media?.totalEpisodes?.takeIf { it > 0 }
        val all =
            DetailRules.mergeEpisodeLists(
                orderedSources =
                    variants.mapNotNull { variant ->
                        episodesBySource[variant]?.let { variant.source to it }
                    },
                season = desiredSeason,
                maxEpisodes = maxEpisodes,
            )
        val available = EpisodeFilter.available(all)
        val activeAudio = EpisodeFilter.preferred(available, audioPreference)
        val visible = EpisodeFilter.byAudio(all, activeAudio)
        val loading = loadingEpisodeSources.isNotEmpty()
        val errors = variants.mapNotNull { episodeErrors[it] }
        val error =
            when {
                visible.isEmpty() && !loading && s.selectedSource != null ->
                    "Nenhum episódio encontrado nesta fonte"
                visible.isEmpty() && !loading && errors.isNotEmpty() -> errors.first()
                visible.isEmpty() && !loading -> "Nenhum episódio encontrado nas fontes"
                else -> null
            }
        _state.value =
            _state.value.copy(
                episodes = visible,
                episodesLoading = loading,
                episodesError = error,
                availableAudios = available,
                selectedAudio = activeAudio,
            )
    }

    fun reloadEpisodes() {
        episodesBySource.clear()
        episodeErrors.clear()
        loadingEpisodeSources.clear()
        val s = _state.value
        val toLoad = orderedVariants()
        _state.value =
            s.copy(
                episodes = emptyList(),
                episodesError = null,
                availableAudios = emptyList(),
                selectedAudio = null,
            )
        if (toLoad.isEmpty()) {
            _state.value = _state.value.copy(episodesLoading = false)
            return
        }
        toLoad.forEach { loadEpisodesFor(it) }
    }

    /** All known source variants for an episode of the same audio, priority first. */
    private fun episodeCandidates(episode: Episode): List<Episode> {
        val audio = AudioTrack.normalizedOrLegendado(episode.audio)
        return orderedVariants()
            .mapNotNull { variant ->
                episodesBySource[variant]?.firstOrNull {
                    it.season == episode.season &&
                        it.number == episode.number &&
                        AudioTrack.normalizedOrLegendado(it.audio) == audio
                }
            }.distinctBy { it.source to it.url }
    }

    fun playEpisode(episode: Episode) {
        val s = _state.value
        val source =
            sourceForEpisode(episode)
                ?: AnimeSource(episode.url, episode.source, audio = episode.audio)
        val media = s.media
        val episodes = s.episodes
        val index =
            episodes.indexOfFirst {
                it.season == episode.season &&
                    it.number == episode.number &&
                    AudioTrack.normalize(it.audio) == AudioTrack.normalize(episode.audio)
            }
        val candidatesByEpisode =
            episodes.associate { ep ->
                "${ep.season}-${ep.number}" to episodeCandidates(ep)
            }
        val sequels = DetailRules.sequels(media)
        container.playback.play(
            PlaybackRequest(
                animeTitle = s.title,
                animeUrl = source.url,
                source = source.source,
                episodes = episodes,
                startIndex = index.coerceAtLeast(0),
                anilistId = media?.id,
                cover = media?.cover,
                totalEpisodes = media?.totalEpisodes?.takeIf { it > 0 } ?: episodes.size,
                episodeCandidates = candidatesByEpisode,
                sequels = sequels,
            ),
        )
    }

    fun syncAniList(
        status: AlStatus? = null,
        progress: Int? = null,
        score: Double? = null,
    ) {
        val media = _state.value.media ?: return
        if (!container.anilistRepo.isLoggedIn) {
            _state.value = _state.value.copy(message = "Entre no AniList para sincronizar")
            return
        }
        val wasOnList = media.mediaListEntry != null
        viewModelScope.launch {
            val desiredStatus = status ?: AniListRules.defaultStatusForProgress(progress)
            val desiredProgress =
                progress
                    ?: AniListRules.defaultProgressForStatus(desiredStatus, media.totalEpisodes)
            val result =
                container.anilistRepo.saveEntry(
                    mediaId = media.id,
                    status = desiredStatus,
                    progress = desiredProgress,
                    score = score,
                )
            result
                .onSuccess { entry ->
                    val updated =
                        if (entry != null) {
                            media.copy(mediaListEntry = entry.copy(media = media))
                        } else {
                            media
                        }
                    _state.value =
                        _state.value.copy(
                            media = updated,
                            message = "Sincronizado com o AniList",
                        )
                    if (entry != null && !wasOnList) {
                        container.notifications.add(
                            NotificationRules.animeAdded(
                                anilistId = media.id,
                                animeTitle = media.displayTitle,
                                cover = media.cover,
                                createdAt = System.currentTimeMillis(),
                            ),
                        )
                    }
                }.onFailure { e ->
                    _state.value = _state.value.copy(message = e.message ?: "Falha ao sincronizar")
                }
        }
    }

    fun removeFromAniList() {
        val entry = _state.value.media?.mediaListEntry ?: return
        viewModelScope.launch {
            container.anilistRepo
                .deleteEntry(entry.id)
                .onSuccess {
                    val media = _state.value.media
                    if (media != null) {
                        _state.value =
                            _state.value.copy(
                                media = media.copy(mediaListEntry = null),
                                message = "Removido da sua lista",
                            )
                    }
                }.onFailure { e ->
                    _state.value = _state.value.copy(message = e.message ?: "Falha ao remover")
                }
        }
    }

    fun downloadEpisode(episode: Episode) {
        val s = _state.value
        val source = sourceForEpisode(episode) ?: return
        if (episode.number in s.downloading) return
        _state.value = s.copy(downloading = s.downloading + episode.number)
        val episodeSource = episode.source.ifBlank { source.source }
        viewModelScope.launch {
            val result =
                DownloadActions.enqueueEpisode(
                    context = getApplication(),
                    container = container,
                    animeTitle = s.title,
                    animeUrl = source.url,
                    source = episodeSource,
                    episodeUrl = episode.url,
                    episodeNumber = episode.number,
                    episodeTitle = episode.title,
                    anilistId = s.media?.id,
                    cover = s.media?.cover,
                    totalEpisodes = s.media?.totalEpisodes?.takeIf { it > 0 } ?: s.episodes.size,
                    audio = episode.audio,
                    season = episode.season,
                    sourceParams = source.params,
                )
            val current = _state.value
            val newDownloading = current.downloading - episode.number
            _state.value =
                current.copy(
                    downloading = newDownloading,
                    message =
                        result.fold(
                            onSuccess = { "Episódio ${episode.number} adicionado aos downloads" },
                            onFailure = { "Falha ao baixar: ${it.message}" },
                        ),
                )
        }
    }

    fun downloadRange(range: String) {
        val s = _state.value
        val episodes = s.episodes
        if (episodes.isEmpty()) return
        val selected = DetailRules.parseRange(range, episodes.map { it.number })
        if (selected.isEmpty()) {
            _state.value = s.copy(message = "Intervalo inválido. Use ex.: 1-5, 3, 5-")
            return
        }
        selected.forEach { number ->
            episodes.firstOrNull { it.number == number }?.let { downloadEpisode(it) }
        }
        _state.value = _state.value.copy(message = "Baixando ${selected.size} episódio(s)…")
    }

    fun toggleAiring() {
        val s = _state.value
        val media = s.media ?: return
        val source = preferredSource()
        if (s.binding != null) {
            container.airing.upsert(s.binding.copy(enabled = !s.binding.enabled))
            _state.value =
                s.copy(
                    binding = container.airing.find(media.id),
                    message = if (s.binding.enabled) "Monitoramento desligado" else "Monitoramento ligado",
                )
            return
        }
        if (source == null) {
            _state.value = s.copy(message = "Escolha uma fonte primeiro")
            return
        }
        val binding =
            AiringBinding(
                anilistId = media.id,
                title = s.title,
                cover = media.cover,
                source = source.source,
                animeUrl = source.url,
                params = source.params,
                audio = source.audio,
                lastDownloadedEpisode = 0,
                enabled = true,
            )
        container.airing.upsert(binding)
        _state.value = s.copy(binding = binding, message = "Monitoramento de novos episódios ligado")
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun consumeAutoPlay() {
        _state.value = _state.value.copy(pendingAutoPlay = null)
    }
}
