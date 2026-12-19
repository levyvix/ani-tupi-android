package dev.levyvix.anitupi.data.repo

import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.anilist.AlViewer
import dev.levyvix.anitupi.data.anilist.AniListClient
import dev.levyvix.anitupi.data.model.AniListToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** AniList session: auth token, viewer profile and the user's anime lists. */
class AniListRepository(
    private val client: AniListClient,
    private val auth: AuthRepository,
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

    suspend fun refreshLists() =
        withContext(Dispatchers.IO) {
            val token = auth.token ?: return@withContext
            val userId = auth.state.value?.userId ?: _viewer.value?.id ?: return@withContext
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
                _error.value = null
            } catch (e: Exception) {
                _error.value = e.message
            } finally {
                _loading.value = false
            }
        }

    suspend fun refresh() {
        if (!isLoggedIn) return
        refreshProfile()
        refreshLists()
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

    /** Called after watching an episode; keeps the AniList progress in sync best-effort. */
    suspend fun recordWatched(
        mediaId: Int,
        episode: Int,
        totalEpisodes: Int?,
    ) {
        val token = auth.token ?: return
        withContext(Dispatchers.IO) {
            try {
                val existing =
                    _lists.value.values
                        .flatten()
                        .firstOrNull { it.media?.id == mediaId }
                val current = existing?.progress ?: 0
                val progress = maxOf(current, episode)
                val status =
                    when {
                        totalEpisodes != null && totalEpisodes > 0 && progress >= totalEpisodes -> AlStatus.COMPLETED
                        existing?.status == AlStatus.COMPLETED.raw && progress >= (totalEpisodes ?: Int.MAX_VALUE) -> AlStatus.COMPLETED
                        else -> AlStatus.CURRENT
                    }
                client.saveEntry(token, mediaId, status, progress, null)
                refreshLists()
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }

    fun logout() {
        auth.logout()
        _viewer.value = null
        _lists.value = emptyMap()
        _error.value = null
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
