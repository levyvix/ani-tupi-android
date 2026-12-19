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

/** Port of scrapers/plugins/anitube.py. */
class AniTubePlugin : ScraperPlugin {
    override val name = "anitube"
    override val displayName = "AniTube"
    private val baseUrl = "https://www.anitube.zip"
    private val headers = PluginKit.defaultHeaders

    override fun searchAnime(query: String): List<AnimeMetadata> {
        val collected = LinkedHashMap<String, AnimeMetadata>()
        for (q in listOf(query, "$query todos os episodios")) {
            val url = "$baseUrl/wp-json/wp/v2/posts?search=${PluginKit.urlEncode(q)}&per_page=20"
            val payload =
                try {
                    Http.json.parseToJsonElement(Http.getText(url, headers = headers))
                } catch (_: Exception) {
                    continue
                }
            val posts = payload as? JsonArray ?: continue
            for (postElement in posts) {
                val post = postElement as? JsonObject ?: continue
                var title =
                    (post["title"] as? JsonObject)
                        ?.get("rendered")
                        ?.let { (it as? JsonPrimitive)?.contentOrNull }
                        .orEmpty()
                val link = (post["link"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (title.isBlank() || link.isBlank()) continue
                val lower = title.lowercase()
                if ("episódio" in lower &&
                    "todos" !in lower &&
                    (" – ep" in lower || "episódio " in lower)
                ) {
                    continue
                }
                title =
                    title
                        .replace(" – Todos os Episódios", "")
                        .replace(" – Todos Episódios", "")
                        .replace(" todos os episodios", "")
                        .replace(" todos episodios", "")
                        .replace("&#8211;", "–")
                        .trim()
                collected.putIfAbsent(
                    link,
                    AnimeMetadata(title = title, url = link, source = name),
                )
            }
        }
        return collected.values.toList()
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> =
        try {
            val separator = if ("?" in url) "&" else "?"
            val html = Http.getText("$url${separator}ord=1", headers = headers)
            val page = Jsoup.parse(html)
            val titles = mutableListOf<String>()
            val urls = mutableListOf<String>()
            for (a in page.select("a[title*='Episódio']")) {
                val href = a.attr("href")
                val title = a.attr("title")
                if (href.startsWith("http") && title.isNotBlank()) {
                    titles.add(title.trim())
                    urls.add(href)
                }
            }
            if (titles.isEmpty()) {
                emptyList()
            } else {
                listOf(ScrapedEpisodes(titles = titles, urls = urls, source = name))
            }
        } catch (_: Exception) {
            emptyList()
        }

    private fun iframeUrls(html: String): List<String> {
        val page = Jsoup.parse(html)
        return page
            .select("iframe[src]")
            .map { it.attr("src") }
            .filter { it.startsWith("http") }
            .sortedBy { if ("api.anivideo.net/cdn/" in it) 0 else 1 }
    }

    private fun extractPlayerHls(html: String): String? {
        val match = Regex("""file:\s*["']([^"']+\.m3u8[^"']*)["']""").find(html) ?: return null
        return match.groupValues[1].replace("\\/", "/")
    }

    private fun resolveIframePlayer(
        iframeUrl: String,
        episodeUrl: String,
        container: MutableList<PlayerSource>,
    ) {
        val playerHtml =
            Http.getText(
                iframeUrl,
                headers =
                    headers +
                        mapOf(
                            "Referer" to episodeUrl,
                            "Sec-Fetch-Dest" to "iframe",
                            "Sec-Fetch-Mode" to "navigate",
                            "Sec-Fetch-Site" to "cross-site",
                        ),
            )
        val hlsUrl = extractPlayerHls(playerHtml)
        val streamHeaders = mapOf("Referer" to episodeUrl, "User-Agent" to Http.USER_AGENT)
        if (hlsUrl != null) {
            PluginKit.storePlayerSource(container, hlsUrl, streamHeaders)
            return
        }
        val tokenMatch =
            Regex("""blogger\.com/video\.g\?token=([^"'&<>\s]+)""")
                .find(playerHtml)
        if (tokenMatch != null) {
            val resolved = BloggerResolver.resolveBloggerToken(tokenMatch.groupValues[1])
            if (resolved != null) {
                PluginKit.storePlayerSource(
                    container,
                    resolved,
                    mapOf("Referer" to episodeUrl, "User-Agent" to Http.USER_AGENT),
                )
            }
        }
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        val html = Http.getText(url, headers = headers)
        val streamHeaders = mapOf("Referer" to url, "User-Agent" to Http.USER_AGENT)
        val hls = PluginKit.extractAnivideoHls(html)
        if (hls != null) {
            PluginKit.storePlayerSource(container, hls, streamHeaders)
            return
        }
        for (iframeUrl in iframeUrls(html)) {
            try {
                resolveIframePlayer(iframeUrl, url, container)
            } catch (_: Exception) {
                // try next iframe
            }
            if (container.isNotEmpty()) return
        }
        if (container.isEmpty()) {
            throw PluginException("Nenhuma fonte reproduzível encontrada na página do AniTube")
        }
    }
}
