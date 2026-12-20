package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.AudioTrack
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import java.net.URI
import java.util.Base64
import java.util.Locale
import kotlin.math.roundToInt

/** Port of scrapers/plugins/animesdigital.py. */
class AnimesDigitalPlugin : ScraperPlugin {
    override val name = "animesdigital"
    override val displayName = "AnimesDigital"

    private val apiUrl = "https://animesdigital.org/func/listanime"
    private val apiToken = "c1deb78cd4"
    private val siteBaseUrl = "https://animesdigital.org"
    private val episodeCardMarker = "class=\"item_ep b_flex\""

    private val browserHeaders =
        mapOf(
            "User-Agent" to Http.USER_AGENT,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "pt-BR,pt;q=0.9,en;q=0.8",
            "Referer" to "https://animesdigital.org",
        )

    private val apiHeaders =
        mapOf(
            "User-Agent" to Http.USER_AGENT,
            "Accept" to "application/json, text/javascript, */*; q=0.01",
            "Accept-Language" to "en-US,en;q=0.5",
            "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://animesdigital.org",
            "Referer" to "https://animesdigital.org/animes-legendados-online",
            "Sec-Fetch-Dest" to "empty",
            "Sec-Fetch-Mode" to "cors",
            "Sec-Fetch-Site" to "same-origin",
        )

    private data class AnimeResult(
        val title: String,
        val url: String,
        val image: String,
    )

    private data class EpisodeInfo(
        val animeTitle: String,
        val episodeNumber: Int,
        val episodeUrl: String,
    )

    private class AnimeEntry(
        val baseTitle: String,
        var legendado: String? = null,
        var dublado: String? = null,
        var image: String = "",
    )

    private fun ensureOdrParam(url: String): String {
        if ("odr=" in url) return url
        return url + if ("?" in url) "&odr=1" else "?odr=1"
    }

    private fun stripAudioMarker(title: String): String = title.replace(" Dublado", "").replace(" dublado", "").trim()

