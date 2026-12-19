package dev.levyvix.anitupi.data.repo

import android.content.SharedPreferences
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AniListToken
import dev.levyvix.anitupi.data.model.AppSettings
import dev.levyvix.anitupi.data.model.DownloadedEpisode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.net.Http
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer

/** SharedPreferences-backed JSON store with immutable StateFlow updates. */
abstract class JsonStore<T>(
    protected val prefs: SharedPreferences,
    private val key: String,
    private val serializer: kotlinx.serialization.KSerializer<T>,
    initial: T,
) {
    private val _state = MutableStateFlow(load() ?: initial)
    val state: StateFlow<T> = _state.asStateFlow()

    protected open fun load(): T? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            Http.json.decodeFromString(serializer, raw)
        } catch (_: Exception) {
            null
        }
    }

    protected fun save(value: T) {
        prefs.edit().putString(key, Http.json.encodeToString(serializer, value)).apply()
        _state.value = value
    }
}

class SettingsRepository(
    prefs: SharedPreferences,
) : JsonStore<AppSettings>(prefs, "settings", AppSettings.serializer(), AppSettings()) {
    fun update(transform: (AppSettings) -> AppSettings) = save(transform(state.value))

    fun isPluginEnabled(name: String): Boolean {
        val enabled = state.value.enabledPlugins ?: return true
        return name in enabled
    }

    fun setPluginEnabled(
        name: String,
        enabled: Boolean,
        allPlugins: List<String>,
    ) {
        val current = state.value.enabledPlugins ?: allPlugins
        val next = if (enabled) current + name else current - name
        update { it.copy(enabledPlugins = next.distinct()) }
    }
}

class HistoryRepository(
    prefs: SharedPreferences,
) : JsonStore<List<HistoryEntry>>(
        prefs,
        "history",
        ListSerializer(HistoryEntry.serializer()),
        emptyList(),
    ) {
    fun upsert(entry: HistoryEntry) {
        val updated = entry.copy(updatedAt = System.currentTimeMillis())
        val next =
            (state.value.filterNot { it.key == updated.key } + updated)
                .sortedByDescending { it.updatedAt }
                .take(100)
        save(next)
    }

    fun find(
        source: String,
        animeUrl: String,
    ): HistoryEntry? = state.value.firstOrNull { it.source == source && it.animeUrl == animeUrl }

    fun markWatched(
        source: String,
        animeUrl: String,
        episode: Int,
    ) {
        val existing = find(source, animeUrl) ?: return
        upsert(existing.copy(watchedEpisodes = (existing.watchedEpisodes + episode).distinct().sorted()))
    }

    fun remove(entry: HistoryEntry) = save(state.value.filterNot { it.key == entry.key })

    fun clear() = save(emptyList())
}

class AiringRepository(
    prefs: SharedPreferences,
) : JsonStore<List<AiringBinding>>(
        prefs,
        "airing",
        ListSerializer(AiringBinding.serializer()),
        emptyList(),
    ) {
    fun upsert(binding: AiringBinding) {
        val next = state.value.filterNot { it.anilistId == binding.anilistId } + binding
        save(next)
    }

    fun find(anilistId: Int): AiringBinding? = state.value.firstOrNull { it.anilistId == anilistId }
}

class AuthRepository(
    private val context: android.content.Context,
    private val prefs: SharedPreferences,
) {
    private val key = "anilist_token"
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AniListToken?> = _state.asStateFlow()
    val token: String? get() = _state.value?.accessToken

    private fun load(): AniListToken? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            Http.json.decodeFromString(AniListToken.serializer(), raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun save(value: AniListToken?) {
        if (value == null) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, Http.json.encodeToString(AniListToken.serializer(), value)).apply()
        }
        _state.value = value
        // Agenda o backup do Android para restaurar a conta AniList numa reinstalação.
        runCatching {
            android.app.backup
                .BackupManager(context)
                .dataChanged()
        }
    }

    fun saveToken(token: AniListToken) = save(token)

    fun updateProfile(
        userId: Int,
        userName: String,
        avatar: String?,
    ) {
        val current = _state.value ?: return
        save(current.copy(userId = userId, userName = userName, avatar = avatar))
    }

    fun logout() = save(null)
}

/** Store for downloaded episode metadata (files live in app-specific storage). */
class DownloadsRepository(
    prefs: SharedPreferences,
) : JsonStore<List<DownloadedEpisode>>(
        prefs,
        "downloads",
        ListSerializer(DownloadedEpisode.serializer()),
        emptyList(),
    ) {
    fun add(entry: DownloadedEpisode) {
        val next =
            state.value.filterNot {
                it.animeTitle == entry.animeTitle && it.episodeNumber == entry.episodeNumber
            } + entry
        save(next.sortedWith(compareBy({ it.animeTitle }, { it.episodeNumber })))
    }

    fun remove(entry: DownloadedEpisode) {
        save(
            state.value.filterNot {
                it.animeTitle == entry.animeTitle && it.episodeNumber == entry.episodeNumber
            },
        )
    }
}
