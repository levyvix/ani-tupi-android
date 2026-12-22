package dev.levyvix.anitupi.domain

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import dev.levyvix.anitupi.data.model.DownloadedEpisode
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.download.DownloadMeta
import dev.levyvix.anitupi.playback.PlaybackRequest

data class DownloadRow(
    val id: String,
    val meta: DownloadMeta?,
    val state: Int,
    val bytesDownloaded: Long,
    val contentLength: Long,
    val uri: String,
)

data class DownloadGroup(
    val key: String,
    val title: String,
    val cover: String?,
    val anilistId: Int?,
    val rows: List<DownloadRow>,
)

/** Pure download rules shared by the queue UI, player, backup and tests. */
@OptIn(UnstableApi::class)
object DownloadRules {
    const val DEFAULT_MAX_PARALLEL = 3
    const val MIN_PARALLEL = 1
    const val MAX_PARALLEL = 8
    private const val UNKNOWN_GROUP_KEY = "\u0000outros"

    fun isActiveState(state: Int): Boolean =
        state == Download.STATE_DOWNLOADING ||
            state == Download.STATE_QUEUED ||
            state == Download.STATE_STOPPED ||
            state == Download.STATE_RESTARTING

    fun canRetry(state: Int): Boolean = state == Download.STATE_FAILED

    fun clampMaxParallel(value: Int): Int = value.coerceIn(MIN_PARALLEL, MAX_PARALLEL)

    fun downloadId(
        animeTitle: String,
        episodeNumber: Int,
        source: String,
        audio: String? = null,
    ): String {
        val base = "ep-$source-${animeTitle.hashCode()}-$episodeNumber"
        val suffix = AudioTrack.normalize(audio)?.let { "-$it" } ?: ""
        return base + suffix
    }

    fun matchesDownloadedAnime(
        meta: DownloadMeta,
        animeTitle: String,
        animeUrl: String,
        anilistId: Int?,
    ): Boolean {
        if (anilistId != null && meta.anilistId != null) return anilistId == meta.anilistId
        if (animeUrl.isNotBlank() && meta.animeUrl.isNotBlank()) return animeUrl == meta.animeUrl
        if (animeTitle.isNotBlank() && meta.animeTitle.isNotBlank()) {
            return TextUtils.normalizeQuery(meta.animeTitle) == TextUtils.normalizeQuery(animeTitle)
        }
        return false
    }

    /**
     * Effective audio of a downloaded episode. New downloads store it in metadata; legacy
     * downloads infer what they can from source/title/URL and default to legendado so a
     * dubbed playback never reuses a subtitled file.
     */
    fun effectiveAudio(
        meta: DownloadMeta,
        uri: String? = null,
    ): String =
        AudioTrack.normalize(meta.audio)
            ?: AudioTrack.detect(meta.animeUrl)
            ?: AudioTrack.detect(meta.animeTitle)
            ?: AudioTrack.detect(meta.episodeTitle)
            ?: AudioTrack.detect(uri)
            ?: AudioTrack.LEGENDADO

    fun matchesAudio(
        meta: DownloadMeta,
        requestedAudio: String?,
        uri: String? = null,
    ): Boolean {
        val wanted = AudioTrack.normalize(requestedAudio) ?: return true
        return effectiveAudio(meta, uri) == wanted
    }

    fun sameEpisodeAudio(
        a: DownloadedEpisode,
        b: DownloadedEpisode,
    ): Boolean =
        a.animeTitle == b.animeTitle &&
            a.episodeNumber == b.episodeNumber &&
            AudioTrack.normalize(a.audio) == AudioTrack.normalize(b.audio)

    fun sortDownloadedEpisodes(entries: List<DownloadedEpisode>): List<DownloadedEpisode> =
        entries.sortedWith(
            compareBy({ it.animeTitle }, { it.episodeNumber }, { AudioTrack.normalize(it.audio).orEmpty() }),
        )

    /** Completed downloads whose episode was already watched (at least 70%) in local history. */
    fun watchedCompletedIds(
        rows: List<DownloadRow>,
        history: List<HistoryEntry>,
    ): List<String> =
        rows
            .filter { row ->
                val meta = row.meta ?: return@filter false
                row.state == Download.STATE_COMPLETED &&
                    history.any { entry ->
                        matchesDownloadedAnime(meta, entry.animeTitle, entry.animeUrl, entry.anilistId) &&
                            PlaybackProgress.isEpisodeWatched(entry, meta.episodeNumber)
                    }
            }.map { it.id }

