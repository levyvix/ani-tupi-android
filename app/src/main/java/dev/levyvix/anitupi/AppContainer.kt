package dev.levyvix.anitupi

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import dev.levyvix.anitupi.airing.AiringScheduler
import dev.levyvix.anitupi.data.anilist.AniListClient
import dev.levyvix.anitupi.data.manga.MangaClient
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.data.plugins.AnimeRepository
import dev.levyvix.anitupi.data.plugins.PluginRegistry
import dev.levyvix.anitupi.data.repo.AiringRepository
import dev.levyvix.anitupi.data.repo.AniListRepository
import dev.levyvix.anitupi.data.repo.AuthRepository
import dev.levyvix.anitupi.data.repo.DownloadsRepository
import dev.levyvix.anitupi.data.repo.HistoryRepository
import dev.levyvix.anitupi.data.repo.MangaRepository
import dev.levyvix.anitupi.data.repo.NotificationRepository
import dev.levyvix.anitupi.data.repo.PendingProgressRepository
import dev.levyvix.anitupi.data.repo.SettingsRepository
import dev.levyvix.anitupi.data.update.UpdateManager
import dev.levyvix.anitupi.download.DownloadMeta
import dev.levyvix.anitupi.download.Downloads
import dev.levyvix.anitupi.download.toDownloadedEpisode
import dev.levyvix.anitupi.playback.PlaybackSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@OptIn(UnstableApi::class)
class AppContainer(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("ani_tupi", Context.MODE_PRIVATE)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsRepository(prefs)

    /** Only theme changes should recompose the root activity/NavHost. */
    val themeMode: StateFlow<String> =
        settings.state
            .map { it.theme }
            .distinctUntilChanged()
            .stateIn(appScope, SharingStarted.Eagerly, settings.state.value.theme)
    val history = HistoryRepository(prefs)
    val pendingProgress = PendingProgressRepository(prefs)
    val manga = MangaClient()
    val mangaHistory = MangaRepository(prefs)
    val airing = AiringRepository(prefs)
    val notifications = NotificationRepository(prefs)
    val auth = AuthRepository(appContext, prefs)
    val downloads = DownloadsRepository(prefs)
    val anilist = AniListClient()
    val anilistRepo = AniListRepository(anilist, auth, pendingProgress, history)
    val plugins = PluginRegistry(settings)
    val anime = AnimeRepository(plugins)
    val playback = PlaybackSession()
    val updates = UpdateManager(appContext, settings)

    init {
        Downloads.configure(
            appContext,
            wifiOnly = settings.state.value.downloadWifiOnly,
            maxParallel = settings.state.value.maxParallelDownloads,
            autoBackup = settings.state.value.downloadAutoBackup,
        )
        if (settings.state.value.airingAutoDownload) {
            AiringScheduler.schedule(appContext, settings.state.value.airingPollMinutes)
        }
        Downloads.onCompleted = { request ->
            runCatching {
                val meta = Http.json.decodeFromString(DownloadMeta.serializer(), String(request.data))
                downloads.add(meta.toDownloadedEpisode())
                notifications.addDownload(
                    animeTitle = meta.animeTitle,
                    episodeNumber = meta.episodeNumber,
                    anilistId = meta.anilistId,
                    cover = meta.cover,
                    audio = meta.audio,
                    createdAt = System.currentTimeMillis(),
                )
            }
        }
        Downloads.onRestored = { request ->
            runCatching {
                val meta = Http.json.decodeFromString(DownloadMeta.serializer(), String(request.data))
                downloads.add(meta.toDownloadedEpisode())
            }
        }
        Downloads.onRemoved = { request ->
            runCatching {
                val meta = Http.json.decodeFromString(DownloadMeta.serializer(), String(request.data))
                downloads.remove(meta.toDownloadedEpisode())
            }
        }
    }
}
