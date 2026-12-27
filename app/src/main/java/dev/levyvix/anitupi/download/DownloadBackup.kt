package dev.levyvix.anitupi.download

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import dev.levyvix.anitupi.data.net.Http
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import android.util.Base64 as AndroidBase64

private fun safeFilePart(value: String): String = value.replace(Regex("[^A-Za-z0-9._-]"), "_")

@Serializable
private data class DownloadBackupManifest(
    val version: Int = 1,
    val id: String,
    val uri: String,
    val mimeType: String = "",
    val customCacheKey: String? = null,
    val dataBase64: String = "",
    val createdAt: Long = 0,
    val keys: List<String> = emptyList(),
    val spans: List<DownloadBackupSpan> = emptyList(),
)

@Serializable
private data class DownloadBackupSpan(
    val key: String,
    val position: Long,
    val length: Long,
    val entry: String,
)

/** Persists cache keys that belong to a download so they can be backed up later. */
@OptIn(UnstableApi::class)
object DownloadKeyStore {
    private val cache = ConcurrentHashMap<String, MutableSet<String>>()

    @Synchronized
    fun record(
        context: Context,
        downloadId: String,
        key: String,
    ) {
        val keys = keysFor(context, downloadId)
        if (!keys.add(key)) return
        runCatching {
            val file = keyFile(context, downloadId)
            file.parentFile?.mkdirs()
            FileOutputStream(file, true).bufferedWriter().use { it.appendLine(key) }
        }
    }

    @Synchronized
    fun keys(
        context: Context,
        downloadId: String,
    ): Set<String> = keysFor(context, downloadId).toSet()

    @Synchronized
    fun write(
        context: Context,
        downloadId: String,
        keys: Collection<String>,
    ) {
        val merged = keys.toMutableSet()
        cache[downloadId] = merged
        runCatching {
            val file = keyFile(context, downloadId)
            file.parentFile?.mkdirs()
            file.writeText(merged.joinToString("\n"))
        }
    }

    @Synchronized
    fun delete(
        context: Context,
        downloadId: String,
    ) {
        cache.remove(downloadId)
        runCatching { keyFile(context, downloadId).delete() }
    }

    private fun keysFor(
        context: Context,
        downloadId: String,
    ): MutableSet<String> =
        cache.getOrPut(downloadId) {
            runCatching {
                keyFile(context, downloadId)
                    .takeIf { it.exists() }
                    ?.readLines()
                    ?.filter { it.isNotBlank() }
                    ?.toMutableSet()
                    ?: mutableSetOf()
            }.getOrDefault(mutableSetOf())
        }

    private fun keyFile(
        context: Context,
        downloadId: String,
    ): File =
        File(
            File(context.filesDir, "download_keys"),
            "${safeFilePart(downloadId)}.keys",
        )
}

/** Backs up completed episode downloads under Downloads/ani-tupi/downloads. */
@OptIn(UnstableApi::class)
object DownloadBackup {
    private const val BACKUP_FOLDER = "ani-tupi"
    private const val BACKUP_SUBFOLDER = "downloads"
    private const val MIME_ZIP = "application/zip"
    private const val FILE_PREFIX = "ani-tupi-"
    private const val MANIFEST_ENTRY = "manifest.json"
    private const val TAG = "DownloadBackup"
    private const val PREFS = "ani_tupi"
    private const val KEY_TREE_URI = "downloads_backup_tree_uri"

    private val mutex = Mutex()

    suspend fun backup(
        context: Context,
        cache: SimpleCache,
        download: Download,
        keys: Set<String>,
        overwrite: Boolean = true,
    ): Boolean =
        mutex.withLock {
            backupLocked(context, cache, download, keys, overwrite)
        }

    suspend fun backupExistingIfMissing(
        context: Context,
        cache: SimpleCache,
        downloads: List<Download>,
    ) {
        backupMissing(context, cache, downloads)
    }

