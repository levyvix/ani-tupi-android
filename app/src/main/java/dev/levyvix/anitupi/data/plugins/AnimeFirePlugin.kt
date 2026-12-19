package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import java.net.URI
import java.util.Locale

/** Port of scrapers/plugins/animefire.py. */
class AnimeFirePlugin : ScraperPlugin {
    override val name = "animefire"
    override val displayName = "AnimeFire"

    private val apiBaseUrl = "https://api.animefire.one"
    private val siteBaseUrl = "https://animefire.one"

    private val apiHeaders =
        mapOf(
            "User-Agent" to Http.USER_AGENT,
            "Accept" to "application/json, text/plain, */*",
            "Accept-Language" to "en-US,en;q=0.9",
            "Referer" to "$siteBaseUrl/",
        )

    private fun seasonNumbers(animeId: String): List<Int> {
        val data =
            try {
                val text = Http.getText("$apiBaseUrl/anime/$animeId", headers = apiHeaders)
                val payload = Http.json.parseToJsonElement(text)
                ((payload as? JsonObject)?.get("data") as? JsonObject) ?: JsonObject(emptyMap())
            } catch (_: Exception) {
                return listOf(1)
            }

        val numbers = sortedSetOf<Int>()
        val seasons = data["seasons"] as? JsonArray
        if (seasons != null) {
            for (element in seasons) {
                val season = element as? JsonObject ?: continue
                val parsed = seasonNumber(season["number"]) ?: continue
                numbers.add(parsed)
            }
        }

        if (numbers.isEmpty()) {
            val episodes = data["episodes"] as? JsonArray
            if (episodes != null) {
                for (element in episodes) {
                    val episode = element as? JsonObject ?: continue
                    val parsed = seasonNumber(episode["season"]) ?: continue
                    numbers.add(parsed)
                }
            }
        }

        return if (numbers.isEmpty()) listOf(1) else numbers.toList()
    }

    /** int(value or 1), clamped to at least 1; null when conversion fails. */
    private fun seasonNumber(element: JsonElement?): Int? {
        if (!jsonTruthy(element)) return 1
        val text = jsonString(element) ?: return null
        val value = text.toIntOrNull() ?: text.toDoubleOrNull()?.toInt() ?: return null
        return maxOf(1, value)
    }

    private fun integerValue(element: JsonElement?): Int? {
        val text = jsonString(element) ?: return null
        return text.toIntOrNull() ?: text.toDoubleOrNull()?.toInt()
    }

    private fun stripIpParam(url: String?): String? {
        if (url.isNullOrEmpty()) return null
        return try {
            val uri = URI(url)
            val rawQuery = uri.rawQuery ?: return url
            val kept =
                rawQuery
                    .split("&")
                    .filter { it.isNotEmpty() }
                    .filter { pair ->
                        val key = decodeQueryPart(pair.substringBefore("="))
                        key != "ip"
                    }
            val scheme = uri.scheme
            val authority = uri.rawAuthority
            if (scheme == null || authority == null) return url
            val path = uri.rawPath ?: ""
            val fragment = uri.rawFragment?.let { "#$it" }.orEmpty()
            if (kept.isEmpty()) {
                "$scheme://$authority$path$fragment"
            } else {
                val query =
                    kept.joinToString("&") { pair ->
                        val index = pair.indexOf('=')
                        val rawKey = if (index >= 0) pair.substring(0, index) else pair
                        val rawValue = if (index >= 0) pair.substring(index + 1) else ""
                        val key = decodeQueryPart(rawKey)
                        val value = decodeQueryPart(rawValue)
                        "${PluginKit.urlEncode(key)}=${PluginKit.urlEncode(value)}"
                    }
                "$scheme://$authority$path?$query$fragment"
            }
        } catch (_: Exception) {
            url
        }
    }

