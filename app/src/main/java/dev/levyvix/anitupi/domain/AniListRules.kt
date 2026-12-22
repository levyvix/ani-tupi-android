package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.anilist.AlAiring
import dev.levyvix.anitupi.data.anilist.AlCover
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.anilist.AlTitle

/** Pure AniList rules shared by lists, screens and repositories. */
object AniListRules {
    fun statusLabel(raw: String): String = MediaStatus.entries.firstOrNull { it.raw == raw }?.label ?: raw

    /** Selecting Concluído fills progress with the total when known. */
    fun progressForStatus(
        status: AlStatus,
        currentProgress: Int,
        totalEpisodes: Int,
    ): Int = if (status == AlStatus.COMPLETED && totalEpisodes > 0) totalEpisodes else currentProgress

    fun defaultProgressForStatus(
        status: AlStatus?,
        totalEpisodes: Int,
    ): Int? = if (status == AlStatus.COMPLETED && totalEpisodes > 0) totalEpisodes else null

    /** Accepts a raw token, a full URL or an `access_token=` fragment. */
    fun parseToken(input: String): String {
        val trimmed = input.trim()
        return when {
            "#access_token=" in trimmed -> trimmed.substringAfter("#access_token=").substringBefore("&")
            "%23access_token=" in trimmed -> trimmed.substringAfter("%23access_token=").substringBefore("&")
            "access_token=" in trimmed -> trimmed.substringAfter("access_token=").substringBefore("&")
            else -> trimmed
        }.trim()
    }

    /** Groups and orders the user's AniList entries by list status. */
    fun groupLists(entries: List<AlListEntry>): Map<AlStatus, List<AlListEntry>> =
        AlStatus.entries.associateWith { status ->
            entries
                .filter { it.status == status.raw && it.media != null }
                .sortedByDescending { it.updatedAt ?: 0L }
        }

    /** Matches a media title against all known AniList title variants. */
    fun mediaMatchesTitle(
        media: AlMedia,
        title: String,
    ): Boolean {
        val normalized = TextUtils.normalizeSourceTitle(title)
        if (normalized.isBlank()) return false
        return media.searchTitles.any { TextUtils.normalizeSourceTitle(it) == normalized } ||
            TextUtils.normalizeSourceTitle(media.displayTitle) == normalized
    }

    fun defaultStatusForProgress(progress: Int?): AlStatus? = if ((progress ?: 0) > 0) AlStatus.CURRENT else null

    /** Title shown in the UI: English when available, then romaji/native fallbacks. */
    fun displayTitle(title: AlTitle?): String =
        title?.english?.takeIf { it.isNotBlank() }
            ?: title?.romaji?.takeIf { it.isNotBlank() }
            ?: title?.native?.takeIf { it.isNotBlank() }
            ?: title?.userPreferred?.takeIf { it.isNotBlank() }
            ?: ""

    /** Titles used for search and source matching; romaji comes first. */
    fun searchTitles(title: AlTitle?): List<String> =
        listOfNotNull(title?.romaji, title?.english, title?.native, title?.userPreferred)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    fun cover(coverImage: AlCover?): String? = coverImage?.best

    fun totalEpisodes(
        episodes: Int?,
        nextAiringEpisode: AlAiring?,
    ): Int = episodes ?: nextAiringEpisode?.episode?.minus(1) ?: 0
}
