package dev.levyvix.anitupi.download

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.exoplayer.hls.offline.HlsDownloader
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.DownloaderFactory
import androidx.media3.exoplayer.offline.ProgressiveDownloader
import dev.levyvix.anitupi.AppContainer
import dev.levyvix.anitupi.data.model.DownloadedEpisode
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.DownloadRules
import dev.levyvix.anitupi.domain.HlsRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class DownloadMeta(
    val animeTitle: String,
    val animeUrl: String = "",
    val episodeNumber: Int,
    val episodeTitle: String = "",
    val source: String,
    val anilistId: Int? = null,
    val cover: String? = null,
    val totalEpisodes: Int = 0,
    val headers: Map<String, String> = emptyMap(),
    val audio: String? = null,
    val season: Int = 1,
    val sourceParams: Map<String, String> = emptyMap(),
)

/** Cached media for a completed download, ready to be played through the shared cache. */
data class OfflineMedia(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
)

@OptIn(UnstableApi::class)
class HeaderDownloaderFactory(
    private val context: Context,
) : DownloaderFactory {
    override fun createDownloader(request: DownloadRequest): Downloader {
        val meta =
            runCatching {
                Http.json.decodeFromString(DownloadMeta.serializer(), String(request.data))
            }.getOrNull()
        val http =
            DefaultHttpDataSource
                .Factory()
                .setUserAgent(Http.USER_AGENT)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(20_000)
                .setReadTimeoutMs(30_000)
        if (meta != null && meta.headers.isNotEmpty()) {
            http.setDefaultRequestProperties(meta.headers)
        }
        val cacheSource =
            CacheDataSource
                .Factory()
                .setCache(Downloads.cache(context))
                .setCacheKeyFactory(
                    object : CacheKeyFactory {
                        override fun buildCacheKey(dataSpec: DataSpec): String {
                            val key = CacheKeyFactory.DEFAULT.buildCacheKey(dataSpec)
                            DownloadKeyStore.record(context, request.id, key)
                            return key
                        }
                    },
                ).setUpstreamDataSourceFactory(http)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val uri = request.uri.toString()
        val isHls = request.mimeType == MimeTypes.APPLICATION_M3U8 || uri.contains(".m3u8")
        return if (isHls) {
            HlsDownloader(request.toMediaItem(), cacheSource)
        } else {
            ProgressiveDownloader(request.toMediaItem(), cacheSource)
        }
    }
}

@OptIn(UnstableApi::class)
object DownloadActions {
    /** Resolves the episode's player source and enqueues it in Media3's download service. */
    suspend fun enqueueEpisode(
        context: Context,
        container: AppContainer,
        animeTitle: String,
        animeUrl: String,
        source: String,
        episodeUrl: String,
        episodeNumber: Int,
        episodeTitle: String,
        anilistId: Int? = null,
        cover: String? = null,
        totalEpisodes: Int = 0,
        preferredPlayerUrl: String? = null,
        preferredHeaders: Map<String, String> = emptyMap(),
        audio: String? = null,
        season: Int = 1,
        sourceParams: Map<String, String> = emptyMap(),
    ): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val chosenUrl: String
                val chosenHeaders: Map<String, String>
                if (preferredPlayerUrl != null) {
                    chosenUrl = preferredPlayerUrl
                    chosenHeaders = preferredHeaders
                } else {
                    val sources = container.anime.playerSources(source, episodeUrl)
                    val first =
                        sources.firstOrNull()
                            ?: return@withContext Result.failure(IllegalStateException("Nenhuma fonte disponível"))
                    chosenUrl = first.url
                    chosenHeaders = first.headers
                }
                val meta =
                    DownloadMeta(
                        animeTitle = animeTitle,
                        animeUrl = animeUrl,
                        episodeNumber = episodeNumber,
                        episodeTitle = episodeTitle,
                        source = source,
                        anilistId = anilistId,
                        cover = cover,
                        totalEpisodes = totalEpisodes,
                        headers = chosenHeaders,
                        audio = AudioTrack.normalize(audio),
                        season = season.coerceAtLeast(1),
                        sourceParams = sourceParams,
                    )
                val id = DownloadRules.downloadId(animeTitle, episodeNumber, source, audio)
                val looksHls = chosenUrl.contains("m3u8", ignoreCase = true)
                val detectedMime =
                    if (looksHls) {
                        null
                    } else {
                        Http.detectMimeType(chosenUrl, chosenHeaders)
                    }
                val isHls = looksHls || Http.isHlsMime(detectedMime)
                if (isHls) {
                    val quality = container.settings.state.value.downloadQuality
                    val filtered =
                        runCatching {
                            HlsRules.filterMasterPlaylist(Http.getText(chosenUrl, chosenHeaders), quality)
                        }.getOrNull()
                    if (filtered != null) {
                        Downloads.writeHlsManifestCache(context, id, chosenUrl, filtered)
                    }
                }
                val builder =
                    DownloadRequest
                        .Builder(id, chosenUrl.toUri())
                        .setData(Http.json.encodeToString(DownloadMeta.serializer(), meta).toByteArray())
                when {
                    isHls -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                    detectedMime != null && "mp4" in detectedMime -> builder.setMimeType(MimeTypes.VIDEO_MP4)
                }
                androidx.media3.exoplayer.offline.DownloadService.sendAddDownload(
                    context,
                    AniTupiDownloadService::class.java,
                    builder.build(),
                    true,
                )
                Result.success(id)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}

fun DownloadMeta.toDownloadedEpisode(): DownloadedEpisode =
    DownloadedEpisode(
        animeTitle = animeTitle,
        episodeNumber = episodeNumber,
        source = source,
        anilistId = anilistId,
        cover = cover,
        filePath = "",
        createdAt = System.currentTimeMillis(),
        audio = AudioTrack.normalize(audio),
    )
