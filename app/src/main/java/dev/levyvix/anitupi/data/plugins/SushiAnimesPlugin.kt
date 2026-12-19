package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.net.Http
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** Port of scrapers/plugins/sushianimes.py. */
class SushiAnimesPlugin : ScraperPlugin {
    override val name = "sushianimes"
    override val displayName = "SushiAnimes"

    private val baseUrl = "https://sushianimes.com.br"
    private val headers =
        PluginKit.defaultHeaders +
            mapOf(
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
                "Accept-Language" to "pt-BR,pt;q=0.9,en-US;q=0.7,en;q=0.3",
                "Connection" to "keep-alive",
                "Upgrade-Insecure-Requests" to "1",
                "Sec-Fetch-Dest" to "document",
                "Sec-Fetch-Mode" to "navigate",
                "Sec-Fetch-Site" to "none",
                "Sec-Fetch-User" to "?1",
            )

    private val playerPatterns =
        listOf(
            Regex(
                """var\s+playerEmbed\s*=\s*["']([^"']+)["']""",
                RegexOption.IGNORE_CASE,
            ),
            Regex(
                "\"file\"\\s*:\\s*\"([^\"\\\\]+(?:\\\\.[^\"\\\\]*)*)\"",
                RegexOption.IGNORE_CASE,
            ),
            Regex(
                """https?:\\/\\/[^"'\s]+\.(?:m3u8|mp4)(?:[^"'\s]*)""",
                RegexOption.IGNORE_CASE,
            ),
            Regex(
                """https?://[^"'\s]+\.(?:m3u8|mp4)(?:[^"'\s]*)""",
                RegexOption.IGNORE_CASE,
            ),
        )

    private val seasonRe = Regex("""(?:temporada|season)\s*(\d+)""")
    private val seasonAltRe = Regex("""(?:^|\D)(\d+)(?:º|ª)?\s*(?:temporada|season)""")
    private val seasonNumRe = Regex("""(?:^|\D)([1-9]\d?)(?:º|ª)?""")
    private val dubbedRe = Regex("""\bdublado\b""", RegexOption.IGNORE_CASE)
    private val subbedRe = Regex("""\blegendado\b""", RegexOption.IGNORE_CASE)
    private val audioMarkerRe =
        Regex(
            """\s*[(-]?\s*(dublado|legendado)\s*[)]?\s*""",
            RegexOption.IGNORE_CASE,
        )
    private val whitespaceRe = Regex("""\s+""")
    private val cleanM3u8UrlRe =
        Regex(
            """https?://\S+?\.m3u8(?:\?[^\s"'<>;]*)?""",
            RegexOption.IGNORE_CASE,
        )
    private val cleanMp4UrlRe =
        Regex(
            """https?://\S+?\.mp4(?:\?[^\s"'<>;]*)?""",
            RegexOption.IGNORE_CASE,
        )

    private fun htmlUnescape(value: String): String = Parser.unescapeEntities(value, false)

    private fun extractEmbedIds(soup: Document): List<String> {
        val seen = mutableSetOf<String>()
        val ids = mutableListOf<String>()
        for (selector in listOf(
            ".btn-service.selected[data-embed]",
            "[data-embed]",
            ".play-btn[data-id]",
        )) {
            for (el in soup.select(selector)) {
                val raw = el.attr("data-embed").ifEmpty { el.attr("data-id") }
                if (raw.isNotEmpty()) {
                    val value = raw.trim()
                    if (seen.add(value)) ids.add(value)
                }
            }
        }
        return ids
    }

    private fun extractPlayerUrl(embedHtml: String): String? {
        val text = htmlUnescape(embedHtml)
        for (pattern in playerPatterns) {
            val match = pattern.find(text) ?: continue
            var playerUrl =
                if (match.groupValues.size > 1) {
                    match.groupValues[1]
                } else {
                    match.value
                }
            playerUrl = htmlUnescape(playerUrl)
            playerUrl = playerUrl.replace("\\/", "/")
            if (playerUrl.startsWith("//")) {
                playerUrl = "https:$playerUrl"
            }
            if (playerUrl.startsWith("http://") || playerUrl.startsWith("https://")) {
                val clean = cleanM3u8UrlRe.find(playerUrl) ?: cleanMp4UrlRe.find(playerUrl)
                return clean?.value ?: playerUrl
            }
        }
        return null
    }

    private fun normalizeUrl(href: String): String {
        if (href.startsWith("http://") || href.startsWith("https://")) return href
        return "$baseUrl$href"
    }

    private fun extractSeasonNumber(text: String): Int {
        val lowered = text.lowercase()
        seasonRe
            .find(lowered)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.let { return it }
        seasonAltRe
            .find(lowered)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.let { return it }
        seasonNumRe
            .find(lowered)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.let { return it }
        return 1
    }

