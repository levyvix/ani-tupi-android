package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.anilist.AlFuzzyDate
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.model.Episode
import java.time.LocalDate
import java.time.ZoneOffset

/** Pure airing rules shared by Home, Downloads, the monitor worker and tests. */
object AiringRules {
    const val GRACE_PERIOD_DAYS = 60L
    private const val NINETY_DAYS_SECONDS = 90L * 24 * 60 * 60
    private const val SECONDS_PER_DAY = 24L * 60 * 60

    data class NewEpisodeAnime(
        val entry: AlListEntry,
        val nextEpisode: Int,
        val aired: Int,
        val watched: Int,
        val airingAt: Long?,
        val finished: Boolean,
    ) {
        val behind: Int get() = (aired - watched).coerceAtLeast(0)
    }

    fun parseEndDate(endDate: AlFuzzyDate?): Long? {
        val year = endDate?.year ?: return null
        if (year <= 0) return null
        val month = endDate.month ?: 1
        val day = endDate.day ?: 1
        return runCatching {
            LocalDate
                .of(year, month, day)
                .atStartOfDay(ZoneOffset.UTC)
                .toEpochSecond()
        }.getOrNull()
    }

    /** True when an anime ended less than [gracePeriodDays] days ago. */
    fun isWithinGracePeriod(
        endDate: AlFuzzyDate?,
        nowSeconds: Long = System.currentTimeMillis() / 1000,
        gracePeriodDays: Long = GRACE_PERIOD_DAYS,
    ): Boolean {
        val endEpoch = parseEndDate(endDate) ?: return false
        val daysSinceEnd = Math.floorDiv(nowSeconds - endEpoch, SECONDS_PER_DAY)
        return daysSinceEnd < gracePeriodDays
    }

    fun isReleasing(media: AlMedia): Boolean = media.status.equals("RELEASING", ignoreCase = true)

    fun isFinished(media: AlMedia): Boolean = media.status.equals("FINISHED", ignoreCase = true)

    /** True for releasing anime and recently finished anime still in grace. */
    fun isMonitorEligible(
        media: AlMedia?,
        nowSeconds: Long = System.currentTimeMillis() / 1000,
    ): Boolean {
        val item = media ?: return false
        return isReleasing(item) ||
            (isFinished(item) && isWithinGracePeriod(item.endDate, nowSeconds))
    }

    /** Watching entries the airing monitor should list/process, in list order. */
    fun monitorEntries(
        entries: List<AlListEntry>,
        nowSeconds: Long = System.currentTimeMillis() / 1000,
    ): List<AlListEntry> =
        entries
            .filter { entry ->
                entry.status == AlStatus.CURRENT.raw &&
                    isMonitorEligible(entry.media, nowSeconds)
            }.distinctBy { it.media?.id }

    /** Episodes already aired: total for finished anime, next episode minus one for releasing. */
    fun airedEpisodes(media: AlMedia): Int {
        if (isFinished(media)) return media.episodes ?: 0
        media.nextAiringEpisode?.episode?.let { return (it - 1).coerceAtLeast(0) }
        return 0
    }

    /** Episodes from [episodes] matching season/audio in the pending range (floor, aired]. */
    fun pendingEpisodes(
        episodes: List<Episode>,
        season: Int,
        audio: String,
        floor: Int,
        aired: Int,
    ): List<Episode> {
        val wantedAudio = AudioTrack.normalizedOrLegendado(audio)
        return episodes
            .filter { episode ->
                episode.season == season &&
                    episode.number in (floor + 1)..aired &&
                    AudioTrack.normalizedOrLegendado(episode.audio) == wantedAudio
            }.sortedBy { it.number }
    }

    /**
     * "Novos episódios" igual à aba do CLI, mas mostrando só os atrasados: animes
     * da lista Assistindo com próximo episódio agendado para os próximos 90 dias
     * que têm episódio já exibido não assistido, e animes finalizados há menos de
     * 60 dias que ainda não foram completados. Ordena do mais atrasado para o
     * menos atrasado; empates pelo próximo episódio a sair.
     */
    fun newEpisodeAnimes(
        entries: List<AlListEntry>,
        nowSeconds: Long = System.currentTimeMillis() / 1000,
    ): List<NewEpisodeAnime> =
        entries
            .filter { it.status == AlStatus.CURRENT.raw }
            .mapNotNull { entry ->
                val media = entry.media ?: return@mapNotNull null
                val watched = entry.progress ?: 0
                val next = media.nextAiringEpisode
                if (isReleasing(media) && next != null) {
                    val airingAt = next.airingAt ?: return@mapNotNull null
                    if (airingAt <= nowSeconds || airingAt >= nowSeconds + NINETY_DAYS_SECONDS) {
                        return@mapNotNull null
                    }
                    val nextEpisode = next.episode ?: return@mapNotNull null
                    if (nextEpisode <= 0) return@mapNotNull null
                    NewEpisodeAnime(
                        entry = entry,
                        nextEpisode = nextEpisode,
                        aired = airedEpisodes(media),
                        watched = watched,
                        airingAt = airingAt,
                        finished = false,
                    )
                } else if (isFinished(media)) {
                    val total = media.episodes ?: return@mapNotNull null
                    if (watched >= total) return@mapNotNull null
                    if (!isWithinGracePeriod(media.endDate, nowSeconds)) return@mapNotNull null
                    NewEpisodeAnime(
                        entry = entry,
                        nextEpisode = total,
                        aired = airedEpisodes(media),
                        watched = watched,
                        airingAt = null,
                        finished = true,
                    )
                } else {
                    null
                }
            }.filter { it.behind > 0 }
            .sortedWith(
                compareByDescending<NewEpisodeAnime> { it.behind }
                    .thenBy { it.airingAt ?: Long.MAX_VALUE }
                    .thenBy {
                        it.entry.media
                            ?.displayTitle
                            .orEmpty()
                    },
            )
}
