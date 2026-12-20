package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.AudioTrack
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.Base64
import java.util.Locale

/** Port of scrapers/plugins/anroll.py. */
class AnRollPlugin : ScraperPlugin {
    override val name = "anroll"
    override val displayName = "AnRoll"
    private val baseUrl = "https://anroll.cc"
    private val headers = PluginKit.defaultHeaders

    private val titleDubHdRegex = Regex("""^(DUB|LEG)HD""")
    private val titleYearRegex = Regex("""\s*\d{4}$""")
    private val titleLegRegex = Regex("""\s*\(?Legendado\)?\s*$""", RegexOption.IGNORE_CASE)
    private val episodeNumberRegex =
        Regex(
            """(?:epis[oó]dio|ep\.?)[\s-]*(\d+)""",
            RegexOption.IGNORE_CASE,
        )
    private val episodePathRegex =
        Regex(
            """-(?:episodio|filler)-(\d+)(?:-\d+)?/?$""",
            RegexOption.IGNORE_CASE,
        )
    private val firstEpisodeHrefRegex = Regex("""/\d+/?$""")
    private val sidebarEpisodeRegex = Regex("""https://(?:anroll\.io|anroll\.cc)/\d+/?$""")

    private fun urlPath(url: String): String =
        try {
            java.net
                .URI(url)
                .path
                .orEmpty()
        } catch (_: Exception) {
            ""
        }

    private fun hostname(url: String): String? =
        try {
            java.net
                .URI(url)
                .host
                ?.lowercase(Locale.ROOT)
        } catch (_: Exception) {
            null
        }

    private fun animeSlug(url: String): String? {
        val parts = urlPath(url).split("/").filter { it.isNotEmpty() }
        if (parts.size >= 2 && parts[parts.size - 2] in setOf("anime", "animes")) {
            return parts.last().lowercase(Locale.ROOT)
        }
        return null
    }

    private fun belongsToAnime(
        href: String,
        animeSlug: String?,
    ): Boolean {
        if (animeSlug.isNullOrEmpty()) return true
        val path = urlPath(href)
        if (!path.startsWith("/episodios/")) return true
        val prefix = "/episodios/$animeSlug-"
        val lowerPath = path.lowercase(Locale.ROOT)
        return lowerPath.startsWith(prefix + "episodio-") ||
            lowerPath.startsWith(prefix + "filler-")
    }

