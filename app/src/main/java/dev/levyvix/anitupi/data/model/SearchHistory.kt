package dev.levyvix.anitupi.data.model

/** Pure list helpers for local recent-search history. */
object SearchHistory {
    const val DEFAULT_LIMIT = 8

    /** Returns a new history with [query] at the front, deduplicated case-insensitively and capped at [limit]. */
    fun record(
        existing: List<String>,
        query: String,
        limit: Int = DEFAULT_LIMIT,
    ): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || limit <= 0) return existing.take(limit.coerceAtLeast(0))
        val key = trimmed.lowercase()
        val rest = existing.filterNot { it.trim().lowercase() == key }
        return (listOf(trimmed) + rest).take(limit)
    }

    /** Returns a new history without any entry matching [query] case-insensitively. */
    fun remove(
        existing: List<String>,
        query: String,
    ): List<String> {
        val key = query.trim().lowercase()
        if (key.isEmpty()) return existing
        return existing.filterNot { it.trim().lowercase() == key }
    }
}
