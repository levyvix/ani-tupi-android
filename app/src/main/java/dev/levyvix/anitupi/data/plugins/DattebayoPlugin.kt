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
import java.net.URI

/** Port of scrapers/plugins/dattebayo.py. */
class DattebayoPlugin : ScraperPlugin {
    override val name = "dattebayo"
    override val displayName = "Dattebayo"

    private val baseUrl = "https://www.dattebayo-br.com"
    private val r2Base = "https://1db850bdcbe958d7be70519d81551be4.r2.cloudflarestorage.com"
    private val signApi = "https://ads.animeyabu.net/"
    private val headers = PluginKit.defaultHeaders

    private val videoPathRe = Regex("""/videos/(\d+)/?""")
    private val playerVideoUrlRe =
        Regex(
            """var\s+vid\s*=\s*(['"])(https://[^'"]+\.mp4)\1""",
            RegexOption.IGNORE_CASE,
        )
    private val r2HostSuffix = ".r2.cloudflarestorage.com"

    private val qualityPaths =
        mapOf(
            "fullhd" to "fful",
            "hd" to "f333",
            "sd" to "fiphonec",
        )

    private val qualityPathAliases: Map<String, String> =
        buildMap {
            qualityPaths.forEach { (quality, path) -> put(path, quality) }
            put("zful", "fullhd")
            put("z333", "hd")
            put("ziphonec", "sd")
            put("z222", "hd")
            put("ziphoneb", "sd")
        }

    private val playbackQualities = listOf("fullhd", "hd", "sd")

    private fun extractEpisodeNumber(text: String): Int {
        val lowered = text.lowercase()
        for (pattern in listOf(
            Regex("""epis[oó]dio\s*(\d+)"""),
            Regex("""\bep\s*(\d+)\b"""),
            Regex("""(\d+)"""),
        )) {
            val match = pattern.find(lowered) ?: continue
            match.groupValues[1].toIntOrNull()?.let { return it }
        }
        return 0
    }

    private fun absoluteUrl(href: String): String {
        if (href.startsWith("http")) return href
        return PluginKit.absolutize(baseUrl, href)
    }

    private fun requestHeaders(referer: String): Map<String, String> =
        headers +
            mapOf(
                "Referer" to referer,
                "Origin" to baseUrl,
            )

    private fun extractVideoId(episodeUrl: String): String {
        val parsed =
            try {
                URI(episodeUrl)
            } catch (e: Exception) {
                throw PluginException("URL de episódio inválida: $episodeUrl", e)
            }
        val expected = URI(baseUrl)
        val match = videoPathRe.matchEntire(parsed.path.orEmpty())
        if (
            parsed.scheme != expected.scheme ||
            parsed.authority != expected.authority ||
            !parsed.query.isNullOrEmpty() ||
            !parsed.fragment.isNullOrEmpty() ||
            match == null
        ) {
            throw PluginException("URL de episódio inválida: $episodeUrl")
        }
        return match.groupValues[1]
    }

    private fun unsignedVideoUrl(
        videoId: String,
        quality: String,
    ): String {
        val path =
            qualityPaths[quality]
                ?: throw PluginException("Qualidade inválida: '$quality'")
        return "$r2Base/$path/$videoId.mp4"
    }

    private fun extractUnsignedVideoUrls(
        pageHtml: String,
        episodeUrl: String,
        qualities: List<String> = playbackQualities,
    ): List<String> {
        extractVideoId(episodeUrl)
        val qualityByPath = qualityPathAliases.filter { it.value in qualities }
        val candidates = LinkedHashMap<String, String>()

        for (match in playerVideoUrlRe.findAll(pageHtml)) {
            val candidate = match.groupValues[2]
            val parsed =
                try {
                    URI(candidate)
                } catch (_: Exception) {
                    continue
                }
            val host = parsed.host.orEmpty()
            val pathParts =
                parsed.path
                    .orEmpty()
                    .trim('/')
                    .split('/')

            if (
                parsed.scheme != "https" ||
                !host.endsWith(r2HostSuffix) ||
                parsed.authority != host ||
                !parsed.query.isNullOrEmpty() ||
                !parsed.fragment.isNullOrEmpty() ||
                pathParts.size != 2 ||
                !Regex("""\d+\.mp4""", RegexOption.IGNORE_CASE).matches(pathParts[1])
            ) {
                continue
            }

            val quality = qualityByPath[pathParts[0]]
            if (quality != null) {
                candidates.putIfAbsent(quality, candidate)
            }
        }

        return qualities.mapNotNull { candidates[it] }
    }

    private fun signVideoUrl(
        unsignedUrl: String,
        referer: String,
    ): String {
        val signUrl = "$signApi?url=${PluginKit.urlEncode(unsignedUrl)}"
        val response =
            Http.request(
                url = signUrl,
                method = "GET",
                headers = requestHeaders(referer),
                followRedirects = false,
                retries = 1,
            )

        val payload =
            try {
                Http.json.parseToJsonElement(response)
            } catch (e: Exception) {
                throw PluginException("Resposta inesperada da API de assinatura", e)
            }
        if (payload !is JsonArray || payload.isEmpty()) {
            throw PluginException("Resposta inesperada da API de assinatura")
        }
        val first = payload[0] as? JsonObject
        val query = (first?.get("publicidade") as? JsonPrimitive)?.contentOrNull
        if (query.isNullOrEmpty()) {
            throw PluginException("API de assinatura não retornou publicidade")
        }
        return unsignedUrl + if (query.startsWith("?")) query else "?$query"
    }

