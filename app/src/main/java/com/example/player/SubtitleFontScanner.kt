package com.example.player

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.DiscoveredSubtitleFont
import com.example.data.model.SubtitleFontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Scans user-selected SAF Fonts Folders (or local directories) for `.ttf` / `.otf`
 * subtitle font files and caches loaded Android [Typeface] instances for flicker-free
 * real-time subtitle rendering.
 */
object SubtitleFontScanner {

    private const val MAX_FONTS = 80
    private const val MAX_DEPTH = 2
    private val typefaceCache = LruCache<String, Typeface>(16)
    private val styledTypefaceCache = LruCache<String, Typeface>(32)
    private val cacheLock = Any()

    fun isSupportedFontFileName(name: String?): Boolean {
        val lower = name?.trim()?.lowercase(Locale.ROOT) ?: return false
        return lower.endsWith(".ttf") || lower.endsWith(".otf")
    }

    fun cleanFontDisplayName(fileName: String): String {
        val base = fileName.substringAfterLast('/')
            .replace(Regex("\\.(ttf|otf)$", RegexOption.IGNORE_CASE), "")
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return base.ifBlank { fileName }
    }

    suspend fun scanFontsFolder(
        context: Context,
        folderUriString: String?
    ): List<DiscoveredSubtitleFont> = withContext(Dispatchers.IO) {
        val raw = folderUriString?.trim().orEmpty()
        if (raw.isBlank()) return@withContext emptyList()

        val results = mutableListOf<DiscoveredSubtitleFont>()
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@withContext emptyList()

        if (uri.scheme.equals("file", ignoreCase = true) || raw.startsWith("/")) {
            val rootDir = if (raw.startsWith("/")) File(raw) else File(uri.path.orEmpty())
            if (rootDir.exists() && rootDir.isDirectory) {
                scanFileDirectory(rootDir, depth = 0, results = results)
            }
        } else {
            val rootDoc = runCatching { DocumentFile.fromTreeUri(context.applicationContext, uri) }.getOrNull()
            if (rootDoc != null && rootDoc.exists() && rootDoc.isDirectory) {
                scanDocumentTree(rootDoc, depth = 0, results = results)
            }
        }

        results
            .distinctBy { it.uri }
            .sortedBy { it.displayName.lowercase(Locale.ROOT) }
    }

