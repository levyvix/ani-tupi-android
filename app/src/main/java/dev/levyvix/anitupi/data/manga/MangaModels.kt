package dev.levyvix.anitupi.data.manga

import kotlinx.serialization.Serializable

@Serializable
data class MangaSummary(
    val id: String,
    val title: String,
    val englishTitle: String? = null,
    val coverUrl: String? = null,
    val description: String? = null,
    val status: String? = null,
    val year: Int? = null,
    val tags: List<String> = emptyList(),
)

@Serializable
data class MangaChapter(
    val id: String,
    val mangaId: String = "",
    val number: String? = null,
    val volume: String? = null,
    val title: String? = null,
    val pages: Int? = null,
    val language: String = "pt-br",
)

@Serializable
data class MangaPages(
    val chapterId: String,
    val urls: List<String> = emptyList(),
)

@Serializable
data class MangaHistoryEntry(
    val mangaId: String,
    val title: String,
    val englishTitle: String? = null,
    val coverUrl: String? = null,
    val chapterId: String,
    val chapterNumber: String? = null,
    val chapterTitle: String? = null,
    val updatedAt: Long = 0L,
)

@Serializable
internal data class MangaListDto(
    val data: List<MangaDto> = emptyList(),
)

@Serializable
internal data class MangaDataDto(
    val data: MangaDto? = null,
)

@Serializable
internal data class ChapterListDto(
    val data: List<ChapterDto> = emptyList(),
)

@Serializable
internal data class MangaDto(
    val id: String = "",
    val attributes: MangaAttributesDto? = null,
    val relationships: List<RelationshipDto> = emptyList(),
)

@Serializable
internal data class MangaAttributesDto(
    val title: Map<String, String> = emptyMap(),
    val altTitles: List<Map<String, String>> = emptyList(),
    val description: Map<String, String> = emptyMap(),
    val status: String? = null,
    val year: Int? = null,
    val tags: List<TagDto> = emptyList(),
)

@Serializable
internal data class TagDto(
    val attributes: TagAttributesDto? = null,
)

@Serializable
internal data class TagAttributesDto(
    val name: Map<String, String> = emptyMap(),
)

@Serializable
internal data class RelationshipDto(
    val type: String? = null,
    val attributes: RelationshipAttributesDto? = null,
)

@Serializable
internal data class RelationshipAttributesDto(
    val fileName: String? = null,
    val name: String? = null,
)

@Serializable
internal data class ChapterDto(
    val id: String = "",
    val attributes: ChapterAttributesDto? = null,
)

@Serializable
internal data class ChapterAttributesDto(
    val chapter: String? = null,
    val volume: String? = null,
    val title: String? = null,
    val pages: Int? = null,
    val externalUrl: String? = null,
    val translatedLanguage: String? = null,
)

@Serializable
internal data class AtHomeDto(
    val baseUrl: String = "",
    val chapter: AtHomeChapterDto? = null,
)

@Serializable
internal data class AtHomeChapterDto(
    val hash: String = "",
    val data: List<String> = emptyList(),
    val dataSaver: List<String> = emptyList(),
)
