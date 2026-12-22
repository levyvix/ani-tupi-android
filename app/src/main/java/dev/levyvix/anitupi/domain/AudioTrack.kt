package dev.levyvix.anitupi.domain

import java.util.Locale

/** Normalized audio variant labels shared by sources, episodes and the detail UI. */
object AudioTrack {
    const val DUBLADO = "dublado"
    const val LEGENDADO = "legendado"
    val OPTIONS = listOf(LEGENDADO, DUBLADO)
    private val dubbedMarker = Regex("""\b(dublado|dubhd)\b""")
    private val subbedMarker = Regex("""\b(legendado|leghd)\b""")

    /** Normalizes plugin-provided audio labels ("DUB", "LEG", "Dublado"…). */
    fun normalize(raw: String?): String? {
        val value = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (value.isEmpty()) return null
        return when {
            value == "dub" || value == "dubhd" || "dublado" in value -> DUBLADO
            value == "leg" || value == "leghd" || "legendado" in value -> LEGENDADO
            else -> null
        }
    }

    /** Detects an audio marker in a source title or URL; null when it has none. */
    fun detect(text: String?): String? {
        val lower = text?.lowercase(Locale.ROOT) ?: return null
        if (lower.isEmpty()) return null
        return when {
            dubbedMarker.containsMatchIn(lower) -> DUBLADO
            subbedMarker.containsMatchIn(lower) -> LEGENDADO
            else -> null
        }
    }

    /** Resolves audio from explicit metadata, params, title, URL, then defaults to legendado. */
    fun normalizedOrLegendado(raw: String?): String = normalize(raw) ?: LEGENDADO

    fun resolve(
        audio: String?,
        params: Map<String, String> = emptyMap(),
        title: String? = null,
        url: String? = null,
    ): String =
        normalize(audio)
            ?: normalize(params["audio"])
            ?: detect(title)
            ?: detect(url)
            ?: LEGENDADO

    fun label(audio: String?): String? =
        when (normalize(audio)) {
            DUBLADO -> "Dublado"
            LEGENDADO -> "Legendado"
            else -> null
        }
}
