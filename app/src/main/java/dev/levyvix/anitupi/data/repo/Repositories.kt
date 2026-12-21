package dev.levyvix.anitupi.data.repo

import android.content.SharedPreferences
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.data.model.AniListToken
import dev.levyvix.anitupi.data.model.AppSettings
import dev.levyvix.anitupi.data.model.AudioTrack
import dev.levyvix.anitupi.data.model.DownloadedEpisode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.PendingAniListProgress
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
    @Synchronized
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

    @Synchronized
    fun savePosition(
        source: String,
        animeUrl: String,
        episodeKey: String,
        positionMs: Long,
        durationMs: Long = 0L,
    ) {
        val existing = find(source, animeUrl) ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        val nextDuration =
            durationMs.takeIf { it > 0L }
                ?: existing.episodeDurationsMs[episodeKey]
                ?: 0L
        if (existing.episodePositionsMs[episodeKey] == clamped &&
            (existing.episodeDurationsMs[episodeKey] ?: 0L) == nextDuration
        ) {
            return
        }
        upsert(
            existing.copy(
                episodePositionsMs = existing.episodePositionsMs + (episodeKey to clamped),
                episodeDurationsMs =
                    if (nextDuration > 0L) {
                        existing.episodeDurationsMs + (episodeKey to nextDuration)
                    } else {
                        existing.episodeDurationsMs
                    },
            ),
        )
    }

    /** Marks the episode watched once; returns true when it was newly marked. */
    @Synchronized
    fun markWatched(
        source: String,
        animeUrl: String,
        episode: Int,
    ): Boolean {
        val existing = find(source, animeUrl) ?: return false
        if (episode in existing.watchedEpisodes) return false
        upsert(existing.copy(watchedEpisodes = (existing.watchedEpisodes + episode).distinct().sorted()))
        return true
    }

    @Synchronized
    fun updateTitle(
        anilistId: Int?,
        source: String?,
        animeUrl: String?,
        title: String,
    ) {
        val normalizedTitle = title.trim()
        if (normalizedTitle.isEmpty()) return
        var changed = false
        val next =
            state.value.map { entry ->
                val matches =
                    (anilistId != null && entry.anilistId == anilistId) ||
                        (source != null && animeUrl != null && entry.source == source && entry.animeUrl == animeUrl)
                if (matches && entry.animeTitle != normalizedTitle) {
                    changed = true
                    entry.copy(animeTitle = normalizedTitle)
                } else {
                    entry
                }
            }
        if (changed) save(next)
    }

    @Synchronized
    fun remove(entry: HistoryEntry) = save(state.value.filterNot { it.key == entry.key })

    @Synchronized
    fun clear() = save(emptyList())
}

