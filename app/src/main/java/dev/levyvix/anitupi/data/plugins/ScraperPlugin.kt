package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes

/**
 * Contract every anime source implements. Ported 1:1 from ani-tupi's Python
 * plugins: search -> episodes -> playable sources.
 */
interface ScraperPlugin {
    val name: String
    val displayName: String

    fun searchAnime(query: String): List<AnimeMetadata>

    fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>? = null,
    ): List<ScrapedEpisodes>

    fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    )
}

class PluginException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
