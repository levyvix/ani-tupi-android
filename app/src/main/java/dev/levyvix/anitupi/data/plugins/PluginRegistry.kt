package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.AnimeSource
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.model.SearchHit
import dev.levyvix.anitupi.data.model.SearchRanking
import dev.levyvix.anitupi.data.model.TextUtils
import dev.levyvix.anitupi.data.repo.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** All compiled-in plugins. Ported one file per source, mirroring scrapers/plugins/. */
object PluginCatalog {
    fun create(): List<ScraperPlugin> = listOf(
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

class PluginRegistry(private val settings: SettingsRepository) {
    val all: List<ScraperPlugin> = PluginCatalog.create()
    val names: List<String> get() = all.map { it.name }

    fun enabled(): List<ScraperPlugin> = all.filter { settings.isPluginEnabled(it.name) }

    fun byName(name: String): ScraperPlugin? = all.firstOrNull { it.name == name }
}

class AnimeRepository(private val registry: PluginRegistry) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Runs blocking plugin work with a wall-clock budget without blocking on leftovers. */
    private suspend fun <T> timed(ms: Long, block: () -> T): T? =
        withTimeoutOrNull(ms) { scope.async { block() }.await() }

    suspend fun search(query: String): List<SearchHit> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope emptyList()
        val jobs = registry.enabled().map { plugin ->
            scope.async {
                try {
                    plugin.searchAnime(trimmed).map { it to plugin.name }
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
        val perPlugin: List<Pair<AnimeMetadata, String>> =
            withTimeoutOrNull(20_000) { jobs.awaitAll().flatten() } ?: run {
            val finished = jobs.mapNotNull { job ->
                if (job.isCompleted) runCatching { job.await() }.getOrNull() else null
            }.flatten()
            jobs.forEach { if (!it.isCompleted) it.cancel() }
            finished
        }

        val merged = LinkedHashMap<String, MutableList<AnimeMetadata>>()
        val titles = HashMap<String, String>()
        for ((meta, _) in perPlugin) {
            if (meta.title.isBlank() || !meta.url.startsWith("http")) continue
            val key = TextUtils.normalizeTitleForDedup(meta.title)
            if (key.isEmpty()) continue
            merged.getOrPut(key) { mutableListOf() }.add(meta)
            if (key !in titles) titles[key] = meta.title
        }
        merged.map { (key, entries) ->
            val dedup = entries.distinctBy { it.source to it.url }
            SearchHit(
                title = titles[key] ?: entries.first().title,
                normalizedTitle = key,
                sources = dedup.map { AnimeSource(it.url, it.source, it.params) },
            )
        }.sortedByDescending { SearchRanking.rank(trimmed, it.title) }
    }

    suspend fun episodes(meta: AnimeMetadata): List<Episode> = coroutineScope {
        val plugin = registry.byName(meta.source)
            ?: return@coroutineScope emptyList()
        val batches = timed(20_000) {
            try {
                plugin.searchEpisodes(meta.title, meta.url, meta.params)
            } catch (_: Exception) {
                emptyList()
            }
        } ?: emptyList()
        normalizeEpisodes(batches, meta.source)
    }

    suspend fun episodes(
        source: String,
        animeTitle: String,
        animeUrl: String,
        params: Map<String, String> = emptyMap(),
    ): List<Episode> = episodes(
        AnimeMetadata(title = animeTitle, url = animeUrl, source = source, params = params),
    )

    suspend fun playerSources(source: String, episodeUrl: String): List<PlayerSource> {
        val plugin = registry.byName(source) ?: return emptyList()
        val container = mutableListOf<PlayerSource>()
        val completed = withTimeoutOrNull(25_000) {
            scope.async {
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
        fun normalizeEpisodes(batches: List<ScrapedEpisodes>, source: String): List<Episode> {
            val result = LinkedHashMap<Pair<Int, Int>, Episode>()
            for (batch in batches) {
                if (batch.source.isBlank()) continue
                val size = minOf(batch.titles.size, batch.urls.size)
                for (i in 0 until size) {
                    val title = batch.titles[i]
                    val url = batch.urls[i]
                    if (!url.startsWith("http")) continue
                    val number = TextUtils.episodeNumber(title) ?: continue
                    val season = if (batch.season > 1) batch.season else TextUtils.seasonNumber(title)
                    val key = season to number
                    if (key !in result) {
                        result[key] = Episode(
                            number = number,
                            title = title.trim(),
                            url = url,
                            source = source.ifBlank { batch.source },
                            season = season,
                        )
                    }
                }
            }
            return result.values.sortedWith(compareBy({ it.season }, { it.number }))
        }
    }
}
