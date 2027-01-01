package dev.levyvix.anitupi.data.manga

import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.domain.MangaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException

class MangaException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Public MangaDex API client (no login required). */
class MangaClient {
    companion object {
        const val USER_AGENT = "ani-tupi-android/1.0"
        private const val API = "https://api.mangadex.org"
        private const val COVERS_SIZE_LIST = "256"
        private const val COVERS_SIZE_DETAIL = "512"
        private val headers =
            mapOf(
                "User-Agent" to USER_AGENT,
                "Accept" to "application/json",
            )

        fun popularUrl(): String =
            "$API/manga?limit=12&includes[]=cover_art&availableTranslatedLanguage[]=pt-br" +
                "&order[followedCount]=desc&contentRating[]=safe&contentRating[]=suggestive"

        fun searchUrl(query: String): String =
            "$API/manga?title=${encode(query)}&limit=20&includes[]=cover_art" +
                "&availableTranslatedLanguage[]=pt-br&contentRating[]=safe&contentRating[]=suggestive" +
                "&order[relevance]=desc"

        fun detailUrl(mangaId: String): String = "$API/manga/$mangaId?includes[]=cover_art&includes[]=author"

        fun chaptersUrl(mangaId: String): String =
            "$API/manga/$mangaId/feed?translatedLanguage[]=pt-br&order[chapter]=asc&limit=100" +
                "&includes[]=scanlation_group&includeExternalUrl=0"

        fun atHomeUrl(chapterId: String): String = "$API/at-home/server/$chapterId"

        private fun encode(value: String): String = URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")

        fun parseMangaList(body: String): List<MangaSummary> =
            Http.json
                .decodeFromString(MangaListDto.serializer(), body)
                .data
                .mapNotNull { it.toSummary(COVERS_SIZE_LIST) }

        fun parseMangaDetail(body: String): MangaSummary? =
            Http.json
                .decodeFromString(MangaDataDto.serializer(), body)
                .data
                ?.toSummary(COVERS_SIZE_DETAIL)

        fun parseChapters(
            body: String,
            mangaId: String,
        ): List<MangaChapter> =
            Http.json
                .decodeFromString(ChapterListDto.serializer(), body)
                .data
                .mapNotNull { dto ->
                    val id = dto.id.trim()
                    if (id.isEmpty()) return@mapNotNull null
                    val attrs = dto.attributes ?: return@mapNotNull null
                    if (!attrs.externalUrl.isNullOrBlank()) return@mapNotNull null
                    val pages = attrs.pages ?: 0
                    if (pages <= 0) return@mapNotNull null
                    MangaChapter(
                        id = id,
                        mangaId = mangaId,
                        number = attrs.chapter?.trim()?.takeIf { it.isNotEmpty() },
                        volume = attrs.volume?.trim()?.takeIf { it.isNotEmpty() },
                        title = attrs.title?.trim()?.takeIf { it.isNotEmpty() },
                        pages = pages,
                        language = attrs.translatedLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: "pt-br",
                    )
                }

        fun parseAtHome(
            body: String,
            chapterId: String,
        ): MangaPages {
            val dto = Http.json.decodeFromString(AtHomeDto.serializer(), body)
            val chapter = dto.chapter ?: return MangaPages(chapterId, emptyList())
            val useSaver = chapter.data.isEmpty()
            val files = if (useSaver) chapter.dataSaver else chapter.data
            val urls =
                files.mapNotNull { file ->
                    MangaFormat.pageUrl(
                        baseUrl = dto.baseUrl,
                        hash = chapter.hash,
                        fileName = file,
                        dataSaver = useSaver,
                    )
                }
            return MangaPages(chapterId = chapterId, urls = urls)
        }

        private fun MangaDto.toSummary(size: String): MangaSummary? {
            val mangaId = id.trim()
            if (mangaId.isEmpty()) return null
            val attrs = attributes ?: MangaAttributesDto()
            val cover =
                relationships
                    .firstOrNull { it.type == "cover_art" }
                    ?.attributes
                    ?.fileName
                    ?.let { MangaFormat.coverUrl(mangaId, it, size) }
            val tags =
                attrs.tags.mapNotNull { tag ->
                    tag.attributes?.name?.let { MangaFormat.localized(it) }
                }
            val title = MangaFormat.extractTitle(attrs.title, attrs.altTitles)
            val englishTitle =
                MangaFormat
                    .extractEnglishTitle(attrs.title, attrs.altTitles)
                    ?.takeIf { !it.equals(title, ignoreCase = true) }
            return MangaSummary(
                id = mangaId,
                title = title,
                englishTitle = englishTitle,
                coverUrl = cover,
                description = MangaFormat.extractDescription(attrs.description),
                status = attrs.status?.trim()?.takeIf { it.isNotEmpty() },
                year = attrs.year,
                tags = tags,
            )
        }
    }

    suspend fun popular(): List<MangaSummary> =
        withContext(Dispatchers.IO) {
            safely { parseMangaList(getJson(popularUrl())) }
        }

    suspend fun search(query: String): List<MangaSummary> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            safely { parseMangaList(getJson(searchUrl(trimmed))) }
        }
    }

    suspend fun detail(mangaId: String): MangaSummary =
        withContext(Dispatchers.IO) {
            safely {
                parseMangaDetail(getJson(detailUrl(mangaId.trim())))
                    ?: throw MangaException("Mangá não encontrado no MangaDex.")
            }
        }

    suspend fun chapters(mangaId: String): List<MangaChapter> =
        withContext(Dispatchers.IO) {
            safely { parseChapters(getJson(chaptersUrl(mangaId.trim())), mangaId.trim()) }
        }

    suspend fun pages(chapterId: String): MangaPages =
        withContext(Dispatchers.IO) {
            safely {
                val id = chapterId.trim()
                val result = parseAtHome(getJson(atHomeUrl(id)), id)
                if (result.urls.isEmpty()) {
                    throw MangaException("Nenhuma página encontrada para este capítulo.")
                }
                result
            }
        }

    private fun getJson(url: String): String {
        val body =
            try {
                Http.request(url, headers = headers, retries = 1)
            } catch (e: Exception) {
                throw MangaException(friendlyMessage(e), e)
            }
        if (body.isBlank()) throw MangaException("O MangaDex respondeu vazio. Tente de novo.")
        return body
    }

    private fun <T> safely(block: () -> T): T =
        try {
            block()
        } catch (e: MangaException) {
            throw e
        } catch (e: Exception) {
            throw MangaException("Resposta inesperada do MangaDex.", e)
        }

    private fun friendlyMessage(e: Exception): String =
        when {
            e is SocketTimeoutException -> "O MangaDex demorou para responder. Tente de novo."
            e is UnknownHostException -> "Sem conexão com a internet."
            e.message?.contains("HTTP 429") == true ->
                "Muitas requisições ao MangaDex. Espere um pouco e tente de novo."
            e.message?.contains("HTTP 404") == true -> "Conteúdo não encontrado no MangaDex."
            e.message?.startsWith("HTTP 5") == true ->
                "O MangaDex está com problemas. Tente de novo em instantes."
            e is IOException ->
                "Não foi possível falar com o MangaDex. Verifique sua conexão e tente de novo."
            else -> "Não foi possível carregar os dados do MangaDex."
        }
}