    private fun episodeNumber(value: String): Int? {
        val match =
            Regex("""(?:epis[oó]dio|ep)\s*0*(\d+)\b""", RegexOption.IGNORE_CASE)
                .find(value) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    private fun normalizeSpaces(value: String): String = value.split(Regex("""\s+""")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun decodeBase64(value: String): String? =
        try {
            val padded = value + "=".repeat((4 - value.length % 4) % 4)
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }

    private fun decodeQuery(value: String): String =
        try {
            PluginKit.urlDecode(value)
        } catch (_: Exception) {
            value
        }

    private fun queryParams(url: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val query = url.substringAfter("?", "").substringBefore("#")
        if (query.isEmpty()) return result
        for (part in query.split("&")) {
            if (part.isEmpty()) continue
            val index = part.indexOf('=')
            val rawKey = if (index >= 0) part.substring(0, index) else part
            val rawValue = if (index >= 0) part.substring(index + 1) else ""
            val key = decodeQuery(rawKey)
            val value = decodeQuery(rawValue)
            if (value.isNotEmpty() && key !in result) result[key] = value
        }
        return result
    }

    private fun parseLinkFromFragment(html: String): Pair<String, String>? {
        val soup = Jsoup.parse(html)
        val link = soup.selectFirst("a[href]") ?: return null
        val url = link.attr("href")
        val titleElem = link.selectFirst("span.title_anime")
        val title = titleElem?.text()?.trim().orEmpty()
        return if (title.isNotEmpty() && url.isNotEmpty()) title to url else null
    }

    private fun parseHtmlResults(fragments: List<String>): List<AnimeResult> {
        val results = mutableListOf<AnimeResult>()
        for (html in fragments) {
            try {
                val (title, url) = parseLinkFromFragment(html) ?: continue
                val soup = Jsoup.parse(html)
                val link = soup.selectFirst("a[href]")
                val image = link?.selectFirst("img")?.attr("src").orEmpty()
                results.add(AnimeResult(title = title, url = url, image = image))
            } catch (_: Exception) {
                // Skip malformed fragment.
            }
        }
        return results
    }

    private fun searchApi(
        query: String,
        page: Int = 1,
        limit: Int = 200,
        audioType: String = "legendado",
    ): List<AnimeResult> {
        val filters =
            JsonObject(
                mapOf(
                    "filter_data" to
                        JsonPrimitive(
                            "filter_letter=0&type_url=animes&filter_audio=$audioType&filter_order=name",
                        ),
                    "filter_genre_add" to JsonArray(emptyList()),
                    "filter_genre_del" to JsonArray(emptyList()),
                ),
            ).toString()
        val payload =
            linkedMapOf(
                "token" to apiToken,
                "pagina" to page.toString(),
                "search" to query,
                "limit" to limit.toString(),
                "type" to "lista",
                "filters" to filters,
            )
        val body =
            payload.entries.joinToString("&") { (key, value) ->
                "${PluginKit.urlEncode(key)}=${PluginKit.urlEncode(value)}"
            }
        return try {
            val text =
                Http.request(
                    url = apiUrl,
                    method = "POST",
                    headers = apiHeaders,
                    body = body,
                    contentType = "application/x-www-form-urlencoded; charset=UTF-8",
                )
            val root = Http.json.parseToJsonElement(text) as? JsonObject ?: return emptyList()
            val fragments =
                (root["results"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    .orEmpty()
            parseHtmlResults(fragments)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun normalizeTitleForSlug(title: String): String {
        var normalized =
            Regex(
                """\s+(\d+)(?:nd|st|th|rd)\s+season\b""",
                RegexOption.IGNORE_CASE,
            ).replace(title) { match -> " ${match.groupValues[1]}" }
        normalized =
            Regex(
                """\bseason\s+(\d+)\b""",
                RegexOption.IGNORE_CASE,
            ).replace(normalized) { match -> match.groupValues[1] }
        normalized = normalized.replace(Regex("""[^a-zA-Z0-9\s]"""), "")
        normalized = normalizeSpaces(normalized)
        return normalized.lowercase(Locale.ROOT).replace(" ", "-")
    }

    private fun extractSeriesUrl(episodeUrl: String): String? =
        try {
            val text = Http.getText(episodeUrl, headers = browserHeaders)
            val soup = Jsoup.parse(text)
            val link = soup.selectFirst("""div.epsL a[href*='/anime/a/']""")
            if (link != null) {
                var href = link.attr("href")
                if (href.isNotEmpty() && !href.startsWith("http")) {
                    href = "$siteBaseUrl$href"
                }
                href.takeIf { it.isNotEmpty() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

    private fun mergeInto(
        allAnime: MutableMap<String, AnimeEntry>,
        normalized: String,
        audioType: String,
        url: String,
        image: String = "",
    ) {
        val entry =
            allAnime.getOrPut(normalized) {
                AnimeEntry(baseTitle = normalized, image = image)
            }
        when (audioType) {
            "legendado" -> entry.legendado = url
            "dublado" -> entry.dublado = url
        }
    }

    private fun collectApiResults(queryWords: List<String>): MutableMap<String, AnimeEntry> {
        val allAnime = linkedMapOf<String, AnimeEntry>()
        val audioTypes = listOf("legendado", "dublado")
        for (wordCount in 1..queryWords.size) {
            val incrementalQuery = queryWords.take(wordCount).joinToString(" ")
            for (audioType in audioTypes) {
                val results = searchApi(incrementalQuery, audioType = audioType)
                for (result in results) {
                    val normalized = stripAudioMarker(result.title)
                    mergeInto(
                        allAnime,
                        normalized,
                        audioType,
                        result.url,
                        result.image,
                    )
                }
            }
        }
        return allAnime
    }

    private fun collectHomepageResults(queryWords: List<String>): MutableMap<String, AnimeEntry> {
        val allAnime = linkedMapOf<String, AnimeEntry>()
        val homepageEpisodes =
            try {
                fetchHomepageEpisodes()
            } catch (_: Exception) {
                return allAnime
            }

        for (wordCount in 1..queryWords.size) {
            val incrementalQuery = queryWords.take(wordCount).joinToString(" ")
            for (audioType in listOf("legendado", "dublado")) {
                val homepageResults =
                    matchHomepageEpisodes(
                        homepageEpisodes,
                        incrementalQuery,
                        audioType,
                    )
                val seenTitles = mutableSetOf<String>()
                for (ep in homepageResults) {
                    val title = ep.animeTitle
                    val episodeUrl = ep.episodeUrl
                    if (title.isEmpty() || episodeUrl.isEmpty() || title in seenTitles) continue
                    seenTitles.add(title)
                    val seriesUrl = extractSeriesUrl(episodeUrl)
                    if (!seriesUrl.isNullOrEmpty()) {
                        val normalized = stripAudioMarker(title)
                        mergeInto(allAnime, normalized, audioType, seriesUrl)
                    }
                }
            }
        }
        return allAnime
    }

    private fun collectSlugResults(query: String): MutableMap<String, AnimeEntry> {
        val allAnime = linkedMapOf<String, AnimeEntry>()
        val completeSlug = normalizeTitleForSlug(query)
        for (audioType in listOf("legendado", "dublado")) {
            val slug = if (audioType == "legendado") completeSlug else "$completeSlug-dublado"
            val url = ensureOdrParam("$siteBaseUrl/anime/a/$slug")
            val ok =
                try {
                    val body = Http.getText(url, headers = browserHeaders)
                    body.isNotEmpty() && episodeCardMarker in body
                } catch (_: Exception) {
                    false
                }
            if (ok) mergeInto(allAnime, query, audioType, url)
        }
        return allAnime
    }

    private fun addDeduplicated(allAnime: Map<String, AnimeEntry>): List<AnimeMetadata> {
        val results = mutableListOf<AnimeMetadata>()
        val seenUrls = mutableSetOf<String>()
        for (data in allAnime.values) {
            val legendadoUrl = data.legendado
            val dubladoUrl = data.dublado
            val keepLegendado = !legendadoUrl.isNullOrEmpty() && legendadoUrl !in seenUrls
            val keepDublado = !dubladoUrl.isNullOrEmpty() && dubladoUrl !in seenUrls
            if (keepLegendado && legendadoUrl != null) {
                seenUrls.add(legendadoUrl)
                results.add(
                    AnimeMetadata(
                        title = data.baseTitle,
                        url = legendadoUrl,
                        source = name,
                        audio = AudioTrack.LEGENDADO,
                    ),
                )
            }
            if (keepDublado && dubladoUrl != null) {
                seenUrls.add(dubladoUrl)
                results.add(
                    AnimeMetadata(
                        title = "${data.baseTitle} Dublado",
                        url = dubladoUrl,
                        source = name,
                        audio = AudioTrack.DUBLADO,
                    ),
                )
            }
        }
        return results
    }

    override fun searchAnime(query: String): List<AnimeMetadata> {
        val queryWords =
            query
                .lowercase(Locale.ROOT)
                .trim()
                .split(Regex("""\s+"""))
                .filter { it.isNotEmpty() }
        val allAnime = collectApiResults(queryWords)
        val homepageResults = collectHomepageResults(queryWords)
        for ((normalized, data) in homepageResults) {
            val existing = allAnime[normalized]
            if (existing == null) {
                allAnime[normalized] = data
            } else {
                if (existing.legendado.isNullOrEmpty()) existing.legendado = data.legendado
                if (existing.dublado.isNullOrEmpty()) existing.dublado = data.dublado
            }
        }
        val combined = if (allAnime.isEmpty()) collectSlugResults(query) else allAnime
        return addDeduplicated(combined)
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        return try {
            val (titles, urls) = scrapeSeriesPage(anime, url)
            val audioType =
                AudioTrack.normalize(params?.get("audio"))
                    ?: AudioTrack.detect(anime)
                    ?: AudioTrack.LEGENDADO
            val homepageEpisodes = searchHomepageIncremental(anime, audioType)

            if (homepageEpisodes.isNotEmpty()) {
                val merged = mergeHomepageEpisodes(anime, urls, homepageEpisodes, urls.size)
                if (merged != null) {
                    return listOf(
                        ScrapedEpisodes(
                            titles = merged.first,
                            urls = merged.second,
                            source = name,
                            audio = audioType,
                        ),
                    )
                }
            }

            if (titles.isNotEmpty()) {
                return listOf(
                    ScrapedEpisodes(titles = titles, urls = urls, source = name, audio = audioType),
                )
            }
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun mergeHomepageEpisodes(
        anime: String,
        currentUrls: List<String>,
        homepageEpisodes: List<EpisodeInfo>,
        maxEpisodeOnPage: Int = 0,
    ): Pair<List<String>, List<String>>? {
        return try {
            val currentUrlsSet = currentUrls.toSet()
            val newEpisodes =
                homepageEpisodes.filter { ep ->
                    ep.episodeUrl !in currentUrlsSet && ep.episodeNumber > maxEpisodeOnPage
                }
            if (newEpisodes.isEmpty()) return null

            val newTitles =
                newEpisodes.map { ep ->
                    if (ep.animeTitle.isNotEmpty()) {
                        "${ep.animeTitle} Episódio ${ep.episodeNumber}"
                    } else {
                        "Episódio ${ep.episodeNumber}"
                    }
                }
            val newUrls = newEpisodes.map { it.episodeUrl }
            val allTitles = (0 until currentUrls.size).map { "$anime Episódio ${it + 1}" } + newTitles
            allTitles to (currentUrls + newUrls)
        } catch (_: Exception) {
            null
        }
    }

    private fun scrapeSeriesPage(
        anime: String,
        url: String,
    ): Pair<List<String>, List<String>> {
        val pageUrl = ensureOdrParam(url)
        val text = Http.getText(pageUrl, headers = browserHeaders)
        val tree = Jsoup.parse(text)
        val episodeTitles = mutableListOf<String>()
        val episodeUrls = mutableListOf<String>()
        val seenUrls = mutableSetOf<String>()

        for (epDiv in tree.select("div.item_ep")) {
            val link = epDiv.selectFirst("a") ?: continue
            val href = link.attr("href")
            val titleElem = epDiv.selectFirst(".title_anime")
            if (titleElem == null || href.isEmpty()) continue
            val title = normalizeSpaces(titleElem.text())
            if (title.isEmpty() ||
                Regex("""Episódio\s+\d+\.\d+""").containsMatchIn(title) ||
                href in seenUrls
            ) {
                continue
            }
            seenUrls.add(href)
            episodeUrls.add(href)
            episodeTitles.add(title)
        }
        return episodeTitles to episodeUrls
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        try {
            val streamHeaders =
                mapOf(
                    "User-Agent" to Http.USER_AGENT,
                    "Referer" to url,
                )
            val htmlContent =
                Http.getText(
                    url,
                    headers = mapOf("User-Agent" to Http.USER_AGENT),
                )

            val hlsUrl = PluginKit.extractAnivideoHls(htmlContent)
            if (!hlsUrl.isNullOrEmpty()) {
                PluginKit.storePlayerSource(container, hlsUrl, streamHeaders)
            }

            val soup = Jsoup.parse(htmlContent)
            val iframeUrls = mutableListOf<String>()
            for (iframe in soup.select("iframe")) {
                if (iframe.hasAttr("src")) iframeUrls.add(iframe.attr("src"))
            }
            val proxyUrls =
                iframeUrls.filter {
                    "animesdigital.org/" in it && "/bg.mp4" in it
                }
            val proxyFallbacks = mutableListOf<String>()
            for (proxyUrl in proxyUrls) {
                val match =
                    Regex(
                        """animesdigital\.org/([A-Za-z0-9+/]+={0,2})/\d+/bg\.mp4""",
                    ).find(proxyUrl) ?: continue
                val encodedPage = match.groupValues[1]
                val bloggerUrl = decodeBase64(encodedPage) ?: continue
                val bloggerHost =
                    try {
                        URI(bloggerUrl).host?.lowercase(Locale.ROOT).orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                if ("blogspot." in bloggerHost || "blogger.com/blog/" in bloggerUrl) {
                    val episodeNumber = episodeNumberFromPage(htmlContent, proxyUrl)
                    resolveBloggerEpisode(bloggerUrl, episodeNumber, container)
                } else if (Regex(
                        """\.(?:m3u8|mp4)(?:$|\?)""",
                        RegexOption.IGNORE_CASE,
                    ).containsMatchIn(bloggerUrl)
                ) {
                    PluginKit.storePlayerSource(container, bloggerUrl, streamHeaders)
                }
                proxyFallbacks.add(proxyUrl)
            }

            extractIframeSrc(htmlContent, container, streamHeaders)
            for (proxyUrl in proxyFallbacks) {
                PluginKit.storePlayerSource(container, proxyUrl, streamHeaders)
            }
        } catch (e: Exception) {
            throw PluginException("Could not extract video from AnimesDigital: ${e.message}", e)
        }
    }

    private fun resolveBloggerEpisode(
        bloggerUrl: String,
        episodeNumber: Int?,
        container: MutableList<PlayerSource>,
    ) {
        try {
            val text = Http.getText(bloggerUrl, headers = browserHeaders)
            val soup = Jsoup.parse(text)
            val embeds = soup.select("""iframe[src*='blogger.com/video.g?token=']""")
            if (embeds.isEmpty()) return

            var resolvedNumber = episodeNumber
            if (resolvedNumber == null) {
                if (embeds.size != 1) return
                resolvedNumber = 1
            }
            val number = resolvedNumber
            if (number < 1 || number > embeds.size) return

            val embedUrl = embeds[number - 1].attr("src")
            val token = queryParams(embedUrl)["token"]
            if (token.isNullOrEmpty()) return

            val videoUrl = BloggerResolver.resolveBloggerToken(token)
            if (!videoUrl.isNullOrEmpty()) {
                PluginKit.storePlayerSource(
                    container,
                    videoUrl,
                    mapOf("User-Agent" to Http.USER_AGENT),
                )
            }
        } catch (_: Exception) {
            // Blogger resolution is best-effort; proxy fallbacks remain.
        }
    }

    private fun episodeNumberFromPage(
        htmlContent: String,
        proxyUrl: String,
    ): Int? {
        val encodedTitle = queryParams(proxyUrl)["q"]
        if (!encodedTitle.isNullOrEmpty()) {
            val title = decodeBase64(encodedTitle)
            if (title != null) {
                val number = episodeNumber(title)
                if (number != null) return number
            }
        }
        val soup = Jsoup.parse(htmlContent)
        val titleElem = soup.selectFirst("""meta[itemprop="name"]""")
        val content = titleElem?.attr("content").orEmpty()
        return episodeNumber(content)
    }

    private fun extractIframeSrc(
        htmlContent: String,
        container: MutableList<PlayerSource>,
        headers: Map<String, String>,
    ) {
        try {
            val matches =
                Regex("""<iframe[^>]+src=["']([^"']+)["']""")
                    .findAll(htmlContent)
                    .map { it.groupValues[1] }
                    .toList()
            for (src in matches) {
                if ("api.anivideo" in src) {
                    if (PluginKit.storePlayerSource(container, src, headers)) return
                }
            }
            if (matches.isNotEmpty()) {
                PluginKit.storePlayerSource(container, matches[0], headers)
            }
        } catch (_: Exception) {
            // Ignore malformed HTML.
        }
    }

    private fun fetchHomepageEpisodes(): List<EpisodeInfo> {
        val text =
            Http.getText(
                "$siteBaseUrl/home",
                headers = mapOf("User-Agent" to Http.USER_AGENT),
            )
        val soup = Jsoup.parse(text)
        val allEpisodes = mutableListOf<EpisodeInfo>()
        val seenUrls = mutableSetOf<String>()

        for (link in soup.select("a[href]")) {
            if (!Regex("""/video/a/""").containsMatchIn(link.attr("href"))) continue
            try {
                var url = link.attr("href")
                if (!url.startsWith("http")) url = "$siteBaseUrl$url"
                if (url in seenUrls) continue
                seenUrls.add(url)

                val img = link.selectFirst("img") ?: continue
                val fullTitle = img.attr("title")
                if (fullTitle.isEmpty()) continue

                val match = Regex("""Episódio\s+(\d+)""").find(fullTitle) ?: continue
                val epNumber = match.groupValues[1].toIntOrNull() ?: continue
                var animeName = Regex("""\s*Episódio\s+\d+.*""").replace(fullTitle, "")
                animeName = animeName.trim()
                animeName = Regex("""^Assistir\s+""").replace(animeName, "").trim()

                if (animeName.isNotEmpty() && epNumber > 0) {
                    allEpisodes.add(
                        EpisodeInfo(
                            animeTitle = animeName,
                            episodeNumber = epNumber,
                            episodeUrl = url,
                        ),
                    )
                }
            } catch (_: Exception) {
                // Skip malformed link.
            }
        }
        return allEpisodes
    }

    private fun normalizeForSimilarity(value: String): String =
        value
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()

    private fun levenshtein(
        a: String,
        b: String,
    ): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            val charA = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (charA == b[j - 1]) 0 else 1
                current[j] =
                    minOf(
                        current[j - 1] + 1,
                        previous[j] + 1,
                        previous[j - 1] + cost,
                    )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    private fun rawRatio(
        a: String,
        b: String,
    ): Int {
        if (a.isEmpty() && b.isEmpty()) return 100
        if (a.isEmpty() || b.isEmpty()) return 0
        val maxLen = maxOf(a.length, b.length)
        val distance = levenshtein(a, b)
        return ((maxLen - distance) * 100.0 / maxLen).roundToInt()
    }

    private fun ratio(
        a: String,
        b: String,
    ): Int = rawRatio(normalizeForSimilarity(a), normalizeForSimilarity(b))

    private fun partialRatio(
        a: String,
        b: String,
    ): Int {
        val x = normalizeForSimilarity(a)
        val y = normalizeForSimilarity(b)
        if (x.isEmpty() || y.isEmpty()) return 0
        val shorter = if (x.length <= y.length) x else y
        val longer = if (x.length <= y.length) y else x
        if (shorter.length == longer.length) return rawRatio(shorter, longer)
        var best = 0
        for (index in 0..(longer.length - shorter.length)) {
            val window = longer.substring(index, index + shorter.length)
            val score = rawRatio(shorter, window)
            if (score > best) best = score
            if (best == 100) break
        }
        return best
    }

    private fun incrementalFuzzyMatch(
        episodes: List<EpisodeInfo>,
        title: String,
    ): List<Triple<Int, String, EpisodeInfo>> {
        val queryWords =
            title
                .lowercase(Locale.ROOT)
                .split(Regex("""\s+"""))
                .filter { it.isNotEmpty() }
        var bestMatches: List<Pair<Int, EpisodeInfo>> = emptyList()

        for (wordCount in 1..queryWords.size) {
            val searchQuery = queryWords.take(wordCount).joinToString(" ")
            val currentMatches = mutableListOf<Pair<Int, EpisodeInfo>>()
            for (ep in episodes) {
                val animeTitleLower = ep.animeTitle.lowercase(Locale.ROOT)
                val score: Int
                val threshold: Int
                if (wordCount == 1) {
                    score = partialRatio(searchQuery, animeTitleLower)
                    threshold = 70
                } else {
                    score =
                        maxOf(
                            ratio(searchQuery, animeTitleLower),
                            partialRatio(searchQuery, animeTitleLower),
                        )
                    threshold = 65
                }
                if (score >= threshold) currentMatches.add(score to ep)
            }
            if (currentMatches.isNotEmpty()) {
                currentMatches.sortWith(compareByDescending { it.first })
                bestMatches = currentMatches.toList()
                val topScore = bestMatches[0].first
                val stopThreshold = if (wordCount == 1) 90 else 95
                if (topScore > stopThreshold || wordCount == queryWords.size) break
            }
        }

        val finalQuery = queryWords.joinToString(" ")
        val matched = mutableListOf<Triple<Int, String, EpisodeInfo>>()
        for ((_, ep) in bestMatches.take(5)) {
            val animeTitleLower = ep.animeTitle.lowercase(Locale.ROOT)
            val finalScore =
                maxOf(
                    ratio(finalQuery, animeTitleLower),
                    partialRatio(finalQuery, animeTitleLower),
                )
            if (finalScore >= 75) {
                matched.add(Triple(finalScore, ep.animeTitle, ep))
            }
        }
        return matched
    }

    private fun filterByAudio(
        matches: List<Triple<Int, String, EpisodeInfo>>,
        audioType: String,
    ): List<Triple<Int, String, EpisodeInfo>> =
        matches.filter { (_, _, ep) ->
            val isDubbed = "dublado" in ep.animeTitle.lowercase(Locale.ROOT)
            if (audioType == "dublado") isDubbed else !isDubbed
        }

    private fun searchHomepageIncremental(
        title: String,
        audioType: String = "legendado",
    ): List<EpisodeInfo> =
        try {
            val allEpisodes = fetchHomepageEpisodes()
            matchHomepageEpisodes(allEpisodes, title, audioType)
        } catch (_: Exception) {
            emptyList()
        }

    private fun matchHomepageEpisodes(
        allEpisodes: List<EpisodeInfo>,
        title: String,
        audioType: String,
    ): List<EpisodeInfo> {
        if (allEpisodes.isEmpty()) return emptyList()

        val matched = filterByAudio(incrementalFuzzyMatch(allEpisodes, title), audioType)
        if (matched.isEmpty()) return emptyList()

        val animeScores = linkedMapOf<String, Int>()
        for ((score, animeTitle, _) in matched) {
            val existing = animeScores[animeTitle]
            if (existing == null || score > existing) animeScores[animeTitle] = score
        }
        var bestAnime: String? = null
        var bestScore = Int.MIN_VALUE
        for ((animeTitle, score) in animeScores) {
            if (score > bestScore) {
                bestScore = score
                bestAnime = animeTitle
            }
        }
        return matched
            .filter { it.second == bestAnime }
            .map { it.third }
            .sortedBy { it.episodeNumber }
    }
}