    private fun probeVideoStatus(
        videoUrl: String,
        referer: String,
    ): Int? =
        try {
            Http.request(
                url = videoUrl,
                method = "GET",
                headers = requestHeaders(referer) + mapOf("Range" to "bytes=0-0"),
                followRedirects = false,
                retries = 0,
            )
            200
        } catch (e: Exception) {
            if (e.message?.startsWith("HTTP 404") == true) 404 else null
        }

    private fun resolveSignedVideoUrl(
        episodeUrl: String,
        qualities: List<String> = playbackQualities,
    ): String {
        val videoId = extractVideoId(episodeUrl)

        val pageUrls =
            try {
                val response =
                    Http.request(
                        url = episodeUrl,
                        method = "GET",
                        headers = requestHeaders(episodeUrl),
                        followRedirects = false,
                    )
                extractUnsignedVideoUrls(
                    response,
                    episodeUrl,
                    qualities,
                )
            } catch (_: Exception) {
                emptyList()
            }

        val fallbackUrls = qualities.map { unsignedVideoUrl(videoId, it) }
        val missing = mutableSetOf<String>()

        for (unsigned in (pageUrls + fallbackUrls).distinct()) {
            val signed =
                try {
                    signVideoUrl(unsigned, episodeUrl)
                } catch (_: Exception) {
                    continue
                }
            val status = probeVideoStatus(signed, episodeUrl)
            if (status == 200 || status == 206) {
                return signed
            }
            if (status == 404) {
                missing.add(unsigned)
            }
        }

        if (pageUrls.isNotEmpty() && missing.containsAll(pageUrls)) {
            throw PluginException(
                "O servidor não encontrou os arquivos do episódio em nenhuma das " +
                    "qualidades listadas (HTTP 404).",
            )
        }
        throw PluginException("Não foi possível obter um link de vídeo válido para o episódio.")
    }

    private fun parseAnimeItems(html: String): List<AnimeMetadata> {
        val soup = Jsoup.parse(html)
        val results = mutableListOf<AnimeMetadata>()
        val seen = mutableSetOf<String>()

        for (item in soup.select(".ultimosAnimesHomeItem")) {
            val anchor =
                item.selectFirst("a[href*='/animes/'], a[href*='/anime-dublado/']")
                    ?: continue
            val href = absoluteUrl(anchor.attr("href"))
            if ("/letra/" in href || href in seen) continue
            val titleEl = item.selectFirst(".ultimosAnimesHomeItemInfosNome")
            val title = if (titleEl != null) titleEl.text().trim() else anchor.text().trim()
            if (title.isNotEmpty() && href.isNotEmpty()) {
                seen.add(href)
                results.add(AnimeMetadata(title = title, url = href, source = name))
            }
        }
        return results
    }

    private fun parseEpisodeItems(html: String): List<Pair<String, String>> {
        val soup = Jsoup.parse(html)
        val results = mutableListOf<Pair<String, String>>()
        for (item in soup.select(".ultimosEpisodiosHomeItem")) {
            val anchor = item.selectFirst("a[href*='/videos/']") ?: continue
            val href = absoluteUrl(anchor.attr("href"))
            val nameEl = item.selectFirst(".ultimosEpisodiosHomeItemInfosNome")
            val title =
                if (nameEl != null) {
                    nameEl.text().trim()
                } else {
                    anchor.attr("title").trim()
                }
            if (title.isNotEmpty() && href.isNotEmpty()) {
                results.add(title to href)
            }
        }
        return results
    }

    override fun searchAnime(query: String): List<AnimeMetadata> =
        try {
            val url = "$baseUrl/busca?busca=${PluginKit.urlEncode(query)}"
            val html = Http.getText(url, headers = headers)
            parseAnimeItems(html)
        } catch (_: Exception) {
            emptyList()
        }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> =
        try {
            val allItems = mutableListOf<Pair<String, String>>()
            var page = 1
            while (true) {
                val pageUrl = if (page == 1) url else "${url.trimEnd('/')}/page/$page"
                val items = parseEpisodeItems(Http.getText(pageUrl, headers = headers))
                if (items.isEmpty()) break
                allItems.addAll(items)
                page += 1
            }

            val seen = mutableSetOf<Int>()
            val deduped = mutableListOf<Pair<String, String>>()
            for ((title, episodeUrl) in allItems) {
                val number = extractEpisodeNumber(title)
                if (number > 0 && seen.add(number)) {
                    deduped.add(title to episodeUrl)
                }
            }

            val paired = deduped.sortedBy { extractEpisodeNumber(it.first) }
            if (paired.isNotEmpty()) {
                listOf(
                    ScrapedEpisodes(
                        titles = paired.map { it.first },
                        urls = paired.map { it.second },
                        source = name,
                    ),
                )
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        try {
            val videoUrl = resolveSignedVideoUrl(url)
            if (PluginKit.storePlayerSource(
                    container,
                    videoUrl,
                    mapOf("Referer" to url, "User-Agent" to Http.USER_AGENT),
                )
            ) {
                return
            }
            throw PluginException("Falha ao armazenar fonte de vídeo do Dattebayo")
        } catch (e: Exception) {
            throw PluginException("Dattebayo: ${e.message}", e)
        }
    }
}
