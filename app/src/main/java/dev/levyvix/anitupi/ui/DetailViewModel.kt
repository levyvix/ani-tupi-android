package dev.levyvix.anitupi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.levyvix.anitupi.AniTupiApp
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlRelationNode
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AnimeSource
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.RelatedAnime
import dev.levyvix.anitupi.data.model.SearchRanking
import dev.levyvix.anitupi.data.model.TextUtils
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
        val message: String? = null,
        val downloading: Set<Int> = emptySet(),
        val loggedIn: Boolean = false,
        val binding: AiringBinding? = null,
        val pendingAutoPlay: Int? = null,
    )

    private val _state = MutableStateFlow(State(title = initialTitle.orEmpty()))
    val state: StateFlow<State> = _state.asStateFlow()

    // Episodes already fetched per plugin, so the list can merge every source and update live.
    private val episodesBySource = mutableMapOf<String, List<Episode>>()
    private val episodeErrors = mutableMapOf<String, String>()
    private val loadingEpisodeSources = mutableSetOf<String>()
    private var matchContext: SourceMatchContext? = null

    // Official ani-tupi priority order: dattebayo, anitube, otakulogia, sushianimes, ...
    private val priorityOrder: List<String> = container.plugins.all.map { it.name }

    private fun priorityIndex(sourceName: String): Int = priorityOrder.indexOf(sourceName).let { if (it < 0) Int.MAX_VALUE else it }

    private fun preferredSource(): AnimeSource? {
        val s = _state.value
        return s.selectedSource
            ?: s.sources.minByOrNull { priorityIndex(it.source) }
            ?: s.sources.firstOrNull()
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
            val explicit =
                if (initialSource != null && initialUrl != null) {
                    AnimeSource(initialUrl, initialSource)
                } else {
                    null
                }
            val context = buildSourceContext(media, resolvedTitle)
            matchContext = context
            _state.value =
                _state.value.copy(
                    loading = false,
                    media = media,
                    title = resolvedTitle,
                    sources = listOfNotNull(explicit),
                    loggedIn = container.anilistRepo.isLoggedIn,
                    binding = media?.let { container.airing.find(it.id) },
                    pendingAutoPlay = autoPlayEpisode,
                )
            if (explicit != null) loadEpisodesFor(explicit)
            // Sources stream in as each plugin answers; every source loads episodes in
            // parallel and contributes to the merged list (official priority order).
            launch { discoverSources(media, resolvedTitle, listOfNotNull(explicit), context) }
        }
    }

    private suspend fun resolveMedia(): AlMedia? {
        if (anilistId != null) {
            val media = container.anilistRepo.media(anilistId)
            if (media != null) return media
        }
        val query = initialTitle?.takeIf { it.isNotBlank() } ?: return null
        val cleaned =
            query
                .replace(Regex("(?i)\\s*[-–|]?\\s*(todos os episódios|dublado|legendado)\\s*$"), "")
                .trim()
        val results =
            container.anilistRepo
                .search(cleaned)
                .getOrNull()
                .orEmpty()
        val best = results.maxByOrNull { mediaSearchRank(cleaned, it) }
        if (best != null && mediaSearchRank(cleaned, best) >= 60) return best
        // AniList search is fuzzy and usually still returns the right show first
        // (e.g. "Frieren e a Jornada para o Além" -> "Sousou no Frieren").
        val queryWords =
            TextUtils
                .normalizeQuery(cleaned)
                .split(" ")
                .filter { it.length >= 4 }
                .toSet()
        return results.firstOrNull { candidate ->
            val titleWords =
                candidate.searchTitles
                    .flatMap { TextUtils.normalizeQuery(it).split(" ") }
                    .filter { it.length >= 4 }
                    .toSet()
            (queryWords intersect titleWords).isNotEmpty()
        }
    }

    private fun mediaSearchRank(
        query: String,
        media: AlMedia,
    ): Int = media.searchTitles.maxOfOrNull { SearchRanking.rank(query, it) } ?: 0

    private suspend fun discoverSources(
        media: AlMedia?,
        title: String,
        initial: List<AnimeSource>,
        context: SourceMatchContext,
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
        var merged = initial
        val seenPlugins = initial.map { it.source }.toMutableSet()

        suspend fun runQuery(query: String) {
            try {
                container.anime.searchIncremental(query) { hits ->
                    // Pick the best relevant source per plugin: exact media-title match
                    // first, then a matching season entry. Unrelated hits (popular lists,
                    // other seasons/shows) are discarded instead of becoming a source.
                    val selected = LinkedHashMap<String, Pair<AnimeSource, Int>>()
                    for (hit in hits) {
                        for (source in hit.sources) {
                            if (source.source in seenPlugins) continue
                            val tier = sourceMatchTier(hit.title, source.params, context) ?: continue
                            val current = selected[source.source]
                            if (current == null || tier > current.second) {
                                selected[source.source] = source to tier
                            }
                        }
                    }
                    if (selected.isNotEmpty()) {
                        // One chip per plugin; earlier (higher-ranked) queries keep priority.
                        val fresh = selected.values.map { it.first }
                        merged = (merged + fresh).distinctBy { it.source }.sortedBy { priorityIndex(it.source) }
                        seenPlugins.addAll(fresh.map { it.source })
                        _state.value = _state.value.copy(sources = merged)
                        // Every discovered source contributes episodes to the merged list.
                        fresh.forEach { source -> loadEpisodesFor(source) }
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
        if (secondary.isNotEmpty() && (merged.isEmpty() || seenPlugins.size < enabledCount)) {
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
        loadEpisodesFor(source)
    }

    private fun loadEpisodesFor(source: AnimeSource) {
        if (source.source in episodesBySource) {
            rebuildEpisodes()
            return
        }
        if (!loadingEpisodeSources.add(source.source)) return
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
                        )
                    }
                episodesBySource[source.source] = episodes
                episodeErrors.remove(source.source)
            } catch (e: Exception) {
                episodeErrors[source.source] = e.message ?: "Não foi possível carregar os episódios"
                episodesBySource[source.source] = emptyList()
            } finally {
                loadingEpisodeSources.remove(source.source)
            }
            rebuildEpisodes()
        }
    }

    /**
     * Merges episodes from every loaded source. The selected source has priority for
     * URLs/titles, and sources with fewer episodes no longer truncate the list: the
     * union is shown (e.g. 11 episodes from AnimeFire even if SushiAnimes only has 8).
     */
    private fun rebuildEpisodes() {
        val s = _state.value
        // Official ani-tupi priority order decides which source URL represents each episode.
        val orderedSources =
            priorityOrder.filter { it in episodesBySource } +
                episodesBySource.keys.filter { it !in priorityOrder }
        val merged = mergeEpisodes(orderedSources, episodesBySource)
        val visible = s.selectedSource?.let { selected -> merged.filter { it.source == selected.source } } ?: merged
        val loading = loadingEpisodeSources.isNotEmpty()
        val errors = orderedSources.mapNotNull { episodeErrors[it] }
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
            )
    }

    fun reloadEpisodes() {
        episodesBySource.clear()
        episodeErrors.clear()
        val s = _state.value
        val toLoad = s.sources.sortedBy { priorityIndex(it.source) }
        _state.value = s.copy(episodes = emptyList(), episodesError = null)
        if (toLoad.isEmpty()) {
            _state.value = _state.value.copy(episodesLoading = false)
            return
        }
        toLoad.forEach { loadEpisodesFor(it) }
    }

    /** All known sources for an episode, highest official priority first. */
    private fun episodeCandidates(episode: Episode): List<Episode> {
        val orderedSources =
            priorityOrder.filter { it in episodesBySource } +
                episodesBySource.keys.filter { it !in priorityOrder }
        return orderedSources
            .mapNotNull { sourceName ->
                episodesBySource[sourceName]?.firstOrNull {
                    it.season == episode.season && it.number == episode.number
                }
            }.distinctBy { it.source }
    }

    fun playEpisode(episode: Episode) {
        val s = _state.value
        val source = preferredSource() ?: AnimeSource(episode.url, episode.source)
        val media = s.media
        val episodes = s.episodes
        val index =
            episodes.indexOfFirst {
                it.season == episode.season && it.number == episode.number
            }
        val candidatesByEpisode =
            episodes.associate { ep ->
                "${ep.season}-${ep.number}" to episodeCandidates(ep)
            }
        val sequels = relatedAnimes(media).filter { it.relationType == "SEQUEL" }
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
        viewModelScope.launch {
            val desiredStatus =
                status
                    ?: if ((progress ?: 0) > 0) AlStatus.CURRENT else null
            val desiredProgress =
                progress
                    ?: if (desiredStatus == AlStatus.COMPLETED) media.totalEpisodes.takeIf { it > 0 } else null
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
        val source = preferredSource() ?: return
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
                    totalEpisodes = s.media?.totalEpisodes ?: s.episodes.size,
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
        val selected = parseRange(range, episodes.map { it.number })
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

    companion object {
        /**
         * Episode list union across sources. [orderedSources] is the priority order
         * (selected source first): for each episode number the first source that has
         * it provides the URL/title. Sources with fewer episodes never truncate the list.
         */
        fun mergeEpisodes(
            orderedSources: List<String>,
            episodesBySource: Map<String, List<Episode>>,
        ): List<Episode> {
            val merged = sortedMapOf<Pair<Int, Int>, Episode>(compareBy({ it.first }, { it.second }))
            for (sourceName in orderedSources) {
                val list = episodesBySource[sourceName] ?: continue
                for (episode in list) {
                    merged.putIfAbsent(episode.season to episode.number, episode)
                }
            }
            return merged.values.toList()
        }

        /**
         * Builds the title/season context for source discovery. [desiredSeason] comes
         * from an explicit "Season N"/"Temporada N" marker or, for subtitle sequels
         * (e.g. "Tougen Anki: Nikko・Kegon no Taki-hen"), from an AniList PREQUEL TV
         * relation whose title prefixes this one.
         */
        fun buildSourceContext(
            media: AlMedia?,
            title: String,
        ): SourceMatchContext {
            val primary = media?.searchTitle?.takeIf { it.isNotBlank() } ?: title.trim()
            val rawTitles =
                buildList {
                    if (primary.isNotEmpty()) add(primary)
                    media
                        ?.title
                        ?.romaji
                        ?.takeIf { it.isNotBlank() }
                        ?.let(::add)
                    media
                        ?.title
                        ?.english
                        ?.takeIf { it.isNotBlank() }
                        ?.let(::add)
                    media
                        ?.title
                        ?.native
                        ?.takeIf { it.isNotBlank() }
                        ?.let(::add)
                }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val knownTitles =
                rawTitles
                    .map { TextUtils.normalizeSourceTitle(it) }
                    .filter { it.isNotEmpty() }
                    .toMutableSet()
            val franchiseTitles = knownTitles.toMutableSet()
            var desiredSeason = 1
            for (raw in rawTitles) {
                val explicit = TextUtils.explicitSeasonNumber(raw) ?: continue
                if (explicit > 1) {
                    desiredSeason = maxOf(desiredSeason, explicit)
                    val base = TextUtils.normalizeSourceTitle(TextUtils.stripSeasonMarker(raw, explicit))
                    if (base.isNotEmpty()) franchiseTitles.add(base)
                }
            }
            if (desiredSeason <= 1) {
                val currentTitle = primary.ifEmpty { media?.displayTitle.orEmpty() }
                val prequelNode =
                    media
                        ?.relations
                        ?.edges
                        .orEmpty()
                        .asSequence()
                        .filter { it.relationType == "PREQUEL" }
                        .mapNotNull { it.node }
                        .filter { it.format in SERIES_FORMATS }
                        .firstOrNull { node ->
                            nodeTitles(node).any { hasSequelSeparator(currentTitle, it) }
                        }
                if (prequelNode != null) {
                    val prequelTitles = nodeTitles(prequelNode)
                    val prequelSeason = prequelTitles.maxOfOrNull { TextUtils.seasonNumber(it) } ?: 1
                    desiredSeason = prequelSeason + 1
                    for (prequelTitle in prequelTitles) {
                        val normalized = TextUtils.normalizeSourceTitle(prequelTitle)
                        if (normalized.isNotEmpty()) franchiseTitles.add(normalized)
                        val season = TextUtils.explicitSeasonNumber(prequelTitle)
                        val base = TextUtils.normalizeSourceTitle(TextUtils.stripSeasonMarker(prequelTitle, season))
                        if (base.isNotEmpty()) franchiseTitles.add(base)
                    }
                }
            }
            return SourceMatchContext(desiredSeason, knownTitles, franchiseTitles)
        }

        private val SERIES_FORMATS = setOf("TV", "TV_SHORT", "ONA")
        private val ANIME_RELATION_FORMATS =
            setOf("TV", "TV_SHORT", "ONA", "OVA", "MOVIE", "SPECIAL", "MUSIC")
        private val RELATED_RELATION_TYPES =
            listOf("SEQUEL", "PREQUEL", "SIDE_STORY", "SPIN_OFF", "ALTERNATIVE")

        /**
         * Anime-only relations from AniList, seasons first. Novel/manga adaptations and
         * side stories are dropped so every linked item opens another anime page.
         */
        fun relatedAnimes(media: AlMedia?): List<RelatedAnime> =
            media
                ?.relations
                ?.edges
                .orEmpty()
                .mapNotNull { edge ->
                    val node = edge.node ?: return@mapNotNull null
                    val relationType = edge.relationType ?: return@mapNotNull null
                    if (relationType !in RELATED_RELATION_TYPES) return@mapNotNull null
                    if (node.format !in ANIME_RELATION_FORMATS) return@mapNotNull null
                    val title =
                        node.title?.english?.takeIf { it.isNotBlank() }
                            ?: node.title?.romaji?.takeIf { it.isNotBlank() }
                            ?: node.title?.native?.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                    RelatedAnime(
                        id = node.id,
                        title = title,
                        relationType = relationType,
                        format = node.format,
                        status = node.status,
                        episodes = node.episodes,
                    )
                }.distinctBy { it.id }
                .sortedBy { RELATED_RELATION_TYPES.indexOf(it.relationType) }

        private fun nodeTitles(node: AlRelationNode): List<String> =
            listOfNotNull(node.title?.romaji, node.title?.english, node.title?.native)
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        private fun hasSequelSeparator(
            currentTitle: String,
            prequelTitle: String,
        ): Boolean {
            val currentNorm = TextUtils.normalizeSourceTitle(currentTitle)
            val prequelNorm = TextUtils.normalizeSourceTitle(prequelTitle)
            if (prequelNorm.isEmpty() || !currentNorm.startsWith("$prequelNorm ")) return false
            val raw = currentTitle.lowercase()
            val prequelRaw = prequelTitle.trim().lowercase()
            if (prequelRaw.isNotEmpty() && raw.startsWith(prequelRaw)) {
                val rest = raw.substring(prequelRaw.length).trimStart()
                return rest.startsWith(":") ||
                    rest.startsWith("-") ||
                    rest.startsWith("–") ||
                    rest.startsWith("—") ||
                    rest.startsWith("(")
            }
            // Accents/punctuation may differ from the relation title; the normalized prefix
            // check above already proved the same franchise, so accept a subtitle separator.
            return listOf(":", " - ", "–", "—", "(").any { it in raw }
        }

        /**
         * Returns 2 for an exact media-title match, 1 for a season-tagged entry of the
         * same franchise matching [SourceMatchContext.desiredSeason], or null for
         * unrelated results (e.g. a site's "Popular Hoje" list hijacking a search).
         */
        fun sourceMatchTier(
            hitTitle: String,
            params: Map<String, String>,
            context: SourceMatchContext,
        ): Int? {
            val normalized = TextUtils.normalizeSourceTitle(hitTitle)
            if (normalized.isNotEmpty() && normalized in context.knownTitles) return 2
            val sourceSeason =
                params["season"]?.toIntOrNull()?.takeIf { it > 0 }
                    ?: TextUtils.explicitSeasonNumber(hitTitle)
                    ?: return null
            if (sourceSeason != context.desiredSeason) return null
            val base =
                TextUtils.normalizeSourceTitle(
                    TextUtils.stripSeasonMarker(TextUtils.stripAudioSuffix(hitTitle), sourceSeason),
                )
            return if (base.isNotEmpty() && base in context.franchiseTitles) 1 else null
        }

        fun parseRange(
            input: String,
            available: List<Int>,
        ): List<Int> {
            val values = available.toSet()
            val text = input.trim().replace(" ", "")
            if (text.isEmpty()) return emptyList()
            val result = sortedSetOf<Int>()
            for (part in text.split(",")) {
                if (part.isEmpty()) continue
                val dash = part.indexOf('-')
                if (dash < 0) {
                    part.toIntOrNull()?.takeIf { it in values }?.let { result.add(it) }
                    continue
                }
                val left = part.substring(0, dash)
                val right = part.substring(dash + 1)
                val lo = if (left.isEmpty()) available.minOrNull() ?: 1 else left.toIntOrNull() ?: continue
                val hi = if (right.isEmpty()) available.maxOrNull() ?: continue else right.toIntOrNull() ?: continue
                if (lo > hi) continue
                for (n in lo..hi) if (n in values) result.add(n)
            }
            return result.toList()
        }
    }
}

data class SourceMatchContext(
    val desiredSeason: Int,
    val knownTitles: Set<String>,
    val franchiseTitles: Set<String>,
)
