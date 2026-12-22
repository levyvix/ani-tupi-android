package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.SearchHit
import dev.levyvix.anitupi.data.repo.SettingsRepository
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.EpisodeRules
import dev.levyvix.anitupi.domain.SearchRules
import dev.levyvix.anitupi.domain.TextUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** All compiled-in plugins. Ported one file per source, mirroring scrapers/plugins/. */
object PluginCatalog {
    fun create(): List<ScraperPlugin> =
        listOf(
            DattebayoPlugin(),
            AniTubePlugin(),
            OtakulogiaPlugin(),
            SushiAnimesPlugin(),
            AnimesDigitalPlugin(),
            AnimeFirePlugin(),
            AnimesOnlineIOPlugin(),
            GoyabuPlugin(),
            AnRollPlugin(),
            AnimesOnlineCCPlugin(),
            AnibunkerPlugin(),
        )
}

class PluginRegistry(
    private val settings: SettingsRepository,
) {
    val all: List<ScraperPlugin> = PluginCatalog.create()
    val names: List<String> get() = all.map { it.name }

    fun enabled(): List<ScraperPlugin> = all.filter { settings.isPluginEnabled(it.name) }

    fun byName(name: String): ScraperPlugin? = all.firstOrNull { it.name == name }
}

class AnimeRepository(
    private val registry: PluginRegistry,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Runs blocking plugin work with a wall-clock budget without blocking on leftovers. */
    private suspend fun <T> timed(
        ms: Long,
        block: () -> T,
    ): T? = withTimeoutOrNull(ms) { scope.async { block() }.await() }

    /**
     * Searches every enabled plugin in parallel and invokes [onUpdate] after each
     * plugin answers, so the UI can fill results as they arrive instead of waiting
     * for the slowest source. Blocks until all plugins reply or [SEARCH_BUDGET_MS]
     * elapses.
     */
    suspend fun searchIncremental(
        query: String,
        onUpdate: (List<SearchHit>) -> Unit,
    ): List<SearchHit> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            onUpdate(emptyList())
            return emptyList()
        }
        val plugins = registry.enabled()
        if (plugins.isEmpty()) {
            onUpdate(emptyList())
            return emptyList()
        }
        val channel = Channel<Pair<String, List<AnimeMetadata>>>(Channel.UNLIMITED)
        val jobs =
            plugins.map { plugin ->
                scope.launch {
                    val result =
                        try {
                            plugin.searchAnime(trimmed)
                        } catch (_: Exception) {
                            emptyList()
                        }
                    channel.send(plugin.name to result)
                }
            }
        val perPlugin = HashMap<String, List<AnimeMetadata>>()
        var latest: List<SearchHit> = emptyList()
        try {
            withTimeoutOrNull(SEARCH_BUDGET_MS) {
                repeat(plugins.size) {
                    val (name, result) = channel.receive()
                    perPlugin[name] = result
                    latest =
                        SearchRules.mergeHits(
                            trimmed,
                            plugins.mapNotNull { p -> perPlugin[p.name]?.let { p.name to it } },
                        )
                    onUpdate(latest)
                }
            }
        } finally {
            jobs.forEach { it.cancel() }
            channel.close()
        }
        return latest
    }

    suspend fun search(query: String): List<SearchHit> = searchIncremental(query) {}

    suspend fun episodes(
        meta: AnimeMetadata,
        fallbackSeason: Int? = null,
    ): List<Episode> =
        coroutineScope {
            val plugin =
                registry.byName(meta.source)
                    ?: return@coroutineScope emptyList()
            val audio = AudioTrack.resolve(meta.audio, meta.params, meta.title, meta.url)
            val pluginParams =
                if (meta.params["audio"].isNullOrBlank()) {
                    meta.params + ("audio" to audio)
                } else {
                    meta.params
                }
            val batches =
                timed(20_000) {
                    try {
                        plugin.searchEpisodes(meta.title, meta.url, pluginParams)
                    } catch (_: Exception) {
                        emptyList()
                    }
                } ?: emptyList()
            EpisodeRules.normalizeEpisodes(
                batches,
                meta.source,
                fallbackSeason ?: TextUtils.seasonNumber(meta.title),
                fallbackAudio = audio,
            )
        }

    suspend fun episodes(
        source: String,
        animeTitle: String,
        animeUrl: String,
        params: Map<String, String> = emptyMap(),
        fallbackSeason: Int? = null,
        audio: String? = null,
    ): List<Episode> =
        episodes(
            AnimeMetadata(
                title = animeTitle,
                url = animeUrl,
                source = source,
                params = params,
                audio = audio,
            ),
            fallbackSeason,
        )

    suspend fun playerSources(
        source: String,
        episodeUrl: String,
    ): List<PlayerSource> {
        val plugin = registry.byName(source) ?: return emptyList()
        val container = mutableListOf<PlayerSource>()
        val completed =
            withTimeoutOrNull(25_000) {
                scope
                    .async {
                        try {
                            plugin.searchPlayerSrc(episodeUrl, container)
                        } catch (e: Exception) {
                            if (container.isEmpty()) throw e
                        }
                    }.await()
                true
            }
        if (completed == null && container.isEmpty()) {
            throw java.io.IOException("Tempo esgotado ao extrair o vídeo")
        }
        return container.toList()
    }

    companion object {
        private const val SEARCH_BUDGET_MS = 25_000L
    }
}
