package dev.levyvix.anitupi.airing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.levyvix.anitupi.AniTupiApp
import dev.levyvix.anitupi.R
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AnimeMetadata
import dev.levyvix.anitupi.data.model.AudioTrack
import dev.levyvix.anitupi.data.model.SearchRanking
import dev.levyvix.anitupi.data.model.TextUtils
import dev.levyvix.anitupi.download.DownloadActions
import kotlinx.coroutines.Dispatchers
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
            val container = (applicationContext as AniTupiApp).container
            val token = container.auth.token ?: return@withContext Result.success()
            val userId =
                container.auth.state.value
                    ?.userId
                    ?: container.anilist.viewer(token)?.id
                    ?: return@withContext Result.success()
            try {
                val entries =
                    AiringGrace.monitorEntries(
                        container.anilist.userLists(token, userId),
                    )
                var queued = 0
                for (entry in entries) {
                    val media = entry.media ?: continue
                    val aired = airedEpisodes(media)
                    val watched = entry.progress ?: 0
                    if (aired <= watched) continue
                    val existing = container.airing.find(media.id)
                    if (existing != null && !existing.enabled) continue
                    val binding = existing ?: autoBind(container, media) ?: continue
                    val floor = maxOf(binding.lastDownloadedEpisode, watched)
                    if (aired <= floor) continue
                    val episodes =
                        try {
                            container.anime.episodes(
                                source = binding.source,
                                animeTitle = binding.title,
                                animeUrl = binding.animeUrl,
                                params = binding.params,
                                audio = binding.audio,
                            )
                        } catch (_: Exception) {
                            emptyList()
                        }
                    val wantedAudio = AudioTrack.normalize(binding.audio) ?: AudioTrack.LEGENDADO
                    val wantedSeason = TextUtils.seasonNumber(binding.title)
                    val pending =
                        episodes.filter { episode ->
                            episode.season == wantedSeason &&
                                episode.number in (floor + 1)..aired &&
                                (AudioTrack.normalize(episode.audio) ?: AudioTrack.LEGENDADO) == wantedAudio
                        }
                    if (pending.isEmpty()) continue
                    var newest = binding.lastDownloadedEpisode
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
                                audio = episode.audio ?: wantedAudio,
                                season = episode.season,
                                sourceParams = binding.params,
                            )
                        if (result.isSuccess) {
                            queued++
                            newest = maxOf(newest, episode.number)
                        } else {
                            break
                        }
                    }
                    if (newest != binding.lastDownloadedEpisode) {
                        container.airing.upsert(binding.copy(lastDownloadedEpisode = newest))
                    }
                }
                if (queued > 0 && container.settings.state.value.airingNotifications) {
                    notifyQueued(applicationContext, queued)
                }
                Result.success()
            } catch (_: Exception) {
                Result.retry()
            }
        }

    private suspend fun autoBind(
        container: dev.levyvix.anitupi.AppContainer,
        media: AlMedia,
    ): AiringBinding? {
        val titles =
            listOfNotNull(media.title?.romaji, media.title?.english, media.title?.native)
                .distinct()
        for (title in titles) {
            val hits =
                try {
                    container.anime.search(title)
                } catch (_: Exception) {
                    emptyList()
                }
            val ranked =
                hits
                    .sortedByDescending { SearchRanking.rank(title, it.title) }
                    .filter { SearchRanking.rank(title, it.title) >= 60 }
            for (hit in ranked) {
                for (source in hit.sources) {
                    val meta =
                        AnimeMetadata(
                            title = media.searchTitle.ifBlank { media.displayTitle },
                            url = source.url,
                            source = source.source,
                            params = source.params,
                            audio = source.audio,
                        )
                    val episodes =
                        try {
                            container.anime.episodes(meta)
                        } catch (_: Exception) {
                            emptyList()
                        }
                    if (episodes.isEmpty()) continue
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
            }
        }
        return null
    }

    private fun notifyQueued(
        context: Context,
        count: Int,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.airing_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_torii)
                .setContentTitle(context.getString(R.string.airing_notification_title))
                .setContentText(
                    context.resources.getQuantityString(R.plurals.airing_notification_text, count, count),
                ).setAutoCancel(true)
                .build()
        manager.notify(AIRING_NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "airing"
        const val AIRING_NOTIFICATION_ID = 4202
        const val PERIODIC_WORK = "airing-downloads-periodic"
        const val ONE_TIME_WORK = "airing-downloads-now"

        fun airedEpisodes(media: AlMedia): Int {
            if (media.status == "FINISHED") return media.episodes ?: 0
            media.nextAiringEpisode?.episode?.let { return (it - 1).coerceAtLeast(0) }
            return 0
        }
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
