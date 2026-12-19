package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.net.Http
import org.jsoup.Jsoup

/** Port of scrapers/plugins/animesonlinecc.py. */
class AnimesOnlineCCPlugin : ScraperPlugin {
    override val name = "animesonlinecc"
    override val displayName = "AnimesOnlineCC"
    private val baseUrl = "https://animesonlinecc.to"
    private val headers = PluginKit.defaultHeaders

    private val episodePartsRegex = Regex("""/episodio/(.+?)-episodio-(\d+)/?$""")
    private val animeSlugRegex = Regex("""/anime/([^/]+)""")
    private val tokenRegex = Regex("""token=([^&\s"']+)""")

    private fun seasonFromSlug(
        episodeSlug: String,
        animeSlug: String,
    ): Int {
        if (animeSlug.isEmpty() || episodeSlug == animeSlug) return 1
        if (episodeSlug.startsWith("$animeSlug-")) {
            val suffix = episodeSlug.substring(animeSlug.length + 1)
            if (suffix.isNotEmpty() && suffix.all { it.isDigit() }) {
                return suffix.toIntOrNull() ?: 1
            }
        }
        return 1
    }

    override fun searchAnime(query: String): List<AnimeMetadata> {
        val results = mutableListOf<AnimeMetadata>()
        try {
            val url = "$baseUrl/search/${PluginKit.urlEncode(query)}"
            val html = Http.getText(url, headers = headers)
            val soup = Jsoup.parse(html)
            for (article in soup.select("article")) {
                val a =
                    article.select("a[href]").firstOrNull { it.attr("href").contains("/anime/") }
                        ?: continue
                val titleEl = article.selectFirst("h2, h3")
                val title = titleEl?.text()?.trim() ?: a.text().trim()
                val link = a.attr("href")
                if (title.isNotEmpty() && link.isNotEmpty()) {
                    results.add(AnimeMetadata(title = title, url = link, source = name))
                }
            }
        } catch (_: Exception) {
            // Return whatever was collected; network/parse failures yield an empty list.
        }
        return results
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        val targetSeason =
            params
                ?.get("season")
                ?.takeIf { it.isNotEmpty() }
                ?.toIntOrNull() ?: 1

        val animeSlug =
            animeSlugRegex
                .find(url)
                ?.groupValues
                ?.get(1)
                .orEmpty()

        return try {
            val html = Http.getText(url, headers = headers)
            val soup = Jsoup.parse(html)

            val seen = mutableSetOf<String>()
            val episodes = mutableListOf<Pair<Int, String>>()
            for (a in soup.select("a[href]")) {
                var epUrl = a.attr("href")
                if (!epUrl.contains("/episodio/")) continue
                if (epUrl.startsWith("//")) epUrl = "https:$epUrl"
                val parts = episodePartsRegex.find(epUrl)
                if (!epUrl.startsWith("http") || parts == null || epUrl in seen) continue
                val slug = parts.groupValues[1]
                val num = parts.groupValues[2].toIntOrNull() ?: continue
                if (seasonFromSlug(slug, animeSlug) != targetSeason) continue
                seen.add(epUrl)
                episodes.add(num to epUrl)
            }

            episodes.sortBy { it.first }
            val titles = episodes.map { "Episódio ${it.first}" }
            val urls = episodes.map { it.second }
            if (titles.isNotEmpty() && urls.isNotEmpty()) {
                listOf(
                    ScrapedEpisodes(
                        titles = titles,
                        urls = urls,
                        source = name,
                        season = targetSeason,
                    ),
                )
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
            val soup = Jsoup.parse(html)

            val iframes =
                soup
                    .select("iframe[src]")
                    .filter { it.attr("src").contains(Regex("""blogger\.com/video\.g""")) }
            if (iframes.isEmpty()) {
                throw PluginException("No blogger iframe found in AnimesOnlineCC episode page")
            }

            val streamHeaders = mapOf("Referer" to url, "User-Agent" to Http.USER_AGENT)
            for (iframe in iframes) {
                val src = iframe.attr("src")
                val token = tokenRegex.find(src)?.groupValues?.get(1) ?: continue
                val videoUrl =
                    try {
                        BloggerResolver.resolveBloggerToken(token)
                    } catch (_: Exception) {
                        continue
                    } ?: continue
                PluginKit.storePlayerSource(container, videoUrl, streamHeaders)
            }

            if (container.isNotEmpty()) return
            throw PluginException("No playable blogger source in AnimesOnlineCC episode page")
        } catch (e: PluginException) {
            throw PluginException("AnimesOnlineCC: ${e.message}", e)
        } catch (e: Exception) {
            throw PluginException("AnimesOnlineCC: ${e.message}", e)
        }
    }
}
