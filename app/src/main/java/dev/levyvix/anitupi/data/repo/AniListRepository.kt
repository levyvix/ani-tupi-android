package dev.levyvix.anitupi.data.repo

import dev.levyvix.anitupi.data.anilist.AlBrowsePage
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.anilist.AlViewer
import dev.levyvix.anitupi.data.anilist.AniListClient
import dev.levyvix.anitupi.data.anilist.BrowseFilters
import dev.levyvix.anitupi.data.model.AniListToken
import dev.levyvix.anitupi.data.model.TextUtils
import dev.levyvix.anitupi.playback.WatchProgressSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** AniList session: auth token, viewer profile and the user's anime lists. */
class AniListRepository(
    private val client: AniListClient,
    private val auth: AuthRepository,
    private val pending: PendingProgressRepository,
    private val history: HistoryRepository,
) {
    val tokenState: StateFlow<AniListToken?> = auth.state
    val token: String? get() = auth.token

    private val _viewer = MutableStateFlow<AlViewer?>(null)
    val viewer: StateFlow<AlViewer?> = _viewer.asStateFlow()

    private val _lists = MutableStateFlow<Map<AlStatus, List<AlListEntry>>>(emptyMap())
    val lists: StateFlow<Map<AlStatus, List<AlListEntry>>> = _lists.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val syncMutex = Mutex()
    private var listsLoaded = false

    val isLoggedIn: Boolean get() = auth.token != null

    /** Accepts a raw token, a full URL or an `access_token=` fragment. */
    suspend fun login(rawInput: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val token = parseToken(rawInput)
                if (token.isBlank()) throw IllegalArgumentException("Token vazio")
                val viewer =
                    client.viewer(token)
                        ?: throw IllegalArgumentException("Token inválido ou expirado")
                auth.saveToken(
                    AniListToken(
                        accessToken = token,
                        userId = viewer.id,
                        userName = viewer.name,
                        avatar = viewer.avatar?.best,
                    ),
                )
                _viewer.value = viewer
                refreshLists()
                Result.success(Unit)
            } catch (e: Exception) {
                _error.value = e.message
                Result.failure(e)
            }
        }

    suspend fun refreshProfile() =
        withContext(Dispatchers.IO) {
            val token = auth.token ?: return@withContext
            try {
                val viewer = client.viewer(token)
                if (viewer != null) {
                    _viewer.value = viewer
                    auth.updateProfile(viewer.id, viewer.name, viewer.avatar?.best)
                }
            } catch (e: Exception) {
                _error.value = e.message
            }
        }

    suspend fun refreshLists(): Boolean =
        withContext(Dispatchers.IO) {
            val token = auth.token ?: return@withContext false
            val userId = auth.state.value?.userId ?: _viewer.value?.id ?: return@withContext false
            _loading.value = true
            try {
                val entries = client.userLists(token, userId)
                val grouped =
                    AlStatus.entries.associateWith { status ->
                        entries
                            .filter { it.status == status.raw && it.media != null }
                            .sortedByDescending { it.updatedAt ?: 0L }
                    }
                _lists.value = grouped
                listsLoaded = true
                _error.value = null
                true
            } catch (e: Exception) {
                _error.value = e.message
                false
            } finally {
                _loading.value = false
            }
        }

    suspend fun refresh() {
        if (!isLoggedIn) return
        val listsRefreshed =
            coroutineScope {
                val profile = async { refreshProfile() }
                val lists = async { refreshLists() }
                profile.await()
                lists.await()
            }
        if (listsRefreshed) {
            enqueueLocalHistoryProgress()
            if (drainPending()) refreshLists()
        }
    }

    suspend fun media(id: Int): AlMedia? =
        withContext(Dispatchers.IO) {
            try {
                client.media(id, auth.token)
            } catch (e: Exception) {
                _error.value = e.message
                null
            }
        }

    suspend fun search(query: String): Result<List<AlMedia>> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(client.search(query))
            } catch (e: Exception) {
                _error.value = e.message
                Result.failure(e)
            }
        }

    suspend fun browse(
        filters: BrowseFilters,
        page: Int,
        perPage: Int = 20,
    ): Result<AlBrowsePage> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(client.browse(filters, page, perPage))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message
                Result.failure(e)
            }
        }

    suspend fun saveEntry(
        mediaId: Int,
        status: AlStatus? = null,
        progress: Int? = null,
        score: Double? = null,
    ): Result<AlListEntry?> =
        withContext(Dispatchers.IO) {
            val token = auth.token ?: return@withContext Result.failure(IllegalStateException("Entre no AniList primeiro"))
            try {
                val entry = client.saveEntry(token, mediaId, status, progress, score)
                refreshLists()
                Result.success(entry)
            } catch (e: Exception) {
                _error.value = e.message
                Result.failure(e)
            }
        }

    suspend fun deleteEntry(entryId: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            val token = auth.token ?: return@withContext Result.failure(IllegalStateException("Entre no AniList primeiro"))
            try {
                client.deleteEntry(token, entryId)
                refreshLists()
                Result.success(Unit)
            } catch (e: Exception) {
                _error.value = e.message
                Result.failure(e)
            }
        }

    /** Resolves an AniList ID from loaded lists when a legacy download has no ID. */
    fun findMediaId(animeTitle: String): Int? {
        val normalized = TextUtils.normalizeSourceTitle(animeTitle)
        if (normalized.isBlank()) return null
        return _lists.value.values
            .flatten()
            .firstOrNull { entry ->
                val media = entry.media ?: return@firstOrNull false
                media.searchTitles.any { TextUtils.normalizeSourceTitle(it) == normalized } ||
                    TextUtils.normalizeSourceTitle(media.displayTitle) == normalized
            }?.media
            ?.id
    }

    /** Persists a watched episode so it is synced even if playback exits or goes offline. */
    fun queueWatched(
        mediaId: Int,
        episode: Int,
        totalEpisodes: Int?,
    ) {
        pending.enqueue(mediaId, episode, totalEpisodes)
    }

    fun hasPendingSync(): Boolean = pending.state.value.isNotEmpty()

    /** Saves queued watches to AniList, keeping them for a later retry on failure. */
    suspend fun syncPending(): Boolean {
        val changed = drainPending()
        if (changed) refreshLists()
        return changed
    }

    private fun enqueueLocalHistoryProgress() {
        val updates =
            WatchProgressSync.updatesFromHistory(
                entries = _lists.value.values.flatten(),
                history = history.state.value,
            )
        for (update in updates) {
            pending.enqueue(update.anilistId, update.episode, update.totalEpisodes)
        }
    }

    private suspend fun drainPending(): Boolean =
        withContext(Dispatchers.IO) {
            val token = auth.token ?: return@withContext false
            if (!listsLoaded && !refreshLists()) return@withContext false
            syncMutex.withLock {
                var savedAny = false
                while (true) {
                    val queued = pending.state.value.firstOrNull() ?: break
                    val existing =
                        _lists.value.values
                            .flatten()
                            .firstOrNull { it.media?.id == queued.anilistId }
                    val totalEpisodes = queued.totalEpisodes.takeIf { it > 0 } ?: existing?.media?.totalEpisodes ?: 0
                    val progress =
                        WatchProgressSync.targetProgress(
                            currentProgress = existing?.progress ?: 0,
                            episode = queued.episode,
                            totalEpisodes = totalEpisodes,
                        )
                    if (!WatchProgressSync.needsUpdate(existing, progress)) {
                        pending.acknowledge(queued.anilistId, queued.episode)
                        continue
                    }
                    val status =
                        WatchProgressSync.targetStatus(
                            existingStatus = existing?.status,
                            progress = progress,
                            totalEpisodes = totalEpisodes,
                        )
                    try {
                        client.saveEntry(token, queued.anilistId, status, progress, null)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _error.value = e.message
                        break
                    }
                    pending.acknowledge(queued.anilistId, queued.episode)
                    savedAny = true
                }
                savedAny
            }
        }

    fun logout() {
        auth.logout()
        _viewer.value = null
        _lists.value = emptyMap()
        _error.value = null
        listsLoaded = false
        pending.clear()
    }

    companion object {
        fun parseToken(input: String): String {
            val trimmed = input.trim()
            return when {
                "#access_token=" in trimmed -> trimmed.substringAfter("#access_token=").substringBefore("&")
                "%23access_token=" in trimmed -> trimmed.substringAfter("%23access_token=").substringBefore("&")
                "access_token=" in trimmed -> trimmed.substringAfter("access_token=").substringBefore("&")
                else -> trimmed
            }.trim()
        }

        const val CLIENT_ID = 38122
        const val AUTH_URL =
            "https://anilist.co/api/v2/oauth/authorize?client_id=$CLIENT_ID&response_type=token"
    }
}
