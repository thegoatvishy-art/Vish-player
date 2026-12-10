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
import com.example.data.model.AudioPropertiesInfo
import com.example.data.model.FileActionResult
import com.example.data.model.FolderPropertiesInfo
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsStatus
import com.example.data.model.MultiAudioPropertiesInfo
import com.example.data.model.MultiVideoPropertiesInfo
import com.example.data.model.ParsedLyrics
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoPropertiesInfo
import com.example.player.LrcParser
import com.example.player.LyricsEngine
import com.example.player.LyricsFetchResult
import android.util.LruCache
import androidx.annotation.VisibleForTesting
import com.example.player.LyricsQueryBuilder
import com.example.player.TtmlLyricsParser
import com.example.util.FileManagementUtils
import com.example.util.FormatUtils
import com.example.util.RenameValidationResult
import com.example.util.VishMemoryTrimCoordinator
import com.example.util.VishResourcePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MediaLibraryRepository(
    context: Context,
    private val historyDao: PlaybackHistoryDao,
    private val safFolderDao: SafFolderDao,
    private val savedStreamDao: SavedStreamDao = VishDatabase.getInstance(context).savedStreamDao(),
    private val favouriteTrackDao: FavouriteTrackDao = VishDatabase.getInstance(context).favouriteTrackDao()
) {
    private val context: Context = context.applicationContext ?: context

    private data class CachedVideoMeta(
        val signature: String,
        val durationMs: Long,
        val width: Int,
        val height: Int
    )

    private val metadataCacheLock = Any()
    private val metadataCacheMaxEntries = VishResourcePolicy.currentBudget(this.context)
        .videoMetadataCacheEntries
        .coerceAtLeast(32)
    private val metadataCache = LruCache<String, CachedVideoMeta>(metadataCacheMaxEntries)
    private val metadataTrimListener = VishMemoryTrimCoordinator.TrimListener { retainFraction, _ ->
        trimMetadataCache(retainFraction)
    }

    init {
        VishMemoryTrimCoordinator.registerListener(
            context = this.context,
            key = "media_metadata_cache_${System.identityHashCode(this)}",
            listener = metadataTrimListener
        )
    }

    fun trimMetadataCache(retainFraction: Float) {
        synchronized(metadataCacheLock) {
            if (retainFraction <= 0f) {
                metadataCache.evictAll()
            } else {
                val target = (metadataCache.size() * retainFraction).toInt().coerceAtLeast(0)
                metadataCache.trimToSize(target)
            }
        }
    }

    internal fun metadataCacheSizeForTest(): Int = synchronized(metadataCacheLock) { metadataCache.size() }
    internal fun metadataCacheMaxSizeForTest(): Int = synchronized(metadataCacheLock) { metadataCache.maxSize() }

    companion object {
        private val instanceLock = Any()
        @Volatile
        private var sharedInstance: MediaLibraryRepository? = null
        @Volatile
        private var sharedAppContext: Context? = null

        fun getInstance(context: Context): MediaLibraryRepository {
            val appCtx = context.applicationContext ?: context
            sharedInstance?.let { existing ->
                if (sharedAppContext === appCtx) return existing
            }
            return synchronized(instanceLock) {
                val existing = sharedInstance
                if (existing != null && sharedAppContext === appCtx) {
                    existing
                } else {
                    val db = VishDatabase.getInstance(appCtx)
                    MediaLibraryRepository(
                        appCtx,
                        db.playbackHistoryDao(),
                        db.safFolderDao(),
                        db.savedStreamDao(),
                        db.favouriteTrackDao()
                    ).also {
                        sharedInstance = it
                        sharedAppContext = appCtx
                    }
                }
            }
        }

        @VisibleForTesting
        fun resetInstanceForTest() {
            synchronized(instanceLock) {
                sharedInstance?.trimMetadataCache(0f)
                sharedInstance = null
                sharedAppContext = null
            }
        }
    }

    private val supportedVideoExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m4v",
        "3gp", "3g2", "mpeg", "mpg", "wmv", "ogv", "m2ts", "mts", "m2t", "vob", "asf", "divx"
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

    suspend fun scanVideoFolders(scanHiddenFolders: Boolean = false): List<VideoFolder> = withContext(Dispatchers.IO) {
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
            val discovered = scanSafTree(treeUri, safFolder.displayName, scanHiddenFolders)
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
        // Prune removed/deleted files from the bounded metadata cache without re-reading unchanged entries
        synchronized(metadataCacheLock) {
            val keys = metadataCache.snapshot().keys
            for (k in keys) {
                if (k !in seenUris) {
                    metadataCache.remove(k)
                }
            }
        }
        result
    }

    suspend fun scanSingleVideoFolder(
        folderId: String,
        knownTreeUri: String? = null
    ): VideoFolder? = withContext(Dispatchers.IO) {
        if (folderId.isBlank()) return@withContext null

        if (folderId.startsWith("ms:")) {
            val matched = scanMediaStoreVideos()
                .filter { it.folderId == folderId }
                .distinctBy { it.uri }
            if (matched.isEmpty()) return@withContext null
            return@withContext VideoFolder(
                id = folderId,
                name = matched.first().folderName,
                treeUri = null,
                videos = matched,
                previewUri = matched.first().uri
            )
        }

        if (folderId.startsWith("saf:")) {
            val persisted = safFolderDao.getFolders()
            val matchedSaf = persisted.firstOrNull { entity ->
                knownTreeUri == entity.treeUri ||
                    folderId == "saf:${entity.treeUri}" ||
                    folderId.startsWith("saf:${entity.treeUri}:")
            }
            val resolvedTreeUriStr = matchedSaf?.treeUri ?: knownTreeUri ?: return@withContext null
            val treeUri = runCatching { Uri.parse(resolvedTreeUriStr) }.getOrNull() ?: return@withContext null

            val rootDocId = try {
                DocumentsContract.getTreeDocumentId(treeUri)
            } catch (_: Exception) {
                return@withContext null
            }

            val rootPrefix = "saf:$resolvedTreeUriStr"
            val targetDocId = when {
                folderId == rootPrefix -> rootDocId
                folderId.startsWith("$rootPrefix:") -> folderId.removePrefix("$rootPrefix:").ifBlank { rootDocId }
                else -> rootDocId
            }

            // Verify folder still exists and permission is still granted
            val folderDoc = try {
                if (targetDocId == rootDocId) {
                    DocumentFile.fromTreeUri(context, treeUri)
                } else {
                    DocumentFile.fromSingleUri(
                        context,
                        DocumentsContract.buildDocumentUriUsingTree(treeUri, targetDocId)
                    )
                }
            } catch (_: Exception) {
                null
            }
            if (folderDoc == null || !folderDoc.exists()) {
                return@withContext null
            }

            val resolvedName = folderDoc.name?.takeIf { it.isNotBlank() }
                ?: matchedSaf?.displayName
                ?: "Video Folder"
            val directVideos = mutableListOf<VideoItem>()
            scanSafDirectoryRecursive(
                treeUri = treeUri,
                documentId = targetDocId,
                folderId = folderId,
                folderName = resolvedName,
                depth = 0,
                maxDepth = 0,
                output = directVideos
            )
            val deduped = directVideos.distinctBy { it.uri }
            if (deduped.isEmpty() && targetDocId != rootDocId) {
                // Keep empty subfolder navigable if directory still exists, or let caller decide.
                // Checking direct child query accessibility ensures permission wasn't revoked.
            }
            return@withContext VideoFolder(
                id = folderId,
                name = resolvedName,
                treeUri = resolvedTreeUriStr,
                videos = deduped,
                previewUri = deduped.firstOrNull()?.uri
            )
        }

        null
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
            add(MediaStore.Video.Media.DATE_ADDED)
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
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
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

                            val modifiedSec = if (dateCol >= 0) cursor.getLong(dateCol).coerceAtLeast(0L) else 0L
                            val addedSec = if (dateAddedCol >= 0) {
                                cursor.getLong(dateAddedCol).coerceAtLeast(0L).takeIf { it > 0L } ?: modifiedSec
                            } else {
                                modifiedSec
                            }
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
                                    dateModifiedSec = modifiedSec,
                                    dateAddedSec = addedSec,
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

    private fun scanSafTree(
        treeUri: Uri,
        rootFolderName: String,
        scanHiddenFolders: Boolean = false
    ): List<VideoItem> {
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
                scanHiddenFolders = scanHiddenFolders,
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
        scanHiddenFolders: Boolean = false,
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
                        if (scanHiddenFolders || !name.startsWith(".")) {
                            scanSafDirectoryRecursive(
                                treeUri = treeUri,
                                documentId = childId,
                                folderId = "saf:$treeUri:$childId",
                                folderName = name,
                                depth = depth + 1,
                                maxDepth = maxDepth,
                                scanHiddenFolders = scanHiddenFolders,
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
        synchronized(metadataCacheLock) {
            metadataCache.get(uriKey)?.takeIf { it.signature == signature }?.let { return it }
        }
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
        synchronized(metadataCacheLock) {
            metadataCache.put(uriKey, meta)
        }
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
                    synchronized(metadataCacheLock) { metadataCache.remove(video.uri) }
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
        if (video.isOnline || !video.uri.startsWith("content://", ignoreCase = true)) {
            return@withContext FileActionResult.Error(
                "Cannot delete \"${video.title}\": not a modifiable local file."
            )
        }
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

    suspend fun inspectMultipleVideoProperties(videos: List<VideoItem>): MultiVideoPropertiesInfo =
        withContext(Dispatchers.IO) {
            val formatCounts = videos
                .map { it.extension.ifBlank { "VIDEO" }.uppercase(Locale.US) }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(4)
                .joinToString(", ") { "${it.key} (${it.value})" }
                .ifBlank { "Video" }

            val distinctFolders = videos.map { it.folderName }.filter { it.isNotBlank() }.distinct()
            val locations = when {
                distinctFolders.isEmpty() -> "Device Storage"
                distinctFolders.size == 1 -> "Device Storage / ${distinctFolders.first()}"
                else -> "${distinctFolders.size} folders (${distinctFolders.take(3).joinToString(", ")})"
            }

            MultiVideoPropertiesInfo(
                selectedCount = videos.size,
                totalSizeBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                totalDurationMs = videos.sumOf { it.durationMs.coerceAtLeast(0L) },
                formatsSummary = formatCounts,
                locationsSummary = locations,
                latestModifiedSec = videos.maxOfOrNull { it.dateModifiedSec } ?: 0L,
                fileNamesPreview = videos.take(6).map { buildFullFileName(it.title, it.extension) }
            )
        }

    suspend fun inspectFoldersProperties(folders: List<VideoFolder>): FolderPropertiesInfo =
        withContext(Dispatchers.IO) {
            val allVideos = folders.flatMap { it.videos }.distinctBy { it.uri }
            val hasSaf = folders.any { it.id.startsWith("saf:") || !it.treeUri.isNullOrBlank() }
            val hasMediaStore = folders.any { it.id.startsWith("ms:") }
            val storageLabel = when {
                hasSaf && hasMediaStore -> "Mixed (Device MediaStore & SAF)"
                hasSaf -> "SAF Document Folder"
                else -> "Device MediaStore Folder"
            }
            val formatSummary = allVideos
                .map { it.extension.ifBlank { "VIDEO" }.uppercase(Locale.US) }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(4)
                .joinToString(", ") { "${it.key} (${it.value})" }
                .ifBlank { if (allVideos.isEmpty()) "Empty folder" else "Video" }

            val locationPath = if (folders.size == 1) {
                resolveFolderReadablePath(folders.first())
            } else {
                val sampleNames = folders.take(3).joinToString(", ") { it.name }
                if (folders.size > 3) "$sampleNames, +${folders.size - 3} more" else sampleNames
            }

            FolderPropertiesInfo(
                folderName = if (folders.size == 1) folders.first().name else "${folders.size} Folders Selected",
                folderCount = folders.size,
                locationPath = locationPath,
                videoCount = allVideos.size,
                totalSizeBytes = folders.sumOf { it.totalSizeBytes },
                totalDurationMs = folders.sumOf { it.totalDurationMs },
                lastModifiedSec = folders.maxOfOrNull { it.lastModifiedSec } ?: 0L,
                storageSourceLabel = storageLabel,
                formatSummary = formatSummary
            )
        }

    suspend fun deleteVideos(videos: List<VideoItem>): FileActionResult = withContext(Dispatchers.IO) {
        if (videos.isEmpty()) return@withContext FileActionResult.Error("No videos selected.")
        if (videos.size == 1) return@withContext deleteVideo(videos.first())

        var succeeded = 0
        val failedReasons = mutableListOf<String>()
        val consentUris = mutableListOf<Uri>()
        val consentUriStrings = mutableListOf<String>()
        var api29Consent: RecoverableSecurityException? = null
        var api29TargetUri: String? = null

        for (video in videos) {
            val uri = runCatching { Uri.parse(video.uri) }.getOrNull()
            if (uri == null || video.isOnline) {
                failedReasons.add("${video.title}: Not a deletable local file")
                continue
            }
            try {
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
                    if (deleted) {
                        historyDao.deleteByUri(video.uri)
                        metadataCache.remove(video.uri)
                        succeeded++
                    } else {
                        failedReasons.add("${video.title}: Read-only or SAF write permission missing")
                    }
                } else {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0) {
                        historyDao.deleteByUri(video.uri)
                        metadataCache.remove(video.uri)
                        succeeded++
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        consentUris.add(uri)
                        consentUriStrings.add(video.uri)
                    } else {
                        failedReasons.add("${video.title}: Restricted by storage permissions")
                    }
                }
            } catch (sec: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !DocumentsContract.isDocumentUri(context, uri)) {
                    consentUris.add(uri)
                    consentUriStrings.add(video.uri)
                } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException && api29Consent == null) {
                    api29Consent = sec
                    api29TargetUri = video.uri
                } else {
                    failedReasons.add("${video.title}: Permission denied")
                }
            } catch (e: Exception) {
                failedReasons.add("${video.title}: ${e.localizedMessage ?: "Delete failed"}")
            }
        }

        if (consentUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val pi = MediaStore.createDeleteRequest(context.contentResolver, consentUris)
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = pi.intentSender,
                    actionType = "DELETE_VIDEOS",
                    targetUri = consentUriStrings.first(),
                    targetUris = consentUriStrings,
                    completedCountBeforeConsent = succeeded,
                    failedCountBeforeConsent = failedReasons.size,
                    operationLabel = "Delete ${consentUris.size} video(s)"
                )
            } catch (_: Exception) {
                failedReasons.add("${consentUris.size} MediaStore file(s): Unable to request delete consent")
            }
        } else if (api29Consent != null && api29TargetUri != null) {
            return@withContext FileActionResult.RequiresUserConsent(
                intentSender = api29Consent.userAction.actionIntent.intentSender,
                actionType = "DELETE_VIDEOS",
                targetUri = api29TargetUri,
                targetUris = listOf(api29TargetUri),
                completedCountBeforeConsent = succeeded,
                failedCountBeforeConsent = failedReasons.size,
                operationLabel = "Delete video"
            )
        }

        summarizeBatchResult(
            succeeded = succeeded,
            failed = failedReasons.size,
            itemSingular = "video",
            itemPlural = "videos",
            verbPast = "Deleted",
            failureDetails = failedReasons
        )
    }

    suspend fun renameFolder(
        folder: VideoFolder,
        rawNewName: String,
        siblingFolders: List<VideoFolder>
    ): FileActionResult = withContext(Dispatchers.IO) {
        val validation = FileManagementUtils.validateFolderRename(
            rawInput = rawNewName,
            currentFolderName = folder.name,
            siblingFolderNames = siblingFolders.map { it.name }
        )
        if (validation is RenameValidationResult.Invalid) {
            return@withContext FileActionResult.Error(validation.reason)
        }
        val valid = validation as RenameValidationResult.Valid

        // Case 1: SAF Document Folder (root tree or subfolder)
        if (folder.id.startsWith("saf:") || !folder.treeUri.isNullOrBlank()) {
            val resolved = resolveSafFolderDocument(folder)
                ?: return@withContext FileActionResult.Error(
                    "Folder URI could not be resolved. Re-grant folder access via SAF."
                )
            return@withContext try {
                val docFile = DocumentFile.fromSingleUri(context, resolved.docUri)
                if (docFile != null && !docFile.canWrite()) {
                    return@withContext FileActionResult.Error(
                        "\"${folder.name}\" is read-only. Re-add this folder with write access."
                    )
                }
                val renamedUri = DocumentsContract.renameDocument(
                    context.contentResolver,
                    resolved.docUri,
                    valid.baseName
                )
                if (renamedUri != null) {
                    if (resolved.isRootTree && resolved.persistedTreeUri != null) {
                        safFolderDao.upsert(
                            SafFolderEntity(
                                treeUri = resolved.persistedTreeUri,
                                displayName = valid.baseName
                            )
                        )
                    }
                    FileActionResult.Success("Renamed folder to \"${valid.baseName}\"")
                } else {
                    FileActionResult.Error(
                        "Storage provider refused folder rename. Check SAF write permissions."
                    )
                }
            } catch (sec: SecurityException) {
                FileActionResult.Error(
                    "Permission denied renaming \"${folder.name}\". Re-grant folder write access."
                )
            } catch (e: Exception) {
                FileActionResult.Error(e.localizedMessage ?: "Folder rename failed.")
            }
        }

        // Case 2: MediaStore Folder (API 29+ RELATIVE_PATH update for videos inside bucket)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext FileActionResult.Error(
                "Renaming device MediaStore folders requires Android 10+ or SAF folder access."
            )
        }
        if (folder.videos.isEmpty()) {
            return@withContext FileActionResult.Error(
                "Cannot rename empty MediaStore folder due to Android Scoped Storage restrictions."
            )
        }

        val updates = LinkedHashMap<String, String>()
        val targetUris = mutableListOf<Uri>()
        for (video in folder.videos) {
            val uri = runCatching { Uri.parse(video.uri) }.getOrNull() ?: continue
            val currentRelPath = queryMediaStoreRelativePath(uri) ?: continue
            val newRelPath = replaceLastRelativePathSegment(currentRelPath, valid.baseName)
                ?: return@withContext FileActionResult.Error(
                    "Top-level system folder \"$currentRelPath\" cannot be renamed under Android Scoped Storage."
                )
            updates[video.uri] = newRelPath
            targetUris.add(uri)
        }
        if (updates.isEmpty()) {
            return@withContext FileActionResult.Error(
                "Folder path is read-only or unavailable for rename under Scoped Storage."
            )
        }

        var succeeded = 0
        val failedReasons = mutableListOf<String>()
        val consentUris = mutableListOf<Uri>()
        val consentUpdates = LinkedHashMap<String, String>()

        for ((uriStr, newRelPath) in updates) {
            val uri = Uri.parse(uriStr)
            try {
                val cv = ContentValues().apply {
                    put(MediaStore.Video.Media.RELATIVE_PATH, newRelPath)
                }
                val rows = context.contentResolver.update(uri, cv, null, null)
                if (rows > 0) {
                    succeeded++
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    consentUris.add(uri)
                    consentUpdates[uriStr] = newRelPath
                } else {
                    failedReasons.add("Restricted by storage permissions")
                }
            } catch (sec: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    consentUris.add(uri)
                    consentUpdates[uriStr] = newRelPath
                } else {
                    failedReasons.add("Permission denied")
                }
            } catch (e: Exception) {
                failedReasons.add(e.localizedMessage ?: "Update failed")
            }
        }

        if (consentUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val pi = MediaStore.createWriteRequest(context.contentResolver, consentUris)
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = pi.intentSender,
                    actionType = "RENAME_FOLDER",
                    targetUri = consentUpdates.keys.first(),
                    pendingNewName = valid.baseName,
                    targetUris = consentUpdates.keys.toList(),
                    completedCountBeforeConsent = succeeded,
                    failedCountBeforeConsent = failedReasons.size,
                    targetFolderIds = listOf(folder.id),
                    targetFolderCount = 1,
                    folderRelativePathUpdates = consentUpdates,
                    operationLabel = "Rename folder to ${valid.baseName}"
                )
            } catch (_: Exception) {
                failedReasons.add("Unable to request MediaStore write consent")
            }
        }

        when {
            succeeded == updates.size -> FileActionResult.Success("Renamed folder to \"${valid.baseName}\"")
            succeeded > 0 -> FileActionResult.PartialSuccess(
                succeededCount = succeeded,
                failedCount = failedReasons.size,
                message = "Moved $succeeded of ${updates.size} videos to \"${valid.baseName}\" (${failedReasons.size} failed).",
                failureDetails = failedReasons
            )
            else -> FileActionResult.Error(
                "Unable to rename folder \"${folder.name}\": Android Scoped Storage denied write access."
            )
        }
    }

    suspend fun completeMediaStoreFolderRename(
        relativePathUpdates: Map<String, String>,
        newFolderName: String,
        completedBefore: Int = 0,
        failedBefore: Int = 0
    ): FileActionResult = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext FileActionResult.Error("Folder rename requires Android 10+.")
        }
        var succeeded = completedBefore
        var failed = failedBefore
        val failureDetails = mutableListOf<String>()

        for ((uriStr, newRelPath) in relativePathUpdates) {
            try {
                val uri = Uri.parse(uriStr)
                val cv = ContentValues().apply {
                    put(MediaStore.Video.Media.RELATIVE_PATH, newRelPath)
                }
                val rows = context.contentResolver.update(uri, cv, null, null)
                if (rows > 0) {
                    succeeded++
                } else {
                    failed++
                    failureDetails.add("Storage provider declined update")
                }
            } catch (e: Exception) {
                failed++
                failureDetails.add(e.localizedMessage ?: "Rename failed")
            }
        }

        val total = succeeded + failed
        when {
            succeeded > 0 && failed == 0 -> FileActionResult.Success("Renamed folder to \"$newFolderName\"")
            succeeded > 0 -> FileActionResult.PartialSuccess(
                succeededCount = succeeded,
                failedCount = failed,
                message = "Renamed $succeeded of $total items into \"$newFolderName\" ($failed failed).",
                failureDetails = failureDetails
            )
            else -> FileActionResult.Error("Could not rename folder \"$newFolderName\".")
        }
    }

    suspend fun deleteFolders(folders: List<VideoFolder>): FileActionResult = withContext(Dispatchers.IO) {
        if (folders.isEmpty()) return@withContext FileActionResult.Error("No folders selected.")

        var succeededFolders = 0
        val failedReasons = mutableListOf<String>()
        val pendingConsentUris = mutableListOf<Uri>()
        val pendingConsentUriStrings = mutableListOf<String>()
        val pendingConsentFolderIds = mutableListOf<String>()

        for (folder in folders) {
            if (folder.id.startsWith("saf:") || !folder.treeUri.isNullOrBlank()) {
                val resolved = resolveSafFolderDocument(folder)
                if (resolved == null) {
                    failedReasons.add("${folder.name}: SAF folder permission missing or unavailable")
                    continue
                }
                try {
                    val docFile = DocumentFile.fromSingleUri(context, resolved.docUri)
                    if (docFile != null && !docFile.canWrite()) {
                        failedReasons.add("${folder.name}: Read-only location")
                        continue
                    }
                    val deleted = DocumentsContract.deleteDocument(context.contentResolver, resolved.docUri)
                    if (deleted) {
                        folder.videos.forEach { v ->
                            historyDao.deleteByUri(v.uri)
                            synchronized(metadataCacheLock) { metadataCache.remove(v.uri) }
                        }
                        if (resolved.isRootTree && resolved.persistedTreeUri != null) {
                            safFolderDao.deleteByUri(resolved.persistedTreeUri)
                        }
                        succeededFolders++
                    } else {
                        failedReasons.add("${folder.name}: SAF provider refused deletion")
                    }
                } catch (_: SecurityException) {
                    failedReasons.add("${folder.name}: Storage permission denied")
                } catch (e: Exception) {
                    failedReasons.add("${folder.name}: ${e.localizedMessage ?: "Delete failed"}")
                }
            } else {
                // MediaStore folder: delete all contained MediaStore videos in this bucket
                if (folder.videos.isEmpty()) {
                    failedReasons.add("${folder.name}: Empty MediaStore folder cannot be deleted directly")
                    continue
                }
                var folderDeletedCount = 0
                var folderFailedCount = 0
                val folderConsentUris = mutableListOf<Uri>()
                val folderConsentStrings = mutableListOf<String>()

                for (video in folder.videos) {
                    val uri = runCatching { Uri.parse(video.uri) }.getOrNull()
                    if (uri == null || video.isOnline) {
                        folderFailedCount++
                        continue
                    }
                    try {
                        val rows = context.contentResolver.delete(uri, null, null)
                        if (rows > 0) {
                            historyDao.deleteByUri(video.uri)
                            metadataCache.remove(video.uri)
                            folderDeletedCount++
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            folderConsentUris.add(uri)
                            folderConsentStrings.add(video.uri)
                        } else {
                            folderFailedCount++
                        }
                    } catch (_: SecurityException) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            folderConsentUris.add(uri)
                            folderConsentStrings.add(video.uri)
                        } else {
                            folderFailedCount++
                        }
                    } catch (_: Exception) {
                        folderFailedCount++
                    }
                }

                when {
                    folderConsentUris.isNotEmpty() -> {
                        pendingConsentUris.addAll(folderConsentUris)
                        pendingConsentUriStrings.addAll(folderConsentStrings)
                        pendingConsentFolderIds.add(folder.id)
                    }
                    folderDeletedCount == folder.videos.size && folderFailedCount == 0 -> {
                        succeededFolders++
                    }
                    folderDeletedCount > 0 -> {
                        failedReasons.add("${folder.name}: Partially deleted ($folderDeletedCount/${folder.videos.size} videos)")
                    }
                    else -> {
                        failedReasons.add("${folder.name}: Storage permission denied or read-only")
                    }
                }
            }
        }

        if (pendingConsentUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val pi = MediaStore.createDeleteRequest(context.contentResolver, pendingConsentUris)
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = pi.intentSender,
                    actionType = "DELETE_FOLDERS",
                    targetUri = pendingConsentUriStrings.first(),
                    targetUris = pendingConsentUriStrings,
                    completedCountBeforeConsent = succeededFolders,
                    failedCountBeforeConsent = failedReasons.size,
                    targetFolderIds = pendingConsentFolderIds,
                    targetFolderCount = pendingConsentFolderIds.size,
                    operationLabel = "Delete ${pendingConsentFolderIds.size} folder(s)"
                )
            } catch (_: Exception) {
                failedReasons.add("${pendingConsentFolderIds.size} folder(s): Unable to request system delete permission")
            }
        }

        summarizeBatchResult(
            succeeded = succeededFolders,
            failed = failedReasons.size,
            itemSingular = "folder",
            itemPlural = "folders",
            verbPast = "Deleted",
            failureDetails = failedReasons
        )
    }

    suspend fun cleanupDeletedUris(uris: Collection<String>) = withContext(Dispatchers.IO) {
        uris.forEach { uri ->
            historyDao.deleteByUri(uri)
            synchronized(metadataCacheLock) { metadataCache.remove(uri) }
        }
    }

    private data class ResolvedSafFolder(
        val docUri: Uri,
        val isRootTree: Boolean,
        val persistedTreeUri: String?
    )

    private fun resolveSafFolderDocument(folder: VideoFolder): ResolvedSafFolder? {
        val rawTree = folder.treeUri ?: folder.id.removePrefix("saf:").substringBefore(":content://").takeIf { it.startsWith("content://") }
        val treeUriStr = rawTree ?: return null
        val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull() ?: return null
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val rootPrefix = "saf:$treeUriStr"
        val targetDocId = when {
            folder.id == rootPrefix -> rootDocId
            folder.id.startsWith("$rootPrefix:") -> folder.id.removePrefix("$rootPrefix:").ifBlank { rootDocId }
            else -> rootDocId
        }
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, targetDocId)
        return ResolvedSafFolder(
            docUri = docUri,
            isRootTree = targetDocId == rootDocId,
            persistedTreeUri = treeUriStr
        )
    }

    private fun resolveFolderReadablePath(folder: VideoFolder): String {
        if (folder.id.startsWith("saf:") || !folder.treeUri.isNullOrBlank()) {
            val resolved = resolveSafFolderDocument(folder)
            if (resolved != null) {
                return FileManagementUtils.formatReadableLocation(resolved.docUri.toString(), folder.name)
            }
            return FileManagementUtils.formatReadableLocation(folder.treeUri.orEmpty(), folder.name)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val firstVideoUri = folder.videos.firstOrNull()?.uri
            if (!firstVideoUri.isNullOrBlank()) {
                val rel = queryMediaStoreRelativePath(Uri.parse(firstVideoUri))
                if (!rel.isNullOrBlank()) {
                    return "/Internal Storage/${rel.trimEnd('/')}"
                }
            }
        }
        return "Device Storage / ${folder.name}"
    }

    private fun queryMediaStoreRelativePath(uri: Uri): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Video.Media.RELATIVE_PATH),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else null
            }
        }.getOrNull()
    }

    private fun replaceLastRelativePathSegment(currentRelPath: String, newFolderName: String): String? {
        val normalized = currentRelPath.trim().trim('/')
        val parts = normalized.split('/').filter { it.isNotBlank() }
        // Require at least parent/child so we never attempt to rename a top-level system root (Movies, DCIM, etc.)
        if (parts.size < 2) return null
        val parent = parts.dropLast(1).joinToString("/")
        return "$parent/$newFolderName/"
    }

    internal fun summarizeBatchResult(
        succeeded: Int,
        failed: Int,
        itemSingular: String,
        itemPlural: String,
        verbPast: String,
        failureDetails: List<String> = emptyList()
    ): FileActionResult {
        val total = succeeded + failed
        val unit = if (succeeded == 1) itemSingular else itemPlural
        return when {
            succeeded > 0 && failed == 0 -> {
                FileActionResult.Success("$verbPast $succeeded $unit.")
            }
            succeeded > 0 && failed > 0 -> {
                val detailSuffix = failureDetails.firstOrNull()?.let { " ($it)" } ?: ""
                FileActionResult.PartialSuccess(
                    succeededCount = succeeded,
                    failedCount = failed,
                    message = "$verbPast $succeeded of $total $itemPlural; $failed failed$detailSuffix.",
                    failureDetails = failureDetails
                )
            }
            else -> {
                val detail = failureDetails.firstOrNull() ?: "Operation failed due to storage or permission restrictions."
                FileActionResult.Error(detail)
            }
        }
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

    suspend fun inspectAudioProperties(track: AudioItem): AudioPropertiesInfo = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
        var audioCodec = "Unknown"
        var bitrateLabel = "Unknown"
        var sampleRateLabel = "Unknown"
        var duration = track.durationMs

        if (uri != null) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) {
                        val codecName = FormatUtils.friendlyCodecName(mime)
                        val ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            FormatUtils.formatChannels(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
                        } else ""
                        audioCodec = if (ch.isNotBlank() && ch != "Unknown") "$codecName • $ch" else codecName
                        if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            val bps = format.getInteger(MediaFormat.KEY_BIT_RATE)
                            if (bps > 0) bitrateLabel = "${bps / 1000} kbps"
                        }
                        if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            val hz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (hz > 0) {
                                sampleRateLabel = if (hz % 1000 == 0) {
                                    "${hz / 1000} kHz"
                                } else {
                                    String.format(Locale.US, "%.1f kHz", hz / 1000f)
                                }
                            }
                        }
                        if (duration <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                            duration = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                        }
                        break
                    }
                }
            } catch (_: Exception) {
                // Fall back to MediaStore / metadata fields below
            } finally {
                runCatching { extractor.release() }
            }
        }

        if (bitrateLabel == "Unknown" && track.sizeBytes > 0L && duration > 1000L) {
            val approxKbps = ((track.sizeBytes * 8L) / (duration / 1000L) / 1000L).toInt()
            if (approxKbps > 0) bitrateLabel = "~$approxKbps kbps"
        }

        val fullName = buildFullFileName(track.title, track.extension)
        val formatLabel = buildString {
            if (track.extension.isNotBlank()) append(track.extension.uppercase(Locale.US))
            if (track.mimeType.isNotBlank() && track.mimeType != "audio/*") {
                if (isNotEmpty()) append(" • ")
                append(track.mimeType)
            }
            if (isEmpty()) append("Audio")
        }

        AudioPropertiesInfo(
            fileName = fullName,
            title = track.title,
            artist = track.artist.ifBlank { "Unknown Artist" },
            album = track.album.ifBlank { "Unknown Album" },
            formatLabel = formatLabel,
            sizeBytes = track.sizeBytes,
            durationMs = duration,
            audioCodec = audioCodec,
            bitrateLabel = bitrateLabel,
            sampleRateLabel = sampleRateLabel,
            location = FileManagementUtils.formatReadableLocation(track.uri, track.folderName),
            dateModifiedSec = track.dateModifiedSec
        )
    }

    suspend fun inspectMultipleAudioProperties(tracks: List<AudioItem>): MultiAudioPropertiesInfo =
        withContext(Dispatchers.IO) {
            val formatCounts = tracks
                .map { it.extension.ifBlank { "AUDIO" }.uppercase(Locale.US) }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(4)
                .joinToString(", ") { "${it.key} (${it.value})" }
                .ifBlank { "Audio" }

            val distinctFolders = tracks.map { it.folderName }.filter { it.isNotBlank() }.distinct()
            val locations = when {
                distinctFolders.isEmpty() -> "Device Storage"
                distinctFolders.size == 1 -> "Device Storage / ${distinctFolders.first()}"
                else -> "${distinctFolders.size} folders (${distinctFolders.take(3).joinToString(", ")})"
            }

            MultiAudioPropertiesInfo(
                selectedCount = tracks.size,
                totalSizeBytes = tracks.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                totalDurationMs = tracks.sumOf { it.durationMs.coerceAtLeast(0L) },
                formatsSummary = formatCounts,
                locationsSummary = locations,
                latestModifiedSec = tracks.maxOfOrNull { it.dateModifiedSec } ?: 0L,
                fileNamesPreview = tracks.take(6).map { buildFullFileName(it.title, it.extension) }
            )
        }

    suspend fun renameAudio(
        track: AudioItem,
        rawNewBaseName: String,
        siblingTracks: List<AudioItem>
    ): FileActionResult = withContext(Dispatchers.IO) {
        if (!track.uri.startsWith("content://", ignoreCase = true)) {
            return@withContext FileActionResult.Error(
                "Cannot rename \"${track.title}\": not a modifiable local audio file."
            )
        }
        val currentFullName = buildFullFileName(track.title, track.extension)
        val siblingFullNames = siblingTracks.map { buildFullFileName(it.title, it.extension) }
        val validation = FileManagementUtils.validateRename(
            rawInput = rawNewBaseName,
            originalExtension = track.extension,
            currentFullFileName = currentFullName,
            siblingFullFileNames = siblingFullNames
        )
        if (validation is RenameValidationResult.Invalid) {
            return@withContext FileActionResult.Error(validation.reason)
        }
        val valid = validation as RenameValidationResult.Valid
        val uri = Uri.parse(track.uri)

        try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val docFile = DocumentFile.fromSingleUri(context, uri)
                if (docFile != null && !docFile.canWrite()) {
                    return@withContext FileActionResult.Error(
                        "\"${track.title}\" is read-only. Re-grant folder write access to rename."
                    )
                }
                val newDocUri = DocumentsContract.renameDocument(
                    context.contentResolver,
                    uri,
                    valid.fullFileName
                )
                if (newDocUri != null) {
                    val newUriStr = newDocUri.toString()
                    migrateHistoryAfterRename(track.uri, newUriStr, valid.baseName)
                    if (newUriStr != track.uri && favouriteTrackDao.isFavourite(track.uri)) {
                        favouriteTrackDao.deleteByUri(track.uri)
                        favouriteTrackDao.insert(FavouriteTrackEntity(uri = newUriStr))
                    }
                    return@withContext FileActionResult.Success("Renamed to ${valid.fullFileName}")
                }
                return@withContext FileActionResult.Error(
                    "Storage provider refused rename. Re-add this folder with write access."
                )
            }

            // MediaStore URI rename
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, valid.fullFileName)
            }
            val updated = context.contentResolver.update(uri, values, null, null)
            if (updated > 0) {
                migrateHistoryAfterRename(track.uri, track.uri, valid.baseName)
                return@withContext FileActionResult.Success("Renamed to ${valid.fullFileName}")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = pi.intentSender,
                    actionType = "RENAME_AUDIO",
                    targetUri = track.uri,
                    pendingNewName = valid.fullFileName,
                    operationLabel = "Rename song to ${valid.fullFileName}"
                )
            }
            FileActionResult.Error("Unable to rename song due to storage restrictions.")
        } catch (sec: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !DocumentsContract.isDocumentUri(context, uri)) {
                try {
                    val pi = MediaStore.createWriteRequest(context.contentResolver, listOf(uri))
                    return@withContext FileActionResult.RequiresUserConsent(
                        intentSender = pi.intentSender,
                        actionType = "RENAME_AUDIO",
                        targetUri = track.uri,
                        pendingNewName = valid.fullFileName,
                        operationLabel = "Rename song to ${valid.fullFileName}"
                    )
                } catch (_: Exception) {
                }
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = sec.userAction.actionIntent.intentSender,
                    actionType = "RENAME_AUDIO",
                    targetUri = track.uri,
                    pendingNewName = valid.fullFileName,
                    operationLabel = "Rename song to ${valid.fullFileName}"
                )
            }
            FileActionResult.Error("Permission denied. Storage access is required to rename this song.")
        } catch (e: Exception) {
            FileActionResult.Error(e.localizedMessage ?: "Rename failed.")
        }
    }

    suspend fun completeMediaStoreAudioRename(uriString: String, fullFileName: String): FileActionResult =
        withContext(Dispatchers.IO) {
            try {
                val uri = Uri.parse(uriString)
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fullFileName)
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

    suspend fun deleteAudioTracks(tracks: List<AudioItem>): FileActionResult = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext FileActionResult.Error("No songs selected.")

        var succeeded = 0
        val failedReasons = mutableListOf<String>()
        val consentUris = mutableListOf<Uri>()
        val consentUriStrings = mutableListOf<String>()
        var api29Consent: RecoverableSecurityException? = null
        var api29TargetUri: String? = null

        for (track in tracks) {
            val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
            if (uri == null || !track.uri.startsWith("content://", ignoreCase = true)) {
                failedReasons.add("${track.title}: Not a deletable local audio file")
                continue
            }
            try {
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
                    if (deleted) {
                        historyDao.deleteByUri(track.uri)
                        favouriteTrackDao.deleteByUri(track.uri)
                        succeeded++
                    } else {
                        failedReasons.add("${track.title}: Read-only or SAF write permission missing")
                    }
                } else {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0) {
                        historyDao.deleteByUri(track.uri)
                        favouriteTrackDao.deleteByUri(track.uri)
                        succeeded++
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        consentUris.add(uri)
                        consentUriStrings.add(track.uri)
                    } else {
                        failedReasons.add("${track.title}: Restricted by storage permissions")
                    }
                }
            } catch (sec: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !DocumentsContract.isDocumentUri(context, uri)) {
                    consentUris.add(uri)
                    consentUriStrings.add(track.uri)
                } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException && api29Consent == null) {
                    api29Consent = sec
                    api29TargetUri = track.uri
                } else {
                    failedReasons.add("${track.title}: Permission denied")
                }
            } catch (e: Exception) {
                failedReasons.add("${track.title}: ${e.localizedMessage ?: "Delete failed"}")
            }
        }

        if (consentUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val pi = MediaStore.createDeleteRequest(context.contentResolver, consentUris)
                return@withContext FileActionResult.RequiresUserConsent(
                    intentSender = pi.intentSender,
                    actionType = "DELETE_AUDIO",
                    targetUri = consentUriStrings.first(),
                    targetUris = consentUriStrings,
                    completedCountBeforeConsent = succeeded,
                    failedCountBeforeConsent = failedReasons.size,
                    operationLabel = if (consentUris.size == 1) "Delete 1 song" else "Delete ${consentUris.size} songs"
                )
            } catch (_: Exception) {
                failedReasons.add("${consentUris.size} MediaStore song(s): Unable to request delete consent")
            }
        } else if (api29Consent != null && api29TargetUri != null) {
            return@withContext FileActionResult.RequiresUserConsent(
                intentSender = api29Consent.userAction.actionIntent.intentSender,
                actionType = "DELETE_AUDIO",
                targetUri = api29TargetUri,
                targetUris = listOf(api29TargetUri),
                completedCountBeforeConsent = succeeded,
                failedCountBeforeConsent = failedReasons.size,
                operationLabel = "Delete song"
            )
        }

        summarizeBatchResult(
            succeeded = succeeded,
            failed = failedReasons.size,
            itemSingular = "song",
            itemPlural = "songs",
            verbPast = "Deleted",
            failureDetails = failedReasons
        )
    }

    suspend fun cleanupDeletedAudioUris(uris: Collection<String>) = withContext(Dispatchers.IO) {
        uris.forEach { uri ->
            historyDao.deleteByUri(uri)
            favouriteTrackDao.deleteByUri(uri)
        }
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
