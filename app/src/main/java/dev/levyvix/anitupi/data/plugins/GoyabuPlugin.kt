package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup

/** Port of scrapers/plugins/goyabu.py. */
class GoyabuPlugin : ScraperPlugin {
    override val name = "goyabu"
    override val displayName = "Goyabu"

    private val baseUrl = "https://goyabu.io"
    private val headers = PluginKit.defaultHeaders

    private val allEpisodesRe =
        Regex(
            """allEpisodes\s*=\s*(\[.*?\])\s*;""",
            RegexOption.DOT_MATCHES_ALL,
        )
    private val playersDataRe =
        Regex(
            """var\s+playersData\s*=\s*(\[.*?\])\s*;""",
            RegexOption.DOT_MATCHES_ALL,
        )
    private val tokenRe = Regex("""token=([^&\s]+)""")

    override fun searchAnime(query: String): List<AnimeMetadata> {
        val results = mutableListOf<AnimeMetadata>()
        try {
            val url = "$baseUrl/?s=${PluginKit.urlEncode(query)}"
            val html = Http.getText(url, headers = headers)
            val soup = Jsoup.parse(html)
            for (article in soup.select("article.boxAN")) {
                val a = article.selectFirst("a[href*='/anime/']")
                val titleEl = article.selectFirst("div.title")
                if (a == null || titleEl == null) continue
                val title = titleEl.text().trim()
                val link = a.attr("href").trim()
                if (title.isNotEmpty() && link.isNotEmpty()) {
                    results.add(AnimeMetadata(title = title, url = link, source = name))
                }
            }
        } catch (_: Exception) {
            // return whatever was collected so far
        }
        return results
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        return try {
            val html = Http.getText(url, headers = headers)
            val match = allEpisodesRe.find(html) ?: return emptyList()
            val episodes =
                Http.json.parseToJsonElement(match.groupValues[1]) as? JsonArray
                    ?: return emptyList()

            val titles = mutableListOf<String>()
            val urls = mutableListOf<String>()
            for (element in episodes) {
                val ep = element as? JsonObject ?: continue
                val epNum = (ep["episodio"] as? JsonPrimitive)?.contentOrNull
                val epName = (ep["episode_name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val link = (ep["link"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (link.isEmpty() || epNum.isNullOrEmpty()) continue
                var label = "Episódio $epNum"
                if (epName.isNotEmpty()) {
                    label = "$label - $epName"
                }
                val epUrl = if (link.startsWith("/")) "$baseUrl$link" else link
                titles.add(label)
                urls.add(epUrl)
            }

            if (titles.isNotEmpty() && urls.isNotEmpty()) {
                listOf(ScrapedEpisodes(titles = titles, urls = urls, source = name))
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        try {
            val html = Http.getText(url, headers = headers)
            val match =
                playersDataRe.find(html)
                    ?: throw PluginException("No playersData found in Goyabu episode page")
            val players =
                Http.json.parseToJsonElement(match.groupValues[1]) as? JsonArray
                    ?: throw PluginException("Invalid playersData in Goyabu episode page")

            for (element in players) {
                val player = element as? JsonObject ?: continue
                val playerUrl = (player["url"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val tokenMatch = tokenRe.find(playerUrl)
                val token = tokenMatch?.groupValues?.getOrNull(1).orEmpty()
                if (token.isNotEmpty()) {
                    val videoUrl = BloggerResolver.resolveBloggerToken(token)
                    if (videoUrl != null) {
                        PluginKit.storePlayerSource(
                            container,
                            videoUrl,
                            mapOf("Referer" to url, "User-Agent" to Http.USER_AGENT),
                        )
                    }
                }
            }

            if (container.isNotEmpty()) return

            throw PluginException("No playable video source found in Goyabu episode")
        } catch (e: Exception) {
            throw PluginException("Goyabu: ${e.message}", e)
        }
    }
}
