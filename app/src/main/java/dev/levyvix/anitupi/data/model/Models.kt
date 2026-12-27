package dev.levyvix.anitupi.data.model

import dev.levyvix.anitupi.domain.DetailRules
import dev.levyvix.anitupi.domain.DownloadQuality
import dev.levyvix.anitupi.domain.DownloadRules
import dev.levyvix.anitupi.domain.EpisodeRules
import dev.levyvix.anitupi.domain.IntroSkip
import dev.levyvix.anitupi.domain.SettingsRules
import kotlinx.serialization.Serializable

@Serializable
data class AnimeMetadata(
    val title: String,
    val url: String,
    val source: String,
    val params: Map<String, String> = emptyMap(),
    val audio: String? = null,
)

@Serializable
data class ScrapedEpisodes(
    val titles: List<String>,
    val urls: List<String>,
    val source: String,
    val season: Int = 1,
    val audio: String? = null,
) {
    fun isValid(): Boolean = EpisodeRules.isValid(this)
}

@Serializable
data class AnimeSource(
    val url: String,
    val source: String,
    val params: Map<String, String> = emptyMap(),
    val audio: String? = null,
)

@Serializable
data class SearchHit(
    val title: String,
    val normalizedTitle: String,
    val sources: List<AnimeSource>,
)

@Serializable
data class Episode(
    val number: Int,
    val title: String,
    val url: String,
    val source: String,
    val season: Int = 1,
    val audio: String? = null,
)

/** A related anime (next/previous season, sequel, spin-off…) linked from details and the player. */
data class RelatedAnime(
    val id: Int,
    val title: String,
    val relationType: String,
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
) {
    val isSeries: Boolean get() = DetailRules.isSeries(format)

    /** Only TV/ONA sequels and prequels are seasons; sequel movies stay under related. */
    val isSeason: Boolean get() = DetailRules.isSeason(format, relationType)

    val isReleased: Boolean get() = DetailRules.isReleased(status)

    /** Short label for the link; season relations read naturally as next/previous season. */
    val relationLabel: String get() = DetailRules.relationLabel(relationType, format)
}

@Serializable
data class PlayerSource(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
)

/** One anime's playback context remembered for "continuar assistindo". */
@Serializable
data class HistoryEntry(
    val animeTitle: String,
    val animeUrl: String,
    val source: String,
    val anilistId: Int? = null,
    val cover: String? = null,
    val episodeNumber: Int = 1,
    val episodeTitle: String = "",
    val episodeUrl: String = "",
    val totalEpisodes: Int = 0,
    val updatedAt: Long = 0,
    /** Last audio variant used ("legendado"/"dublado"), restored on resume. */
    val audio: String? = null,
    val watchedEpisodes: List<Int> = emptyList(),
    /** Saved playback position in milliseconds per "season-number" episode key. */
    val episodePositionsMs: Map<String, Long> = emptyMap(),
    /** Saved episode duration in milliseconds per "season-number" episode key. */
    val episodeDurationsMs: Map<String, Long> = emptyMap(),
) {
    val key: String get() = "$source|$animeUrl"
}

/** Pending AniList progress update kept until the server confirms it. */
@Serializable
data class PendingAniListProgress(
    val anilistId: Int,
    val episode: Int,
    val totalEpisodes: Int = 0,
)

@Serializable
data class AppSettings(
    val enabledPlugins: List<String>? = null,
    val theme: String = "dark",
    val maxParallelDownloads: Int = DownloadRules.DEFAULT_MAX_PARALLEL,
    val airingPollMinutes: Int = 30,
    val airingNotifications: Boolean = true,
    val airingAutoDownload: Boolean = false,
    val autoNext: Boolean = true,
    val defaultPlaybackSpeed: Float = SettingsRules.DEFAULT_PLAYBACK_SPEED,
    val introSkipSeconds: Int = IntroSkip.DEFAULT_SECONDS,
    val playerOrientation: String = SettingsRules.DEFAULT_ORIENTATION,
    val keepScreenOn: Boolean = true,
    val incognito: Boolean = false,
    val githubToken: String? = null,
    val lastUpdateCheck: Long = 0,
    val recentSearches: List<String> = emptyList(),
    val downloadWifiOnly: Boolean = false,
    val downloadAutoBackup: Boolean = false,
    val downloadQuality: String = DownloadQuality.DEFAULT,
)

@Serializable
data class AniListToken(
    val accessToken: String,
    val userId: Int? = null,
    val userName: String? = null,
    val avatar: String? = null,
)

@Serializable
data class DownloadedEpisode(
    val animeTitle: String,
    val episodeNumber: Int,
    val source: String,
    val anilistId: Int? = null,
    val cover: String? = null,
    val filePath: String,
    val createdAt: Long = 0,
    val audio: String? = null,
)

@Serializable
data class AiringBinding(
    val anilistId: Int,
    val title: String,
    val cover: String? = null,
    val source: String = "",
    val animeUrl: String = "",
    val params: Map<String, String> = emptyMap(),
    val audio: String? = null,
    val lastDownloadedEpisode: Int = 0,
    val enabled: Boolean = true,
)

@Serializable
enum class NotificationKind {
    NEW_EPISODE,
    ANIME_ADDED,
    DOWNLOAD_COMPLETED,
}

/** One event shown in the in-app notifications feed. */
@Serializable
data class AppNotification(
    val id: String,
    val kind: NotificationKind,
    val title: String,
    val body: String,
    val cover: String? = null,
    val anilistId: Int? = null,
    val episodeNumber: Int? = null,
    /** Episodes covered by a grouped download notification. */
    val episodeNumbers: List<Int> = emptyList(),
    val createdAt: Long = 0,
    val read: Boolean = false,
)
