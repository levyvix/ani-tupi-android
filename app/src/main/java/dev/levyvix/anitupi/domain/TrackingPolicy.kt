package dev.levyvix.anitupi.domain

/** Pure policy deciding whether playback may persist history and sync progress. */
object TrackingPolicy {
    fun shouldTrack(incognito: Boolean): Boolean = !incognito
}
