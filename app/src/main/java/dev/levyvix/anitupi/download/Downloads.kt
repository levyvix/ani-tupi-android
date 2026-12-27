package dev.levyvix.anitupi.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import dev.levyvix.anitupi.R
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.domain.DownloadNetworkPolicy
import dev.levyvix.anitupi.domain.DownloadRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections

@OptIn(UnstableApi::class)
object Downloads {
    const val CHANNEL_ID = "downloads"
    const val NOTIFICATION_ID = 4201

    // Media3 download states are experimental; expose stable constants for Compose/UI code.
    const val STATE_DOWNLOADING = Download.STATE_DOWNLOADING
    const val STATE_QUEUED = Download.STATE_QUEUED
    const val STATE_STOPPED = Download.STATE_STOPPED
    const val STATE_FAILED = Download.STATE_FAILED
    const val STATE_RESTARTING = Download.STATE_RESTARTING
    const val STATE_COMPLETED = Download.STATE_COMPLETED

    private const val MAX_CACHE_BYTES = 8L * 1024 * 1024 * 1024

    @Volatile
    private var downloadManager: DownloadManager? = null

    @Volatile
    private var simpleCache: SimpleCache? = null

    @Volatile
    private var databaseProvider: StandaloneDatabaseProvider? = null

    @Volatile
    private var wifiOnly = false

    @Volatile
    private var maxParallel = DownloadRules.DEFAULT_MAX_PARALLEL

    @Volatile
    private var autoBackup = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val restoredIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    /** Called on the main thread when a download finishes. */
    var onCompleted: ((DownloadRequest) -> Unit)? = null

    /** Called when a completed download is removed from the device. */
    var onRemoved: ((DownloadRequest) -> Unit)? = null

