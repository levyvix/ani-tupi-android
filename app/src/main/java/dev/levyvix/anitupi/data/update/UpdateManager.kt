package dev.levyvix.anitupi.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dev.levyvix.anitupi.BuildConfig
import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.data.repo.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File

@Serializable
data class UpdateAsset(
    val id: Long = 0,
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val url: String = "",
    val size: Long = 0,
)

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<UpdateAsset> = emptyList(),
    val prerelease: Boolean = false,
    val draft: Boolean = false,
)

data class UpdateInfo(
    val tag: String,
    val name: String,
    val notes: String,
    val htmlUrl: String,
    val asset: UpdateAsset,
    val token: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState

    data object Checking : UpdateState

    data class UpToDate(
        val currentVersion: String,
    ) : UpdateState

    data class Available(
        val info: UpdateInfo,
    ) : UpdateState

    data class Downloading(
        val info: UpdateInfo,
        val progress: Float,
    ) : UpdateState

    data class ReadyToInstall(
        val info: UpdateInfo,
        val file: String,
    ) : UpdateState

    data class Failed(
        val message: String,
    ) : UpdateState
}

/**
 * In-app updater: checks the latest GitHub Release of the app repository, downloads
 * the attached APK and hands it to Android's package installer.
 */
class UpdateManager(
    private val context: Context,
    private val settings: SettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** APK waiting for the user to grant "install unknown apps" and come back. */
    private var pendingInstallPath: String? = null

    /** Runs a silent check at most once per day (called when the app opens). */
    fun silentCheckIfDue() {
        val now = System.currentTimeMillis()
        if (now - settings.state.value.lastUpdateCheck < CHECK_INTERVAL_MS) return
        settings.update { it.copy(lastUpdateCheck = now) }
        scope.launch { runCheck(silent = true) }
    }

    suspend fun check() = withContext(Dispatchers.IO) { runCheck(silent = false) }

    private fun runCheck(silent: Boolean) {
        _state.value = UpdateState.Checking
        try {
            val token =
                settings.state.value.githubToken
                    ?.trim()
                    .orEmpty()
            val headers =
                buildMap {
                    put("Accept", "application/vnd.github+json")
                    if (token.isNotEmpty()) put("Authorization", "Bearer $token")
                }
            val text = Http.getText(LATEST_RELEASE_URL, headers = headers, retries = 0)
            val release = Http.json.decodeFromString(GitHubRelease.serializer(), text)
            if (release.draft || release.prerelease) {
                _state.value = UpdateState.Failed("A última release ainda está em rascunho/prévia")
                return
            }
            val asset = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
            if (asset == null) {
                _state.value = UpdateState.Failed("A última release não tem um APK anexado")
                return
            }
            if (isNewer(release.tagName, currentVersion)) {
                _state.value =
                    UpdateState.Available(
                        UpdateInfo(
                            tag = release.tagName,
                            name = release.name.ifBlank { release.tagName },
                            notes = release.body,
                            htmlUrl = release.htmlUrl,
                            asset = asset,
                            token = token,
                        ),
                    )
            } else {
                _state.value = UpdateState.UpToDate(currentVersion)
            }
        } catch (e: Exception) {
            _state.value =
                if (silent) {
                    UpdateState.Idle
                } else {
                    UpdateState.Failed(friendlyError(e))
                }
        }
    }

    private fun friendlyError(e: Exception): String {
        val raw = e.message.orEmpty()
        return if ("404" in raw || "401" in raw || "403" in raw) {
            "Não foi possível acessar as releases. Se o repositório for privado, " +
                "informe um token do GitHub em Ajustes → Atualizações."
        } else {
            "Falha ao verificar atualizações: ${raw.ifBlank { "sem detalhes" }}"
        }
    }

    suspend fun download(info: UpdateInfo): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                _state.value = UpdateState.Downloading(info, 0f)
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val safeTag = info.tag.removePrefix("v").replace(Regex("[^A-Za-z0-9._-]"), "_")
                val file = File(dir, "ani-tupi-android-$safeTag.apk")
                val useApiAsset = info.token.isNotEmpty() && info.asset.id > 0
                val url =
                    if (useApiAsset) {
                        "$REPO_API/releases/assets/${info.asset.id}"
                    } else {
                        info.asset.browserDownloadUrl
                    }
                val request =
                    Request
                        .Builder()
                        .url(url)
                        .header("User-Agent", Http.USER_AGENT)
                        .header(
                            "Accept",
                            if (useApiAsset) "application/octet-stream" else "application/vnd.android.package-archive",
                        ).apply { if (info.token.isNotEmpty()) header("Authorization", "Bearer ${info.token}") }
                        .build()
                Http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw java.io.IOException("HTTP ${response.code} ao baixar o APK")
                    }
                    val body = response.body ?: throw java.io.IOException("Resposta vazia do servidor")
                    val total = body.contentLength().takeIf { it > 0 } ?: info.asset.size
                    var lastEmit = 0L
                    var done = 0L
                    body.byteStream().use { input ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                done += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 120) {
                                    lastEmit = now
                                    val progress =
                                        if (total > 0) {
                                            (done.toFloat() / total).coerceIn(0f, 1f)
                                        } else {
                                            0f
                                        }
                                    _state.value = UpdateState.Downloading(info, progress)
                                }
                            }
                        }
                    }
                }
                _state.value = UpdateState.ReadyToInstall(info, file.absolutePath)
                Result.success(file)
            } catch (e: Exception) {
                _state.value = UpdateState.Failed("Falha no download: ${e.message.orEmpty().ifBlank { "erro desconhecido" }}")
                Result.failure(e)
            }
        }

    /**
     * Opens the package installer. Returns false when the user first needs to grant
     * "install unknown apps" to ani-tupi (the system settings screen is opened).
     */
    fun install(file: File): Boolean =
        try {
            val apkError = downloadedApkError(file)
            if (apkError != null) {
                pendingInstallPath = null
                _state.value = UpdateState.Failed(apkError)
                return false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                pendingInstallPath = file.absolutePath
                val intent =
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                false
            } else {
                pendingInstallPath = null
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent =
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }
        } catch (e: Exception) {
            _state.value =
                UpdateState.Failed(
                    "Não foi possível abrir o instalador: ${e.message.orEmpty().ifBlank { "erro desconhecido" }}",
                )
            false
        }

    /**
     * Checks the downloaded APK before handing it to the system installer. Android refuses
     * updates with a different signing key (typically a local debug build), so explain that
     * instead of letting the installer fail with a generic error.
     */
    private fun downloadedApkError(file: File): String? {
        val pm = context.packageManager
        val flags =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
        val archive =
            pm.getPackageArchiveInfo(file.absolutePath, flags)
                ?: return "O APK baixado está corrompido ou incompleto. Tente baixar novamente."
        if (archive.packageName != context.packageName) {
            return "O APK baixado não corresponde ao ani-tupi."
        }
        val installed =
            try {
                pm.getPackageInfo(context.packageName, flags)
            } catch (_: Exception) {
                return null
            }
        if (archive.longVersionCode < installed.longVersionCode) {
            return "O APK baixado tem uma versão anterior à instalada e não pode ser instalado por cima."
        }
        val archiveSigner = signerCertificate(archive)
        val installedSigner = signerCertificate(installed)
        if (archiveSigner != null && installedSigner != null && !archiveSigner.contentEquals(installedSigner)) {
            return "Este APK foi assinado com uma chave diferente da versão instalada " +
                "(provavelmente uma build local de debug). Desinstale o app uma vez e instale esta " +
                "release; depois as próximas atualizações instalam por cima."
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun signerCertificate(info: android.content.pm.PackageInfo): ByteArray? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo
                ?.apkContentsSigners
                ?.firstOrNull()
                ?.toByteArray()
        } else {
            info.signatures?.firstOrNull()?.toByteArray()
        }

    /**
     * Called when the app returns to foreground. If we sent the user to grant
     * "install unknown apps", installs automatically as soon as the permission is on.
     */
    fun retryPendingInstallIfAllowed(): Boolean {
        val path = pendingInstallPath ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return false
        }
        pendingInstallPath = null
        return install(File(path))
    }

    companion object {
        const val REPO = "levyvix/ani-tupi-android"
        private const val REPO_API = "https://api.github.com/repos/$REPO"
        private const val LATEST_RELEASE_URL = "$REPO_API/releases/latest"
        private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

        private fun compareSemver(
            a: String,
            b: String,
        ): Int {
            val left = a.split('.').map { it.toIntOrNull() ?: 0 }
            val right = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(left.size, right.size)) {
                val diff = (left.getOrNull(i) ?: 0) - (right.getOrNull(i) ?: 0)
                if (diff != 0) return diff
            }
            return 0
        }

        /** True when [remoteTag] (e.g. `v0.1.0-build.12`) is newer than [localVersion]. */
        fun isNewer(
            remoteTag: String,
            localVersion: String,
        ): Boolean {
            val remote = remoteTag.removePrefix("v").trim()
            val local = localVersion.removePrefix("v").trim()
            if (remote == local) return false
            val buildRegex = Regex("-build\\.(\\d+)$")
            val remoteBuild =
                buildRegex
                    .find(remote)
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull()
            val localBuild =
                buildRegex
                    .find(local)
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull()
            val remoteBase = remote.substringBefore("-")
            val localBase = local.substringBefore("-")
            val semverDiff = compareSemver(remoteBase, localBase)
            if (semverDiff != 0) return semverDiff > 0
            // Same base version: a local dev build without build number counts as 0.
            return (remoteBuild ?: 0) > (localBuild ?: 0)
        }
    }
}
