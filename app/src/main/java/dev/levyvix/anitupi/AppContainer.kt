package dev.levyvix.anitupi

import android.content.Context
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

class AppContainer(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("ani_tupi", Context.MODE_PRIVATE)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsRepository(prefs)
    val history = HistoryRepository(prefs)
    val pendingProgress = PendingProgressRepository(prefs)
    val manga = MangaClient()
    val mangaHistory = MangaRepository(prefs)
    val airing = AiringRepository(prefs)
    val auth = AuthRepository(appContext, prefs)
    val downloads = DownloadsRepository(prefs)
    val anilist = AniListClient()
    val anilistRepo = AniListRepository(anilist, auth, pendingProgress, history)
    val plugins = PluginRegistry(settings)
    val anime = AnimeRepository(plugins)
    val playback = PlaybackSession()
    val updates = UpdateManager(appContext, settings)

    init {
        Downloads.init(appContext)
        Downloads.setWifiOnly(appContext, settings.state.value.downloadWifiOnly)
        Downloads.onCompleted = { request ->
            runCatching {
                val meta = Http.json.decodeFromString(DownloadMeta.serializer(), String(request.data))
                downloads.add(meta.toDownloadedEpisode())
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
