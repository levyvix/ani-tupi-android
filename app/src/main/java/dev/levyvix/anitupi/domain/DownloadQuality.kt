package dev.levyvix.anitupi.domain

/** Preferred video variant when downloading multi-quality HLS playlists. */
object DownloadQuality {
    const val ECONOMY = "economy"
    const val P480 = "480p"
    const val P720 = "720p"
    const val BEST = "best"
    const val DEFAULT = P720

    val OPTIONS = listOf(ECONOMY, P480, P720, BEST)

    fun isValid(value: String?): Boolean = value in OPTIONS

    fun normalize(value: String?): String = if (isValid(value)) value!! else DEFAULT

    fun label(value: String?): String =
        when (normalize(value)) {
            ECONOMY -> "Menor"
            P480 -> "480p"
            P720 -> "720p"
            BEST -> "Melhor"
            else -> "720p"
        }

    fun targetHeight(value: String?): Int? =
        when (normalize(value)) {
            P480 -> 480
            P720 -> 720
            else -> null
        }
}
