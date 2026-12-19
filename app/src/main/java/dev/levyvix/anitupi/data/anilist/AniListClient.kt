package dev.levyvix.anitupi.data.anilist

import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

class AniListException(
    message: String,
) : IOException(message)

/** Minimal AniList GraphQL client with optional Bearer auth. */
class AniListClient(
    private val endpoint: String = "https://graphql.anilist.co",
) {
    private val mediaFields =
        """
        id
        title { romaji english native userPreferred }
        coverImage { extraLarge large medium color }
        bannerImage
        description(asHtml: false)
        format
        status
        episodes
        duration
        season
        seasonYear
        averageScore
        meanScore
        popularity
        genres
        isAdult
        siteUrl
        nextAiringEpisode { episode airingAt timeUntilAiring }
        endDate { year month day }
        studios { nodes { name } }
        """.trimIndent()

    private val detailFields =
        """
        $mediaFields
        mediaListEntry { id status progress score updatedAt }
        relations {
          edges {
            relationType
            node { id title { romaji english native } coverImage { large } format status episodes }
          }
        }
        """.trimIndent()

    private val listEntryFields =
        """
        id status progress score updatedAt
        media { $mediaFields }
        """.trimIndent()

    private fun <T> execute(
        query: String,
        variables: Map<String, Any?> = emptyMap(),
        token: String? = null,
        deserializer: (JsonElement) -> T,
    ): T {
        val variablesJson =
            buildJsonObject {
                variables.forEach { (key, value) ->
                    when (value) {
                        null -> put(key, kotlinx.serialization.json.JsonNull)
                        is Int -> put(key, value)
                        is Long -> put(key, value)
                        is Double -> put(key, value)
                        is Boolean -> put(key, value)
                        is String -> put(key, value)
                        else -> put(key, value.toString())
                    }
                }
            }
        val payload =
            buildJsonObject {
                put("query", query)
                put("variables", variablesJson)
            }.toString()
        val headers =
            buildMap {
                put("Content-Type", "application/json")
                put("Accept", "application/json")
                if (!token.isNullOrBlank()) put("Authorization", "Bearer $token")
            }
        val responseText =
            try {
                Http.postJson(endpoint, payload, headers)
            } catch (e: IOException) {
                // GraphQL errors usually come back as HTTP 400/404 with a JSON body; Http throws on
                // non-2xx, so surface a readable error.
                throw AniListException(e.message ?: "Falha ao conectar com o AniList")
            }
        val root =
            try {
                Http.json.parseToJsonElement(responseText) as? JsonObject
            } catch (_: Exception) {
                throw AniListException("Resposta inválida do AniList")
            }
        val errors = root?.get("errors")
        if (errors != null && errors.toString().length > 2) {
            val message =
                Regex("\"message\"\\s*:\\s*\"([^\"]+)\"")
                    .find(errors.toString())
                    ?.groupValues
                    ?.get(1) ?: "Erro do AniList"
            throw AniListException(message)
        }
        val data = root?.get("data") ?: throw AniListException("Sem dados do AniList")
        return deserializer(data)
    }

    private inline fun <reified T> decode(element: JsonElement): T =
        Http.json.decodeFromJsonElement(kotlinx.serialization.serializer<T>(), element)

    fun search(
        query: String,
        page: Int = 1,
        perPage: Int = 20,
    ): List<AlMedia> {
        val gql =
            """
            query (${'$'}search: String, ${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { hasNextPage currentPage }
                media(search: ${'$'}search, type: ANIME, sort: SEARCH_MATCH) { $mediaFields }
              }
            }
            """.trimIndent()
        return execute(gql, mapOf("search" to query, "page" to page, "perPage" to perPage)) {
            decode<AlPageData>(it).Page?.media.orEmpty()
        }
    }

    fun trending(
        page: Int = 1,
        perPage: Int = 20,
    ): List<AlMedia> {
        val gql =
            """
            query (${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { hasNextPage currentPage }
                media(type: ANIME, sort: TRENDING_DESC, isAdult: false) { $mediaFields }
              }
            }
            """.trimIndent()
        return execute(gql, mapOf("page" to page, "perPage" to perPage)) {
            decode<AlPageData>(it).Page?.media.orEmpty()
        }
    }

    fun popularThisSeason(
        page: Int = 1,
        perPage: Int = 20,
    ): List<AlMedia> {
        val gql =
            """
            query (${'$'}page: Int, ${'$'}perPage: Int, ${'$'}season: MediaSeason, ${'$'}year: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(type: ANIME, season: ${'$'}season, seasonYear: ${'$'}year, sort: POPULARITY_DESC, isAdult: false) { $mediaFields }
              }
            }
            """.trimIndent()
        val now = java.util.Calendar.getInstance()
        val month = now.get(java.util.Calendar.MONTH)
        val season =
            when (month) {
                in 0..2 -> "WINTER"
                in 3..5 -> "SPRING"
                in 6..8 -> "SUMMER"
                else -> "FALL"
            }
        return execute(
            gql,
            mapOf(
                "page" to page,
                "perPage" to perPage,
                "season" to season,
                "year" to now.get(java.util.Calendar.YEAR),
            ),
        ) { decode<AlPageData>(it).Page?.media.orEmpty() }
    }

    fun airingNow(
        page: Int = 1,
        perPage: Int = 25,
    ): List<AlMedia> {
        val gql =
            """
            query (${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(type: ANIME, status: RELEASING, sort: POPULARITY_DESC, isAdult: false) { $mediaFields }
              }
            }
            """.trimIndent()
        return execute(gql, mapOf("page" to page, "perPage" to perPage)) {
            decode<AlPageData>(it).Page?.media.orEmpty()
        }
    }

    fun media(
        id: Int,
        token: String? = null,
    ): AlMedia? {
        val gql =
            """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) { $detailFields }
            }
            """.trimIndent()
        return execute(gql, mapOf("id" to id), token) { decode<AlPageData>(it).Media }
    }

    fun viewer(token: String): AlViewer? {
        val gql =
            """
            query {
              Viewer {
                id name bannerImage
                avatar { large medium }
                statistics { anime { count meanScore episodesWatched minutesWatched } }
              }
            }
            """.trimIndent()
        return execute(gql, token = token) { decode<AlPageData>(it).Viewer }
    }

    fun userLists(
        token: String,
        userId: Int,
    ): List<AlListEntry> {
        val gql =
            """
            query (${'$'}userId: Int) {
              MediaListCollection(userId: ${'$'}userId, type: ANIME) {
                lists {
                  name status
                  entries { $listEntryFields }
                }
              }
            }
            """.trimIndent()
        return execute(gql, mapOf("userId" to userId), token) {
            decode<AlPageData>(it)
                .MediaListCollection
                ?.lists
                .orEmpty()
                .flatMap { it.entries.orEmpty() }
        }
    }

    fun saveEntry(
        token: String,
        mediaId: Int,
        status: AlStatus? = null,
        progress: Int? = null,
        score: Double? = null,
    ): AlListEntry? {
        val gql =
            """
            mutation (${'$'}mediaId: Int, ${'$'}status: MediaListStatus, ${'$'}progress: Int, ${'$'}score: Float) {
              SaveMediaListEntry(mediaId: ${'$'}mediaId, status: ${'$'}status, progress: ${'$'}progress, score: ${'$'}score) {
                id status progress score updatedAt
              }
            }
            """.trimIndent()
        val vars =
            buildMap<String, Any?> {
                put("mediaId", mediaId)
                if (status != null) put("status", status.raw)
                if (progress != null) put("progress", progress)
                if (score != null) put("score", score)
            }
        return execute(gql, vars, token) { decode<AlSaveEntryData>(it).SaveMediaListEntry }
    }

    fun deleteEntry(
        token: String,
        entryId: Int,
    ): Boolean {
        val gql =
            """
            mutation (${'$'}id: Int) {
              DeleteMediaListEntry(id: ${'$'}id) { deleted }
            }
            """.trimIndent()
        return execute(gql, mapOf("id" to entryId), token) {
            decode<AlDeleteEntryData>(it).DeleteMediaListEntry?.deleted == true
        }
    }
}
