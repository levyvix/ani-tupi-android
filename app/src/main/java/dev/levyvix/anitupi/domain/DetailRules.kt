package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlRelationNode
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.RelatedAnime

/** Pure rules for anime detail screens: source matching, episode merging and relations. */
object DetailRules {
    private val SERIES_FORMATS = setOf("TV", "TV_SHORT", "ONA")
    private val ANIME_RELATION_FORMATS = setOf("TV", "TV_SHORT", "ONA", "OVA", "MOVIE", "SPECIAL", "MUSIC")
    private val RELATED_RELATION_TYPES = listOf("SEQUEL", "PREQUEL", "SIDE_STORY", "SPIN_OFF", "ALTERNATIVE")
    private val searchTitleSuffix = Regex("(?i)\\s*[-–|]?\\s*(todos os episódios|dublado|legendado)\\s*$")

    data class SourceMatchContext(
        val desiredSeason: Int,
        val knownTitles: Set<String>,
        val franchiseTitles: Set<String>,
    )

    fun isSeries(format: String?): Boolean = format in SERIES_FORMATS

    fun isSeason(
        format: String?,
        relationType: String?,
    ): Boolean = isSeries(format) && (relationType == "SEQUEL" || relationType == "PREQUEL")

    fun isReleased(status: String?): Boolean = status != MediaStatus.NOT_YET_RELEASED.raw

    fun relationLabel(
        relationType: String?,
        format: String?,
    ): String =
        when (relationType) {
            "SEQUEL" -> if (isSeries(format)) "Próxima temporada" else "Sequência"
            "PREQUEL" -> if (isSeries(format)) "Temporada anterior" else "Prequela"
            "SIDE_STORY" -> "História paralela"
            "SPIN_OFF" -> "Spin-off"
            "ALTERNATIVE" -> "Alternativo"
            else -> "Relacionado"
        }

    fun cleanSearchTitle(query: String): String = query.replace(searchTitleSuffix, "").trim()

    fun mediaSearchRank(
        query: String,
        media: AlMedia,
    ): Int = media.searchTitles.maxOfOrNull { SearchRanking.rank(query, it) } ?: 0

    /**
     * Picks the best AniList result for a title. AniList search is fuzzy and usually
     * still returns the right show first (e.g. "Frieren e a Jornada para o Além" ->
     * "Sousou no Frieren"), so fall back to shared meaningful words.
     */
    fun pickBestMedia(
        query: String,
        results: List<AlMedia>,
    ): AlMedia? {
        val cleaned = cleanSearchTitle(query)
        val best = results.maxByOrNull { mediaSearchRank(cleaned, it) }
        if (best != null && mediaSearchRank(cleaned, best) >= SearchRanking.MATCH_THRESHOLD) return best
        val queryWords =
            TextUtils
                .normalizeQuery(cleaned)
                .split(" ")
                .filter { it.length >= 4 }
                .toSet()
        return results.firstOrNull { candidate ->
            val titleWords =
                candidate.searchTitles
                    .flatMap { TextUtils.normalizeQuery(it).split(" ") }
                    .filter { it.length >= 4 }
                    .toSet()
            (queryWords intersect titleWords).isNotEmpty()
        }
    }

    /**
     * Episode list union across sources. [orderedSources] is the priority order
     * (selected source first): for each episode number the first source that has
     * it provides the URL/title. Sources with fewer episodes never truncate the list.
     */
    fun mergeEpisodes(
        orderedSources: List<String>,
        episodesBySource: Map<String, List<Episode>>,
    ): List<Episode> =
        mergeEpisodeLists(
            orderedSources.mapNotNull { sourceName ->
                episodesBySource[sourceName]?.let { sourceName to it }
            },
        )

