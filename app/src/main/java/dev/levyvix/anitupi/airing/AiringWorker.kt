package dev.levyvix.anitupi.airing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.levyvix.anitupi.AniTupiApp
import dev.levyvix.anitupi.AppContainer
import dev.levyvix.anitupi.MainActivity
import dev.levyvix.anitupi.R
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AnimeSource
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.SearchHit
import dev.levyvix.anitupi.domain.AiringRules
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.DetailRules
import dev.levyvix.anitupi.domain.NotificationRules
import dev.levyvix.anitupi.download.DownloadActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Background airing monitor, ported from ani-tupi's airing download scheduler:
 * for each AniList "Assistindo" anime that is still releasing or finished within
 * the grace period, finds aired episodes above the watched/downloaded progress
 * and queues them.
 */
class AiringWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            workerMutex.withLock {
                runMonitor()
            }
        }

    private suspend fun runMonitor(): Result {
        val container = (applicationContext as AniTupiApp).container
        val token = container.auth.token ?: return Result.success()
        val userId =
            container.auth.state.value
                ?.userId
                ?: container.anilist.viewer(token)?.id
                ?: return Result.success()
        return try {
            val entries =
                AiringRules.monitorEntries(
                    container.anilist.userLists(token, userId),
                )
            var queued = 0
            var queuedAnimeId: Int? = null
            for (entry in entries) {
                val media = entry.media ?: continue
                val aired = AiringRules.airedEpisodes(media)
                val watched = entry.progress ?: 0
                if (aired <= watched) continue
                val existing = container.airing.find(media.id)
                if (existing != null && !existing.enabled) continue
                val context = DetailRules.buildSourceContext(media, media.displayTitle)
                val added = processEntry(container, media, existing, context, watched, aired)
                if (added > 0) {
                    queued += added
                    queuedAnimeId = media.id
                }
            }
            if (queued > 0 && container.settings.state.value.airingNotifications) {
                notifyQueued(applicationContext, queued, queuedAnimeId)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun processEntry(
        container: AppContainer,
        media: AlMedia,
        existing: AiringBinding?,
        context: DetailRules.SourceMatchContext,
        watched: Int,
        aired: Int,
    ): Int {
        val binding = existing ?: autoBind(container, media, context, watched, aired) ?: return 0
        val floor = maxOf(binding.lastDownloadedEpisode, watched)
        if (aired <= floor) return 0
        val wantedSeason = context.desiredSeason
        val wantedAudio = AudioTrack.normalizedOrLegendado(binding.audio)
        val missing = ((floor + 1)..aired).toMutableSet()
        val enqueued = sortedSetOf<Int>()

        val primaryEpisodes =
            fetchEpisodes(
                container = container,
                media = media,
                source = binding.source,
                animeUrl = binding.animeUrl,
                params = binding.params,
                audio = binding.audio,
                season = wantedSeason,
            )
        enqueuePending(
            container = container,
            media = media,
            binding = binding,
            episodes = primaryEpisodes,
            season = wantedSeason,
            audio = wantedAudio,
            floor = floor,
            aired = aired,
            missing = missing,
            enqueued = enqueued,
        )

        if (missing.isNotEmpty()) {
            val candidates =
                sourceCandidates(
                    container = container,
                    media = media,
                    context = context,
                    exclude = binding.source to binding.animeUrl,
                )
            for ((hit, source) in candidates) {
                if (missing.isEmpty()) break
                val episodes =
                    fetchEpisodes(
                        container = container,
                        media = media,
                        source = source.source,
                        animeUrl = source.url,
                        params = source.params,
                        audio = source.audio,
                        season = wantedSeason,
                    )
                val fallbackBinding =
                    binding.copy(
                        title = hit.title,
                        source = source.source,
                        animeUrl = source.url,
                        params = source.params,
                        audio = source.audio,
                    )
                enqueuePending(
                    container = container,
                    media = media,
                    binding = fallbackBinding,
                    episodes = episodes,
                    season = wantedSeason,
                    audio = wantedAudio,
                    floor = floor,
                    aired = aired,
                    missing = missing,
                    enqueued = enqueued,
                )
            }
        }

        if (enqueued.isNotEmpty()) {
            var newest = binding.lastDownloadedEpisode
            var next = maxOf(floor, newest) + 1
            while (next in enqueued) {
                newest = next
                next++
            }
            if (newest != binding.lastDownloadedEpisode) {
                container.airing.upsert(binding.copy(lastDownloadedEpisode = newest))
            }
            NotificationRules
                .newEpisode(
                    anilistId = media.id,
                    animeTitle = media.displayTitle,
                    cover = media.cover,
                    episodes = enqueued.toList(),
                    createdAt = System.currentTimeMillis(),
                )?.let(container.notifications::add)
        }
        return enqueued.size
    }

    private suspend fun enqueuePending(
        container: AppContainer,
        media: AlMedia,
        binding: AiringBinding,
        episodes: List<Episode>,
        season: Int,
        audio: String,
        floor: Int,
        aired: Int,
        missing: MutableSet<Int>,
        enqueued: MutableSet<Int>,
    ) {
        val candidates =
            AiringRules.pendingEpisodes(
                episodes = episodes,
                season = season,
                audio = audio,
                floor = floor,
                aired = aired,
            )
        val pending = candidates.filter { it.number in missing }
        for (episode in pending) {
            val result =
                DownloadActions.enqueueEpisode(
                    context = applicationContext,
                    container = container,
                    animeTitle = media.displayTitle,
                    animeUrl = binding.animeUrl,
                    source = binding.source,
                    episodeUrl = episode.url,
                    episodeNumber = episode.number,
                    episodeTitle = episode.title,
                    anilistId = media.id,
                    cover = media.cover,
                    totalEpisodes = media.totalEpisodes,
                    audio = episode.audio ?: audio,
                    season = episode.season,
                    sourceParams = binding.params,
                )
            if (result.isSuccess) {
                enqueued.add(episode.number)
                missing.remove(episode.number)
            } else {
                break
            }
        }
    }

    private suspend fun autoBind(
        container: AppContainer,
        media: AlMedia,
        context: DetailRules.SourceMatchContext,
        watched: Int,
        aired: Int,
    ): AiringBinding? {
        val wantedSeason = context.desiredSeason
        val candidates = sourceCandidates(container, media, context, exclude = null)
        for ((hit, source) in candidates) {
            val audio = AudioTrack.normalizedOrLegendado(source.audio)
            val episodes =
                fetchEpisodes(
                    container = container,
                    media = media,
                    source = source.source,
                    animeUrl = source.url,
                    params = source.params,
                    audio = source.audio,
                    season = wantedSeason,
                )
            val pending =
                AiringRules.pendingEpisodes(
                    episodes = episodes,
                    season = wantedSeason,
                    audio = audio,
                    floor = watched,
                    aired = aired,
                )
            if (pending.isEmpty()) continue
            val binding =
                AiringBinding(
                    anilistId = media.id,
                    title = hit.title,
                    cover = media.cover,
                    source = source.source,
                    animeUrl = source.url,
                    params = source.params,
                    audio = source.audio,
                    lastDownloadedEpisode = 0,
                    enabled = true,
                )
            container.airing.upsert(binding)
            return binding
        }
        return null
    }

    private suspend fun sourceCandidates(
        container: AppContainer,
        media: AlMedia,
        context: DetailRules.SourceMatchContext,
        exclude: Pair<String, String>?,
    ): List<Pair<SearchHit, AnimeSource>> {
        val titles = media.searchTitles.ifEmpty { listOf(media.displayTitle) }
        val seen = mutableSetOf<Pair<String, String>>()
        if (exclude != null) seen.add(exclude)
        for (title in titles) {
            val hits =
                try {
                    container.anime.search(title)
                } catch (_: Exception) {
                    emptyList()
                }
            val found = mutableListOf<Triple<Int, SearchHit, AnimeSource>>()
            for (hit in hits) {
                for (source in hit.sources) {
                    val tier = DetailRules.sourceMatchTier(hit.title, source.params, context) ?: continue
                    if (seen.add(source.source to source.url)) {
                        found.add(Triple(tier, hit, source))
                    }
                }
            }
            if (found.isNotEmpty()) {
                return found.sortedByDescending { it.first }.map { it.second to it.third }
            }
        }
        return emptyList()
    }

    private suspend fun fetchEpisodes(
        container: AppContainer,
        media: AlMedia,
        source: String,
        animeUrl: String,
        params: Map<String, String>,
        audio: String?,
        season: Int,
    ): List<Episode> =
        try {
            container.anime.episodes(
                source = source,
                animeTitle = media.searchTitle.ifBlank { media.displayTitle },
                animeUrl = animeUrl,
                params = params,
                fallbackSeason = season,
                audio = audio,
            )
        } catch (_: Exception) {
            emptyList()
        }

    private fun notifyQueued(
        context: Context,
        count: Int,
        animeId: Int?,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.airing_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val contentIntent =
            animeId?.let { id ->
                val intent =
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(MainActivity.EXTRA_ANIME_ID, id)
                    }
                PendingIntent.getActivity(
                    context,
                    id,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_torii)
                .setContentTitle(context.getString(R.string.airing_notification_title))
                .setContentText(
                    context.resources.getQuantityString(R.plurals.airing_notification_text, count, count),
                ).setContentIntent(contentIntent)
                .setAutoCancel(true)
                .build()
        manager.notify(AIRING_NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "airing"
        const val AIRING_NOTIFICATION_ID = 4202
        const val PERIODIC_WORK = "airing-downloads-periodic"
        const val ONE_TIME_WORK = "airing-downloads-now"
        private val workerMutex = Mutex()
    }
}

object AiringScheduler {
    fun schedule(
        context: Context,
        minutes: Int,
    ) {
        val interval = minutes.coerceAtLeast(15).toLong()
        val request =
            PeriodicWorkRequestBuilder<AiringWorker>(interval, TimeUnit.MINUTES)
                .setInitialDelay(interval, TimeUnit.MINUTES)
                .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            AiringWorker.PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(AiringWorker.PERIODIC_WORK)
    }

    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            AiringWorker.ONE_TIME_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<AiringWorker>().build(),
        )
    }
}
