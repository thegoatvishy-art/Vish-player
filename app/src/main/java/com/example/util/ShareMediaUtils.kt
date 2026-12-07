package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.AudioItem
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import java.io.File

sealed class SharePreparationResult {
    data class Ready(
        val chooserIntent: Intent,
        val shareIntent: Intent,
        val sharedItemCount: Int,
        val summaryNote: String? = null
    ) : SharePreparationResult()

    data class Unavailable(val reason: String) : SharePreparationResult()
}

/**
 * Android-compliant sharing utilities for local video files and video folders.
 *
 * - Local videos use `ACTION_SEND` (single) or `ACTION_SEND_MULTIPLE` (multiple) with `content://`
 *   URIs (or `FileProvider` URIs for local `file://` paths when permitted), `ClipData`, and
 *   `FLAG_GRANT_READ_URI_PERMISSION`.
 * - Android does not support sharing raw directory/folder URIs directly via `ACTION_SEND`.
 *   For folders, callers explicitly offer sharing the contained videos or exporting a text summary.
 */
object ShareMediaUtils {

    private const val MAX_DIRECT_SHARE_URIS = 50

    fun resolveShareableUri(context: Context, rawUri: String): Uri? {
        if (rawUri.isBlank()) return null
        val parsed = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return null
        return when (parsed.scheme?.lowercase()) {
            "content" -> parsed
            "file" -> {
                val path = parsed.path ?: return null
                val file = File(path)
                if (!file.exists() || !file.isFile) return null
                runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.update.fileprovider",
                        file
                    )
                }.getOrNull()
            }
            else -> null
        }
    }

    fun countShareableVideos(context: Context, videos: Collection<VideoItem>): Int {
        return videos.count { !it.isOnline && resolveShareableUri(context, it.uri) != null }
    }

    fun prepareShareVideosIntent(
        context: Context,
        videos: List<VideoItem>,
        chooserTitle: String = if (videos.size == 1) "Share video" else "Share ${videos.size} videos"
    ): SharePreparationResult {
        if (videos.isEmpty()) {
            return SharePreparationResult.Unavailable("No videos selected to share.")
        }

        val shareablePairs = videos
            .filter { !it.isOnline }
            .mapNotNull { video ->
                resolveShareableUri(context, video.uri)?.let { uri -> video to uri }
            }

        if (shareablePairs.isEmpty()) {
            return SharePreparationResult.Unavailable(
                "Selected video(s) cannot be shared directly due to storage or URI restrictions."
            )
        }

        val skippedCount = videos.size - shareablePairs.size
        val cappedPairs = shareablePairs.take(MAX_DIRECT_SHARE_URIS)
        val truncatedCount = shareablePairs.size - cappedPairs.size

        val shareIntent = if (cappedPairs.size == 1) {
            val (video, uri) = cappedPairs.first()
            val resolvedMime = video.mimeType.takeIf { it.startsWith("video/", ignoreCase = true) } ?: "video/*"
            Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, video.title)
                clipData = runCatching {
                    ClipData.newUri(context.contentResolver, video.title, uri)
                }.getOrElse {
                    ClipData.newRawUri(video.title, uri)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList<Uri>(cappedPairs.map { it.second })
            val firstPair = cappedPairs.first()
            val clip = runCatching {
                ClipData.newUri(context.contentResolver, firstPair.first.title, firstPair.second)
            }.getOrElse {
                ClipData.newRawUri(firstPair.first.title, firstPair.second)
            }.apply {
                for (i in 1 until cappedPairs.size) {
                    addItem(ClipData.Item(cappedPairs[i].second))
                }
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "video/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val note = buildList {
            if (skippedCount > 0) add("$skippedCount unshareable item(s) skipped")
            if (truncatedCount > 0) add("limited to first $MAX_DIRECT_SHARE_URIS videos for Android share safety")
        }.joinToString("; ").ifBlank { null }

        return SharePreparationResult.Ready(
            chooserIntent = chooser,
            shareIntent = shareIntent,
            sharedItemCount = cappedPairs.size,
            summaryNote = note
        )
    }

    fun countShareableAudio(context: Context, tracks: Collection<AudioItem>): Int {
        return tracks.count { resolveShareableUri(context, it.uri) != null }
    }

    /**
     * Shares one or more local audio tracks using Android's `ACTION_SEND` (single) or
     * `ACTION_SEND_MULTIPLE` (multiple) with `content://` / `FileProvider` URIs, `ClipData`,
     * and `FLAG_GRANT_READ_URI_PERMISSION`.
     */
    fun prepareShareAudioIntent(
        context: Context,
        tracks: List<AudioItem>,
        chooserTitle: String = if (tracks.size == 1) "Share song" else "Share ${tracks.size} songs"
    ): SharePreparationResult {
        if (tracks.isEmpty()) {
            return SharePreparationResult.Unavailable("No songs selected to share.")
        }

        val shareablePairs = tracks.mapNotNull { track ->
            resolveShareableUri(context, track.uri)?.let { uri -> track to uri }
        }

        if (shareablePairs.isEmpty()) {
            return SharePreparationResult.Unavailable(
                "Selected song(s) cannot be shared directly due to storage or URI restrictions."
            )
        }

        val skippedCount = tracks.size - shareablePairs.size
        val cappedPairs = shareablePairs.take(MAX_DIRECT_SHARE_URIS)
        val truncatedCount = shareablePairs.size - cappedPairs.size

        val shareIntent = if (cappedPairs.size == 1) {
            val (track, uri) = cappedPairs.first()
            val resolvedMime = track.mimeType.takeIf { it.startsWith("audio/", ignoreCase = true) } ?: "audio/*"
            Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, track.title)
                clipData = runCatching {
                    ClipData.newUri(context.contentResolver, track.title, uri)
                }.getOrElse {
                    ClipData.newRawUri(track.title, uri)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList<Uri>(cappedPairs.map { it.second })
            val firstPair = cappedPairs.first()
            val clip = runCatching {
                ClipData.newUri(context.contentResolver, firstPair.first.title, firstPair.second)
            }.getOrElse {
                ClipData.newRawUri(firstPair.first.title, firstPair.second)
            }.apply {
                for (i in 1 until cappedPairs.size) {
                    addItem(ClipData.Item(cappedPairs[i].second))
                }
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "audio/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val note = buildList {
            if (skippedCount > 0) add("$skippedCount unshareable item(s) skipped")
            if (truncatedCount > 0) add("limited to first $MAX_DIRECT_SHARE_URIS songs for Android share safety")
        }.joinToString("; ").ifBlank { null }

        return SharePreparationResult.Ready(
            chooserIntent = chooser,
            shareIntent = shareIntent,
            sharedItemCount = cappedPairs.size,
            summaryNote = note
        )
    }

    /**
     * Shares the contained videos from one or more selected folders using Android's native
     * `ACTION_SEND` / `ACTION_SEND_MULTIPLE` mechanism (since Android does not support sharing
     * raw folder URIs directly).
     */
    fun prepareShareFolderVideosIntent(
        context: Context,
        folders: List<VideoFolder>
    ): SharePreparationResult {
        if (folders.isEmpty()) {
            return SharePreparationResult.Unavailable("No folders selected to share.")
        }
        val allVideos = folders.flatMap { it.videos }.distinctBy { it.uri }
        if (allVideos.isEmpty()) {
            return SharePreparationResult.Unavailable(
                "Selected folder(s) contain no videos to share. You can export a folder summary instead."
            )
        }
        val title = if (folders.size == 1) {
            "Share videos from ${folders.first().name}"
        } else {
            "Share videos from ${folders.size} folders"
        }
        return prepareShareVideosIntent(
            context = context,
            videos = allVideos,
            chooserTitle = title
        )
    }

    /**
     * Exports a clean plain-text summary of selected folders (names, video counts, sizes,
     * durations, and filenames) via Android's `ACTION_SEND` text chooser.
     */
    fun prepareShareFolderSummaryIntent(folders: List<VideoFolder>): SharePreparationResult {
        if (folders.isEmpty()) {
            return SharePreparationResult.Unavailable("No folders selected.")
        }
        val body = buildString {
            if (folders.size == 1) {
                val f = folders.first()
                appendLine("Folder: ${f.name}")
                appendLine("Videos: ${f.videoCount}")
                if (f.totalSizeBytes > 0L) appendLine("Total Size: ${FormatUtils.formatFileSize(f.totalSizeBytes)}")
                if (f.totalDurationMs > 0L) appendLine("Total Duration: ${FormatUtils.formatTotalDurationCompact(f.totalDurationMs)}")
                if (f.videos.isNotEmpty()) {
                    appendLine()
                    f.videos.take(40).forEachIndexed { idx, video ->
                        appendLine("${idx + 1}. ${video.title}")
                    }
                    if (f.videos.size > 40) {
                        appendLine("...and ${f.videos.size - 40} more")
                    }
                }
            } else {
                appendLine("VISH PLAYER — ${folders.size} Video Folders")
                appendLine("Total Videos: ${folders.sumOf { it.videoCount }}")
                val totalBytes = folders.sumOf { it.totalSizeBytes }
                if (totalBytes > 0L) appendLine("Total Size: ${FormatUtils.formatFileSize(totalBytes)}")
                appendLine()
                folders.forEachIndexed { idx, f ->
                    val sizePart = if (f.totalSizeBytes > 0L) " • ${FormatUtils.formatFileSize(f.totalSizeBytes)}" else ""
                    appendLine("${idx + 1}. ${f.name} (${f.videoCount} videos$sizePart)")
                }
            }
        }.trim()

        val subject = if (folders.size == 1) {
            "Folder: ${folders.first().name}"
        } else {
            "${folders.size} Video Folders"
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(shareIntent, "Share folder summary")
        return SharePreparationResult.Ready(
            chooserIntent = chooser,
            shareIntent = shareIntent,
            sharedItemCount = folders.size
        )
    }

    fun launchShareChooser(context: Context, result: SharePreparationResult.Ready): Boolean {
        return runCatching {
            val intent = result.chooserIntent
            if (context !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