    private fun buildResultTitle(
        title: String,
        season: Int,
    ): String {
        val normalized = title.trim()
        val audioSuffix =
            when {
                dubbedRe.containsMatchIn(normalized) -> " - Dublado"
                subbedRe.containsMatchIn(normalized) -> " - Legendado"
                else -> ""
            }
        var baseTitle = audioMarkerRe.replace(normalized, " ")
        baseTitle = whitespaceRe.replace(baseTitle, " ").trim()
        return if (season > 1) "$baseTitle $season$audioSuffix" else "$baseTitle$audioSuffix"
    }

    private fun fetchDocument(url: String): Document {
        val response = Http.getText(url, headers = headers)
        return Jsoup.parse(response)
    }

    private fun parseAnimeItem(item: Element): List<AnimeMetadata> {
        val anchor =
            item.selectFirst("a.list-title") ?: item.selectFirst("a.list-media")
                ?: return emptyList()
        val title = anchor.text().trim()
        val href = anchor.attr("href")
        if (title.isEmpty() || href.isEmpty()) return emptyList()

        val animeUrl = normalizeUrl(href)
        val seasonPanes =
            try {
                val animePage = fetchDocument(animeUrl)
                animePage.select(".episodes.tab-content .tab-pane[id^='season-']")
            } catch (_: Exception) {
                emptyList()
            }

        if (seasonPanes.size <= 1) {
            return listOf(
                AnimeMetadata(
                    title = buildResultTitle(title, 1),
                    url = animeUrl,
                    source = name,
                    params = mapOf("season" to "1"),
                ),
            )
        }

        val results = mutableListOf<AnimeMetadata>()
        for (pane in seasonPanes) {
            val seasonId = pane.attr("id").ifEmpty { "season-1" }
            val season = extractSeasonNumber(seasonId)
            results.add(
                AnimeMetadata(
                    title = buildResultTitle(title, season),
                    url = animeUrl,
                    source = name,
                    params = mapOf("season" to season.toString()),
                ),
            )
        }
        return results
    }

    override fun searchAnime(query: String): List<AnimeMetadata> {
        return try {
            val url = "$baseUrl/search/${PluginKit.urlEncode(query)}"
            val soup = fetchDocument(url)
            val animeItems = soup.select("#animes .list-movie")
            if (animeItems.isEmpty()) return emptyList()

            val results = mutableListOf<AnimeMetadata>()
            for (item in animeItems) {
                results.addAll(parseAnimeItem(item))
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        return try {
            val soup = fetchDocument(url)

            var season = params?.get("season")?.toIntOrNull()
            if (season == null || season == 0) {
                season = extractSeasonNumber(anime)
            }

            val seasonPane =
                soup.selectFirst(
                    ".episodes.tab-content .tab-pane#season-$season",
                )
                    ?: return emptyList()

            val titles = mutableListOf<String>()
            val urls = mutableListOf<String>()
            for (episode in seasonPane.select("a[href*='/anime/']")) {
                val href = episode.attr("href")
                if (href.isEmpty()) continue

                val episodeTitle = episode.attr("title").trim()
                val nameEl = episode.selectFirst(".name")
                val episodeName = nameEl?.text()?.trim().orEmpty()
                val fullTitle = "$episodeTitle $episodeName".trim()

                titles.add(fullTitle)
                urls.add(normalizeUrl(href))
            }

            if (titles.isNotEmpty() && urls.isNotEmpty()) {
                listOf(
                    ScrapedEpisodes(
                        titles = titles,
                        urls = urls,
                        source = name,
                        season = season,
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
        val soup =
            try {
                fetchDocument(url)
            } catch (_: Exception) {
                return
            }

        val embedIds = extractEmbedIds(soup)
        if (embedIds.isEmpty()) {
            throw PluginException("No embed ID found in SushiAnimes episode page: $url")
        }

        val ajaxHeaders =
            headers +
                mapOf(
                    "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                    "X-Requested-With" to "XMLHttpRequest",
                    "Referer" to url,
                )

        var found = false
        for (embedId in embedIds) {
            try {
                val embedResponse =
                    Http.postForm(
                        "$baseUrl/ajax/embed",
                        mapOf("id" to embedId),
                        headers = ajaxHeaders,
                    )
                val playerUrl = extractPlayerUrl(embedResponse)
                if (playerUrl != null) {
                    PluginKit.storePlayerSource(
                        container,
                        playerUrl,
                        mapOf("Referer" to url, "User-Agent" to Http.USER_AGENT),
                    )
                    found = true
                }
            } catch (_: Exception) {
                // try next embed
            }
        }

        if (!found) {
            throw PluginException("No player URL found in any SushiAnimes embed for: $url")
        }
    }
}