/** Persists watched episodes that still need to be pushed to AniList. */
class PendingProgressRepository(
    prefs: SharedPreferences,
) : JsonStore<List<PendingAniListProgress>>(
        prefs,
        "pending_anilist_progress",
        ListSerializer(PendingAniListProgress.serializer()),
        emptyList(),
    ) {
    @Synchronized
    fun enqueue(
        anilistId: Int,
        episode: Int,
        totalEpisodes: Int?,
    ) {
        if (anilistId <= 0 || episode <= 0) return
        val existing = state.value.firstOrNull { it.anilistId == anilistId }
        val merged =
            PendingAniListProgress(
                anilistId = anilistId,
                episode = maxOf(existing?.episode ?: 0, episode),
                totalEpisodes = maxOf(existing?.totalEpisodes ?: 0, totalEpisodes ?: 0),
            )
        if (merged == existing) return
        save(state.value.filterNot { it.anilistId == anilistId } + merged)
    }

    /** Drops the pending entry only when no newer episode was queued in the meantime. */
    @Synchronized
    fun acknowledge(
        anilistId: Int,
        episode: Int,
    ) {
        val next = state.value.filterNot { it.anilistId == anilistId && it.episode <= episode }
        if (next != state.value) save(next)
    }

    @Synchronized
    fun clear() {
        if (state.value.isNotEmpty()) save(emptyList())
    }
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
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(loadOrRestore())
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

    /**
     * Se os dados do app foram apagados (desinstalação), tenta restaurar a sessão
     * AniList a partir do backup em Downloads/ani-tupi/ani-tupi-anilist-account.json,
     * que sobrevive à desinstalação.
     */
    private fun loadOrRestore(): AniListToken? {
        load()?.let { return it }
        val backup = readBackup() ?: return null
        prefs.edit().putString(key, Http.json.encodeToString(AniListToken.serializer(), backup)).apply()
        return backup
    }

    private fun save(value: AniListToken?) {
        if (value == null) {
            prefs.edit().remove(key).apply()
            deleteBackup()
        } else {
            prefs.edit().putString(key, Http.json.encodeToString(AniListToken.serializer(), value)).apply()
            writeBackup(value)
        }
        _state.value = value
        // Agenda também o backup do Android (Auto Backup) como segunda camada.
        runCatching {
            android.app.backup
                .BackupManager(appContext)
                .dataChanged()
        }
    }

    private fun findBackupUris(): List<android.net.Uri> {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return emptyList()
        val collection = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(android.provider.MediaStore.Downloads._ID)
        val selection =
            "${android.provider.MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND " +
                "${android.provider.MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
        val args =
            arrayOf(
                "${android.os.Environment.DIRECTORY_DOWNLOADS}/$BACKUP_FOLDER/%",
                "ani-tupi-anilist-account%",
            )
        return try {
            appContext.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)))
                    }
                }
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun findBackupUri(): android.net.Uri? = findBackupUris().firstOrNull()

    private fun writeBackup(token: AniListToken) {
        // Sessão restaurada de um arquivo externo (SAF): o arquivo original já é o backup,
        // então não criamos cópias extras em Downloads a cada atualização de perfil.
        if (prefs.getBoolean(EXT_BACKUP_ACTIVE, false)) return
        try {
            val payload = Http.json.encodeToString(AniListToken.serializer(), token).toByteArray()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val resolver = appContext.contentResolver
                val existing = findBackupUri()
                if (existing != null) {
                    resolver.openOutputStream(existing, "wt")?.use { it.write(payload) }
                    return
                }
                val values =
                    android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, BACKUP_FILE_NAME)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/json")
                        put(
                            android.provider.MediaStore.Downloads.RELATIVE_PATH,
                            "${android.os.Environment.DIRECTORY_DOWNLOADS}/$BACKUP_FOLDER",
                        )
                        put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                    }
                val uri =
                    resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return
                resolver.openOutputStream(uri)?.use { it.write(payload) }
                values.clear()
                values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                val dir = legacyBackupDir() ?: return
                dir.mkdirs()
                java.io.File(dir, BACKUP_FILE_NAME).writeBytes(payload)
            }
        } catch (_: Exception) {
            // backup é best-effort: nunca impede login/logout
        }
    }

    private fun readBackup(): AniListToken? {
        return try {
            val payload =
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val uri = findBackupUri() ?: return null
                    appContext.contentResolver
                        .openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() } ?: return null
                } else {
                    val dir = legacyBackupDir() ?: return null
                    val file = java.io.File(dir, BACKUP_FILE_NAME)
                    if (!file.exists()) return null
                    file.readText()
                }
            Http.json.decodeFromString(AniListToken.serializer(), payload)
        } catch (_: Exception) {
            null
        }
    }

    private fun deleteBackup() {
        try {
            val externalUri = prefs.getString(EXT_BACKUP_URI, null)
            if (prefs.getBoolean(EXT_BACKUP_ACTIVE, false) && externalUri != null) {
                runCatching {
                    appContext.contentResolver.delete(android.net.Uri.parse(externalUri), null, null)
                }
            }
            prefs
                .edit()
                .remove(EXT_BACKUP_ACTIVE)
                .remove(EXT_BACKUP_URI)
                .apply()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                findBackupUris().forEach { uri ->
                    appContext.contentResolver.delete(uri, null, null)
                }
            } else {
                val dir = legacyBackupDir() ?: return
                java.io.File(dir, BACKUP_FILE_NAME).delete()
            }
        } catch (_: Exception) {
            // ignore
        }
    }

    private fun legacyBackupDir(): java.io.File? =
        java.io.File(
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
            BACKUP_FOLDER,
        )

    fun saveToken(token: AniListToken) {
        // Novo login (ou troca de conta) volta a manter o backup automático em Downloads.
        prefs
            .edit()
            .remove(EXT_BACKUP_ACTIVE)
            .remove(EXT_BACKUP_URI)
            .apply()
        save(token)
    }

    fun updateProfile(
        userId: Int,
        userName: String,
        avatar: String?,
    ) {
        val current = _state.value ?: return
        save(current.copy(userId = userId, userName = userName, avatar = avatar))
    }

    fun logout() = save(null)

    /**
     * Restaura a sessão a partir de um arquivo escolhido pelo usuário via seletor do
     * Android (SAF), necessário após reinstalação no Android 11+ porque o arquivo em
     * Downloads deixa de pertencer ao app.
     */
    fun restoreFromBackupUri(uri: android.net.Uri): Boolean {
        val token =
            try {
                appContext.contentResolver
                    .openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { reader ->
                        Http.json.decodeFromString(AniListToken.serializer(), reader.readText())
                    }
            } catch (_: Exception) {
                null
            } ?: return false
        if (token.accessToken.isBlank()) return false
        // Mantém o arquivo escolhido como backup desta sessão (sem gerar cópias novas)
        // e tenta persistir a permissão de leitura para conseguirmos apagá-lo no logout.
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        prefs
            .edit()
            .putBoolean(EXT_BACKUP_ACTIVE, true)
            .putString(EXT_BACKUP_URI, uri.toString())
            .apply()
        save(token)
        return true
    }

    companion object {
        const val BACKUP_FOLDER = "ani-tupi"
        const val BACKUP_FILE_NAME = "ani-tupi-anilist-account.json"
        private const val EXT_BACKUP_ACTIVE = "anilist_external_backup_active"
        private const val EXT_BACKUP_URI = "anilist_external_backup_uri"
    }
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
            state.value.filterNot { sameEpisodeAudio(it, entry) } + entry
        save(
            next.sortedWith(
                compareBy({ it.animeTitle }, { it.episodeNumber }, { AudioTrack.normalize(it.audio).orEmpty() }),
            ),
        )
    }

    fun remove(entry: DownloadedEpisode) {
        save(state.value.filterNot { sameEpisodeAudio(it, entry) })
    }

    private fun sameEpisodeAudio(
        a: DownloadedEpisode,
        b: DownloadedEpisode,
    ): Boolean =
        a.animeTitle == b.animeTitle &&
            a.episodeNumber == b.episodeNumber &&
            AudioTrack.normalize(a.audio) == AudioTrack.normalize(b.audio)
}
