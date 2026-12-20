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
import java.text.Normalizer

/** Port of scrapers/plugins/otakulogia.py. */
class OtakulogiaPlugin : ScraperPlugin {
    override val name = "otakulogia"
    override val displayName = "Otakulogia"

    private val baseUrl = "https://otakulogia.com"
    private val apiUrl = "https://api.otakulogia.com/graphql"
    private val headers =
        PluginKit.defaultHeaders +
            mapOf(
                "Content-Type" to "application/json",
                "Origin" to baseUrl,
                "Referer" to "$baseUrl/",
            )

    private val watchRegex = Regex("""/watch/(\d+)""")
    private val epNumRegex = Regex("""\bEP\.?\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val seasonNameRegex = Regex("""(?:temporada|\bt)\s*0*(\d+)""", RegexOption.IGNORE_CASE)
    private val partNameRegex = Regex("""\bparte\s+([ivx]+|\d+)\b""", RegexOption.IGNORE_CASE)

    private val romanValues =
        mapOf(
            "i" to 1,
            "ii" to 2,
            "iii" to 3,
            "iv" to 4,
            "v" to 5,
            "vi" to 6,
            "vii" to 7,
            "viii" to 8,
            "ix" to 9,
            "x" to 10,
            "xi" to 11,
            "xii" to 12,
            "xiii" to 13,
            "xiv" to 14,
            "xv" to 15,
            "xvi" to 16,
            "xvii" to 17,
            "xviii" to 18,
            "xix" to 19,
            "xx" to 20,
        )

    private val searchAnimesQuery = """query SearchAnimes(${'$'}input: SearchAnimesInput) {
    searchAnimes(input: ${'$'}input) {
        total
        items { upstreamCid name slug year status audioMix hasNewEpisode }
    }
}"""
    private val animeBySlugQuery = """query AnimeBySlug(${'$'}slug: String!) {
    animeBySlug(slug: ${'$'}slug) {
        id upstreamCid name slug nameEn year status synopsis posterUrl audioMix hasNewEpisode
    }
}"""
    private val animeSeasonsQuery = """query AnimeCatalogDetail(${'$'}upstreamCid: Int!, ${'$'}upstreamTid: Int) {
    animeCatalogDetail(upstreamCid: ${'$'}upstreamCid, upstreamTid: ${'$'}upstreamTid) {
        anime { id upstreamCid name slug }
        seasons { upstreamTid name audioType }
    }
}"""
    private val animeCatalogDetailQuery = """query AnimeCatalogDetail(${'$'}upstreamCid: Int!, ${'$'}upstreamTid: Int) {
    animeCatalogDetail(upstreamCid: ${'$'}upstreamCid, upstreamTid: ${'$'}upstreamTid) {
        anime { id upstreamCid name slug }
        seasons { upstreamTid name slug audioType }
        episodes {
            id upstreamId title slug episodeNumber upstreamTempId
            videoUrl videoUrlFhd videoUrlSd videoType audioType
        }
    }
}"""
    private val singleQuery =
        "query SingleVideo(${'$'}input: SingleVideoInput!){ SingleVideo(input: ${'$'}input) }"

    private fun romanToInt(token: String): Int? = romanValues[token.lowercase()]

    private fun jsonText(element: JsonElement?): String? {
        if (element == null || element is JsonNull) return null
        if (element is JsonPrimitive) return element.content
        return null
    }

    private fun jsonStringOrEmpty(element: JsonElement?): String = jsonText(element).orEmpty()

    private fun gql(
        query: String,
        variables: JsonObject,
    ): JsonObject? {
        val payload =
            buildJsonObject {
                put("query", JsonPrimitive(query))
                put("variables", variables)
            }
        val text = Http.postJson(apiUrl, payload.toString(), headers = headers)
        val root = Http.json.parseToJsonElement(text) as? JsonObject ?: return null
        return root["data"] as? JsonObject
    }

    private fun unwrap(raw: JsonElement?): List<JsonObject> {
        if (raw == null || raw is JsonNull) return emptyList()
        if (raw is JsonPrimitive) {
            if (!raw.isString) return emptyList()
            val parsed =
                try {
                    Http.json.parseToJsonElement(raw.content)
                } catch (_: Exception) {
                    return emptyList()
                }
            return extractRecords(parsed)
        }
        return extractRecords(raw)
    }

    private fun extractRecords(raw: JsonElement): List<JsonObject> {
        if (raw is JsonArray) return raw.filterIsInstance<JsonObject>()
        if (raw is JsonObject) {
            for (value in raw.values) {
                if (value is JsonArray) return value.filterIsInstance<JsonObject>()
            }
        }
        return emptyList()
    }

    private fun episodeNumber(
        label: String,
        fallback: Int,
    ): Int {
        val match = epNumRegex.find(label)
        return match?.groupValues?.get(1)?.toIntOrNull() ?: fallback
    }

    private fun resolveCid(
        url: String,
        params: Map<String, String>?,
    ): String? {
        val fromParams = params?.get("cid")
        if (!fromParams.isNullOrEmpty()) return fromParams
        return Regex("""/anime/(\d+)""").find(url)?.groupValues?.get(1)
    }

    private fun languageOf(name: String): String {
        val lowered = name.lowercase()
        if ("dublado" in lowered) return "Dublado"
        if ("legendado" in lowered) return "Legendado"
        return ""
    }

    private fun effectiveSeason(name: String): Int? {
        val partMatch = partNameRegex.find(name)
        if (partMatch != null) {
            val token = partMatch.groupValues[1]
            return if (token.all { it.isDigit() }) token.toIntOrNull() else romanToInt(token)
        }
        val seasonMatch = seasonNameRegex.find(name)
        return seasonMatch?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun flatEntry(
        cid: String,
        slug: String,
        title: String,
    ): AnimeMetadata =
        AnimeMetadata(
            title = title,
            url = "$baseUrl/anime/$slug",
            source = name,
            params = mapOf("cid" to cid, "slug" to slug),
        )

    private fun seasonEntry(
        cid: String,
        slug: String,
        title: String,
        seasonData: JsonObject,
    ): AnimeMetadata? {
        val tidElement = seasonData["upstreamTid"]
        if (tidElement == null || tidElement is JsonNull) return null
        val tidText = jsonText(tidElement) ?: return null
        val tid = tidText.toIntOrNull() ?: return null

        val seasonName = jsonStringOrEmpty(seasonData["name"]).trim()
        val audioType = jsonStringOrEmpty(seasonData["audioType"]).trim()
        val language =
            languageOf(seasonName).ifEmpty {
                when (AudioTrack.normalize(audioType)) {
                    AudioTrack.DUBLADO -> "Dublado"
                    AudioTrack.LEGENDADO -> "Legendado"
                    else -> ""
                }
            }
        val audio = AudioTrack.normalize(audioType) ?: AudioTrack.detect(language)
        val season = effectiveSeason(seasonName)
        val displayTitle =
            if (season == null) {
                seasonName.ifEmpty { title }
            } else {
                var base =
                    if (season == 1 && language == "Legendado") {
                        title
                    } else {
                        "$title Temporada $season"
                    }
                if (language.isNotEmpty() && base != title) {
                    base = "$base $language"
                }
                base
            }

        val params = LinkedHashMap<String, String>()
        params["cid"] = cid
        params["slug"] = slug
        params["tid"] = tid.toString()
        if (season != null && season != 0) params["season"] = season.toString()
        if (audio != null) params["audio"] = audio
        return AnimeMetadata(
            title = displayTitle,
            url = "$baseUrl/anime/$slug",
            source = name,
            params = params,
            audio = audio,
        )
    }

    private fun metadataFromSeasons(
        cid: String,
        slug: String,
        title: String,
        seasons: JsonElement?,
    ): List<AnimeMetadata> {
        val entries = mutableListOf<AnimeMetadata>()
        val array = seasons as? JsonArray
        if (array != null) {
            for (element in array) {
                val seasonData = element as? JsonObject ?: continue
                val entry = seasonEntry(cid, slug, title, seasonData) ?: continue
                entries.add(entry)
            }
        }
        return entries.ifEmpty { listOf(flatEntry(cid, slug, title)) }
    }

    private fun asciiFold(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (ch.code < 128) sb.append(ch)
        }
        return sb.toString()
    }

    private fun slugifyTitle(title: String): String =
        asciiFold(title)
            .lowercase()
            .replace(Regex("""[^a-z0-9]+"""), "-")
            .trim('-')

    private fun normalizedWords(text: String): String =
        Regex("""[a-z0-9]+""")
            .findAll(asciiFold(text).lowercase())
            .joinToString(" ") { it.value }

    private fun tokenCandidates(query: String): List<String> {
        val seen = mutableSetOf<String>()
        val tokens = mutableListOf<String>()
        for (raw in query.split(Regex("""\s+"""))) {
            if (raw.isEmpty()) continue
            val token = raw.replace(Regex("""^[^\p{L}\p{N}_]+|[^\p{L}\p{N}_]+$"""), "")
            if (token.length < 3 || token.lowercase() in seen) continue
            seen.add(token.lowercase())
            tokens.add(token)
        }
        return tokens.sortedByDescending { it.length }.take(2)
    }

    private fun catalogsFromItems(items: JsonElement?): List<Triple<String, String, String>> {
        val catalogs = mutableListOf<Triple<String, String, String>>()
        val array = items as? JsonArray ?: return catalogs
        for (element in array) {
            val item = element as? JsonObject ?: continue
            val cidText = jsonText(item["upstreamCid"]) ?: continue
            val title = jsonStringOrEmpty(item["name"]).trim()
            val slug = jsonStringOrEmpty(item["slug"]).trim()
            if (cidText.isBlank()) continue
            val cidPositive = cidText.toIntOrNull()?.let { it > 0 } == true
            if (!cidPositive || title.isEmpty() || slug.isEmpty()) continue
            catalogs.add(Triple(cidText, slug, title))
        }
        return catalogs
    }

    private fun levenshteinDistance(
        a: String,
        b: String,
    ): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                val deletion = previous[j] + 1
                val insertion = current[j - 1] + 1
                val substitution = previous[j - 1] + cost
                current[j] = minOf(deletion, insertion, substitution)
            }
            val tmp = previous
            previous = current
            current = tmp
        }
        return previous[b.length]
    }

    private fun similarityRatio(
        a: String,
        b: String,
    ): Double {
        val maxLen = maxOf(a.length, b.length)
        if (maxLen == 0) return 1.0
        return 1.0 - levenshteinDistance(a, b).toDouble() / maxLen.toDouble()
    }

    private fun rankCatalogs(
        catalogs: List<Triple<String, String, String>>,
        query: String,
    ): List<Triple<String, String, String>> {
        val queryText = normalizedWords(query)
        val queryWords = queryText.split(" ").filter { it.isNotEmpty() }.toSet()
        return catalogs.sortedByDescending { catalog ->
            val titleText = normalizedWords(catalog.third)
            var similarity = similarityRatio(queryText, titleText)
            val titleWords = titleText.split(" ").filter { it.isNotEmpty() }.toSet()
            if (queryWords.isNotEmpty() && titleWords.containsAll(queryWords)) {
                similarity += 0.5
            }
            similarity
        }
    }

    private fun searchCatalogs(query: String): List<Triple<String, String, String>> {
        val data =
            gql(
                searchAnimesQuery,
                buildJsonObject {
                    put(
                        "input",
                        buildJsonObject {
                            put("query", JsonPrimitive(query))
                            put("limit", JsonPrimitive(20))
                        },
                    )
                },
            )
        val searchAnimes = data?.get("searchAnimes") as? JsonObject
        val items = searchAnimes?.get("items")
        return catalogsFromItems(items)
    }

    private fun tokenFallbackCatalogs(query: String): List<Triple<String, String, String>> {
        for (token in tokenCandidates(query)) {
            val catalogs =
                try {
                    searchCatalogs(token)
                } catch (_: Exception) {
                    continue
                }
            if (catalogs.isEmpty()) continue
            val ranked = rankCatalogs(catalogs, query)
            val deduped = mutableListOf<Triple<String, String, String>>()
            val seenCids = mutableSetOf<String>()
            for (catalog in ranked) {
                if (catalog.first in seenCids) continue
                seenCids.add(catalog.first)
                deduped.add(catalog)
            }
            return deduped.take(5)
        }
        return emptyList()
    }

    private fun metadataFromCatalog(
        cid: String,
        slug: String,
        title: String,
    ): List<AnimeMetadata> {
        val data =
            try {
                val cidInt = cid.toInt()
                gql(
                    animeSeasonsQuery,
                    buildJsonObject {
                        put("upstreamCid", JsonPrimitive(cidInt))
                    },
                )
            } catch (_: Exception) {
                return listOf(flatEntry(cid, slug, title))
            }
        val catalog = data?.get("animeCatalogDetail") as? JsonObject
        val seasons = catalog?.get("seasons")
        return metadataFromSeasons(cid, slug, title, seasons)
    }

    private fun expandCatalogs(catalogs: List<Triple<String, String, String>>): List<AnimeMetadata> {
        val results = mutableListOf<AnimeMetadata>()
        for (catalog in catalogs) {
            try {
                results.addAll(metadataFromCatalog(catalog.first, catalog.second, catalog.third))
            } catch (_: Exception) {
                // Skip a catalog that fails unexpectedly.
            }
        }
        return results
    }

    private fun metadataFromSlugSearch(query: String): List<AnimeMetadata> {
        val slug = slugifyTitle(query)
        if (slug.isEmpty()) return emptyList()
        return try {
            val data =
                gql(
                    animeBySlugQuery,
                    buildJsonObject { put("slug", JsonPrimitive(slug)) },
                )
            val anime = data?.get("animeBySlug") as? JsonObject ?: return emptyList()
            val cidText = jsonText(anime["upstreamCid"])
            val title = jsonStringOrEmpty(anime["name"]).trim()
            val rawSlug = jsonText(anime["slug"])?.trim()
            val animeSlug = rawSlug?.takeIf { it.isNotEmpty() } ?: slug
            if (cidText.isNullOrEmpty() || title.isEmpty() || animeSlug.isEmpty()) {
                return emptyList()
            }
            val cid = cidText ?: return emptyList()
            metadataFromCatalog(cid, animeSlug, title)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun seasonAudio(season: JsonObject): String? =
        AudioTrack.normalize(jsonStringOrEmpty(season["audioType"]))
            ?: AudioTrack.detect(jsonStringOrEmpty(season["name"]))

    private fun pickTemporada(
        cid: String,
        requestedSeason: Int?,
        requestedAudio: String?,
    ): Pair<Int?, Int>? {
        val data =
            gql(
                animeSeasonsQuery,
                buildJsonObject { put("upstreamCid", JsonPrimitive(cid.toInt())) },
            )
        val catalog = data?.get("animeCatalogDetail") as? JsonObject
        val seasons = catalog?.get("seasons") as? JsonArray
        val candidates =
            seasons
                ?.mapNotNull { it as? JsonObject }
                ?.filter { season ->
                    val tid = season["upstreamTid"]
                    tid != null && tid !is JsonNull
                }.orEmpty()
        if (candidates.isEmpty()) return Pair(null, 1)
        val pool =
            if (requestedAudio != null) {
                candidates.filter { seasonAudio(it) == requestedAudio }
            } else {
                candidates
            }
        if (pool.isEmpty()) return null

        fun seasonOf(season: JsonObject): Int {
            val parsed = effectiveSeason(jsonStringOrEmpty(season["name"]))
            return if (parsed != null && parsed != 0) parsed else 1
        }

        if (requestedSeason != null) {
            for (season in pool) {
                if (seasonOf(season) == requestedSeason) {
                    val tid = jsonText(season["upstreamTid"])!!.toInt()
                    return Pair(tid, requestedSeason)
                }
            }
        }
        val first = pool.first()
        val tid = jsonText(first["upstreamTid"])!!.toInt()
        return Pair(tid, seasonOf(first))
    }

    override fun searchAnime(query: String): List<AnimeMetadata> {
        var catalogs: List<Triple<String, String, String>> = emptyList()
        try {
            catalogs = searchCatalogs(query)
        } catch (_: Exception) {
            // fall through to slug/token fallbacks
        }
        if (catalogs.isEmpty()) {
            val slugResults =
                try {
                    metadataFromSlugSearch(query)
                } catch (_: Exception) {
                    emptyList()
                }
            if (slugResults.isNotEmpty()) return slugResults
            catalogs =
                try {
                    tokenFallbackCatalogs(query)
                } catch (_: Exception) {
                    emptyList()
                }
        }
        return try {
            expandCatalogs(catalogs)
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun searchEpisodes(
        anime: String,
        url: String,
        params: Map<String, String>?,
    ): List<ScrapedEpisodes> {
        val cid = resolveCid(url, params) ?: return emptyList()
        return try {
            var requestedSeason: Int? = null
            var tidParam: Int? = null
            var requestedAudio: String? = null
            if (params != null) {
                val seasonRaw = params["season"]
                if (!seasonRaw.isNullOrEmpty()) requestedSeason = seasonRaw.toInt()
                val tidRaw = params["tid"]
                if (tidRaw != null) tidParam = tidRaw.toInt()
                requestedAudio = AudioTrack.normalize(params["audio"])
            }
            val (tid, season) =
                if (tidParam != null) {
                    Pair(tidParam, requestedSeason ?: 1)
                } else {
                    pickTemporada(cid, requestedSeason, requestedAudio) ?: return emptyList()
                }
            fetchCatalogEpisodes(cid, tid, season, requestedAudio)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchCatalogEpisodes(
        cid: String,
        tid: Int?,
        season: Int,
        audio: String? = null,
    ): List<ScrapedEpisodes> {
        val variables =
            buildJsonObject {
                put("upstreamCid", JsonPrimitive(cid.toInt()))
                if (tid != null) put("upstreamTid", JsonPrimitive(tid))
            }
        val data = gql(animeCatalogDetailQuery, variables)
        val catalog = data?.get("animeCatalogDetail") as? JsonObject ?: return emptyList()
        val episodesByNumber = LinkedHashMap<Int, String>()
        val episodes = catalog["episodes"] as? JsonArray
        if (episodes != null) {
            for ((index, element) in episodes.withIndex()) {
                val episode = element as? JsonObject ?: continue
                val videoIdElement = episode["upstreamId"]
                if (videoIdElement == null || videoIdElement is JsonNull) continue
                val videoId = jsonText(videoIdElement) ?: continue
                val title = jsonStringOrEmpty(episode["title"])
                val number = episodeNumber(title, index + 1)
                episodesByNumber.putIfAbsent(number, "$baseUrl/watch/$videoId")
            }
        }
        if (episodesByNumber.isEmpty()) return emptyList()

        val ordered = episodesByNumber.entries.sortedBy { it.key }
        val offset = ordered.first().key - 1
        return listOf(
            ScrapedEpisodes(
                titles = ordered.map { "Episódio ${it.key - offset}" },
                urls = ordered.map { it.value },
                source = name,
                season = season,
                audio = AudioTrack.normalize(audio),
            ),
        )
    }

    override fun searchPlayerSrc(
        url: String,
        container: MutableList<PlayerSource>,
    ) {
        try {
            val match =
                watchRegex.find(url)
                    ?: throw PluginException("URL de episódio inválida: $url")
            val videoId = match.groupValues[1]

            val data =
                gql(
                    singleQuery,
                    buildJsonObject {
                        put(
                            "input",
                            buildJsonObject { put("videoId", JsonPrimitive(videoId)) },
                        )
                    },
                )
            val records = unwrap(data?.get("SingleVideo"))
            if (records.isEmpty()) {
                throw PluginException("SingleVideo não retornou vídeo para $videoId")
            }

            val video = records.first()
            val candidates =
                listOf(
                    video["video_url_fhd"],
                    video["video_url"],
                    video["video_url_sd"],
                )
            var stored = false
            for (candidateElement in candidates) {
                val candidate = jsonText(candidateElement)
                if (!candidate.isNullOrEmpty() && candidate.startsWith("http")) {
                    if (PluginKit.storePlayerSource(container, candidate)) {
                        stored = true
                    }
                }
            }
            if (!stored) {
                throw PluginException("Nenhuma fonte reproduzível para $videoId")
            }
        } catch (e: Exception) {
            throw PluginException("Otakulogia: ${e.message}")
        }
    }
}
