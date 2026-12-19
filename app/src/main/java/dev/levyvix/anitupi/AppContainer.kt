package dev.levyvix.anitupi

import android.content.Context
import dev.levyvix.anitupi.data.anilist.AniListClient
import dev.levyvix.anitupi.data.plugins.AnimeRepository
import dev.levyvix.anitupi.data.plugins.PluginRegistry
import dev.levyvix.anitupi.data.repo.AiringRepository
import dev.levyvix.anitupi.data.repo.AniListRepository
import dev.levyvix.anitupi.data.repo.AuthRepository
import dev.levyvix.anitupi.data.repo.DownloadsRepository
import dev.levyvix.anitupi.data.repo.HistoryRepository
import dev.levyvix.anitupi.data.repo.SettingsRepository
import dev.levyvix.anitupi.download.toDownloadedEpisode

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("ani_tupi", Context.MODE_PRIVATE)
    val settings = SettingsRepository(prefs)
    val history = HistoryRepository(prefs)
    val airing = AiringRepository(prefs)
    val auth = AuthRepository(prefs)
    val downloads = DownloadsRepository(prefs)
    val anilist = AniListClient()
    val anilistRepo = AniListRepository(anilist, auth)
    val plugins = PluginRegistry(settings)
    val anime = AnimeRepository(plugins)
    val playback = dev.levyvix.anitupi.playback.PlaybackSession()

    init {
        dev.levyvix.anitupi.download.Downloads.init(appContext)
        dev.levyvix.anitupi.download.Downloads.onCompleted = { request ->
            runCatching {
                val meta = dev.levyvix.anitupi.data.net.Http.json.decodeFromString(
                    dev.levyvix.anitupi.download.DownloadMeta.serializer(),
                    String(request.data),
                )
                downloads.add(meta.toDownloadedEpisode())
            }
        }
    }
}