    /** Exports completed downloads that still have no backup file; returns how many were created. */
    suspend fun backupMissing(
        context: Context,
        cache: SimpleCache,
        downloads: List<Download>,
    ): Int {
        var created = 0
        for (download in downloads) {
            if (download.state != Download.STATE_COMPLETED) continue
            mutex.withLock {
                val written =
                    runCatching {
                        if (hasBackup(context, download.request.id)) return@runCatching false
                        val keys =
                            DownloadKeyStore
                                .keys(context, download.request.id)
                                .ifEmpty { discoverLegacyKeys(cache, download) }
                        DownloadKeyStore.write(context, download.request.id, keys)
                        backupLocked(context, cache, download, keys, overwrite = false)
                    }.getOrDefault(false)
                if (written) created++
            }
        }
        return created
    }

    suspend fun delete(
        context: Context,
        downloadId: String,
    ) {
        mutex.withLock {
            runCatching { deleteBackupFile(context, "$FILE_PREFIX${safeFilePart(downloadId)}.zip") }
        }
    }

    suspend fun restore(
        context: Context,
        cache: SimpleCache,
        databaseProvider: DatabaseProvider,
        onRestored: (DownloadRequest) -> Unit,
    ) {
        mutex.withLock {
            runCatching {
                val index = DefaultDownloadIndex(databaseProvider)
                val existing = mutableSetOf<String>()
                runCatching {
                    index.getDownloads().use { cursor ->
                        while (cursor.moveToNext()) existing.add(cursor.download.request.id)
                    }
                }
                val backups = listBackups(context)
                android.util.Log.i(TAG, "restore: ${backups.size} backup(s) encontrados")
                for (stored in backups) {
                    runCatching {
                        stored.open()?.use { input ->
                            restoreOne(context, input, cache, index, existing, onRestored)
                        } ?: android.util.Log.w(TAG, "restore: não foi possível abrir backup")
                    }.onFailure {
                        android.util.Log.w(TAG, "restore: falhou ao restaurar backup", it)
                    }
                }
            }.onFailure {
                android.util.Log.w(TAG, "restore: falhou ao listar backups", it)
            }
        }
    }

