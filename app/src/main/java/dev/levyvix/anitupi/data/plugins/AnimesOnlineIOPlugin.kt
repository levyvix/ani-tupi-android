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
import java.util.Base64

/** Port of scrapers/plugins/animesonlineio.py. */
class AnimesOnlineIOPlugin : ScraperPlugin {
    override val name = "animesonlineio"
    override val displayName = "AnimesOnlineIO"
    private val baseUrl = "https://animesonline.io"
    private val headers = PluginKit.defaultHeaders

    private val iframeSrcRegex =
        Regex(
            """<iframe[^>]+src=["']((?:https?:)?//[^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
    private val urlRegex = Regex("""^(?:https?:)?//""", RegexOption.IGNORE_CASE)
    private val juicyCallRegex =
        Regex(
            """\}\w+\((\[.*?\]),(\[[\d,\s]*\]),"([^"]+)"\)""",
            RegexOption.DOT_MATCHES_ALL,
        )
    private val jwSourcesRegex = Regex("""sources:\s*(\[.*?\])\s*,?\n""")
    private val anidriveSourcesRegex =
        Regex(
            "\"sources\":(\\[.*?\\]),\"tracks\"",
            RegexOption.DOT_MATCHES_ALL,
        )

    private data class EpisodeEntry(
        val num: Double,
        val title: String,
        val url: String,
    )

    override fun searchAnime(query: String): List<AnimeMetadata> =
        try {
            val url = "$baseUrl/search/${PluginKit.urlEncode(query)}"
            val html = Http.getText(url, headers = headers)
            parseSearchResults(html)
        } catch (_: Exception) {
            // Network/parse failure yields an empty list.
            emptyList()
        }

    /**
     * Extracts only the search-results box. When the site has no direct match it
     * renders "Popular Hoje"/"Lançamentos" boxes full of `article.bs` cards too;
     * those are unrelated anime (One Piece, Naruto...) and must be ignored.
     */
    internal fun parseSearchResults(html: String): List<AnimeMetadata> {
        val results = mutableListOf<AnimeMetadata>()
        val soup = Jsoup.parse(html)
        val searchBox =
            soup.select("div.bixbox").firstOrNull { box ->
                box.selectFirst("div.releases h1") != null
            } ?: return emptyList()
        for (article in searchBox.select("article.bs")) {
            val a = article.selectFirst("a[href*='/anime/']") ?: continue
            val title = a.attr("title").ifEmpty { a.text().trim() }
            val link = a.attr("href")
            if (title.isNotEmpty() && link.isNotEmpty()) {
                results.add(AnimeMetadata(title = title, url = link, source = name))
            }
        }
        return results
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        try {
            val html = Http.getText(url, headers = headers)
            val soup = Jsoup.parse(html)

            val episodes = mutableListOf<EpisodeEntry>()
            val seen = mutableSetOf<String>()
            for (li in soup.select(".eplister ul li")) {
                val a = li.selectFirst("a") ?: continue
                val epUrl = a.attr("href")
                if (!epUrl.startsWith("http") || epUrl in seen) continue
                seen.add(epUrl)
                val numEl = li.selectFirst(".epl-num")
                val titleEl = li.selectFirst(".epl-title")
                val numText = numEl?.text()?.trim().orEmpty()
                val num = numText.toDoubleOrNull() ?: 0.0
                val title =
                    if (titleEl != null) {
                        titleEl.text().trim()
                    } else {
                        "Episódio $numText".trim()
                    }
                episodes.add(EpisodeEntry(num, title, epUrl))
            }

            episodes.sortBy { it.num }
            if (episodes.isNotEmpty()) {
                val titles = episodes.map { it.title }
                val urls = episodes.map { it.url }
                return listOf(ScrapedEpisodes(titles = titles, urls = urls, source = name))
            }
            return emptyList()
        } catch (_: Exception) {
            return emptyList()
        }
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        val html =
            try {
                Http.getText(url, headers = headers)
            } catch (_: Exception) {
                return
            }
        val soup = Jsoup.parse(html)
        val streamHeaders = mapOf("Referer" to url, "User-Agent" to Http.USER_AGENT)
        for (embed in extractEmbedUrls(soup)) {
            val streams =
                try {
                    resolveEmbedStreams(embed, url)
                } catch (_: Exception) {
                    continue
                }
            for (stream in streams) {
                PluginKit.storePlayerSource(container, stream, streamHeaders)
            }
        }
    }

    private fun extractEmbedUrls(soup: org.jsoup.nodes.Document): List<String> {
        val urls = mutableListOf<String>()

        for (li in soup.select(".tabs_videos li")) {
            var raw = ""
            for (attr in listOf("value", "data-value", "data-embed", "data-src")) {
                raw = li.attr(attr)
                if (raw.isNotEmpty()) break
            }
            if (raw.isEmpty()) continue
            decodeEmbed(raw)?.let { urls.add(it) }
        }

        for (iframe in soup.select("iframe[data-src]")) {
            val src = normalizeUrl(iframe.attr("data-src"))
            if (src.isNotEmpty() && "a-ads.com" !in src) {
                urls.add(src)
            }
        }

        return urls.distinct()
    }

    private fun decodeEmbed(raw: String): String? {
        var value = raw
        try {
            val decoded = String(Base64.getMimeDecoder().decode(raw), Charsets.UTF_8)
            if ("<" in decoded || urlRegex.containsMatchIn(decoded)) {
                value = decoded
            }
        } catch (_: Exception) {
            // Not base64; use raw value.
        }

        val match = iframeSrcRegex.find(value)
        if (match != null) return normalizeUrl(match.groupValues[1])
        if (urlRegex.containsMatchIn(value)) return normalizeUrl(value)
        return null
    }

    private fun resolveEmbedStreams(
        embedUrl: String,
        referer: String? = null,
    ): List<String> {
        val fetchHeaders =
            headers +
                mapOf(
                    "Referer" to (referer ?: "$baseUrl/"),
                    "Sec-Fetch-Dest" to "iframe",
                    "Sec-Fetch-Mode" to "navigate",
                    "Sec-Fetch-Site" to "cross-site",
                    "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                )
        val responseText = Http.getText(embedUrl, headers = fetchHeaders)
        val streams = mutableListOf<String>()
        for (payload in decodeAllJuicyPayloads(responseText)) {
            for (source in extractSourcesFromPayload(payload)) {
                val fileElement = source["file"]
                if (fileElement !is JsonPrimitive || !fileElement.isString) continue
                val url = fileElement.content
                if (url.startsWith("https://") || url.startsWith("http://")) {
                    val resolved = followRedirector(url)
                    if (resolved != null) streams.add(resolved)
                }
            }
        }
        return streams
    }

    private fun extractSourcesFromPayload(payload: String): List<JsonObject> {
        for (pattern in listOf(anidriveSourcesRegex, jwSourcesRegex)) {
            val match = pattern.find(payload) ?: continue
            val parsed =
                try {
                    Http.json.parseToJsonElement(match.groupValues[1])
                } catch (_: Exception) {
                    continue
                }
            if (parsed is JsonArray) {
                return parsed.mapNotNull { it as? JsonObject }
            }
        }
        return emptyList()
    }

    private fun decodeAllJuicyPayloads(html: String): List<String> {
        val payloads = mutableListOf<String>()
        for (m in juicyCallRegex.findAll(html)) {
            try {
                val piecesEl =
                    Http.json.parseToJsonElement(m.groupValues[1]) as? JsonArray
                        ?: continue
                val indicesEl =
                    Http.json.parseToJsonElement(m.groupValues[2]) as? JsonArray
                        ?: continue
                val joined = StringBuilder()
                var valid = true
                for (indexEl in indicesEl) {
                    val index = (indexEl as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                    if (index == null) {
                        valid = false
                        break
                    }
                    val piece = (piecesEl.getOrNull(index) as? JsonPrimitive)?.contentOrNull
                    if (piece == null) {
                        valid = false
                        break
                    }
                    joined.append(piece)
                }
                if (!valid) continue
                val data = Base64.getMimeDecoder().decode(joined.toString())
                val key = Base64.getMimeDecoder().decode(m.groupValues[3])
                if (key.isEmpty()) continue
                val decoded =
                    ByteArray(data.size) { i ->
                        (data[i].toInt() xor key[i % key.size].toInt()).toByte()
                    }
                payloads.add(String(decoded, Charsets.UTF_8))
            } catch (_: Exception) {
                continue
            }
        }
        return payloads
    }

    private fun followRedirector(url: String): String? {
        val host =
            try {
                java.net
                    .URI(url)
                    .host
                    ?.lowercase()
            } catch (_: Exception) {
                null
            }
        if (host != "redirector.googlevideo.com") return url
        try {
            val request =
                okhttp3.Request
                    .Builder()
                    .url(url)
                    .header("User-Agent", Http.USER_AGENT)
                    .header("Referer", "https://anidrive.click/")
                    .header("Range", "bytes=0-")
                    .build()
            Http.client.newCall(request).execute().use { response ->
                val contentType = response.header("Content-Type").orEmpty()
                if ((response.code == 200 || response.code == 206) &&
                    contentType.startsWith("video/")
                ) {
                    return response.request.url.toString()
                }
            }
        } catch (_: Exception) {
            // Google Video request failed; skip this source.
        }
        return null
    }

    private fun normalizeUrl(url: String): String = if (url.startsWith("//")) "https:$url" else url
}
