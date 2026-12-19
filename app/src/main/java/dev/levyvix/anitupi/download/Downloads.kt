package dev.levyvix.anitupi.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import dev.levyvix.anitupi.R
import dev.levyvix.anitupi.data.net.Http
import java.io.File

@OptIn(UnstableApi::class)
object Downloads {
    const val CHANNEL_ID = "downloads"
    const val NOTIFICATION_ID = 4201
    private const val MAX_CACHE_BYTES = 8L * 1024 * 1024 * 1024

    @Volatile
    private var downloadManager: DownloadManager? = null

    @Volatile
    private var simpleCache: SimpleCache? = null

    @Volatile
    private var databaseProvider: StandaloneDatabaseProvider? = null

    /** Called on the main thread when a download finishes. */
    var onCompleted: ((DownloadRequest) -> Unit)? = null

    @Synchronized
    fun init(context: Context) {
        if (downloadManager != null) return
        val app = context.applicationContext
        val db = StandaloneDatabaseProvider(app)
        val cache =
            SimpleCache(
                File(app.filesDir, "media_cache"),
                LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                db,
            )
        val index =
            androidx.media3.exoplayer.offline
                .DefaultDownloadIndex(db)
        val manager =
            DownloadManager(
                app,
                index,
                HeaderDownloaderFactory(app),
            )
        manager.addListener(
            object : DownloadManager.Listener {
                override fun onDownloadChanged(
                    downloadManager: DownloadManager,
                    download: Download,
                    finalException: Exception?,
                ) {
                    if (download.state == Download.STATE_COMPLETED) {
                        onCompleted?.invoke(download.request)
                    }
                }
            },
        )
        databaseProvider = db
        simpleCache = cache
        downloadManager = manager
    }

    fun manager(context: Context): DownloadManager {
        if (downloadManager == null) init(context)
        return downloadManager!!
    }

    fun cache(context: Context): SimpleCache {
        if (simpleCache == null) init(context)
        return simpleCache!!
    }

    /** Cache-backed data source; both playback and downloads share the same cache keys (URL). */
    fun playbackDataSourceFactory(
        context: Context,
        headers: Map<String, String>,
    ): CacheDataSource.Factory {
        val http =
            DefaultHttpDataSource
                .Factory()
                .setUserAgent(Http.USER_AGENT)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(20_000)
                .setReadTimeoutMs(30_000)
        if (headers.isNotEmpty()) http.setDefaultRequestProperties(headers)
        return CacheDataSource
            .Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun remove(
        context: Context,
        id: String,
    ) {
        DownloadService.sendRemoveDownload(
            context,
            AniTupiDownloadService::class.java,
            id,
            false,
        )
    }

    fun createNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
        manager.createNotificationChannel(channel)
    }
}

@OptIn(UnstableApi::class)
class AniTupiDownloadService :
    DownloadService(
        Downloads.NOTIFICATION_ID,
        500L,
        Downloads.CHANNEL_ID,
        R.string.download_channel_name,
        R.drawable.ic_notification_torii,
    ) {
    override fun onCreate() {
        super.onCreate()
        Downloads.init(applicationContext)
    }

    override fun getDownloadManager(): DownloadManager = Downloads.manager(applicationContext)

    override fun getScheduler(): androidx.media3.exoplayer.scheduler.Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int,
    ): Notification {
        val active =
            downloads.firstOrNull { it.state == Download.STATE_DOWNLOADING }
                ?: downloads.firstOrNull()
        val builder =
            NotificationCompat
                .Builder(this, Downloads.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_torii)
                .setContentTitle(getString(R.string.download_notification_title))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
        if (active != null) {
            val percent =
                if (active.contentLength > 0) {
                    ((active.bytesDownloaded * 100) / active.contentLength).toInt().coerceIn(0, 100)
                } else {
                    0
                }
            builder.setContentText(getString(R.string.download_progress, percent))
            if (active.contentLength > 0) {
                builder.setProgress(100, percent, false)
            } else {
                builder.setProgress(0, 0, true)
            }
        }
        return builder.build()
    }
}