    private fun decodeQueryPart(value: String): String =
        try {
            PluginKit.urlDecode(value)
        } catch (_: Exception) {
            value
        }

    private fun resolveIfBlogger(url: String?): String? {
        if (url.isNullOrEmpty()) return url
        val match =
            Regex("""blogger\.com/video\.g\?token=([^&\s]+)""").find(url)
                ?: return url
        return try {
            BloggerResolver.resolveBloggerToken(match.groupValues[1]) ?: url
        } catch (_: Exception) {
            url
        }
    }

    private fun animeId(
        url: String,
        params: Map<String, String>?,
    ): String? {
        val fromParams = params?.get("anime_id")
        if (!fromParams.isNullOrEmpty()) return fromParams
        val parts = pathParts(url)
        val index = parts.indexOf("anime")
        if (index < 0) return null
        return parts.getOrNull(index + 1)
    }

    private fun episodeId(url: String): String? {
        val parts = pathParts(url)
        val index = parts.indexOf("episode")
        if (index < 0) return null
        return parts.getOrNull(index + 1)
    }

    private fun pathParts(url: String): List<String> {
        val path =
            try {
                URI(url).rawPath ?: ""
            } catch (_: Exception) {
                url
                    .substringBefore("#")
                    .substringBefore("?")
                    .substringAfter("://")
                    .substringAfter("/", "")
            }
        return path.split("/").filter { it.isNotEmpty() }
    }

    private fun matchingTitle(
        titles: JsonObject,
        query: String,
    ): String? {
        val languagePriority = listOf("BR", "US", "JP")
        val candidates = mutableListOf<String>()
        for (language in languagePriority) {
            val title = (titles[language] as? JsonPrimitive)?.contentOrNull
            if (!title.isNullOrEmpty()) candidates.add(title)
        }
        for ((language, element) in titles) {
            if (language in languagePriority) continue
            val title = (element as? JsonPrimitive)?.contentOrNull
            if (!title.isNullOrEmpty()) candidates.add(title)
        }
        if (candidates.isEmpty()) return null

        val queryWords = tokens(query.lowercase(Locale.ROOT))
        if (queryWords.isEmpty()) return candidates.first()

        var bestIndex = 0
        var bestShared = -1
        for ((index, candidate) in candidates.withIndex()) {
            val shared = queryWords.intersect(tokens(candidate.lowercase(Locale.ROOT))).size
            if (shared > bestShared) {
                bestShared = shared
                bestIndex = index
            }
        }
        return candidates[bestIndex]
    }

    private fun tokens(text: String): Set<String> = Regex("""[\p{L}\p{N}_]+""").findAll(text).map { it.value }.toSet()

    override fun searchAnime(query: String): List<AnimeMetadata> {
        val url = "$apiBaseUrl/animes/pesquisar?q=${PluginKit.urlEncode(query)}"
        val payload = Http.json.parseToJsonElement(Http.getText(url, headers = apiHeaders))
        val results = (payload as? JsonObject)?.get("data") as? JsonArray ?: return emptyList()

        val validResults = mutableListOf<Pair<String, String>>()
        for (element in results) {
            val result = element as? JsonObject ?: continue
            if (!jsonTruthy(result["id"])) continue
            val titlesElement = result["titles"]
            val title =
                when (titlesElement) {
                    is JsonObject -> matchingTitle(titlesElement, query)
                    is JsonPrimitive -> if (titlesElement is JsonNull) null else titlesElement.contentOrNull
                    else -> null
                }
            if (title.isNullOrEmpty()) continue
            val animeIdValue = jsonString(result["id"]) ?: continue
            validResults.add(title to animeIdValue)
        }
        if (validResults.isEmpty()) return emptyList()

        val seasonsByAnime = validResults.map { (_, animeIdValue) -> seasonNumbers(animeIdValue) }

        val animeResults = mutableListOf<AnimeMetadata>()
        for ((index, entry) in validResults.withIndex()) {
            val (title, animeIdValue) = entry
            for (season in seasonsByAnime[index]) {
                val seasonTitle = if (season == 1) title else "$title $season"
                animeResults.add(
                    AnimeMetadata(
                        title = seasonTitle,
                        url = "$siteBaseUrl/anime/$animeIdValue",
                        source = name,
                        params = mapOf("anime_id" to animeIdValue, "season" to season.toString()),
                    ),
                )
            }
        }
        return animeResults
    }

