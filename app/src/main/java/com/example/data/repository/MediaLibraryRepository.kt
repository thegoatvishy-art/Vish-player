package com.example.data.repository

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.FavouriteTrackDao
import com.example.data.local.FavouriteTrackEntity
import com.example.data.local.PlaybackHistoryDao
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.SafFolderDao
import com.example.data.local.SafFolderEntity
import com.example.data.local.SavedStreamDao
import com.example.data.local.SavedStreamEntity
import com.example.data.local.VishDatabase
import com.example.data.model.AudioItem
import com.example.data.model.FileActionResult
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsStatus
import com.example.data.model.ParsedLyrics
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoPropertiesInfo
import com.example.player.LrcParser
import com.example.player.LyricsEngine
import com.example.player.LyricsFetchResult
import com.example.player.LyricsQueryBuilder
import com.example.player.TtmlLyricsParser
import com.example.util.FileManagementUtils
import com.example.util.FormatUtils
import com.example.util.RenameValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class MediaLibraryRepository(
    private val context: Context,
    private val historyDao: PlaybackHistoryDao,
    private val safFolderDao: SafFolderDao,
    private val savedStreamDao: SavedStreamDao = VishDatabase.getInstance(context).savedStreamDao(),
    private val favouriteTrackDao: FavouriteTrackDao = VishDatabase.getInstance(context).favouriteTrackDao()
) {
    private data class CachedVideoMeta(
        val signature: String,
        val durationMs: Long,
        val width: Int,
        val height: Int
    )

    private val metadataCache = ConcurrentHashMap<String, CachedVideoMeta>()

    private val supportedVideoExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m4v",
        "3gp", "mpeg", "mpg", "wmv", "ogv", "m2ts", "mts", "vob"
    )

    val recentHistory: Flow<List<PlaybackHistoryEntity>> = historyDao.observeRecentHistory()
    val allHistory: Flow<List<PlaybackHistoryEntity>> = historyDao.observeAllHistory()
    val safFolders: Flow<List<SafFolderEntity>> = safFolderDao.observeFolders()
    val savedStreams: Flow<List<SavedStreamEntity>> = savedStreamDao.observeStreams()
    val favouriteUris: Flow<List<String>> = favouriteTrackDao.observeFavouriteUris()

    suspend fun addSafFolder(treeUri: Uri): SafFolderEntity? = withContext(Dispatchers.IO) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        } catch (_: SecurityException) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Provider does not allow persistable permissions; still index in session.
            }
        }
        val docFile = DocumentFile.fromTreeUri(context, treeUri)
        val displayName = docFile?.name?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "Video Folder"
        val entity = SafFolderEntity(
            treeUri = treeUri.toString(),
            displayName = displayName
        )
        safFolderDao.upsert(entity)
        entity
    }

    suspend fun removeSafFolder(treeUriString: String) = withContext(Dispatchers.IO) {
        safFolderDao.deleteByUri(treeUriString)
        try {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(treeUriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
            // Ignore if already released
        }
    }

    suspend fun scanVideoFolders(): List<VideoFolder> = withContext(Dispatchers.IO) {
        val foldersById = LinkedHashMap<String, MutableList<VideoItem>>()
        val folderNames = HashMap<String, String>()
        val folderTreeUris = HashMap<String, String?>()

        // 1. Scan zero-permission app-accessible MediaStore videos safely
        scanMediaStoreVideos().forEach { video ->
            foldersById.getOrPut(video.folderId) { mutableListOf() }.add(video)
            folderNames[video.folderId] = video.folderName
            folderTreeUris.putIfAbsent(video.folderId, null)
        }

        // 2. Scan persisted Storage Access Framework (SAF) folders
        val persistedFolders = safFolderDao.getFolders()
        for (safFolder in persistedFolders) {
            val treeUri = Uri.parse(safFolder.treeUri)
            val discovered = scanSafTree(treeUri, safFolder.displayName)
            if (discovered.isEmpty()) {
                val emptyId = "saf:${safFolder.treeUri}"
                foldersById.putIfAbsent(emptyId, mutableListOf())
                folderNames[emptyId] = safFolder.displayName
                folderTreeUris[emptyId] = safFolder.treeUri
            } else {
                discovered.forEach { video ->
                    foldersById.getOrPut(video.folderId) { mutableListOf() }.add(video)
                    folderNames[video.folderId] = video.folderName
                    folderTreeUris.putIfAbsent(video.folderId, safFolder.treeUri)
                }
            }
        }

        val seenUris = HashSet<String>()
        val result = foldersById.map { (id, videos) ->
            val deduped = videos.distinctBy { it.uri }
            deduped.forEach { seenUris.add(it.uri) }
            VideoFolder(
                id = id,
                name = folderNames[id] ?: "Videos",
                treeUri = folderTreeUris[id],
                videos = deduped,
                previewUri = deduped.firstOrNull()?.uri
            )
        }
        // Prune removed/deleted files from the in-memory metadata cache without re-reading unchanged entries
        metadataCache.keys.retainAll(seenUris)
        result
    }

    private fun scanMediaStoreVideos(): List<VideoItem> {
        val result = mutableListOf<VideoItem>()
        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.BUCKET_ID)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Video.Media.IS_PENDING} = 0 AND ${MediaStore.Video.Media.SIZE} > 0"
        } else {
            "${MediaStore.Video.Media.SIZE} > 0"
        }

        try {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1

                if (idCol < 0) return result

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(collectionUri, id)
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val safeDisplayName = displayName?.takeIf { it.isNotBlank() } ?: "Video $id"
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val fallbackFolder = relPath
                        ?.trimEnd('/')
                        ?.substringAfterLast('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: "Internal Storage"
                    val bucketName = (if (bucketNameCol >= 0) cursor.getString(bucketNameCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: fallbackFolder
                    val bucketId = (if (bucketIdCol >= 0) cursor.getString(bucketIdCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: bucketName.lowercase(Locale.US)
                    val ext = safeDisplayName.substringAfterLast('.', "").uppercase(Locale.US)

                    result.add(
                        VideoItem(
                            uri = contentUri.toString(),
                            title = safeDisplayName.substringBeforeLast('.').ifBlank { safeDisplayName },
                            folderId = "ms:$bucketId",
                            folderName = bucketName,
                            durationMs = if (durationCol >= 0) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L,
                            sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L,
                            width = if (widthCol >= 0) cursor.getInt(widthCol).coerceAtLeast(0) else 0,
                            height = if (heightCol >= 0) cursor.getInt(heightCol).coerceAtLeast(0) else 0,
                            dateModifiedSec = if (dateCol >= 0) cursor.getLong(dateCol).coerceAtLeast(0L) else 0L,
                            mimeType = (if (mimeCol >= 0) cursor.getString(mimeCol) else null) ?: "video/*",
                            extension = ext,
                            isOnline = false
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Scoped storage or restricted provider: return safely accessible entries.
        }
        return result
    }

    private fun scanSafTree(treeUri: Uri, rootFolderName: String): List<VideoItem> {
        val result = mutableListOf<VideoItem>()
        try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            scanSafDirectoryRecursive(
                treeUri = treeUri,
                documentId = rootDocId,
                folderId = "saf:$treeUri:$rootDocId",
                folderName = rootFolderName,
                depth = 0,
                maxDepth = 3,
                output = result
            )
        } catch (_: Exception) {
            // Folder permission revoked or folder moved
        }
        return result
    }

    private fun scanSafDirectoryRecursive(
        treeUri: Uri,
        documentId: String,
        folderId: String,
        folderName: String,
        depth: Int,
        maxDepth: Int,
        output: MutableList<VideoItem>
    ) {
        if (depth > maxDepth) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val dateIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "Video" else "Video"
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val lastModMs = if (dateIdx >= 0) cursor.getLong(dateIdx).coerceAtLeast(0L) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (!name.startsWith(".")) {
                            scanSafDirectoryRecursive(
                                treeUri = treeUri,
                                documentId = childId,
                                folderId = "saf:$treeUri:$childId",
                                folderName = name,
                                depth = depth + 1,
                                maxDepth = maxDepth,
                                output = output
                            )
                        }
                    } else if (isVideoFile(name, mime)) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        val uriStr = docUri.toString()
                        val meta = extractOrGetCachedMetadata(docUri, uriStr, size, lastModMs)
                        val ext = name.substringAfterLast('.', "").uppercase(Locale.US)
                        output.add(
                            VideoItem(
                                uri = uriStr,
                                title = name.substringBeforeLast('.').ifBlank { name },
                                folderId = folderId,
                                folderName = folderName,
                                durationMs = meta.durationMs,
                                sizeBytes = size,
                                width = meta.width,
                                height = meta.height,
                                dateModifiedSec = lastModMs / 1000L,
                                mimeType = mime.ifBlank { "video/*" },
                                extension = ext,
                                isOnline = false
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Skip unreadable directory entries cleanly
        }
    }

    private fun isVideoFile(name: String, mime: String): Boolean {
        if (mime.startsWith("video/", ignoreCase = true)) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in supportedVideoExtensions
    }

    private fun extractOrGetCachedMetadata(
        uri: Uri,
        uriKey: String,
        sizeBytes: Long = 0L,
        lastModifiedMs: Long = 0L
    ): CachedVideoMeta {
        val signature = "$sizeBytes:$lastModifiedMs"
        metadataCache[uriKey]?.takeIf { it.signature == signature }?.let { return it }
        var duration = 0L
        var width = 0
        var height = 0
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        val meta = CachedVideoMeta(signature, duration, width, height)
        metadataCache[uriKey] = meta
        return meta
    }

    // --- File Management: Rename, Delete, Properties ---

    suspend fun renameVideo(
        video: VideoItem,
        rawNewName: String,
        siblingVideos: List<VideoItem>
    ): FileActionResult = withContext(Dispatchers.IO) {
        val currentFull = buildFullFileName(video.title, video.extension)
        val siblingFullNames = siblingVideos.map { buildFullFileName(it.title, it.extension) }

        val validation = FileManagementUtils.validateRename(
            rawInput = rawNewName,
            originalExtension = video.extension,
            currentFullFileName = currentFull,
            siblingFullFileNames = siblingFullNames
        )
        if (validation is RenameValidationResult.Invalid) {
            return@withContext FileActionResult.Error(validation.reason)
        }
        val valid = validation as RenameValidationResult.Valid
        val uri = Uri.parse(video.uri)

        try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val renamedUri = DocumentsContract.renameDocument(
                    context.contentResolver,
                    uri,
                    valid.fullFileName
                )
                if (renamedUri != null) {
                    migrateHistoryAfterRename(video.uri, renamedUri.toString(), valid.baseName)
                    metadataCache.remove(video.uri)
                    return@withContext FileActionResult.Success("Renamed to ${valid.fullFileName}")
                }
                return@withContext FileActionResult.Error(
                    "Storage provider refused rename. Re-add this folder with write access."
                )
            }

            // MediaStore URI rename
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, valid.fullFileName)
            }
            val updated = context.contentResolver.update(uri, values, null, null)
            if (updated > 0) {
                migrateHistoryAfterRename(video.uri, video.uri, valid.baseName)
                return@withContext FileActionResult.Success("Renamed to ${valid.fullFileName}")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = pi.intentSender,
                    actionType = "RENAME",
                    targetUri = video.uri,
                    pendingNewName = valid.fullFileName
                )
            }
            FileActionResult.Error("Unable to rename file due to storage restrictions.")
        } catch (sec: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !DocumentsContract.isDocumentUri(context, uri)) {
                try {
                    val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
                    return@withContext FileActionResult.RequiresUserConsent(
                        intentSender = pi.intentSender,
                        actionType = "RENAME",
                        targetUri = video.uri,
                        pendingNewName = valid.fullFileName
                    )
                } catch (_: Exception) {
                }
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = sec.userAction.actionIntent.intentSender,
                    actionType = "RENAME",
                    targetUri = video.uri,
                    pendingNewName = valid.fullFileName
                )
            }
            FileActionResult.Error("Permission denied. Re-grant folder write access to rename this file.")
        } catch (e: Exception) {
            FileActionResult.Error(e.localizedMessage ?: "Rename failed.")
        }
    }

    suspend fun completeMediaStoreRename(uriString: String, fullFileName: String): FileActionResult =
        withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(uriString)
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fullFileName)
                }
                val updated = context.contentResolver.update(uri, values, null, null)
                if (updated > 0) {
                    val base = fullFileName.substringBeforeLast('.').ifBlank { fullFileName }
                    migrateHistoryAfterRename(uriString, uriString, base)
                    FileActionResult.Success("Renamed to $fullFileName")
                } else {
                    FileActionResult.Error("Rename could not be completed.")
                }
            } catch (e: Exception) {
                FileActionResult.Error(e.localizedMessage ?: "Rename failed.")
            }
        }

    suspend fun deleteVideo(video: VideoItem): FileActionResult = withContext(Dispatchers.IO) {
        val uri = Uri.parse(video.uri)
        try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
                if (deleted) {
                    historyDao.deleteByUri(video.uri)
                    metadataCache.remove(video.uri)
                    return@withContext FileActionResult.Success("Deleted ${video.title}")
                }
                return@withContext FileActionResult.Error(
                    "Could not delete file. Re-add this folder with write access."
                )
            }

            // MediaStore deletion
            val rows = context.contentResolver.delete(uri, null, null)
            if (rows > 0) {
                historyDao.deleteByUri(video.uri)
                metadataCache.remove(video.uri)
                return@withContext FileActionResult.Success("Deleted ${video.title}")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = pi.intentSender,
                    actionType = "DELETE",
                    targetUri = video.uri
                )
            }
            FileActionResult.Error("Unable to delete file due to storage restrictions.")
        } catch (sec: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !DocumentsContract.isDocumentUri(context, uri)) {
                try {
                    val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                    return@withContext FileActionResult.RequiresUserConsent(
                        intentSender = pi.intentSender,
                        actionType = "DELETE",
                        targetUri = video.uri
                    )
                } catch (_: Exception) {
                }
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = sec.userAction.actionIntent.intentSender,
                    actionType = "DELETE",
                    targetUri = video.uri
                )
            }
            FileActionResult.Error("Permission denied. Re-grant folder access to delete this file.")
        } catch (e: Exception) {
            FileActionResult.Error(e.localizedMessage ?: "Delete failed.")
        }
    }

    suspend fun inspectVideoProperties(video: VideoItem): VideoPropertiesInfo = withContext(Dispatchers.IO) {
        val uri = Uri.parse(video.uri)
        var videoCodec = "Unknown"
        var audioCodec = "Not detected"
        var width = video.width
        var height = video.height
        var duration = video.durationMs

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoCodec == "Unknown") {
                    videoCodec = FormatUtils.friendlyCodecName(mime)
                    if (width <= 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height <= 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (duration <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                        duration = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                } else if (mime.startsWith("audio/") && audioCodec == "Not detected") {
                    val codecName = FormatUtils.friendlyCodecName(mime)
                    val ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        FormatUtils.formatChannels(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
                    } else ""
                    audioCodec = if (ch.isNotBlank() && ch != "Unknown") "$codecName • $ch" else codecName
                }
            }
        } catch (_: Exception) {
            // Container not supported by platform MediaExtractor (e.g. FLV/TS); fall back to cached metadata
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }

        val fullName = buildFullFileName(video.title, video.extension)
        val formatLabel = buildString {
            if (video.extension.isNotBlank()) append(video.extension.uppercase(Locale.US))
            if (video.mimeType.isNotBlank() && video.mimeType != "video/*") {
                if (isNotEmpty()) append(" • ")
                append(video.mimeType)
            }
            if (isEmpty()) append("Video")
        }

        VideoPropertiesInfo(
            fileName = fullName,
            formatLabel = formatLabel,
            sizeBytes = video.sizeBytes,
            durationMs = duration,
            width = width,
            height = height,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            location = FileManagementUtils.formatReadableLocation(video.uri, video.folderName),
            dateModifiedSec = video.dateModifiedSec
        )
    }

    private fun buildFullFileName(title: String, extension: String): String {
        val ext = extension.trim().trimStart('.').lowercase(Locale.US)
        return if (ext.isNotEmpty() && !title.lowercase(Locale.US).endsWith(".$ext")) {
            "$title.$ext"
        } else title
    }

    private suspend fun migrateHistoryAfterRename(oldUri: String, newUri: String, newTitle: String) {
        val existing = historyDao.getByUri(oldUri) ?: return
        if (oldUri != newUri) {
            historyDao.deleteByUri(oldUri)
        }
        historyDao.upsert(existing.copy(uri = newUri, title = newTitle))
    }

    suspend fun resolveSingleVideoUri(uri: Uri): VideoItem = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }

        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Local Video"
        var size = 0L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    if (sizeIdx >= 0) {
                        size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        } catch (_: Exception) {
        }

        val uriStr = uri.toString()
        val meta = extractOrGetCachedMetadata(uri, uriStr, size, 0L)
        val ext = displayName.substringAfterLast('.', "").uppercase(Locale.US)
        val title = displayName.substringBeforeLast('.').ifBlank { displayName }

        VideoItem(
            uri = uriStr,
            title = title,
            folderId = "opened",
            folderName = "Opened Files",
            durationMs = meta.durationMs,
            sizeBytes = size,
            width = meta.width,
            height = meta.height,
            dateModifiedSec = System.currentTimeMillis() / 1000L,
            mimeType = context.contentResolver.getType(uri) ?: "video/*",
            extension = ext,
            isOnline = false
        )
    }

    suspend fun getSavedHistory(uri: String): PlaybackHistoryEntity? = withContext(Dispatchers.IO) {
        historyDao.getByUri(uri)
    }

    suspend fun savePlaybackProgress(
        uri: String,
        title: String,
        durationMs: Long,
        positionMs: Long,
        width: Int = 0,
        height: Int = 0,
        sizeBytes: Long = 0L,
        isOnline: Boolean = false,
        selectedAudioLanguage: String? = null,
        selectedAudioId: String? = null,
        mediaType: String? = null,
        artist: String = "",
        artworkUri: String? = null
    ) = withContext(Dispatchers.IO) {
        val existing = historyDao.getByUri(uri)
        val cleanedPos = if (durationMs > 0L && positionMs >= durationMs - 2500L) 0L else positionMs.coerceAtLeast(0L)
        val resolvedType = mediaType ?: when {
            isOnline -> PlaybackHistoryEntity.TYPE_STREAM
            existing != null -> existing.mediaType
            else -> PlaybackHistoryEntity.TYPE_VIDEO
        }
        historyDao.upsert(
            PlaybackHistoryEntity(
                uri = uri,
                title = title.ifBlank { existing?.title ?: "Media" },
                durationMs = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L),
                lastPositionMs = cleanedPos,
                sizeBytes = if (sizeBytes > 0L) sizeBytes else (existing?.sizeBytes ?: 0L),
                width = if (width > 0) width else (existing?.width ?: 0),
                height = if (height > 0) height else (existing?.height ?: 0),
                isOnline = isOnline,
                selectedAudioLanguage = selectedAudioLanguage ?: existing?.selectedAudioLanguage,
                selectedAudioId = selectedAudioId ?: existing?.selectedAudioId,
                lastPlayedAtMs = System.currentTimeMillis(),
                mediaType = resolvedType,
                artist = artist.ifBlank { existing?.artist ?: "" },
                artworkUri = artworkUri ?: existing?.artworkUri
            )
        )
    }

    suspend fun deleteHistoryItem(uri: String) = withContext(Dispatchers.IO) {
        historyDao.deleteByUri(uri)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        historyDao.clearAll()
    }

    // --- Audio Library & Online Streams ---

    suspend fun scanAudioTracks(): List<AudioItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<AudioItem>()
        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.IS_MUSIC)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.BUCKET_ID)
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Audio.Media.IS_PENDING} = 0 AND ${MediaStore.Audio.Media.SIZE} > 0"
        } else {
            "${MediaStore.Audio.Media.SIZE} > 0"
        }

        try {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val bucketIdCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_ID)
                } else -1
                val bucketNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1

                if (idCol < 0) return@withContext result

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val duration = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    if (duration <= 0L) continue

                    val contentUri = ContentUris.withAppendedId(collectionUri, id)
                    val displayName = (if (nameCol >= 0) cursor.getString(nameCol) else null)
                        ?.takeIf { it.isNotBlank() } ?: "Audio $id"
                    val rawTitle = (if (titleCol >= 0) cursor.getString(titleCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.').ifBlank { displayName }
                    val rawArtist = (if (artistCol >= 0) cursor.getString(artistCol) else null)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist"
                    val rawAlbum = (if (albumCol >= 0) cursor.getString(albumCol) else null)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Album"
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else -1L
                    val artUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBaseUri, albumId).toString()
                    } else null

                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val fallbackFolder = relPath
                        ?.trimEnd('/')
                        ?.substringAfterLast('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: "Music"
                    val folderName = (if (bucketNameCol >= 0) cursor.getString(bucketNameCol) else null)
                        ?.takeIf { it.isNotBlank() } ?: fallbackFolder
                    val folderId = (if (bucketIdCol >= 0) cursor.getString(bucketIdCol) else null)
                        ?.takeIf { it.isNotBlank() } ?: folderName.lowercase(Locale.US)
                    val ext = displayName.substringAfterLast('.', "").uppercase(Locale.US)

                    result.add(
                        AudioItem(
                            uri = contentUri.toString(),
                            title = rawTitle,
                            artist = rawArtist,
                            album = rawAlbum,
                            albumArtUri = artUri,
                            folderId = "audio:$folderId",
                            folderName = folderName,
                            durationMs = duration,
                            sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L,
                            dateModifiedSec = if (dateCol >= 0) cursor.getLong(dateCol).coerceAtLeast(0L) else 0L,
                            mimeType = (if (mimeCol >= 0) cursor.getString(mimeCol) else null) ?: "audio/*",
                            extension = ext
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        result
    }

    suspend fun resolveSingleAudioUri(uri: Uri): AudioItem = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }

        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Audio Track"
        var size = 0L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    if (sizeIdx >= 0) {
                        size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        } catch (_: Exception) {
        }

        var title = displayName.substringBeforeLast('.').ifBlank { displayName }
        var artist = "Unknown Artist"
        var album = "Opened Files"
        var durationMs = 0L

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }?.let { album = it }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        val ext = displayName.substringAfterLast('.', "").uppercase(Locale.US)
        AudioItem(
            uri = uri.toString(),
            title = title,
            artist = artist,
            album = album,
            folderId = "audio_opened",
            folderName = "Opened Audio",
            durationMs = durationMs,
            sizeBytes = size,
            dateModifiedSec = System.currentTimeMillis() / 1000L,
            mimeType = context.contentResolver.getType(uri) ?: "audio/*",
            extension = ext
        )
    }

    suspend fun recordStreamPlayed(url: String, title: String, protocol: String) =
        withContext(Dispatchers.IO) {
            savedStreamDao.upsert(
                SavedStreamEntity(
                    url = url.trim(),
                    title = title.trim().ifBlank { "Network Stream" },
                    protocol = protocol,
                    lastPlayedAtMs = System.currentTimeMillis()
                )
            )
        }

    suspend fun deleteSavedStream(url: String) = withContext(Dispatchers.IO) {
        savedStreamDao.deleteByUrl(url)
    }

    suspend fun toggleFavourite(uri: String): Boolean = withContext(Dispatchers.IO) {
        if (favouriteTrackDao.isFavourite(uri)) {
            favouriteTrackDao.deleteByUri(uri)
            false
        } else {
            favouriteTrackDao.insert(FavouriteTrackEntity(uri = uri))
            true
        }
    }

    suspend fun loadLyricsFromUri(uri: Uri): ParsedLyrics? = withContext(Dispatchers.IO) {
        try {
            val label = uri.lastPathSegment?.substringAfterLast('/') ?: "External Lyrics"
            val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader().readText()
            } ?: return@withContext null
            val parsed = if (label.endsWith(".ttml", ignoreCase = true) || text.contains("<tt", ignoreCase = true)) {
                TtmlLyricsParser.parse(text, label)
            } else {
                LrcParser.parse(text, label)
            }
            parsed.takeIf { it.lines.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val activeNetwork = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Exception) {
            true
        }
    }

    suspend fun findLyricsForTrack(
        track: AudioItem,
        config: LyricsConfig = LyricsConfig(),
        onPhaseChanged: ((LyricsStatus, String?) -> Unit)? = null
    ): LyricsFetchResult = withContext(Dispatchers.IO) {
        val (embTitle, embArtist, embAlbum) = extractEmbeddedAudioMeta(track)
        val localCandidate = findCompanionLyrics(track)
        val query = LyricsQueryBuilder.build(
            track = track,
            embeddedTitle = embTitle,
            embeddedArtist = embArtist,
            embeddedAlbum = embAlbum
        )
        LyricsEngine.fetchLyrics(
            track = track,
            query = query,
            localCandidate = localCandidate,
            config = config,
            isNetworkAvailable = isNetworkAvailable(),
            onPhaseChanged = onPhaseChanged
        )
    }

    private fun extractEmbeddedAudioMeta(track: AudioItem): Triple<String?, String?, String?> {
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(track.uri)
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val t = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotBlank() }
            val a = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
                ?.trim()?.takeIf { it.isNotBlank() }
            val al = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf { it.isNotBlank() }
            Triple(t, a, al)
        } catch (_: Exception) {
            Triple(null, null, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun findCompanionLyrics(track: AudioItem): ParsedLyrics? = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse(track.uri)
            if (uri.scheme == "file") {
                val mediaFile = uri.path?.let { File(it) }
                if (mediaFile != null) {
                    findSiblingLyricsFile(mediaFile)?.let { return@withContext it }
                }
            }
            @Suppress("DEPRECATION")
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Audio.Media.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (dataCol >= 0 && cursor.moveToFirst()) {
                    val path = cursor.getString(dataCol)
                    if (!path.isNullOrBlank()) {
                        findSiblingLyricsFile(File(path))?.let { return@withContext it }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun findSiblingLyricsFile(mediaFile: File): ParsedLyrics? {
        val parent = mediaFile.parentFile ?: return null
        val base = mediaFile.nameWithoutExtension
        val candidates = listOf(
            File(parent, "$base.ttml"),
            File(parent, "$base.lrc"),
            File(parent, "$base.txt")
        )
        for (file in candidates) {
            if (file.exists() && file.canRead()) {
                val content = file.readText()
                val parsed = if (file.extension.equals("ttml", ignoreCase = true) || content.contains("<tt", ignoreCase = true)) {
                    TtmlLyricsParser.parse(content, file.name)
                } else {
                    LrcParser.parse(content, file.name)
                }
                if (parsed.lines.isNotEmpty()) return parsed
            }
        }
        return null
    }
}
