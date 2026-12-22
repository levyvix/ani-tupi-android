package dev.levyvix.anitupi.domain

import java.text.Normalizer
import java.util.Locale

object TextUtils {
    private val separators = Regex("[:\\-|/\\\\]")
    private val nonWord = Regex("[^\\p{L}\\p{N}\\s']")
    private val spaces = Regex("\\s+")

    fun normalizeTitleForDedup(title: String): String {
        if (title.isBlank()) return ""
        val decomposed = Normalizer.normalize(title, Normalizer.Form.NFD)
        val ascii = decomposed.replace(Regex("\\p{M}+"), "")
        return ascii
            .lowercase(Locale.ROOT)
            .replace(separators, " ")
            .replace(nonWord, " ")
            .replace(spaces, " ")
            .trim()
    }

    /** Strip accents and punctuation, for search ranking. */
    fun normalizeQuery(text: String): String = normalizeTitleForDedup(text).replace(Regex("[^a-z0-9 ]"), "").trim()

    private val specialWords =
        Regex(
            "\\b(?:special|ova|ona|movie|recap|extra|filme)\\b",
            RegexOption.IGNORE_CASE,
        )
    private val numbers = Regex("\\d+")

    fun episodeNumber(title: String): Int? {
        if (specialWords.containsMatchIn(title)) return null
        val marked =
            episodeMarker
                .findAll(title)
                .lastOrNull()
                ?.groupValues
                ?.get(2)
                ?.toIntOrNull()
                ?.takeIf { it > 0 }
        if (marked != null) return marked
        val match = numbers.findAll(title).lastOrNull() ?: return null
        return match.value.toIntOrNull()?.takeIf { it > 0 }
    }

    private val audioSuffix =
        Regex("""(?i)(?:\s*[-–—|:]\s*|\s+)\(?(?:dublado|legendado)\)?\s*$""")

    /** Removes trailing audio labels ("Dublado", "Legendado") from source titles. */
    fun stripAudioSuffix(title: String): String = title.replace(audioSuffix, "").trim()

    /** Normalizes a source title for comparison against AniList titles. */
    fun normalizeSourceTitle(title: String): String = normalizeTitleForDedup(stripAudioSuffix(title))

    private val episodeMarker = Regex("""(?i)\b(epis[oó]dio|ep\.?)\s*(\d+)\b""")

    private val seasonPatterns =
        listOf(
            Regex("(?i)(?:temporada|season)\\s*(\\d+)"),
            Regex("(?i)(\\d+)(?:nd|rd|th|st)\\s*season"),
        )

    /** Returns the season explicitly present in the title, or null when absent. */
    fun explicitSeasonNumber(title: String): Int? {
        for (pattern in seasonPatterns) {
            val value =
                pattern
                    .find(title)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.toIntOrNull()
            if (value != null && value > 0) return value
        }
        return null
    }

    fun seasonNumber(title: String): Int = explicitSeasonNumber(title) ?: 1

    /** Removes a "Temporada N"/"Nth Season"/trailing number season marker from a title. */
    fun stripSeasonMarker(
        title: String,
        season: Int? = null,
    ): String {
        var result = title.trim()
        val patterns =
            if (season != null) {
                val n = Regex.escape(season.toString())
                listOf(
                    Regex("(?i)\\s*[-–—|:]?\\s*(?:temporada|season)\\s*0*$n\\b"),
                    Regex("(?i)\\s*[-–—|:]?\\s*0*$n(?:nd|rd|th|st)\\s*season\\b"),
                    Regex("(?i)\\s+0*$n\\s*$"),
                )
            } else {
                listOf(
                    Regex("(?i)\\s*[-–—|:]?\\s*(?:temporada|season)\\s*\\d+\\b"),
                    Regex("(?i)\\s*[-–—|:]?\\s*\\d+(?:nd|rd|th|st)\\s*season\\b"),
                )
            }
        for (pattern in patterns) {
            result = pattern.replace(result, " ").trim()
        }
        return result.replace(spaces, " ").trim()
    }

    /**
     * Episode rows have limited width: when a plugin prefixes the anime name
     * (e.g. "Jujutsu Kaisen 3 Episódio 20") keep only the episode part from the
     * marker onwards so the episode number is never truncated ("Episódio 20").
     */
    fun episodeDisplayTitle(title: String): String {
        val clean = title.trim().replace(spaces, " ")
        if (clean.isEmpty()) return clean
        val last = episodeMarker.findAll(clean).lastOrNull() ?: return clean
        if (last.range.first == 0) return clean
        return clean.substring(last.range.first).trim()
    }
}

/** Ranking used to order multi-source search results (best match first). */
object SearchRanking {
    const val MATCH_THRESHOLD = 60

    fun rank(
        query: String,
        title: String,
    ): Int {
        val q = TextUtils.normalizeQuery(query)
        val t = TextUtils.normalizeQuery(title)
        if (q.isEmpty() || t.isEmpty()) return 0
        return when {
            t == q -> 100
            t.startsWith(q) -> 80
            t.contains(q) -> 60
            q.split(" ").all { t.contains(it) } -> 40
            else -> 10
        }
    }
}