    /**
     * Builds the offline playback queue from the completed downloads of the same anime and
     * audio plus online slots up to the known episode count, so the player can offer
     * previous/next even when the next episode still needs to be extracted online.
     */
    fun offlinePlaybackRequest(
        rows: List<DownloadRow>,
        clicked: DownloadRow,
    ): PlaybackRequest? {
        val meta = clicked.meta ?: return null
        val clickedAudio = effectiveAudio(meta, clicked.uri)
        val candidates =
            (listOf(clicked) + rows)
                .distinctBy { it.id }
                .filter { it.state == Download.STATE_COMPLETED }
                .mapNotNull { row -> row.meta?.let { row to it } }
                .filter { (row, candidateMeta) ->
                    matchesDownloadedAnime(
                        candidateMeta,
                        animeTitle = meta.animeTitle,
                        animeUrl = meta.animeUrl,
                        anilistId = meta.anilistId,
                    ) &&
                        effectiveAudio(candidateMeta, row.uri) == clickedAudio
                }
        val selected =
            candidates
                .groupBy { it.second.episodeNumber }
                .toSortedMap()
                .values
                .map { sameEpisode ->
                    sameEpisode.firstOrNull { it.first.id == clicked.id }
                        ?: sameEpisode.firstOrNull { it.second.source == meta.source }
                        ?: sameEpisode.first()
                }
        val downloadedByNumber = selected.associateBy { it.second.episodeNumber }
        val maxDownloaded =
            downloadedByNumber.keys.maxOrNull()
                ?: meta.episodeNumber.coerceAtLeast(1)
        val declaredTotal = meta.totalEpisodes.coerceAtLeast(0)
        val lastNumber =
            if (declaredTotal > 0) {
                maxOf(declaredTotal, maxDownloaded)
            } else {
                maxDownloaded + 1
            }
        val episodes =
            (1..lastNumber).map { number ->
                val downloaded = downloadedByNumber[number]
                if (downloaded != null) {
                    val (row, rowMeta) = downloaded
                    Episode(
                        number = rowMeta.episodeNumber,
                        title = rowMeta.episodeTitle.ifBlank { "Episódio ${rowMeta.episodeNumber}" },
                        url = row.uri,
                        source = rowMeta.source,
                        season = rowMeta.season.coerceAtLeast(1),
                        audio = clickedAudio,
                    )
                } else {
                    Episode(
                        number = number,
                        title = "Episódio $number",
                        url = "",
                        source = meta.source,
                        season = meta.season.coerceAtLeast(1),
                        audio = clickedAudio,
                    )
                }
            }
        val startIndex =
            episodes
                .indexOfFirst { it.number == meta.episodeNumber }
                .takeIf { it >= 0 }
                ?: 0
        return PlaybackRequest(
            animeTitle = meta.animeTitle,
            animeUrl = meta.animeUrl,
            source = meta.source,
            episodes = episodes,
            startIndex = startIndex,
            anilistId = meta.anilistId,
            cover = meta.cover,
            totalEpisodes = meta.totalEpisodes,
            offline = true,
            sourceParams = meta.sourceParams,
            offlineEpisodeNumbers = downloadedByNumber.keys,
        )
    }

    /** Groups rows by anime title, sorts groups alphabetically and episodes by number. */
    fun groupRows(rows: List<DownloadRow>): List<DownloadGroup> =
        rows
            .groupBy { row ->
                row.meta
                    ?.animeTitle
                    ?.let(TextUtils::normalizeTitleForDedup)
                    ?.takeIf { it.isNotBlank() }
                    ?: UNKNOWN_GROUP_KEY
            }.map { (key, grouped) ->
                val sorted =
                    grouped.sortedWith(
                        compareBy<DownloadRow>(
                            { it.meta?.episodeNumber ?: Int.MAX_VALUE },
                            { it.meta?.source.orEmpty() },
                            { it.id },
                        ),
                    )
                DownloadGroup(
                    key = key,
                    title = sorted.firstNotNullOfOrNull { it.meta?.animeTitle } ?: "Outros",
                    cover = sorted.firstNotNullOfOrNull { it.meta?.cover },
                    anilistId = sorted.firstNotNullOfOrNull { it.meta?.anilistId },
                    rows = sorted,
                )
            }.sortedWith(compareBy({ it.key == UNKNOWN_GROUP_KEY }, { it.key }))
}
