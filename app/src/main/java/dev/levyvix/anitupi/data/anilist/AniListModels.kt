package dev.levyvix.anitupi.data.anilist

import kotlinx.serialization.Serializable

@Serializable
data class AlTitle(
    val romaji: String? = null,
    val english: String? = null,
    val native: String? = null,
    val userPreferred: String? = null,
) {
    fun best(preferEnglish: Boolean = false): String =
        (if (preferEnglish) english ?: romaji else romaji ?: english)
            ?: native ?: userPreferred ?: "Sem título"
}

@Serializable
data class AlCover(
    val extraLarge: String? = null,
    val large: String? = null,
    val medium: String? = null,
    val color: String? = null,
) {
    val best: String? get() = extraLarge ?: large ?: medium
}

@Serializable
data class AlAiring(
    val episode: Int? = null,
    val airingAt: Long? = null,
    val timeUntilAiring: Long? = null,
)

@Serializable
data class AlFuzzyDate(
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
)

@Serializable
data class AlName(
    val name: String? = null,
)

@Serializable
data class AlStudios(
    val nodes: List<AlName>? = null,
)

@Serializable
data class AlListEntry(
    val id: Int = 0,
    val status: String? = null,
    val progress: Int? = null,
    val score: Double? = null,
    val updatedAt: Long? = null,
    val media: AlMedia? = null,
)

@Serializable
data class AlRelationNode(
    val id: Int,
    val title: AlTitle? = null,
    val coverImage: AlCover? = null,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
)

@Serializable
data class AlRelationEdge(
    val relationType: String? = null,
    val node: AlRelationNode? = null,
)

@Serializable
data class AlRelations(
    val edges: List<AlRelationEdge>? = null,
)

@Serializable
data class AlMedia(
    val id: Int,
    val title: AlTitle? = null,
    val coverImage: AlCover? = null,
    val bannerImage: String? = null,
    val description: String? = null,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
    val duration: Int? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val averageScore: Int? = null,
    val meanScore: Int? = null,
    val popularity: Int? = null,
    val genres: List<String>? = null,
    val isAdult: Boolean? = null,
    val nextAiringEpisode: AlAiring? = null,
    val endDate: AlFuzzyDate? = null,
    val siteUrl: String? = null,
    val studios: AlStudios? = null,
    val mediaListEntry: AlListEntry? = null,
    val relations: AlRelations? = null,
) {
    /** Title shown in the UI: English when available, then romaji/native fallbacks. */
    val displayTitle: String
        get() =
            title?.english?.takeIf { it.isNotBlank() }
                ?: title?.romaji?.takeIf { it.isNotBlank() }
                ?: title?.native?.takeIf { it.isNotBlank() }
                ?: title?.userPreferred?.takeIf { it.isNotBlank() }
                ?: ""

    /** Titles used for search and source matching; romaji comes first. */
    val searchTitles: List<String>
        get() =
            listOfNotNull(title?.romaji, title?.english, title?.native, title?.userPreferred)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

    val searchTitle: String get() = searchTitles.firstOrNull().orEmpty()
    val cover: String? get() = coverImage?.best
    val totalEpisodes: Int get() = episodes ?: nextAiringEpisode?.episode?.minus(1) ?: 0
}

@Serializable
data class AlStatistics(
    val anime: AlAnimeStatistics? = null,
)

@Serializable
data class AlAnimeStatistics(
    val count: Int? = null,
    val meanScore: Double? = null,
    val episodesWatched: Int? = null,
    val minutesWatched: Int? = null,
)

@Serializable
data class AlViewer(
    val id: Int,
    val name: String,
    val avatar: AlCover? = null,
    val bannerImage: String? = null,
    val statistics: AlStatistics? = null,
)

@Serializable
data class AlPageInfo(
    val hasNextPage: Boolean = false,
    val currentPage: Int = 1,
)

@Serializable
data class AlMediaPage(
    val pageInfo: AlPageInfo? = null,
    val media: List<AlMedia>? = null,
)

data class AlBrowsePage(
    val items: List<AlMedia>,
    val hasNextPage: Boolean,
)

@Serializable
data class AlListGroup(
    val name: String? = null,
    val status: String? = null,
    val entries: List<AlListEntry>? = null,
)

@Serializable
data class AlMediaListCollection(
    val lists: List<AlListGroup>? = null,
)

@Serializable
data class AlPageData(
    val Page: AlMediaPage? = null,
    val Media: AlMedia? = null,
    val Viewer: AlViewer? = null,
    val MediaListCollection: AlMediaListCollection? = null,
)

@Serializable
data class AlSaveEntryData(
    val SaveMediaListEntry: AlListEntry? = null,
)

@Serializable
data class AlDeleteEntryData(
    val DeleteMediaListEntry: AlDeleted? = null,
)

@Serializable
data class AlDeleted(
    val deleted: Boolean? = null,
)

@Serializable
data class GraphQLError(
    val message: String? = null,
    val status: Int? = null,
)

@Serializable
data class GraphQLResponse<T>(
    val data: T? = null,
    val errors: List<GraphQLError>? = null,
)

enum class AlStatus(
    val raw: String,
    val label: String,
) {
    CURRENT("CURRENT", "Assistindo"),
    PLANNING("PLANNING", "Planejado"),
    COMPLETED("COMPLETED", "Concluído"),
    PAUSED("PAUSED", "Pausado"),
    DROPPED("DROPPED", "Dropado"),
    REPEATING("REPEATING", "Reassistindo"),
    ;

    companion object {
        fun fromRaw(raw: String?): AlStatus? = entries.firstOrNull { it.raw == raw }
    }
}
