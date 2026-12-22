package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.anilist.AlMedia
import java.time.LocalDate

enum class BrowseSort(
    val raw: String,
    val label: String,
) {
    POPULARITY("POPULARITY_DESC", "Mais populares"),
    SCORE("SCORE_DESC", "Melhor avaliados"),
    TRENDING("TRENDING_DESC", "Em alta"),
    NEWEST("START_DATE_DESC", "Lançamentos"),
    TITLE("TITLE_ROMAJI", "A-Z"),
}

enum class MediaSeason(
    val raw: String,
    val label: String,
) {
    WINTER("WINTER", "Inverno"),
    SPRING("SPRING", "Primavera"),
    SUMMER("SUMMER", "Verão"),
    FALL("FALL", "Outono"),
    ;

    companion object {
        fun forMonth(month: Int): MediaSeason =
            when (month) {
                in 1..3 -> WINTER
                in 4..6 -> SPRING
                in 7..9 -> SUMMER
                else -> FALL
            }

        fun current(date: LocalDate = LocalDate.now()): MediaSeason = forMonth(date.monthValue)

        fun currentYear(date: LocalDate = LocalDate.now()): Int = date.year
    }
}

enum class MediaFormat(
    val raw: String,
    val label: String,
) {
    TV("TV", "TV"),
    TV_SHORT("TV_SHORT", "TV curta"),
    MOVIE("MOVIE", "Filme"),
    OVA("OVA", "OVA"),
    ONA("ONA", "ONA"),
    SPECIAL("SPECIAL", "Especial"),
}

enum class MediaStatus(
    val raw: String,
    val label: String,
) {
    RELEASING("RELEASING", "Em lançamento"),
    FINISHED("FINISHED", "Finalizado"),
    NOT_YET_RELEASED("NOT_YET_RELEASED", "Em breve"),
    CANCELLED("CANCELLED", "Cancelado"),
    HIATUS("HIATUS", "Em hiato"),
}

data class GenreOption(
    val raw: String,
    val label: String,
)

val BrowseGenres =
    listOf(
        GenreOption("Action", "Ação"),
        GenreOption("Adventure", "Aventura"),
        GenreOption("Comedy", "Comédia"),
        GenreOption("Drama", "Drama"),
        GenreOption("Ecchi", "Ecchi"),
        GenreOption("Fantasy", "Fantasia"),
        GenreOption("Horror", "Terror"),
        GenreOption("Mahou Shoujo", "Mahou Shoujo"),
        GenreOption("Mecha", "Mecha"),
        GenreOption("Music", "Música"),
        GenreOption("Mystery", "Mistério"),
        GenreOption("Psychological", "Psicológico"),
        GenreOption("Romance", "Romance"),
        GenreOption("Sci-Fi", "Ficção científica"),
        GenreOption("Slice of Life", "Slice of Life"),
        GenreOption("Sports", "Esportes"),
        GenreOption("Supernatural", "Sobrenatural"),
        GenreOption("Thriller", "Suspense"),
    )

data class BrowseFilters(
    val sort: BrowseSort = BrowseSort.POPULARITY,
    val season: MediaSeason? = null,
    val year: Int? = null,
    val format: MediaFormat? = null,
    val status: MediaStatus? = null,
    val genre: String? = null,
) {
    val hasActiveFilters: Boolean
        get() = season != null || year != null || format != null || status != null || genre != null

    /** A temporada precisa de um ano; sem ano escolhido, usa o ano atual. */
    fun withSeason(
        season: MediaSeason?,
        currentYear: Int,
    ): BrowseFilters =
        if (season == null) {
            copy(season = null)
        } else {
            copy(season = season, year = year ?: currentYear)
        }

    /** Limpar o ano também limpa a temporada, que deixaria de fazer sentido. */
    fun withYear(year: Int?): BrowseFilters = if (year == null) copy(year = null, season = null) else copy(year = year)

    fun summary(): String {
        val parts =
            buildList {
                if (season != null || year != null) {
                    add(listOfNotNull(season?.label, year?.toString()).joinToString(" "))
                }
                format?.let { add(it.label) }
                status?.let { add(it.label) }
                genre?.let { raw -> add(BrowseGenres.firstOrNull { it.raw == raw }?.label ?: raw) }
            }
        return parts.joinToString(" · ").ifEmpty { "Todos os animes" }
    }

    companion object {
        fun forPreset(
            preset: BrowsePreset,
            date: LocalDate = LocalDate.now(),
        ): BrowseFilters =
            when (preset) {
                BrowsePreset.TRENDING -> BrowseFilters(sort = BrowseSort.TRENDING)
                BrowsePreset.SEASONAL ->
                    BrowseFilters(
                        sort = BrowseSort.POPULARITY,
                        season = MediaSeason.current(date),
                        year = date.year,
                    )
                BrowsePreset.AIRING ->
                    BrowseFilters(
                        sort = BrowseSort.POPULARITY,
                        status = MediaStatus.RELEASING,
                    )
                BrowsePreset.EXPLORE -> BrowseFilters()
            }
    }
}

enum class BrowsePreset(
    val routeArg: String,
    val title: String,
) {
    TRENDING("trending", "Em alta"),
    SEASONAL("seasonal", "Nesta temporada"),
    AIRING("airing", "Em lançamento"),
    EXPLORE("explore", "Explorar"),
    ;

    companion object {
        fun fromRoute(value: String?): BrowsePreset = entries.firstOrNull { it.routeArg == value } ?: EXPLORE
    }
}

object BrowsePaging {
    /** Appends a new page keeping list order and dropping repeated AniList IDs. */
    fun append(
        existing: List<AlMedia>,
        incoming: List<AlMedia>,
    ): List<AlMedia> {
        if (existing.isEmpty()) return incoming.distinctBy { it.id }
        val seen = existing.mapTo(HashSet()) { it.id }
        return existing + incoming.filter { seen.add(it.id) }
    }
}
