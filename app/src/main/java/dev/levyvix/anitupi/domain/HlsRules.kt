package dev.levyvix.anitupi.domain

/** Pure rules for selecting a single video variant from an HLS master playlist. */
object HlsRules {
    private data class Variant(
        val bandwidth: Long,
        val height: Int?,
        val startLine: Int,
        val endLine: Int,
    )

    private val ATTR_REGEX = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")
    private val RESOLUTION_REGEX = Regex("""(\d+)x(\d+)""")

    /**
     * Filters a multi-variant HLS master playlist to the variant chosen by [quality].
     * Returns null for media playlists, single-variant playlists or invalid input, so
     * callers can keep the original URL untouched.
     */
    fun filterMasterPlaylist(
        playlist: String,
        quality: String?,
    ): String? {
        if (!playlist.contains("#EXT-X-STREAM-INF")) return null
        val lines = playlist.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val variants = mutableListOf<Variant>()
        var index = 0
        while (index < lines.size) {
            val trimmed = lines[index].trim()
            if (trimmed.startsWith("#EXT-X-STREAM-INF:")) {
                var uriLine = index + 1
                while (uriLine < lines.size) {
                    val candidate = lines[uriLine].trim()
                    if (candidate.isNotEmpty() && !candidate.startsWith("#")) break
                    uriLine++
                }
                if (uriLine < lines.size) {
                    val attrs = parseAttributes(trimmed.substringAfter(':'))
                    val resolution = attrs["RESOLUTION"]?.let { RESOLUTION_REGEX.find(it) }
                    variants.add(
                        Variant(
                            bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L,
                            height = resolution?.groupValues?.getOrNull(2)?.toIntOrNull(),
                            startLine = index,
                            endLine = uriLine,
                        ),
                    )
                    index = uriLine + 1
                    continue
                }
            }
            index++
        }
        if (variants.size <= 1) return null
        val chosen = selectVariant(variants, DownloadQuality.normalize(quality))
        val skipped = BooleanArray(lines.size)
        for (i in variants.indices) {
            if (i == chosen) continue
            for (line in variants[i].startLine..variants[i].endLine) skipped[line] = true
        }
        val filtered = lines.filterIndexed { line, _ -> !skipped[line] }.joinToString("\n").trimEnd()
        return "$filtered\n"
    }

    private fun parseAttributes(text: String): Map<String, String> =
        ATTR_REGEX.findAll(text).associate { match ->
            match.groupValues[1] to match.groupValues[2].trim('"')
        }

    private fun selectVariant(
        variants: List<Variant>,
        quality: String,
    ): Int {
        val withHeight = variants.indices.filter { (variants[it].height ?: 0) > 0 }
        if (withHeight.isEmpty()) {
            return if (quality == DownloadQuality.BEST) {
                variants.indices.maxByOrNull { variants[it].bandwidth } ?: 0
            } else {
                variants.indices.minByOrNull { variants[it].bandwidth } ?: 0
            }
        }
        if (quality == DownloadQuality.BEST) {
            return withHeight.maxWithOrNull(compareBy({ variants[it].height!! }, { variants[it].bandwidth })) ?: 0
        }
        if (quality == DownloadQuality.ECONOMY) {
            return withHeight.minWithOrNull(compareBy({ variants[it].height!! }, { variants[it].bandwidth })) ?: 0
        }
        val target = DownloadQuality.targetHeight(quality) ?: return withHeight.minByOrNull { variants[it].height!! } ?: 0
        val atOrBelow = withHeight.filter { variants[it].height!! <= target }
        return if (atOrBelow.isNotEmpty()) {
            atOrBelow.maxWithOrNull(compareBy({ variants[it].height!! }, { variants[it].bandwidth })) ?: 0
        } else {
            withHeight.minWithOrNull(compareBy({ variants[it].height!! }, { variants[it].bandwidth })) ?: 0
        }
    }
}
