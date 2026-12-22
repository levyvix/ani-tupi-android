package dev.levyvix.anitupi.airing

import dev.levyvix.anitupi.data.anilist.AlFuzzyDate
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import java.time.LocalDate
import java.time.ZoneOffset

/** Grace-period rules shared by the airing UI and download monitor. */
object AiringGrace {
    const val GRACE_PERIOD_DAYS = 60L
    private const val SECONDS_PER_DAY = 24L * 60 * 60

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

    /** True for releasing anime and recently finished anime still in grace. */
    fun isMonitorEligible(
        media: AlMedia?,
        nowSeconds: Long = System.currentTimeMillis() / 1000,
    ): Boolean {
        val item = media ?: return false
        val status = item.status?.uppercase() ?: return false
        return status == "RELEASING" ||
            (status == "FINISHED" && isWithinGracePeriod(item.endDate, nowSeconds))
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
}
