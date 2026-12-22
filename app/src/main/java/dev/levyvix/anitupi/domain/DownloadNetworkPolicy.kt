package dev.levyvix.anitupi.domain

/** Pure policy mapping the Wi-Fi-only preference to whether downloads require an unmetered network. */
object DownloadNetworkPolicy {
    fun usesUnmetered(wifiOnly: Boolean): Boolean = wifiOnly
}
