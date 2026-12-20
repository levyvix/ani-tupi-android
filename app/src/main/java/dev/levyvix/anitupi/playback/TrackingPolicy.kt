package dev.levyvix.anitupi.playback

/** Pure policy deciding whether playback may persist history and sync progress. */
object TrackingPolicy {
    fun shouldTrack(incognito: Boolean): Boolean = !incognito
}
