package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.model.AppNotification
import dev.levyvix.anitupi.data.model.NotificationKind

/** Pure rules for the in-app notifications feed: builders, dedupe, unread state and labels. */
object NotificationRules {
    const val MAX_ITEMS = 60

    fun newEpisode(
        anilistId: Int,
        animeTitle: String,
        cover: String?,
        episodes: List<Int>,
        createdAt: Long,
    ): AppNotification? {
        val numbers = episodes.filter { it > 0 }.distinct().sorted()
        if (numbers.isEmpty()) return null
        val newest = numbers.last()
        val label = episodesLabel(numbers)
        return AppNotification(
            id = "new-episode-$anilistId-$newest",
            kind = NotificationKind.NEW_EPISODE,
            title = animeTitle,
            body = if (numbers.size == 1) "$label disponível" else "$label disponíveis",
            cover = cover,
            anilistId = anilistId,
            episodeNumber = newest,
            createdAt = createdAt,
        )
    }

    fun animeAdded(
        anilistId: Int,
        animeTitle: String,
        cover: String?,
        createdAt: Long,
    ): AppNotification =
        AppNotification(
            id = "anime-added-$anilistId",
            kind = NotificationKind.ANIME_ADDED,
            title = animeTitle,
            body = "Adicionado à sua lista do AniList",
            cover = cover,
            anilistId = anilistId,
            createdAt = createdAt,
        )

    fun downloadCompleted(
        animeTitle: String,
        episodes: List<Int>,
        anilistId: Int?,
        cover: String?,
        audio: String?,
        createdAt: Long,
    ): AppNotification {
        val numbers = episodes.filter { it > 0 }.distinct().sorted()
        val key = anilistId?.toString() ?: animeTitle.trim().lowercase()
        val normalizedAudio = AudioTrack.normalize(audio)
        val audioLabel = normalizedAudio?.let { " · ${AudioTrack.label(it)}" }.orEmpty()
        val label = episodesLabel(numbers)
        return AppNotification(
            id = "download-$key-${normalizedAudio ?: "default"}",
            kind = NotificationKind.DOWNLOAD_COMPLETED,
            title = animeTitle,
            body = if (numbers.size == 1) "$label baixado$audioLabel" else "$label baixados$audioLabel",
            cover = cover,
            anilistId = anilistId,
            episodeNumber = numbers.lastOrNull(),
            episodeNumbers = numbers,
            createdAt = createdAt,
        )
    }

    /**
     * Records a finished download, merging consecutive episodes of the same anime/audio
     * into one notification (e.g. "EPs 1–4 baixados").
     */
    fun addDownload(
        existing: List<AppNotification>,
        animeTitle: String,
        episodeNumber: Int,
        anilistId: Int?,
        cover: String?,
        audio: String?,
        createdAt: Long,
    ): List<AppNotification> {
        if (episodeNumber <= 0) return existing
        val key = anilistId?.toString() ?: animeTitle.trim().lowercase()
        val id = "download-$key-${AudioTrack.normalize(audio) ?: "default"}"
        val previous = existing.firstOrNull { it.id == id }
        val prior =
            previous
                ?.episodeNumbers
                ?.ifEmpty { listOfNotNull(previous.episodeNumber) }
                .orEmpty()
        val episodes = (prior + episodeNumber).filter { it > 0 }.distinct().sorted()
        return add(
            existing,
            downloadCompleted(
                animeTitle = animeTitle,
                episodes = episodes,
                anilistId = anilistId,
                cover = cover,
                audio = audio,
                createdAt = createdAt,
            ),
        )
    }

    /** Inserts [notification] on top, replacing an older item with the same id and capping the feed. */
    fun add(
        existing: List<AppNotification>,
        notification: AppNotification,
    ): List<AppNotification> =
        (listOf(notification) + existing.filterNot { it.id == notification.id })
            .sortedByDescending { it.createdAt }
            .take(MAX_ITEMS)

    fun unreadCount(items: List<AppNotification>): Int = items.count { !it.read }

    fun markRead(
        items: List<AppNotification>,
        id: String,
    ): List<AppNotification> = items.map { if (it.id == id && !it.read) it.copy(read = true) else it }

    fun markAllRead(items: List<AppNotification>): List<AppNotification> =
        if (items.any { !it.read }) items.map { if (it.read) it else it.copy(read = true) } else items

    fun remove(
        items: List<AppNotification>,
        id: String,
    ): List<AppNotification> = items.filterNot { it.id == id }

    fun timeLabel(
        createdAt: Long,
        now: Long = System.currentTimeMillis(),
    ): String {
        val diff = (now - createdAt).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        val hours = diff / 3_600_000L
        val days = diff / 86_400_000L
        return when {
            minutes < 1 -> "agora"
            minutes < 60 -> "há $minutes min"
            hours < 24 -> "há $hours h"
            else -> "há $days d"
        }
    }

    private fun episodesLabel(numbers: List<Int>): String {
        if (numbers.size == 1) return "EP ${numbers.single()}"
        val ranges = mutableListOf<Pair<Int, Int>>()
        for (number in numbers) {
            val last = ranges.lastOrNull()
            if (last != null && number == last.second + 1) {
                ranges[ranges.lastIndex] = last.first to number
            } else {
                ranges.add(number to number)
            }
        }
        val text =
            ranges.joinToString(", ") { (start, end) ->
                if (start == end) "$start" else "$start–$end"
            }
        return "EPs $text"
    }
}