    /** Merges ordered source lists keeping the first source per (season, number, audio). */
    fun mergeEpisodeLists(
        orderedSources: List<Pair<String, List<Episode>>>,
        season: Int? = null,
        maxEpisodes: Int? = null,
    ): List<Episode> {
        val merged =
            sortedMapOf<Triple<Int, Int, String>, Episode>(
                compareBy({ it.first }, { it.second }, { it.third }),
            )
        for ((_, list) in orderedSources) {
            for (episode in list) {
                if (season != null && episode.season != season) continue
                if (maxEpisodes != null && episode.number > maxEpisodes) continue
                val audio = AudioTrack.normalize(episode.audio) ?: AudioTrack.LEGENDADO
                val key = Triple(episode.season, episode.number, audio)
                if (key !in merged) {
                    merged[key] = if (episode.audio == audio) episode else episode.copy(audio = audio)
                }
            }
        }
        return merged.values.toList()
    }

    /**
     * Builds the title/season context for source discovery. [desiredSeason] comes
     * from an explicit "Season N"/"Temporada N" marker or, for subtitle sequels
     * (e.g. "Tougen Anki: Nikko・Kegon no Taki-hen"), from an AniList PREQUEL TV
     * relation whose title prefixes this one.
     */
    fun buildSourceContext(
        media: AlMedia?,
        title: String,
    ): SourceMatchContext {
        val primary = media?.searchTitle?.takeIf { it.isNotBlank() } ?: title.trim()
        val rawTitles =
            buildList {
                if (primary.isNotEmpty()) add(primary)
                media
                    ?.title
                    ?.romaji
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::add)
                media
                    ?.title
                    ?.english
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::add)
                media
                    ?.title
                    ?.native
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::add)
            }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val knownTitles =
            rawTitles
                .map { TextUtils.normalizeSourceTitle(it) }
                .filter { it.isNotEmpty() }
                .toMutableSet()
        val franchiseTitles = knownTitles.toMutableSet()
        var desiredSeason = 1
        for (raw in rawTitles) {
            val explicit = TextUtils.explicitSeasonNumber(raw) ?: continue
            if (explicit > 1) {
                desiredSeason = maxOf(desiredSeason, explicit)
                val base = TextUtils.normalizeSourceTitle(TextUtils.stripSeasonMarker(raw, explicit))
                if (base.isNotEmpty()) franchiseTitles.add(base)
            }
        }
        if (desiredSeason <= 1) {
            val currentTitle = primary.ifEmpty { media?.displayTitle.orEmpty() }
            val prequelNode =
                media
                    ?.relations
                    ?.edges
                    .orEmpty()
                    .asSequence()
                    .filter { it.relationType == "PREQUEL" }
                    .mapNotNull { it.node }
                    .filter { it.format in SERIES_FORMATS }
                    .firstOrNull { node ->
                        nodeTitles(node).any { hasSequelSeparator(currentTitle, it) }
                    }
            if (prequelNode != null) {
                val prequelTitles = nodeTitles(prequelNode)
                val prequelSeason = prequelTitles.maxOfOrNull { TextUtils.seasonNumber(it) } ?: 1
                desiredSeason = prequelSeason + 1
                for (prequelTitle in prequelTitles) {
                    val normalized = TextUtils.normalizeSourceTitle(prequelTitle)
                    if (normalized.isNotEmpty()) franchiseTitles.add(normalized)
                    val season = TextUtils.explicitSeasonNumber(prequelTitle)
                    val base = TextUtils.normalizeSourceTitle(TextUtils.stripSeasonMarker(prequelTitle, season))
                    if (base.isNotEmpty()) franchiseTitles.add(base)
                }
            }
        }
        return SourceMatchContext(desiredSeason, knownTitles, franchiseTitles)
    }

    /**
     * Anime-only relations from AniList, seasons first. Novel/manga adaptations and
     * side stories are dropped so every linked item opens another anime page.
     */
    fun relatedAnimes(media: AlMedia?): List<RelatedAnime> =
        media
            ?.relations
            ?.edges
            .orEmpty()
            .mapNotNull { edge ->
                val node = edge.node ?: return@mapNotNull null
                val relationType = edge.relationType ?: return@mapNotNull null
                if (relationType !in RELATED_RELATION_TYPES) return@mapNotNull null
                if (node.format !in ANIME_RELATION_FORMATS) return@mapNotNull null
                val title =
                    node.title?.english?.takeIf { it.isNotBlank() }
                        ?: node.title?.romaji?.takeIf { it.isNotBlank() }
                        ?: node.title?.native?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                RelatedAnime(
                    id = node.id,
                    title = title,
                    relationType = relationType,
                    format = node.format,
                    status = node.status,
                    episodes = node.episodes,
                )
            }.distinctBy { it.id }
            .sortedBy { RELATED_RELATION_TYPES.indexOf(it.relationType) }

    fun sequels(media: AlMedia?): List<RelatedAnime> = relatedAnimes(media).filter { it.relationType == "SEQUEL" }

    private fun nodeTitles(node: AlRelationNode): List<String> =
        listOfNotNull(node.title?.romaji, node.title?.english, node.title?.native)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun hasSequelSeparator(
        currentTitle: String,
        prequelTitle: String,
    ): Boolean {
        val currentNorm = TextUtils.normalizeSourceTitle(currentTitle)
        val prequelNorm = TextUtils.normalizeSourceTitle(prequelTitle)
        if (prequelNorm.isEmpty() || !currentNorm.startsWith("$prequelNorm ")) return false
        val raw = currentTitle.lowercase()
        val prequelRaw = prequelTitle.trim().lowercase()
        if (prequelRaw.isNotEmpty() && raw.startsWith(prequelRaw)) {
            val rest = raw.substring(prequelRaw.length).trimStart()
            return rest.startsWith(":") ||
                rest.startsWith("-") ||
                rest.startsWith("–") ||
                rest.startsWith("—") ||
                rest.startsWith("(")
        }
        // Accents/punctuation may differ from the relation title; the normalized prefix
        // check above already proved the same franchise, so accept a subtitle separator.
        return listOf(":", " - ", "–", "—", "(").any { it in raw }
    }

    /**
     * Returns 2 for an exact media-title match, 1 for a season-tagged entry of the
     * same franchise matching [SourceMatchContext.desiredSeason], or null for
     * unrelated results (e.g. a site's "Popular Hoje" list hijacking a search).
     */
    fun sourceMatchTier(
        hitTitle: String,
        params: Map<String, String>,
        context: SourceMatchContext,
    ): Int? {
        val normalized = TextUtils.normalizeSourceTitle(hitTitle)
        if (normalized.isNotEmpty() && normalized in context.knownTitles) return 2
        val sourceSeason =
            params["season"]?.toIntOrNull()?.takeIf { it > 0 }
                ?: TextUtils.explicitSeasonNumber(hitTitle)
                ?: return null
        if (sourceSeason != context.desiredSeason) return null
        val base =
            TextUtils.normalizeSourceTitle(
                TextUtils.stripSeasonMarker(TextUtils.stripAudioSuffix(hitTitle), sourceSeason),
            )
        return if (base.isNotEmpty() && base in context.franchiseTitles) 1 else null
    }

    fun parseRange(
        input: String,
        available: List<Int>,
    ): List<Int> {
        val values = available.toSet()
        val text = input.trim().replace(" ", "")
        if (text.isEmpty()) return emptyList()
        val result = sortedSetOf<Int>()
        for (part in text.split(",")) {
            if (part.isEmpty()) continue
            val dash = part.indexOf('-')
            if (dash < 0) {
                part.toIntOrNull()?.takeIf { it in values }?.let { result.add(it) }
                continue
            }
            val left = part.substring(0, dash)
            val right = part.substring(dash + 1)
            val lo =
                if (left.isEmpty()) {
                    available.minOrNull() ?: 1
                } else {
                    left.toIntOrNull() ?: continue
                }
            val hi =
                if (right.isEmpty()) {
                    available.maxOrNull() ?: continue
                } else {
                    right.toIntOrNull() ?: continue
                }
            if (lo > hi) continue
            for (n in lo..hi) if (n in values) result.add(n)
        }
        return result.toList()
    }
}
