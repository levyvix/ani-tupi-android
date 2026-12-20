package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.AudioTrack
import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.model.ScrapedEpisodes
import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.math.BigInteger
import java.net.URI

/** Port of scrapers/plugins/anibunker.py. */
class AnibunkerPlugin : ScraperPlugin {
    override val name = "anibunker"
    override val displayName = "Anibunker"

    private val baseUrl = "https://anibunker.com"
    private val formHeaders =
        PluginKit.defaultHeaders +
            mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Origin" to baseUrl,
            )
    private val audioMap = mapOf("dublado" to "0", "legendado" to "1")
    private val urlHdRegex = Regex("""url_hd(?:_\d+)?""")

    private fun page(
        url: String,
        audio: String? = null,
    ): Document {
        val html =
            try {
                if (audio != null && audio in audioMap) {
                    Http.request(
                        url = url,
                        method = "POST",
                        headers = formHeaders,
                        body = "type=${PluginKit.urlEncode(audioMap[audio] ?: "")}",
                        contentType = "application/x-www-form-urlencoded; charset=UTF-8",
                    )
                } else {
                    Http.getText(url, headers = PluginKit.defaultHeaders)
                }
            } catch (_: Exception) {
                ""
            }
        return Jsoup.parse(html)
    }

    private fun post(
        endpoint: String,
        referer: String,
        data: Map<String, String>? = null,
        payload: JsonElement? = null,
    ): JsonElement? {
        val headers =
            if (data != null) {
                formHeaders + mapOf("Referer" to referer)
            } else {
                PluginKit.defaultHeaders + mapOf("Referer" to referer)
            }
        val text =
            try {
                val url = "$baseUrl/php/$endpoint.php"
                if (data != null) {
                    val body =
                        data.entries.joinToString("&") { (k, v) ->
                            "${PluginKit.urlEncode(k)}=${PluginKit.urlEncode(v)}"
                        }
                    Http.request(
                        url = url,
                        method = "POST",
                        headers = headers,
                        body = body,
                        contentType = "application/x-www-form-urlencoded; charset=UTF-8",
                    )
                } else {
                    Http.request(
                        url = url,
                        method = "POST",
                        headers = headers,
                        body = (payload ?: JsonObject(emptyMap())).toString(),
                        contentType = "application/json",
                    )
                }
            } catch (_: Exception) {
                return null
            }
        return try {
            Http.json.parseToJsonElement(text)
        } catch (_: Exception) {
            null
        }
    }

    private fun jsonValueText(element: JsonElement?): String? {
        if (element == null || element is JsonNull) return null
        if (element is JsonPrimitive) return element.content
        return null
    }

    private fun pagedEpisodes(
        doc: Document,
        url: String,
    ): MutableMap<Int, String> {
        val pages = doc.select("#pagination select option").size
        if (pages < 2) return mutableMapOf()
        val fields = mutableMapOf<String, String>()
        for (node in doc.select("input[id][value]")) {
            fields[node.attr("id")] = node.attr("value")
        }
        val audio = fields["subtitled"]
        val size = fields["vpp"] ?: ""
        val idContent = fields["idContent"]
        if (idContent.isNullOrEmpty() ||
            audio !in setOf("0", "1") ||
            size.isEmpty() ||
            !size.all { it.isDigit() }
        ) {
            return mutableMapOf()
        }
        val total =
            try {
                BigInteger(size).multiply(BigInteger.valueOf(pages.toLong()))
            } catch (_: Exception) {
                return mutableMapOf()
            }

        val payload =
            buildJsonObject {
                put("id", JsonPrimitive(idContent))
                put("subtitled", JsonPrimitive(audio))
                put("currentPG", JsonPrimitive(1))
                put("vpp", JsonPrimitive(total.toString()))
                put("order", JsonPrimitive("1"))
            }
        val rows = post("geteps", url, payload = payload) as? JsonArray ?: return mutableMapOf()
        val suffix = if (audio == "1") "legendado" else "dublado"
        val result = LinkedHashMap<Int, String>()
        for (element in rows) {
            val row = element as? JsonObject ?: continue
            val numberText = jsonValueText(row["number"]) ?: continue
            if (numberText.isEmpty() || !numberText.all { it.isDigit() }) continue
            val number = numberText.toIntOrNull() ?: continue
            result[number] = "$url-episodio-$numberText-$suffix"
        }
        return result
    }

    private fun playerUrl(
        player: String,
        videoId: String,
        url: String,
    ): String {
        val result =
            post(
                "loader",
                url,
                data =
                    mapOf(
                        "player_id" to player,
                        "video_id" to videoId,
                        "user_agent" to Http.USER_AGENT,
                    ),
            ) as? JsonObject ?: return ""
        val success = result["success"] as? JsonPrimitive
        if (success == null ||
            success is JsonNull ||
            success.isString ||
            success.content != "true"
        ) {
            return ""
        }
        val value = result["url"] as? JsonPrimitive
        if (value == null || value is JsonNull || !value.isString) return ""
        return value.content.trim()
    }

    private fun uriPath(candidate: String): String =
        try {
            URI(candidate).path.orEmpty()
        } catch (_: Exception) {
            candidate.substringBefore("?").substringBefore("#")
        }

    override fun searchAnime(query: String): List<AnimeMetadata> {
        val trimmed = query.trim()
        val lastSpace = trimmed.lastIndexOf(' ')
        val before = if (lastSpace >= 0) trimmed.substring(0, lastSpace) else ""
        val suffix = if (lastSpace >= 0) trimmed.substring(lastSpace + 1) else trimmed
        val suffixLower = suffix.lowercase()
        val audio = if (before.isNotEmpty() && suffixLower in audioMap) suffixLower else null
        val term = if (audio != null) before.trim() else trimmed
        if (term.isEmpty()) return emptyList()

        val doc = page("$baseUrl/search?q=${PluginKit.urlEncode(term)}")
        val results = LinkedHashMap<String, AnimeMetadata>()
        for (link in doc.select("""a[href^="/anime/"]""")) {
            val card = link.selectFirst(".perfil--content[title]") ?: continue
            val title = card.attr("title").trim()
            if (title.isEmpty()) continue
            val url = baseUrl + link.attr("href")
            results[url] =
                AnimeMetadata(
                    title = title,
                    url = url,
                    source = name,
                    params = if (audio != null) mapOf("audio" to audio) else emptyMap(),
                    audio = AudioTrack.normalize(audio),
                )
        }
        return results.values.toList()
    }

    private fun audioFromValue(value: String?): String? =
        when (value?.trim()) {
            "0" -> AudioTrack.DUBLADO
            "1" -> AudioTrack.LEGENDADO
            else -> AudioTrack.normalize(value)
        }

    private fun currentAudio(doc: Document): String? = audioFromValue(doc.selectFirst("input#subtitled")?.attr("value"))

    private fun availableAudios(doc: Document): List<String> =
        doc
            .select("#eps--select option")
            .mapNotNull { option ->
                audioFromValue(option.attr("value")) ?: AudioTrack.normalize(option.text())
            }.distinct()

    private fun collectEpisodes(
        doc: Document,
        url: String,
    ): Map<Int, String> {
        val episodes = LinkedHashMap<Int, String>()
        episodes.putAll(pagedEpisodes(doc, url))
        for (link in doc.select(""".eps-display a[href^="/anime/"]""")) {
            val label = link.selectFirst(".ep_number") ?: continue
            val numberText = label.text().trim()
            if (numberText.isEmpty() || !numberText.all { it.isDigit() }) continue
            val number = numberText.toIntOrNull() ?: continue
            episodes[number] = baseUrl + link.attr("href")
        }
        return episodes
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        val defaultDoc = page(url)
        val available = availableAudios(defaultDoc)
        val batchAudios =
            if (available.isNotEmpty()) {
                available
            } else {
                listOfNotNull(currentAudio(defaultDoc) ?: AudioTrack.normalize(params?.get("audio")))
            }
        if (batchAudios.isEmpty()) return emptyList()
        val current = currentAudio(defaultDoc)
        return batchAudios.mapNotNull { audio ->
            val doc = if (audio == current) defaultDoc else page(url, audio)
            val episodes = collectEpisodes(doc, url)
            if (episodes.isEmpty()) return@mapNotNull null
            val numbers = episodes.keys.sorted()
            ScrapedEpisodes(
                titles = numbers.map { it.toString() },
                urls = numbers.map { episodes[it]!! },
                source = name,
                audio = audio,
            )
        }
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        val doc = page(url)
        val video = doc.selectFirst("#videoContainer[data-video-id]") ?: return
        val videoId = video.attr("data-video-id")
        if (videoId.isEmpty() || !videoId.all { it.isDigit() }) return

        val players = LinkedHashSet<String>()
        for (button in doc.select("button[data-player-id]")) {
            players.add(button.attr("data-player-id"))
        }
        var found = false
        val orderedPlayers = players.toList().sortedBy { if (it == "native") 0 else 1 }
        for (player in orderedPlayers) {
            if (player != "native" && !urlHdRegex.matches(player)) continue
            val candidate = playerUrl(player, videoId, url)
            if (!candidate.startsWith("https://") && !candidate.startsWith("http://")) continue
            // MaximaImg HLS requires the site's external proxy, not a direct URL.
            if ("maximaimg" in candidate) continue
            val path = uriPath(candidate).lowercase()
            if (player == "native" ||
                path.endsWith(".mp4") ||
                path.endsWith(".bin") ||
                path.endsWith(".m3u8")
            ) {
                PluginKit.storePlayerSource(container, candidate)
                found = true
            }
        }
        if (!found && "token" in players) {
            val token = playerUrl("token", videoId, url)
            if (token.isNotEmpty()) {
                try {
                    // loader.js restores the fixed prefix before opening Blogger.
                    for (stream in BloggerResolver.resolveBloggerStreams("AD6v5d" + token)) {
                        PluginKit.storePlayerSource(container, stream)
                    }
                } catch (_: Exception) {
                    // Blogger resolution failed; leave container as-is.
                }
            }
        }
    }
}
