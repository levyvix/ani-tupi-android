package dev.levyvix.anitupi.domain

/** Pure formatting and URL helpers shared by the MangaDex client and the UI. */
object MangaFormat {
    private const val COVER_BASE = "https://uploads.mangadex.org/covers"
    val languagePriority = listOf("pt-br", "pt", "en", "ja-ro", "ja")

    fun extractTitle(
        title: Map<String, String>,
        altTitles: List<Map<String, String>> = emptyList(),
    ): String {
        val maps = listOf(title) + altTitles
        for (language in languagePriority) {
            maps.forEach { map ->
                val value = map[language]?.trim()
                if (!value.isNullOrEmpty()) return value
            }
        }
        maps.forEach { map ->
            val value = map.values.firstNotNullOfOrNull { it.trim().takeIf { text -> text.isNotEmpty() } }
            if (value != null) return value
        }
        return "Mangá sem título"
    }

    fun extractEnglishTitle(
        title: Map<String, String>,
        altTitles: List<Map<String, String>> = emptyList(),
    ): String? =
        (listOf(title) + altTitles).firstNotNullOfOrNull { map ->
            map["en"]?.trim()?.takeIf { it.isNotEmpty() }
        }

    fun localized(map: Map<String, String>): String? {
        for (language in languagePriority) {
            val value = map[language]?.trim()
            if (!value.isNullOrEmpty()) return value
        }
        return map.values.firstNotNullOfOrNull { it.trim().takeIf { text -> text.isNotEmpty() } }
    }

    fun extractDescription(description: Map<String, String>): String? = localized(description)

    private val markdownLink = Regex("""\[([^\]]+)\]\([^)]*\)""")
    private val markdownHeading = Regex("""(?m)^\s{0,3}#{1,6}\s+""")
    private val markdownQuote = Regex("""(?m)^\s{0,3}>\s?""")
    private val markdownEmphasis = Regex("""\*\*|__|~~""")
    private val excessiveBlankLines = Regex("""\n{3,}""")

    /** Cleans lightweight markdown noise from MangaDex descriptions for display. */
    fun cleanDescription(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val cleaned =
            text
                .replace(markdownLink, "$1")
                .replace(markdownHeading, "")
                .replace(markdownQuote, "")
                .replace(markdownEmphasis, "")
                .replace(excessiveBlankLines, "\n\n")
                .trim()
        return cleaned.ifEmpty { null }
    }

    fun coverUrl(
        mangaId: String,
        fileName: String?,
        size: String = "512",
    ): String? {
        val id = mangaId.trim()
        val file = fileName?.trim()?.trimStart('/')
        if (id.isEmpty() || file.isNullOrEmpty()) return null
        val width = size.trim().ifEmpty { "512" }
        return "$COVER_BASE/$id/$file.$width.jpg"
    }

    fun pageUrl(
        baseUrl: String,
        hash: String,
        fileName: String,
        dataSaver: Boolean = false,
    ): String? {
        val base = baseUrl.trim().trimEnd('/')
        val chapterHash = hash.trim()
        val file = fileName.trim().trimStart('/')
        if (base.isEmpty() || chapterHash.isEmpty() || file.isEmpty()) return null
        val quality = if (dataSaver) "data-saver" else "data"
        return "$base/$quality/$chapterHash/$file"
    }

    fun chapterLabel(
        number: String?,
        title: String?,
    ): String {
        val chapterNumber = number?.trim()?.takeIf { it.isNotEmpty() }
        val chapterTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            chapterNumber != null && chapterTitle != null -> "Cap. $chapterNumber · $chapterTitle"
            chapterNumber != null -> "Cap. $chapterNumber"
            chapterTitle != null -> chapterTitle
            else -> "Capítulo sem número"
        }
    }

    fun chapterShortLabel(number: String?): String {
        val chapterNumber = number?.trim()?.takeIf { it.isNotEmpty() }
        return if (chapterNumber != null) "Cap. $chapterNumber" else "Capítulo"
    }

    fun continueLabel(number: String?): String {
        val chapterNumber = number?.trim()?.takeIf { it.isNotEmpty() }
        return if (chapterNumber != null) "Continuar no Cap. $chapterNumber" else "Continuar lendo"
    }

    fun statusLabel(status: String?): String? =
        when (status?.trim()?.lowercase()) {
            null, "" -> null
            "ongoing" -> "Em andamento"
            "completed" -> "Concluído"
            "hiatus" -> "Em pausa"
            "cancelled" -> "Cancelado"
            else -> status?.trim()
        }
}