    suspend fun restoreFromTree(
        context: Context,
        treeUri: Uri,
        cache: SimpleCache,
        databaseProvider: DatabaseProvider,
        onRestored: (DownloadRequest) -> Unit,
    ): Int {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putString(KEY_TREE_URI, treeUri.toString()) }
        var restored = 0
        mutex.withLock {
            runCatching {
                val index = DefaultDownloadIndex(databaseProvider)
                val existing = mutableSetOf<String>()
                runCatching {
                    index.getDownloads().use { cursor ->
                        while (cursor.moveToNext()) existing.add(cursor.download.request.id)
                    }
                }
                val documents = listTreeBackups(context, treeUri)
                android.util.Log.i(TAG, "restoreFromTree: ${documents.size} backup(s) encontrados")
                for (document in documents) {
                    runCatching {
                        context.contentResolver.openInputStream(document.uri)?.use { input ->
                            if (restoreOne(context, input, cache, index, existing, onRestored)) restored++
                        }
                    }.onFailure {
                        android.util.Log.w(TAG, "restoreFromTree: falhou ao restaurar backup", it)
                    }
                }
            }.onFailure {
                android.util.Log.w(TAG, "restoreFromTree: falhou ao listar backups", it)
            }
        }
        return restored
    }

    fun hasBackup(
        context: Context,
        downloadId: String,
    ): Boolean {
        val name = "$FILE_PREFIX${safeFilePart(downloadId)}.zip"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            findDownloadUris(context, name).isNotEmpty()
        } else {
            legacyBackupDir()?.let { File(it, name).exists() } ?: false
        }
    }

    private fun backupLocked(
        context: Context,
        cache: SimpleCache,
        download: Download,
        keys: Set<String>,
        overwrite: Boolean,
    ): Boolean =
        runCatching {
            val id = download.request.id
            if (!overwrite && hasBackup(context, id)) return@runCatching false
            val allKeys = keys.toMutableSet()
            val rootKey = download.request.customCacheKey ?: download.request.uri.toString()
            allKeys.add(rootKey)
            val entries = mutableListOf<Pair<DownloadBackupSpan, File>>()
            val spans = mutableListOf<DownloadBackupSpan>()
            for (key in allKeys) {
                val cachedSpans =
                    runCatching { cache.getCachedSpans(key) }
                        .getOrNull()
                        .orEmpty()
                        .sortedBy { it.position }
                for (span in cachedSpans) {
                    val file = span.file ?: continue
                    if (!span.isCached || !file.exists() || file.length() <= 0) continue
                    val length = file.length()
                    val entry = "spans/${entries.size}"
                    val backupSpan = DownloadBackupSpan(key, span.position, length, entry)
                    spans.add(backupSpan)
                    entries.add(backupSpan to file)
                }
            }
            if (spans.isEmpty()) return@runCatching false
            val manifest =
                DownloadBackupManifest(
                    id = id,
                    uri = download.request.uri.toString(),
                    mimeType = download.request.mimeType.orEmpty(),
                    customCacheKey = download.request.customCacheKey,
                    dataBase64 =
                        AndroidBase64.encodeToString(
                            download.request.data ?: ByteArray(0),
                            AndroidBase64.NO_WRAP,
                        ),
                    createdAt = download.startTimeMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    keys = allKeys.toList(),
                    spans = spans,
                )
            val finalName = "$FILE_PREFIX${safeFilePart(id)}.zip"
            val tempName = "$finalName.tmp"
            val target = createBackupTarget(context, tempName, finalName) ?: return@runCatching false
            try {
                ZipOutputStream(BufferedOutputStream(target.stream)).use { zip ->
                    zip.setLevel(Deflater.NO_COMPRESSION)
                    zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
                    zip.write(Http.json.encodeToString(DownloadBackupManifest.serializer(), manifest).toByteArray())
                    zip.closeEntry()
                    for ((span, file) in entries) {
                        zip.putNextEntry(ZipEntry(span.entry))
                        file.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                zip.write(buffer, 0, read)
                            }
                        }
                        zip.closeEntry()
                    }
                }
                target.finish()
            } catch (_: Exception) {
                runCatching { target.abort() }
                return@runCatching false
            }
            true
        }.getOrDefault(false)

    private fun restoreOne(
        context: Context,
        input: InputStream,
        cache: SimpleCache,
        index: DefaultDownloadIndex,
        existing: MutableSet<String>,
        onRestored: (DownloadRequest) -> Unit,
    ): Boolean {
        var manifest: DownloadBackupManifest? = null
        var spansByEntry: Map<String, DownloadBackupSpan> = emptyMap()
        var restoredAll = true
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            var entry = zip.nextEntry
            if (entry?.name == MANIFEST_ENTRY) {
                val bytes = readAllBytes(zip, 256 * 1024)
                manifest =
                    Http.json.decodeFromString(
                        DownloadBackupManifest.serializer(),
                        String(bytes, Charsets.UTF_8),
                    )
                spansByEntry = manifest?.spans?.associateBy { it.entry }.orEmpty()
                entry = zip.nextEntry
            }
            val currentManifest = manifest ?: return false
            if (existing.contains(currentManifest.id)) return false
            val sink = CacheDataSink(cache, CacheDataSink.DEFAULT_FRAGMENT_SIZE)
            while (entry != null) {
                val span = spansByEntry[entry.name]
                if (span != null && span.length > 0) {
                    val alreadyCached =
                        runCatching {
                            cache.getCachedSpans(span.key).any {
                                it.isCached && it.position == span.position && it.length >= span.length
                            }
                        }.getOrDefault(false)
                    if (!alreadyCached) {
                        val spec =
                            DataSpec
                                .Builder()
                                .setUri(span.key)
                                .setKey(span.key)
                                .setPosition(span.position)
                                .setLength(span.length)
                                .build()
                        val hole = cache.startReadWrite(span.key, span.position, span.length)
                        try {
                            sink.open(spec)
                            var remaining = span.length
                            val buffer = ByteArray(64 * 1024)
                            try {
                                while (remaining > 0) {
                                    val read = zip.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                                    if (read < 0) {
                                        restoredAll = false
                                        break
                                    }
                                    sink.write(buffer, 0, read)
                                    remaining -= read
                                }
                            } finally {
                                sink.close()
                            }
                        } finally {
                            cache.releaseHoleSpan(hole)
                        }
                        if (!restoredAll) cache.removeResource(span.key)
                    }
                }
                entry = zip.nextEntry
            }
        }
        val m = manifest ?: return false
        if (!restoredAll || existing.contains(m.id)) return false
        val data =
            if (m.dataBase64.isEmpty()) {
                null
            } else {
                AndroidBase64.decode(m.dataBase64, AndroidBase64.NO_WRAP)
            }
        val builder = DownloadRequest.Builder(m.id, m.uri.toUri())
        if (m.mimeType.isNotEmpty()) builder.setMimeType(m.mimeType)
        if (!m.customCacheKey.isNullOrEmpty()) builder.setCustomCacheKey(m.customCacheKey)
        if (data != null) builder.setData(data)
        val request = builder.build()
        val contentLength = m.spans.sumOf { it.length }
        val download =
            Download(
                request,
                Download.STATE_COMPLETED,
                m.createdAt,
                System.currentTimeMillis(),
                contentLength,
                Download.STOP_REASON_NONE,
                Download.FAILURE_REASON_NONE,
            )
        index.putDownload(download)
        existing.add(m.id)
        DownloadKeyStore.write(context, m.id, m.keys)
        onRestored(request)
        return true
    }

    private fun discoverLegacyKeys(
        cache: SimpleCache,
        download: Download,
    ): Set<String> {
        val request = download.request
        val root = request.customCacheKey ?: request.uri.toString()
        val allKeys =
            runCatching { cache.getKeys() }
                .getOrDefault(emptySet())
                .toSet()
        val found = LinkedHashSet<String>()
        if (allKeys.contains(root)) found.add(root)
        val isHls =
            request.mimeType == MimeTypes.APPLICATION_M3U8 ||
                root.contains(".m3u8", ignoreCase = true)
        if (isHls) {
            val visited = mutableSetOf<String>()

            fun parse(
                manifestKey: String,
                depth: Int,
            ) {
                if (depth > 6 || !visited.add(manifestKey)) return
                val bytes = readCachedContent(cache, manifestKey) ?: return
                val text = String(bytes, Charsets.UTF_8)
                if (!text.contains("#EXTM3U")) return
                val references = mutableListOf<String>()
                for (rawLine in text.lineSequence()) {
                    val line = rawLine.trim()
                    if (line.isEmpty()) continue
                    if (!line.startsWith("#")) {
                        references.add(line)
                    } else {
                        Regex("URI=\"([^\"]+)\"").findAll(line).forEach { match ->
                            references.add(match.groupValues[1])
                        }
                    }
                }
                for (ref in references) {
                    val resolved = resolveUri(manifestKey, ref) ?: continue
                    if (allKeys.contains(resolved)) found.add(resolved)
                    if (isHlsManifest(cache, resolved)) parse(resolved, depth + 1)
                }
            }
            parse(root, 0)
        }
        if (found.size <= 1) {
            val start = download.startTimeMs.takeIf { it > 0 }
            val end = download.updateTimeMs.takeIf { it > 0 }
            if (start != null && end != null && end >= start) {
                val from = start - 5_000
                val to = end + 5_000
                for (key in allKeys) {
                    val touched =
                        runCatching { cache.getCachedSpans(key) }
                            .getOrNull()
                            .orEmpty()
                            .any { it.lastTouchTimestamp in from..to }
                    if (touched) found.add(key)
                }
            }
        }
        if (found.isEmpty() && allKeys.contains(root)) found.add(root)
        return found
    }

    private fun readAllBytes(
        input: InputStream,
        limit: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun readCachedContent(
        cache: SimpleCache,
        key: String,
        maxBytes: Int = 2 * 1024 * 1024,
    ): ByteArray? =
        runCatching {
            val spans = cache.getCachedSpans(key).sortedBy { it.position }
            if (spans.isEmpty()) return null
            val out = ByteArrayOutputStream()
            var expected = 0L
            for (span in spans) {
                val file = span.file ?: continue
                if (!span.isCached || !file.exists()) continue
                if (span.position > expected) break
                val offset = (expected - span.position).coerceAtLeast(0L)
                file.inputStream().use { input ->
                    var skipped = 0L
                    while (skipped < offset) {
                        val skip = input.skip(offset - skipped)
                        if (skip <= 0) break
                        skipped += skip
                    }
                    val remaining = maxBytes - out.size()
                    if (remaining <= 0) return out.toByteArray()
                    val buffer = ByteArray(8 * 1024)
                    var left = minOf(span.length - offset, remaining.toLong())
                    while (left > 0) {
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        left -= read
                    }
                }
                expected = maxOf(expected, span.position + span.length)
            }
            out.toByteArray()
        }.getOrNull()

    private fun isHlsManifest(
        cache: SimpleCache,
        key: String,
    ): Boolean {
        if (key.contains(".m3u8", ignoreCase = true) || key.contains(".m3u", ignoreCase = true)) return true
        return runCatching {
            val span = cache.getCachedSpans(key).sortedBy { it.position }.firstOrNull() ?: return false
            val file = span.file ?: return false
            if (!span.isCached || !file.exists()) return false
            file.inputStream().use { input ->
                val buffer = ByteArray(16)
                val read = input.read(buffer)
                read >= 7 && String(buffer, 0, 7, Charsets.UTF_8) == "#EXTM3U"
            }
        }.getOrDefault(false)
    }

    private fun resolveUri(
        base: String,
        ref: String,
    ): String? =
        runCatching {
            java.net
                .URI(base)
                .resolve(ref.trim())
                .toString()
        }.getOrNull()

    private fun listBackups(context: Context): List<StoredBackup> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val projection =
                arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                )
            val selection =
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND " +
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
            val args =
                arrayOf(
                    "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_FOLDER/$BACKUP_SUBFOLDER/%",
                    "$FILE_PREFIX%.zip",
                )
            return runCatching {
                resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(0)
                            val name = cursor.getString(1) ?: continue
                            if (!name.startsWith(FILE_PREFIX) || !name.endsWith(".zip")) continue
                            val uri = android.content.ContentUris.withAppendedId(collection, id)
                            add(
                                StoredBackup {
                                    runCatching { resolver.openInputStream(uri) }.getOrNull()
                                },
                            )
                        }
                    }
                } ?: emptyList()
            }.getOrDefault(emptyList())
        }
        val dir = legacyBackupDir() ?: return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && it.name.startsWith(FILE_PREFIX) && it.name.endsWith(".zip") }
            .map { file ->
                StoredBackup { runCatching { file.inputStream() }.getOrNull() }
            }
    }

    private fun deleteBackupFile(
        context: Context,
        name: String,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            findDownloadUris(context, name).forEach { uri ->
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        } else {
            legacyBackupDir()?.let { dir ->
                File(dir, name).delete()
                File(dir, "$name.tmp").delete()
            }
        }
        deleteFromStoredTree(context, name)
    }

    private fun listTreeBackups(
        context: Context,
        treeUri: Uri,
    ): List<TreeDocument> {
        val resolver = context.contentResolver
        val result = mutableListOf<TreeDocument>()
        val pending = ArrayDeque<String>()
        val rootId =
            runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .getOrNull() ?: return emptyList()
        pending.add(rootId)
        var visited = 0
        while (pending.isNotEmpty() && visited < 5_000) {
            val parent = pending.removeLast()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parent)
            visited++
            val cursor =
                runCatching {
                    resolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE,
                        ),
                        null,
                        null,
                        null,
                    )
                }.getOrNull() ?: continue
            cursor.use {
                while (it.moveToNext()) {
                    val documentId = it.getString(0) ?: continue
                    val name = it.getString(1).orEmpty()
                    val mime = it.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.add(documentId)
                    } else if (name.startsWith(FILE_PREFIX) && name.endsWith(".zip")) {
                        result.add(
                            TreeDocument(
                                name = name,
                                uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId),
                            ),
                        )
                    }
                }
            }
        }
        return result
    }

    private fun deleteFromStoredTree(
        context: Context,
        name: String,
    ) {
        val treeUri =
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_TREE_URI, null)
                ?.toUri()
                ?: return
        listTreeBackups(context, treeUri)
            .filter { it.name == name }
            .forEach { document ->
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, document.uri) }
            }
    }

    private fun findDownloadUris(
        context: Context,
        displayNameValue: String,
    ): List<Uri> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val selection =
            "${MediaStore.Downloads.RELATIVE_PATH} = ? AND " +
                "${MediaStore.Downloads.DISPLAY_NAME} = ?"
        val args =
            arrayOf(
                "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_FOLDER/$BACKUP_SUBFOLDER/",
                displayNameValue,
            )
        return runCatching {
            resolver.query(collection, arrayOf(MediaStore.Downloads._ID), selection, args, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)))
                    }
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun createBackupTarget(
        context: Context,
        tempName: String,
        finalName: String,
    ): BackupTarget? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            findDownloadUris(context, tempName).forEach { uri ->
                runCatching { resolver.delete(uri, null, null) }
            }
            val values =
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, tempName)
                    put(MediaStore.Downloads.MIME_TYPE, MIME_ZIP)
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_FOLDER/$BACKUP_SUBFOLDER",
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            val stream =
                resolver.openOutputStream(uri) ?: run {
                    runCatching { resolver.delete(uri, null, null) }
                    return null
                }
            BackupTarget(
                stream = stream,
                finish = {
                    val done = ContentValues()
                    done.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, done, null, null)
                    deleteBackupFile(context, finalName)
                    val finalValues = ContentValues()
                    finalValues.put(MediaStore.Downloads.DISPLAY_NAME, finalName)
                    resolver.update(uri, finalValues, null, null)
                },
                abort = { runCatching { resolver.delete(uri, null, null) } },
            )
        } else {
            val dir = legacyBackupDir() ?: return null
            if (!dir.exists() && !dir.mkdirs()) return null
            val temp = File(dir, tempName)
            val final = File(dir, finalName)
            val stream = runCatching { FileOutputStream(temp) }.getOrNull() ?: return null
            BackupTarget(
                stream = stream,
                finish = {
                    runCatching {
                        final.delete()
                        temp.renameTo(final)
                    }
                },
                abort = { runCatching { temp.delete() } },
            )
        }

    @Suppress("DEPRECATION")
    private fun legacyBackupDir(): File? =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "$BACKUP_FOLDER/$BACKUP_SUBFOLDER",
        )

    private data class BackupTarget(
        val stream: OutputStream,
        val finish: () -> Unit,
        val abort: () -> Unit,
    )

    private fun interface StoredBackup {
        fun open(): InputStream?
    }

    private data class TreeDocument(
        val name: String,
        val uri: Uri,
    )
}