    private fun scanFileDirectory(
        dir: File,
        depth: Int,
        results: MutableList<DiscoveredSubtitleFont>
    ) {
        if (depth > MAX_DEPTH || results.size >= MAX_FONTS) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (results.size >= MAX_FONTS) break
            if (child.isDirectory) {
                scanFileDirectory(child, depth + 1, results)
            } else if (child.isFile && isSupportedFontFileName(child.name)) {
                results.add(
                    DiscoveredSubtitleFont(
                        uri = Uri.fromFile(child).toString(),
                        displayName = cleanFontDisplayName(child.name)
                    )
                )
            }
        }
    }

    private fun scanDocumentTree(
        dir: DocumentFile,
        depth: Int,
        results: MutableList<DiscoveredSubtitleFont>
    ) {
        if (depth > MAX_DEPTH || results.size >= MAX_FONTS) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (results.size >= MAX_FONTS) break
            if (child.isDirectory) {
                scanDocumentTree(child, depth + 1, results)
            } else if (child.isFile && isSupportedFontFileName(child.name)) {
                results.add(
                    DiscoveredSubtitleFont(
                        uri = child.uri.toString(),
                        displayName = cleanFontDisplayName(child.name.orEmpty())
                    )
                )
            }
        }
    }

    /**
     * Loads and caches a [Typeface] from a `content://` or `file://` font URI.
     * Copies `content://` streams to a deterministic cache file so `Typeface.createFromFile`
     * works consistently across Android API versions and Robolectric.
     */
    fun loadTypeface(context: Context, fontUriString: String?): Typeface? {
        val raw = fontUriString?.trim().orEmpty()
        if (raw.isBlank()) return null

        synchronized(cacheLock) {
            typefaceCache.get(raw)?.let { return it }
        }

        val loaded = runCatching {
            val uri = Uri.parse(raw)
            val fontFile: File? = when {
                raw.startsWith("/") -> File(raw)
                uri.scheme.equals("file", ignoreCase = true) -> uri.path?.let { File(it) }
                else -> copyContentFontToCache(context.applicationContext, uri, raw)
            }
            if (fontFile != null && fontFile.exists() && fontFile.length() > 0L) {
                Typeface.createFromFile(fontFile)
            } else {
                null
            }
        }.getOrNull()

        if (loaded != null) {
            synchronized(cacheLock) {
                typefaceCache.put(raw, loaded)
            }
        }
        return loaded
    }

    /**
     * Loads a custom [Typeface] and applies the requested [SubtitleFontWeight] and [isItalic]
     * styling even for single-file `.ttf`/`.otf` fonts that do not bundle multiple static font
     * family members. Falls back gracefully if the font file is unavailable or corrupt.
     */
    fun loadStyledTypeface(
        context: Context,
        fontUriString: String?,
        fontWeight: SubtitleFontWeight,
        isItalic: Boolean
    ): Typeface? {
        val raw = fontUriString?.trim().orEmpty()
        if (raw.isBlank()) return null

        val cacheKey = "$raw#${fontWeight.name}#$isItalic"
        synchronized(cacheLock) {
            styledTypefaceCache.get(cacheKey)?.let { return it }
        }

        val base = loadTypeface(context, raw) ?: return null
        val styled = if (fontWeight == SubtitleFontWeight.REGULAR && !isItalic) {
            base
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val numericWeight = when (fontWeight) {
                SubtitleFontWeight.REGULAR -> 400
                SubtitleFontWeight.MEDIUM -> 500
                SubtitleFontWeight.SEMI_BOLD -> 600
                SubtitleFontWeight.BOLD -> 700
            }
            runCatching { Typeface.create(base, numericWeight, isItalic) }.getOrElse {
                val isBold = fontWeight == SubtitleFontWeight.SEMI_BOLD || fontWeight == SubtitleFontWeight.BOLD
                val mask = ((if (isBold) Typeface.BOLD else 0) or (if (isItalic) Typeface.ITALIC else 0))
                runCatching { Typeface.create(base, mask) }.getOrDefault(base)
            }
        } else {
            val isBold = fontWeight == SubtitleFontWeight.SEMI_BOLD || fontWeight == SubtitleFontWeight.BOLD
            val mask = when {
                isBold && isItalic -> Typeface.BOLD_ITALIC
                isBold -> Typeface.BOLD
                isItalic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            runCatching { Typeface.create(base, mask) }.getOrDefault(base)
        }

        synchronized(cacheLock) {
            styledTypefaceCache.put(cacheKey, styled)
        }
        return styled
    }

    private fun copyContentFontToCache(context: Context, uri: Uri, key: String): File? {
        val cacheDir = File(context.cacheDir, "vish_subtitle_fonts").apply { mkdirs() }
        val ext = if (key.lowercase(Locale.ROOT).contains(".otf")) ".otf" else ".ttf"
        val target = File(cacheDir, "font_${key.hashCode().toUInt()}$ext")
        if (target.exists() && target.length() > 0L) return target
        val temp = File(cacheDir, "${target.name}.tmp")
        return try {
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false
            if (copied && temp.exists() && temp.length() > 0L) {
                if (target.exists()) target.delete()
                if (temp.renameTo(target)) target else temp
            } else {
                temp.delete()
                null
            }
        } catch (_: Exception) {
            temp.delete()
            target.delete()
            null
        }
    }

    fun clearCache() {
        synchronized(cacheLock) {
            typefaceCache.evictAll()
            styledTypefaceCache.evictAll()
        }
    }
}