    override fun searchAnime(query: String): List<AnimeMetadata> {
        val results = mutableListOf<AnimeMetadata>()
        try {
            val url = "$baseUrl/?s=${PluginKit.urlEncode(query)}"
            val html = Http.getText(url, headers = headers)
            val soup = Jsoup.parse(html)

            val cards = soup.select("article.anime-card")
            val links: List<Element?> =
                if (cards.isNotEmpty()) {
                    cards.map { card -> card.selectFirst("a[href]") }
                } else {
                    soup
                        .select("div.title a[href]")
                        .filter { it.attr("href").contains("/animes/") }
                }

            val seen = mutableSetOf<String>()
            for (a in links) {
                if (a == null) continue
                val href = PluginKit.absolutize(baseUrl, a.attr("href"))
                if ("/anime/" !in href && "/animes/" !in href) continue
                if (href in seen) continue
                seen.add(href)
                val img = a.selectFirst("img")
                var title =
                    if (img != null) {
                        img.attr("alt").trim()
                    } else {
                        a.text().trim()
                    }
                val rawTitle = title
                title = titleDubHdRegex.replace(title, "").trim()
                title = titleYearRegex.replace(title, "").trim()
                title = titleLegRegex.replace(title, "").trim()
                val audio =
                    AudioTrack.detect(rawTitle)
                        ?: AudioTrack.detect(href)
                        ?: when {
                            rawTitle.startsWith("DUB", ignoreCase = true) -> AudioTrack.DUBLADO
                            rawTitle.startsWith("LEG", ignoreCase = true) -> AudioTrack.LEGENDADO
                            else -> AudioTrack.LEGENDADO
                        }
                if (title.isNotEmpty() && href.isNotEmpty()) {
                    results.add(
                        AnimeMetadata(title = title, url = href, source = name, audio = audio),
                    )
                }
            }
        } catch (_: Exception) {
            // Network/parse failure yields an empty list.
        }
        return results
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> =
        try {
            val html = Http.getText(url, headers = headers)
            val soup = Jsoup.parse(html)
            val slug = animeSlug(url)
            val episodes = LinkedHashMap<Int, Pair<String, String>>()

            for (anchor in soup.select("a.ep-text-item[href], .episodes a[href]")) {
                val rawHref = anchor.attr("href")
                val isTabLink = anchor.hasClass("ep-text-item") && rawHref.isNotEmpty()
                val isEpisodeListLink =
                    rawHref.contains("/episodios/") &&
                        anchor.parents().any { it.hasClass("episodes") }
                if (!isTabLink && !isEpisodeListLink) continue

                val href = PluginKit.absolutize(baseUrl, rawHref)
                if (!belongsToAnime(href, slug)) continue
                val dataEp = anchor.attr("data-ep")
                val number: Int
                val label: String
                if (dataEp.isNotEmpty() && dataEp.all { it.isDigit() }) {
                    number = dataEp.toIntOrNull() ?: continue
                    label = "Ep.${number.toString().padStart(3, '0')}"
                } else {
                    var match = episodePathRegex.find(urlPath(href))
                    if (match == null) {
                        match = episodeNumberRegex.find(anchor.text().trim())
                    }
                    if (match == null) continue
                    number = match.groupValues[1].toIntOrNull() ?: continue
                    label = "Episódio $number"
                }
                episodes.putIfAbsent(number, label to href)
            }

            var titles = episodes.keys.sorted().map { episodes[it]!!.first }
            var urls = episodes.keys.sorted().map { episodes[it]!!.second }
            if (titles.isEmpty()) {
                val firstEpUrl = findFirstEpisodeUrl(soup)
                if (firstEpUrl != null) {
                    val fromSidebar = episodesFromSidebar(firstEpUrl)
                    titles = fromSidebar.first
                    urls = fromSidebar.second
                }
            }
            if (titles.isNotEmpty() && urls.isNotEmpty()) {
                listOf(ScrapedEpisodes(titles = titles, urls = urls, source = name))
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }

    private fun findFirstEpisodeUrl(soup: Document): String? {
        for (anchor in soup.select("a[href]")) {
            if ("Primeiro" !in anchor.text().trim()) continue
            val href = anchor.attr("href")
            if (firstEpisodeHrefRegex.containsMatchIn(href)) {
                return if (href.startsWith("http")) href else "$baseUrl$href"
            }
        }
        return null
    }

    private fun episodesFromSidebar(firstEpUrl: String): Pair<List<String>, List<String>> {
        val html = Http.getText(firstEpUrl, headers = headers)
        val soup = Jsoup.parse(html)

        val sidebar =
            soup.selectFirst(".ep-list-box")
                ?: return emptyList<String>() to emptyList<String>()
        val titles = mutableListOf<String>()
        val urls = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (anchor in sidebar.select("a[href]")) {
            val href = anchor.attr("href")
            if (!sidebarEpisodeRegex.matches(href)) continue
            if (href in seen) continue
            seen.add(href)
            val dataEp = anchor.attr("data-ep")
            val epNum = if (dataEp.isNotEmpty()) dataEp else (urls.size + 1).toString()
            val number = epNum.trim().toIntOrNull()
            val label =
                if (number != null) {
                    "Ep.${number.toString().padStart(3, '0')}"
                } else {
                    "Ep.${(urls.size + 1).toString().padStart(3, '0')}"
                }
            titles.add(label)
            urls.add(href)
        }
        return titles to urls
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        if (hostname(url) == hostname(baseUrl)) {
            searchDooplayPlayerSrc(url, container)
            if (container.isNotEmpty()) return
            throw PluginException("AnRoll: no playable Blogger source found")
        }

        // The anidrive player requires loading the page in a trusted browser
        // session (Selenium in the Python plugin). That browser path is not
        // available in the Android plugin, so no playable source can be resolved.
        throw PluginException("AnRoll: anidrive player requires a browser session")
    }

    private fun searchDooplayPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        val html = Http.getText(url, headers = headers)
        val soup = Jsoup.parse(html)
        val options = soup.select("#playeroptionsul li.dooplay_player_option")
        val streamHeaders = mapOf("Referer" to url, "User-Agent" to Http.USER_AGENT)
        for (option in options) {
            val postId = option.attr("data-post")
            val playerType = option.attr("data-type")
            val sourceNumber = option.attr("data-nume")
            if (!(
                    postId.isNotEmpty() &&
                        postId.all { it.isDigit() } &&
                        playerType.isNotEmpty() &&
                        sourceNumber.isNotEmpty() &&
                        sourceNumber.all { it.isDigit() }
                )
            ) {
                continue
            }

            val apiUrl =
                PluginKit.absolutize(
                    baseUrl,
                    "/wp-json/dooplayer/v2/$postId/$playerType/$sourceNumber",
                )
            var videoUrl: String? = null
            try {
                val apiResponse =
                    Http.getText(
                        apiUrl,
                        headers = headers + mapOf("Referer" to url),
                    )
                val playerData =
                    Http.json.parseToJsonElement(apiResponse) as? JsonObject
                        ?: continue
                val embedUrl = (playerData["embed_url"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (hostname(embedUrl) != hostname(baseUrl)) continue

                val embedResponse =
                    Http.getText(
                        embedUrl,
                        headers = headers + mapOf("Referer" to url),
                    )
                val playerSoup = Jsoup.parse(embedResponse)
                val playerScript =
                    playerSoup
                        .select("script")
                        .map { it.data().ifEmpty { it.text() } }
                        .firstOrNull { "var jw" in it }
                        .orEmpty()
                val configMatch =
                    Regex("""var\s+jw\s*=\s*""").find(playerScript)
                        ?: continue
                val configJson =
                    extractJsonObject(playerScript, configMatch.range.last + 1)
                        ?: continue
                val config =
                    Http.json.parseToJsonElement(configJson) as? JsonObject
                        ?: continue
                val encodedToken = (config["file"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (encodedToken.isEmpty()) continue
                val decodedToken =
                    String(
                        Base64.getMimeDecoder().decode(encodedToken),
                        Charsets.UTF_8,
                    ).reversed()
                val resolved = BloggerResolver.resolveBloggerToken(decodedToken) ?: continue
                videoUrl = resolved
            } catch (_: Exception) {
                continue
            }

            if (videoUrl != null) {
                PluginKit.storePlayerSource(container, videoUrl, streamHeaders)
            }
        }
    }

    /** Mirror json.JSONDecoder().raw_decode for a JSON object starting at or after [start]. */
    private fun extractJsonObject(
        text: String,
        start: Int,
    ): String? {
        var i = start
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length || text[i] != '{') return null
        val begin = i
        var depth = 0
        var inString = false
        var escaped = false
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return text.substring(begin, i + 1)
                    }
                }
            }
            i++
        }
        return null
    }
}
