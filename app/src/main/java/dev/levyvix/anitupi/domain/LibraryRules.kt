package dev.levyvix.anitupi.domain

import dev.levyvix.anitupi.data.anilist.AlListEntry

/** Pure library section rules shared by the library screen and tests. */
object LibraryRules {
    data class PlannedSections(
        val released: List<AlListEntry>,
        val upcoming: List<AlListEntry>,
    )

    fun plannedSections(entries: List<AlListEntry>): PlannedSections {
        val (upcoming, released) = entries.partition { it.media?.status == MediaStatus.NOT_YET_RELEASED.raw }
        return PlannedSections(released = released, upcoming = upcoming)
    }
}
