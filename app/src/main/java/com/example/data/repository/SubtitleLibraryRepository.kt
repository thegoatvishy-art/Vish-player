package com.example.data.repository

import android.content.Context
import com.example.data.model.DownloadedSubtitleItem
import com.example.data.model.ParsedSubtitleCue
import com.example.player.SubtitleParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Single shared downloaded subtitle repository persisted under `filesDir/vish_subtitles/`.
 *
 * Guarantees download-once reuse across Primary and Secondary subtitle slots, survives app
 * restarts, and exposes a reactive [allDownloadsFlow] shared by the Video Player floating
 * subtitle window and Main Settings → Subtitles → Subtitle Sources.
 */
class SubtitleLibraryRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val storageDir = File(appContext.filesDir, "vish_subtitles").apply { mkdirs() }
    private val indexFile = File(storageDir, "index.json")
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }
    private val lock = Any()

    private val _allDownloadsFlow = MutableStateFlow<List<DownloadedSubtitleItem>>(loadIndexSync())
    val allDownloadsFlow: StateFlow<List<DownloadedSubtitleItem>> = _allDownloadsFlow.asStateFlow()

    fun videoKeyFor(videoUri: String, videoTitle: String): String {
        val cleanUri = videoUri.trim()
        if (cleanUri.isNotBlank()) return cleanUri
        return "title:${videoTitle.trim().lowercase(Locale.ROOT)}"
    }

    fun getAllDownloads(): List<DownloadedSubtitleItem> = _allDownloadsFlow.value

    fun getDownloadsForVideo(videoKey: String): List<DownloadedSubtitleItem> {
        val all = _allDownloadsFlow.value
        if (videoKey.isBlank()) return all
        val matching = all.filter { it.videoKey == videoKey }
        val others = all.filter { it.videoKey != videoKey }
        return matching + others
    }

    fun findByDownloadUrl(downloadUrl: String): DownloadedSubtitleItem? {
        val normalized = downloadUrl.trim()
        if (normalized.isBlank()) return null
        return _allDownloadsFlow.value.firstOrNull { item ->
            item.downloadUrl == normalized && File(item.filePath).let { it.exists() && it.length() > 0L }
        }
    }

    fun findById(id: String): DownloadedSubtitleItem? {
        return _allDownloadsFlow.value.firstOrNull { it.id == id }
    }

    suspend fun saveDownloadedSubtitle(
        videoKey: String,
        displayName: String,
        languageCode: String,
        languageName: String,
        providerName: String,
        releaseInfo: String,
        format: String,
        downloadUrl: String,
        rawText: String,
        cues: List<ParsedSubtitleCue>
    ): DownloadedSubtitleItem = withContext(Dispatchers.IO) {
        synchronized(lock) {
            storageDir.mkdirs()
            val existing = _allDownloadsFlow.value.firstOrNull { it.downloadUrl == downloadUrl && downloadUrl.isNotBlank() }
            val safeExt = format.lowercase(Locale.ROOT)
                .takeIf { it in setOf("srt", "vtt", "ass", "ssa") }
                ?: if (SubtitleParser.isAssOrSsaContent(rawText, displayName)) "ass" else "srt"
            val id = existing?.id ?: "dl_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val targetFile = File(storageDir, "$id.$safeExt")
            targetFile.writeText(rawText, Charsets.UTF_8)

            val item = DownloadedSubtitleItem(
                id = id,
                videoKey = videoKey,
                filePath = targetFile.absolutePath,
                displayName = displayName.ifBlank { "Subtitle.$safeExt" },
                languageCode = languageCode.ifBlank { "en" },
                languageName = languageName.ifBlank { "English" },
                providerName = providerName.ifBlank { "Online" },
                releaseInfo = releaseInfo,
                format = safeExt,
                downloadUrl = downloadUrl,
                cueCount = cues.size,
                isAssSsa = safeExt == "ass" || safeExt == "ssa" || SubtitleParser.isAssOrSsaContent(rawText, displayName),
                downloadedAtMs = System.currentTimeMillis()
            )
            val updated = listOf(item) + _allDownloadsFlow.value.filterNot { it.id == id }
            persistIndexSync(updated)
            _allDownloadsFlow.value = updated
            item
        }
    }

    suspend fun readSubtitleText(item: DownloadedSubtitleItem): String? = withContext(Dispatchers.IO) {
        val file = File(item.filePath)
        if (!file.exists() || file.length() <= 0L) return@withContext null
        runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    suspend fun deleteDownload(id: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val existing = _allDownloadsFlow.value.firstOrNull { it.id == id }
            if (existing != null) {
                runCatching { File(existing.filePath).delete() }
            }
            val updated = _allDownloadsFlow.value.filterNot { it.id == id }
            persistIndexSync(updated)
            _allDownloadsFlow.value = updated
        }
    }

    suspend fun clearAllDownloads() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            _allDownloadsFlow.value.forEach { item ->
                runCatching { File(item.filePath).delete() }
            }
            persistIndexSync(emptyList())
            _allDownloadsFlow.value = emptyList()
        }
    }

    private fun loadIndexSync(): List<DownloadedSubtitleItem> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val raw = indexFile.readText(Charsets.UTF_8)
            json.decodeFromString<List<DownloadedSubtitleItem>>(raw)
                .filter { File(it.filePath).let { f -> f.exists() && f.length() > 0L } }
        }.getOrDefault(emptyList())
    }

    private fun persistIndexSync(items: List<DownloadedSubtitleItem>) {
        runCatching {
            storageDir.mkdirs()
            indexFile.writeText(json.encodeToString(items), Charsets.UTF_8)
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: SubtitleLibraryRepository? = null

        fun getInstance(context: Context): SubtitleLibraryRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SubtitleLibraryRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