    /** Called after a download was restored from the public backup after a reinstall. */
    var onRestored: ((DownloadRequest) -> Unit)? = null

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
                        if (autoBackup) {
                            val keys = DownloadKeyStore.keys(app, download.request.id)
                            scope.launch {
                                DownloadBackup.backup(app, cache, download, keys)
                            }
                        }
                    }
                }

                override fun onDownloadRemoved(
                    downloadManager: DownloadManager,
                    download: Download,
                ) {
                    val id = download.request.id
                    restoredIds.remove(id)
                    scope.launch {
                        val keys = DownloadKeyStore.keys(app, id)
                        keys.forEach { key -> cache.removeResource(key) }
                        DownloadBackup.delete(app, id)
                        DownloadKeyStore.delete(app, id)
                        onRemoved?.invoke(download.request)
                    }
                }
            },
        )
        databaseProvider = db
        simpleCache = cache
        downloadManager = manager
        manager.setRequirements(requirementFor(wifiOnly))
        manager.setMaxParallelDownloads(DownloadRules.clampMaxParallel(maxParallel))
        scope.launch {
            val existing = mutableListOf<Download>()
            runCatching {
                index.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) existing.add(cursor.download)
                }
            }
            if (existing.isEmpty()) {
                DownloadBackup.restore(app, cache, db) { request ->
                    restoredIds.add(request.id)
                    onRestored?.invoke(request)
                }
            } else if (autoBackup) {
                DownloadBackup.backupExistingIfMissing(app, cache, existing)
            }
        }
    }

    fun manager(context: Context): DownloadManager {
        if (downloadManager == null) init(context)
        return downloadManager!!
    }

    fun cache(context: Context): SimpleCache {
        if (simpleCache == null) init(context)
        return simpleCache!!
    }

    /**
     * Stores download preferences without initializing Media3's cache/database on the
     * caller thread (usually the main thread during app start). When the manager is
     * already initialized, the preferences are applied immediately.
     */
    @Synchronized
    fun configure(
        context: Context,
        wifiOnly: Boolean,
        maxParallel: Int,
        autoBackup: Boolean = false,
    ) {
        this.wifiOnly = wifiOnly
        this.maxParallel = DownloadRules.clampMaxParallel(maxParallel)
        this.autoBackup = autoBackup
        val manager = downloadManager ?: return
        manager.setRequirements(requirementFor(wifiOnly))
        manager.setMaxParallelDownloads(this.maxParallel)
    }

    private fun requirementFor(wifiOnly: Boolean): Requirements =
        if (DownloadNetworkPolicy.usesUnmetered(wifiOnly)) {
            Requirements(Requirements.NETWORK_UNMETERED)
        } else {
            Requirements(Requirements.NETWORK)
        }

    /** Applies the network requirement without creating the download manager on first use. */
    @Synchronized
    fun setWifiOnly(
        context: Context,
        enabled: Boolean,
    ) {
        this.wifiOnly = enabled
        downloadManager?.setRequirements(requirementFor(enabled))
    }

    /** Applies the parallel download limit without creating the download manager on first use. */
    @Synchronized
    fun setMaxParallel(
        context: Context,
        value: Int,
    ) {
        val coerced = DownloadRules.clampMaxParallel(value)
        this.maxParallel = coerced
        downloadManager?.setMaxParallelDownloads(coerced)
    }

    /** Enables or disables automatic backup export of completed downloads. */
    @Synchronized
    fun setAutoBackup(enabled: Boolean) {
        this.autoBackup = enabled
    }

    /** Exports backups for completed downloads that do not have one yet. */
    suspend fun backupCompleted(context: Context): Int {
        val app = context.applicationContext
        init(app)
        val cache = simpleCache ?: return 0
        val downloads = mutableListOf<Download>()
        runCatching {
            manager(app).downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) downloads.add(cursor.download)
            }
        }
        return DownloadBackup.backupMissing(app, cache, downloads)
    }

    /**
     * Seeds the download cache with a filtered HLS master playlist under the original URL.
     * The Media3 downloader and the player then both read this cached manifest, so only the
     * selected variant and its audio playlists are downloaded and played offline.
     */
    fun writeHlsManifestCache(
        context: Context,
        downloadId: String,
        url: String,
        content: String,
    ): Boolean {
        val app = context.applicationContext
        return runCatching {
            val cache = cache(app)
            cache.removeResource(url)
            val bytes = content.toByteArray(Charsets.UTF_8)
            val upstreamFactory = DataSource.Factory { ByteArrayDataSource(bytes) }
            val dataSource =
                CacheDataSource
                    .Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(upstreamFactory)
                    .setCacheWriteDataSinkFactory(CacheDataSink.Factory().setCache(cache))
                    .createDataSourceForDownloading()
            val spec = DataSpec.Builder().setUri(Uri.parse(url)).build()
            try {
                dataSource.open(spec)
                val buffer = ByteArray(16 * 1024)
                while (dataSource.read(buffer, 0, buffer.size) > 0) {
                    // Read through CacheDataSource to persist the filtered manifest in the cache.
                }
            } finally {
                dataSource.close()
            }
            DownloadKeyStore.record(app, downloadId, url)
            true
        }.getOrElse {
            runCatching { cache(app).removeResource(url) }
            false
        }
    }

    /** Finds a completed download matching the anime/episode/audio so playback can use the cached media. */
    fun findCompletedEpisode(
        context: Context,
        source: String,
        animeTitle: String,
        animeUrl: String,
        anilistId: Int?,
        episodeNumber: Int,
        audio: String? = null,
    ): OfflineMedia? {
        val matches = mutableListOf<Pair<Download, DownloadMeta>>()
        runCatching {
            manager(context).downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) {
                    val download = cursor.download
                    if (download.state != Download.STATE_COMPLETED) continue
                    val meta =
                        runCatching {
                            Http.json.decodeFromString(
                                DownloadMeta.serializer(),
                                String(download.request.data),
                            )
                        }.getOrNull() ?: continue
                    if (meta.episodeNumber != episodeNumber) continue
                    if (!DownloadRules.matchesDownloadedAnime(meta, animeTitle, animeUrl, anilistId)) continue
                    if (!DownloadRules.matchesAudio(meta, audio, download.request.uri.toString())) continue
                    matches.add(download to meta)
                }
            }
        }
        val (download, meta) =
            matches.firstOrNull { it.second.source == source }
                ?: matches.firstOrNull()
                ?: return null
        return OfflineMedia(
            url = download.request.uri.toString(),
            headers = meta.headers,
            mimeType = download.request.mimeType,
        )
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

    /**
     * Re-enqueues a failed download with the same id and request, preserving metadata and cache keys.
     * Returns false when the download does not exist or is not failed.
     */
    fun retry(
        context: Context,
        id: String,
    ): Boolean {
        val app = context.applicationContext
        val manager = manager(app)
        val download =
            runCatching {
                manager.downloadIndex.getDownload(id)
            }.getOrNull() ?: return false
        if (!DownloadRules.canRetry(download.state)) return false
        return runCatching {
            DownloadService.sendAddDownload(
                app,
                AniTupiDownloadService::class.java,
                download.request,
                true,
            )
        }.isSuccess
    }

    fun remove(
        context: Context,
        id: String,
    ) {
        if (restoredIds.contains(id)) {
            val app = context.applicationContext
            scope.launch {
                val cache = simpleCache
                val db = databaseProvider
                val request =
                    runCatching {
                        db?.let {
                            androidx.media3.exoplayer.offline
                                .DefaultDownloadIndex(it)
                                .getDownload(id)
                                ?.request
                        }
                    }.getOrNull()
                val keys = DownloadKeyStore.keys(app, id)
                keys.forEach { key -> cache?.removeResource(key) }
                runCatching {
                    db?.let {
                        androidx.media3.exoplayer.offline
                            .DefaultDownloadIndex(it)
                            .removeDownload(id)
                    }
                }
                DownloadBackup.delete(app, id)
                DownloadKeyStore.delete(app, id)
                restoredIds.remove(id)
                request?.let { onRemoved?.invoke(it) }
            }
            return
        }
        val app = context.applicationContext
        scope.launch {
            DownloadBackup.delete(app, id)
            DownloadKeyStore.delete(app, id)
        }
        DownloadService.sendRemoveDownload(
            context,
            AniTupiDownloadService::class.java,
            id,
            false,
        )
    }

    suspend fun restoreFromBackupTree(
        context: Context,
        treeUri: Uri,
    ): Int {
        init(context.applicationContext)
        val cache = simpleCache ?: return 0
        val db = databaseProvider ?: return 0
        return DownloadBackup.restoreFromTree(
            context = context.applicationContext,
            treeUri = treeUri,
            cache = cache,
            databaseProvider = db,
        ) { request ->
            restoredIds.add(request.id)
            onRestored?.invoke(request)
        }
    }

    fun createNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.download_channel_description)
            }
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
        R.string.download_channel_description,
    ) {
    override fun onCreate() {
        super.onCreate()
        Downloads.init(applicationContext)
    }

    /**
     * Android 15+ limits dataSync foreground services to six hours. Stop gracefully instead
     * of letting the system crash the service; Media3 keeps the download queue persisted.
     */
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            super.onTimeout(startId, fgsType)
        }
        stopSelf(startId)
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