    private data class EpisodeEntry(
        val id: String,
        val number: Int,
        val title: String?,
    )

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        return try {
            val animeIdValue = animeId(url, params)
            if (animeIdValue != null) {
                val text = Http.getText("$apiBaseUrl/anime/$animeIdValue", headers = apiHeaders)
                val payload = Http.json.parseToJsonElement(text)
                val animeData =
                    (payload as? JsonObject)?.get("data") as? JsonObject
                        ?: JsonObject(emptyMap())
                val episodes = animeData["episodes"] as? JsonArray ?: return emptyList()

                val bySeason = sortedMapOf<Int, MutableList<EpisodeEntry>>()
                for (element in episodes) {
                    val episode = element as? JsonObject ?: continue
                    if (!jsonTruthy(episode["id"])) continue
                    val season = seasonNumber(episode["season"]) ?: continue
                    val number = integerValue(episode["number"]) ?: continue
                    val id = jsonString(episode["id"]) ?: continue
                    val title = jsonString(episode["title"])
                    bySeason
                        .getOrPut(season) { mutableListOf() }
                        .add(EpisodeEntry(id = id, number = number, title = title))
                }

                val requestedSeasonRaw = params?.get("season")
                val requestedSeason = requestedSeasonRaw?.let { it.toIntOrNull() ?: return emptyList() }

                val batches = mutableListOf<ScrapedEpisodes>()
                for ((season, seasonEpisodes) in bySeason) {
                    if (requestedSeason != null && season != requestedSeason) continue
                    val ordered = seasonEpisodes.sortedBy { it.number }
                    val titles =
                        ordered.map { episode ->
                            val suffix = if (!episode.title.isNullOrEmpty()) " - ${episode.title}" else ""
                            "Episódio ${episode.number}$suffix"
                        }
                    val urls = ordered.map { "$apiBaseUrl/episode/${it.id}" }
                    batches.add(
                        ScrapedEpisodes(
                            titles = titles,
                            urls = urls,
                            source = name,
                            season = season,
                        ),
                    )
                }
                return batches
            }

            // Legacy AnimeFire links still use the old HTML episode list.
            val text = Http.getText(url)
            val page = Jsoup.parse(text)
            val episodeLinks =
                page
                    .select("a.lEp")
                    .map { it.attr("href") }
                    .filter { it.isNotEmpty() }
            if (episodeLinks.isEmpty()) return emptyList()

            val titles =
                episodeLinks.map { href ->
                    val match = Regex("""/(\d+(?:\.\d+)?)$""").find(href)
                    if (match != null) match.groupValues[1] else href.substringAfterLast("/")
                }
            listOf(ScrapedEpisodes(titles = titles, urls = episodeLinks, source = name))
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        try {
            val streamHeaders =
                mapOf(
                    "Referer" to url,
                    "User-Agent" to Http.USER_AGENT,
                )
            val epId = episodeId(url)
            val host =
                try {
                    URI(url).host?.lowercase(Locale.ROOT).orEmpty()
                } catch (_: Exception) {
                    ""
                }
            if (epId != null && "animefire.one" in host) {
                val text = Http.getText("$apiBaseUrl/episode/$epId", headers = apiHeaders)
                val payload = Http.json.parseToJsonElement(text)
                val episodeData =
                    (payload as? JsonObject)?.get("data") as? JsonObject
                        ?: JsonObject(emptyMap())
                val streams = episodeData["streams"] as? JsonArray ?: JsonArray(emptyList())
                for (element in streams) {
                    val stream = element as? JsonObject ?: continue
                    if (jsonTruthy(stream["is_offline"])) continue
                    val sourceUrl = jsonString(stream["url"]) ?: continue
                    if (sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://")) {
                        PluginKit.storePlayerSource(container, sourceUrl, streamHeaders)
                    }
                }
                if (container.isNotEmpty()) return
                throw PluginException("No playable streams found in AnimeFire API response")
            }

            // data-video-src is in static HTML — no browser needed.
            val html = Http.getText(url)
            val page = Jsoup.parse(html)
            val video = page.selectFirst("video")
            if (video != null) {
                val apiUrl = video.attr("data-video-src")
                if (apiUrl.isNotEmpty()) {
                    try {
                        val videoText = Http.getText(apiUrl)
                        val videoData = Http.json.parseToJsonElement(videoText)
                        if (videoData is JsonObject && videoData.containsKey("data")) {
                            val videos = videoData["data"] as? JsonArray
                            if (videos != null && videos.isNotEmpty()) {
                                var bestVideo: String? = null
                                for (quality in listOf("1080p", "720p", "480p", "360p")) {
                                    for (element in videos) {
                                        val entry = element as? JsonObject ?: continue
                                        val label = jsonString(entry["label"]).orEmpty()
                                        if (label.lowercase(Locale.ROOT) == quality.lowercase(Locale.ROOT)) {
                                            bestVideo = jsonString(entry["src"])
                                            break
                                        }
                                    }
                                    if (!bestVideo.isNullOrEmpty()) break
                                }
                                if (bestVideo.isNullOrEmpty() && videos.isNotEmpty()) {
                                    val last = videos.last() as? JsonObject
                                    bestVideo = jsonString(last?.get("src"))
                                }
                                var resolved = stripIpParam(bestVideo)
                                resolved = resolveIfBlogger(resolved)
                                if (!resolved.isNullOrEmpty()) {
                                    if (PluginKit.storePlayerSource(container, resolved, streamHeaders)) {
                                        return
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Fall back to the video src attribute below.
                    }
                }

                // Fallback: try the standard src attribute.
                val src = resolveIfBlogger(video.attr("src").takeIf { it.isNotEmpty() })
                if (!src.isNullOrEmpty()) {
                    if (PluginKit.storePlayerSource(container, src, streamHeaders)) return
                }
            }

            // Try to find a source tag inside video.
            val source = page.selectFirst("video source")
            if (source != null) {
                val src = resolveIfBlogger(source.attr("src").takeIf { it.isNotEmpty() })
                if (!src.isNullOrEmpty()) {
                    if (PluginKit.storePlayerSource(container, src, streamHeaders)) return
                }
            }

            // Try to find an iframe.
            val iframe = page.selectFirst("iframe")
            if (iframe != null) {
                val src = resolveIfBlogger(iframe.attr("src").takeIf { it.isNotEmpty() })
                if (!src.isNullOrEmpty()) {
                    if (PluginKit.storePlayerSource(container, src, streamHeaders)) return
                }
            }

            throw PluginException("No video source found in AnimeFire episode page")
        } catch (e: Exception) {
            throw PluginException("Could not extract video from AnimeFire: ${e.message}", e)
        }
    }

    private fun jsonString(element: JsonElement?): String? =
        when (element) {
            null, is JsonNull -> null
            is JsonPrimitive -> element.contentOrNull
            else -> null
        }

    private fun jsonTruthy(element: JsonElement?): Boolean {
        if (element == null || element is JsonNull) return false
        if (element !is JsonPrimitive) return true
        val bool = element.booleanOrNull
        if (bool != null) return bool
        val text = element.content
        if (text.isEmpty()) return false
        return text.toDoubleOrNull()?.let { it != 0.0 } ?: true
    }
}
