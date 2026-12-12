package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.BuildConfig
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class DiagnosticCategory(val tag: String) {
    APP("APP"),
    PLAYER("PLAYER"),
    AUDIO("AUDIO"),
    VIDEO("VIDEO"),
    DECODER("DECODER"),
    SUBTITLE("SUBTITLE"),
    SETTINGS("SETTINGS"),
    NETWORK("NETWORK"),
    SYSTEM("SYSTEM")
}

enum class DiagnosticLevel(val label: String) {
    INFO("I"),
    WARN("W"),
    ERROR("E")
}

sealed interface DiagnosticFolderStatus {
    data object Unset : DiagnosticFolderStatus
    data class Ready(val uriString: String, val displayName: String) : DiagnosticFolderStatus
    data class PermissionRevokedOrMissing(val uriString: String, val reason: String) : DiagnosticFolderStatus
}

/**
 * Privacy-first, opt-in local diagnostic logger for VISH PLAYER.
 *
 * Design guarantees:
 * - Strictly OFF by default (`enabled == false`). Performs ZERO file writes, spawns ZERO
 *   background threads, and performs ZERO automatic uploads when disabled.
 * - Non-blocking bounded FIFO queue (`MAX_QUEUE_ENTRIES = 512`) so player/UI threads never stall.
 * - Automatic regex/key redaction for tokens, Bearer auth, cookies, passwords, secrets, query
 *   credentials, and email addresses.
 * - Bounded local log rotation (`512 KB` x 3 files) + optional SAF folder mirror with explicit
 *   persisted-permission checking (never silently masks revoked permissions).
 * - Chained `Thread.UncaughtExceptionHandler` capturing crash summaries when enabled.
 * - Manual user export only (`.txt` / `.zip`) via `FileProvider`.
 */
object VishDiagnosticsLogger {

    const val MAX_QUEUE_ENTRIES = 512
    const val MAX_LOG_FILE_BYTES = 512L * 1024L
    const val MAX_ROTATED_FILES = 3
    private const val MAX_LINE_LENGTH = 2048
    private const val DIAGNOSTICS_DIR = "diagnostics"
    private const val ACTIVE_LOG_NAME = "vish_diagnostics.log"
    private const val SAF_MIRROR_NAME = "vish_diagnostics.txt"
    private const val EXPORT_TXT_NAME = "vish_player_diagnostics.txt"
    private const val EXPORT_ZIP_NAME = "vish_player_diagnostics.zip"

    private val queue = ConcurrentLinkedQueue<String>()
    private val queueSize = AtomicInteger(0)
    private val workerSignal = Object()
    private val workerRunning = AtomicBoolean(false)
    private val crashHandlerInstalled = AtomicBoolean(false)
    private val fileLock = Any()

    @Volatile
    var isEnabled: Boolean = false
        private set

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var customFolderTreeUri: String? = null

    @Volatile
    var folderStatus: DiagnosticFolderStatus = DiagnosticFolderStatus.Unset
        private set

    @Volatile
    private var previousUncaughtHandler: Thread.UncaughtExceptionHandler? = null

    private val timestampFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    private val authHeaderRegex = Regex(
        pattern = """(?i)(authorization\s*[:=]\s*)(?:bearer\s+)?[^\s,;'"&]+""",
    )
    private val bearerRegex = Regex(
        pattern = """(?i)\b(bearer\s+)[A-Za-z0-9\-._~+/]+=*"""
    )
    private val querySecretRegex = Regex(
        pattern = """(?i)([?&](?:token|access_token|refresh_token|api_key|apikey|key|secret|password|passwd|sig|signature|auth|cookie|session|session_id)=)([^&#\s]+)"""
    )
    private val kvSecretRegex = Regex(
        pattern = """(?i)\b(token|access_token|refresh_token|api_key|apikey|secret|password|passwd|cookie|set-cookie|session_id)(\s*[:=]\s*["']?)([^"'\s,;}{]+)(["']?)"""
    )
    private val emailRegex = Regex(
        pattern = """[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}"""
    )

    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext ?: context
        appContext = appCtx
        installUncaughtExceptionHandlerIfNeeded()
    }

    fun configure(
        context: Context,
        enabled: Boolean,
        folderUriString: String?
    ) {
        val appCtx = context.applicationContext ?: context
        appContext = appCtx
        installUncaughtExceptionHandlerIfNeeded()

        val wasEnabled = isEnabled
        customFolderTreeUri = folderUriString?.takeIf { it.isNotBlank() }
        folderStatus = inspectFolderStatus(appCtx, customFolderTreeUri)
        isEnabled = enabled

        if (!enabled) {
            queue.clear()
            queueSize.set(0)
            return
        }

        if (!wasEnabled) {
            log(
                category = DiagnosticCategory.SETTINGS,
                message = "Diagnostic logging enabled (folderStatus=${statusSummary(folderStatus)})"
            )
        }
    }

    fun refreshFolderStatus(context: Context, folderUriString: String? = customFolderTreeUri): DiagnosticFolderStatus {
        val appCtx = context.applicationContext ?: context
        customFolderTreeUri = folderUriString?.takeIf { it.isNotBlank() }
        val status = inspectFolderStatus(appCtx, customFolderTreeUri)
        folderStatus = status
        return status
    }

    fun inspectFolderStatus(context: Context, folderUriString: String?): DiagnosticFolderStatus {
        val raw = folderUriString?.trim()?.takeIf { it.isNotEmpty() }
            ?: return DiagnosticFolderStatus.Unset

        val uri = runCatching { Uri.parse(raw) }.getOrNull()
            ?: return DiagnosticFolderStatus.PermissionRevokedOrMissing(
                uriString = raw,
                reason = "Invalid folder URI."
            )

        if (uri.scheme == "file") {
            val dir = uri.path?.let { File(it) }
            return if (dir != null && dir.exists() && dir.isDirectory && dir.canWrite()) {
                DiagnosticFolderStatus.Ready(raw, dir.name.ifBlank { raw })
            } else {
                DiagnosticFolderStatus.PermissionRevokedOrMissing(
                    uriString = raw,
                    reason = "Selected folder is missing or no longer writable."
                )
            }
        }

        val hasPersistedGrant = runCatching {
            context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == uri && perm.isWritePermission && perm.isReadPermission
            }
        }.getOrDefault(false)

        if (!hasPersistedGrant) {
            return DiagnosticFolderStatus.PermissionRevokedOrMissing(
                uriString = raw,
                reason = "Write permission for this folder was revoked or expired. Re-select a folder."
            )
        }

        val doc = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
        if (doc == null || !doc.exists() || !doc.isDirectory || !doc.canWrite()) {
            return DiagnosticFolderStatus.PermissionRevokedOrMissing(
                uriString = raw,
                reason = "Selected folder could not be accessed or is read-only. Re-select a folder."
            )
        }

        val label = doc.name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Selected Folder"
        return DiagnosticFolderStatus.Ready(raw, label)
    }

    fun log(
        category: DiagnosticCategory,
        message: String,
        level: DiagnosticLevel = DiagnosticLevel.INFO,
        throwable: Throwable? = null
    ) {
        if (!isEnabled) return
        val ctx = appContext ?: return
        val sanitized = sanitizeMessage(message)
        val ts = timestampFormat.get()?.format(Date()) ?: ""
        val suffix = if (throwable != null) {
            " | ${throwable::class.java.simpleName}: ${sanitizeMessage(throwable.message.orEmpty())}"
        } else {
            ""
        }
        val line = "$ts [${level.label}/${category.tag}] $sanitized$suffix"
        enqueueLine(ctx, line)
    }

    fun sanitizeMessage(raw: String): String {
        if (raw.isEmpty()) return ""
        var out = raw.replace('\r', ' ').replace('\n', ' ')
        out = authHeaderRegex.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = bearerRegex.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = querySecretRegex.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = kvSecretRegex.replace(out) { m -> "${m.groupValues[1]}${m.groupValues[2]}[REDACTED]${m.groupValues[4]}" }
        out = emailRegex.replace(out, "[REDACTED_EMAIL]")
        if (out.length > MAX_LINE_LENGTH) {
            out = out.take(MAX_LINE_LENGTH) + "...[truncated]"
        }
        return out
    }

    private fun enqueueLine(context: Context, line: String) {
        while (queueSize.get() >= MAX_QUEUE_ENTRIES) {
            if (queue.poll() != null) {
                queueSize.decrementAndGet()
            } else {
                break
            }
        }
        queue.offer(line)
        queueSize.incrementAndGet()
        ensureWorkerStarted(context)
        synchronized(workerSignal) {
            workerSignal.notifyAll()
        }
    }

    private fun ensureWorkerStarted(context: Context) {
        if (!isEnabled || !workerRunning.compareAndSet(false, true)) return
        val appCtx = context.applicationContext ?: context
        val thread = Thread({
            try {
                while (isEnabled || queue.isNotEmpty()) {
                    drainQueueToDisk(appCtx)
                    if (!isEnabled && queue.isEmpty()) break
                    synchronized(workerSignal) {
                        if (queue.isEmpty() && isEnabled) {
                            runCatching { workerSignal.wait(1200L) }
                        }
                    }
                }
            } finally {
                workerRunning.set(false)
            }
        }, "VishDiagnosticsWriter").apply {
            isDaemon = true
            priority = (Thread.MIN_PRIORITY + 1).coerceAtMost(Thread.NORM_PRIORITY)
        }
        thread.start()
    }

    fun flushBlocking(context: Context? = appContext) {
        val ctx = context?.applicationContext ?: context ?: return
        if (!isEnabled && queue.isEmpty()) return
        drainQueueToDisk(ctx)
    }

    private fun drainQueueToDisk(context: Context) {
        val batch = mutableListOf<String>()
        while (true) {
            val next = queue.poll() ?: break
            queueSize.decrementAndGet()
            batch.add(next)
        }
        if (batch.isEmpty() || !isEnabled) return

        synchronized(fileLock) {
            val dir = localDiagnosticsDir(context)
            if (!dir.exists()) dir.mkdirs()
            val activeFile = File(dir, ACTIVE_LOG_NAME)
            if (activeFile.exists() && activeFile.length() >= MAX_LOG_FILE_BYTES) {
                rotateFilesLocked(dir)
            }
            runCatching {
                FileOutputStream(activeFile, true).bufferedWriter(Charsets.UTF_8).use { writer ->
                    batch.forEach { line ->
                        writer.appendLine(line)
                    }
                }
            }
            if (activeFile.exists() && activeFile.length() >= MAX_LOG_FILE_BYTES) {
                rotateFilesLocked(dir)
            }
            syncToSafFolderIfConfiguredLocked(context, dir)
        }
    }

    private fun rotateFilesLocked(dir: File) {
        val oldestIndex = MAX_ROTATED_FILES - 1
        val oldest = File(dir, rotatedName(oldestIndex))
        if (oldest.exists()) oldest.delete()
        for (i in (oldestIndex - 1) downTo 1) {
            val src = File(dir, rotatedName(i))
            if (src.exists()) {
                src.renameTo(File(dir, rotatedName(i + 1)))
            }
        }
        val active = File(dir, ACTIVE_LOG_NAME)
        if (active.exists()) {
            active.renameTo(File(dir, rotatedName(1)))
        }
    }

    private fun rotatedName(index: Int): String = "vish_diagnostics_$index.log"

    private fun syncToSafFolderIfConfiguredLocked(context: Context, localDir: File) {
        val uriRaw = customFolderTreeUri ?: return
        val status = inspectFolderStatus(context, uriRaw)
        folderStatus = status
        if (status !is DiagnosticFolderStatus.Ready) {
            // Explicit status only — never silently claim success or fallback silently
            return
        }
        val contentText = buildCombinedLogsTextLocked(context, localDir)
        runCatching {
            val treeUri = Uri.parse(uriRaw)
            if (treeUri.scheme == "file") {
                val outFile = File(File(treeUri.path ?: return@runCatching), SAF_MIRROR_NAME)
                outFile.writeText(contentText, Charsets.UTF_8)
            } else {
                val treeDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching
                val existing = treeDoc.findFile(SAF_MIRROR_NAME)
                val targetDoc = existing ?: treeDoc.createFile("text/plain", SAF_MIRROR_NAME)
                if (targetDoc == null) {
                    folderStatus = DiagnosticFolderStatus.PermissionRevokedOrMissing(
                        uriString = uriRaw,
                        reason = "Unable to create diagnostic log file in selected folder."
                    )
                    return@runCatching
                }
                context.contentResolver.openOutputStream(targetDoc.uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(contentText)
                }
            }
        }.onFailure { err ->
            folderStatus = DiagnosticFolderStatus.PermissionRevokedOrMissing(
                uriString = uriRaw,
                reason = err.message ?: "Failed writing to selected folder."
            )
        }
    }

    fun getStoredLogFiles(context: Context): List<File> = synchronized(fileLock) {
        val dir = localDiagnosticsDir(context)
        if (!dir.exists()) return@synchronized emptyList()
        val ordered = mutableListOf<File>()
        for (i in (MAX_ROTATED_FILES - 1) downTo 1) {
            val f = File(dir, rotatedName(i))
            if (f.exists() && f.length() > 0L) ordered.add(f)
        }
        val active = File(dir, ACTIVE_LOG_NAME)
        if (active.exists() && active.length() > 0L) ordered.add(active)
        ordered
    }

    fun hasSavedLogs(context: Context): Boolean {
        if (queue.isNotEmpty()) return true
        return getStoredLogFiles(context).isNotEmpty()
    }

    fun exportAsTextFile(context: Context): File? {
        flushBlocking(context)
        return synchronized(fileLock) {
            runCatching {
                val cacheDiagDir = cacheDiagnosticsDir(context)
                if (!cacheDiagDir.exists()) cacheDiagDir.mkdirs()
                val outFile = File(cacheDiagDir, EXPORT_TXT_NAME)
                val body = buildCombinedLogsTextLocked(context, localDiagnosticsDir(context))
                outFile.writeText(body, Charsets.UTF_8)
                outFile
            }.getOrNull()
        }
    }

    fun exportAsZipFile(context: Context): File? {
        flushBlocking(context)
        return synchronized(fileLock) {
            runCatching {
                val cacheDiagDir = cacheDiagnosticsDir(context)
                if (!cacheDiagDir.exists()) cacheDiagDir.mkdirs()
                val zipFile = File(cacheDiagDir, EXPORT_ZIP_NAME)
                val summaryText = buildSessionHeader(context)
                val logFiles = getStoredLogFiles(context)
                ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                    zos.putNextEntry(ZipEntry("diagnostics_summary.txt"))
                    zos.write(summaryText.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    if (logFiles.isEmpty()) {
                        zos.putNextEntry(ZipEntry("vish_diagnostics_empty.txt"))
                        zos.write("No runtime log entries recorded yet.\n".toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    } else {
                        logFiles.forEach { file ->
                            zos.putNextEntry(ZipEntry(file.name))
                            file.inputStream().use { input -> input.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
                zipFile
            }.getOrNull()
        }
    }

    fun openTxtLog(context: Context): Boolean {
        val file = exportAsTextFile(context) ?: return false
        return runCatching {
            val uri = fileProviderUri(context, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "text/plain")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open Diagnostic Log").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            true
        }.getOrDefault(false)
    }

    fun shareTxtLog(context: Context): Boolean {
        val file = exportAsTextFile(context) ?: return false
        return shareFileInternal(context, file, "text/plain", "Share Diagnostic Log (.txt)")
    }

    fun shareZipLog(context: Context): Boolean {
        val file = exportAsZipFile(context) ?: return false
        return shareFileInternal(context, file, "application/zip", "Share Diagnostic Archive (.zip)")
    }

    private fun shareFileInternal(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ): Boolean = runCatching {
        val uri = fileProviderUri(context, file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "VISH PLAYER Diagnostics")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    private fun fileProviderUri(context: Context, file: File): Uri {
        val authority = "${context.packageName}.update.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }

    fun clearLogs(context: Context) {
        queue.clear()
        queueSize.set(0)
        synchronized(fileLock) {
            localDiagnosticsDir(context).listFiles()?.forEach { it.delete() }
            cacheDiagnosticsDir(context).listFiles()?.forEach { it.delete() }
            val uriRaw = customFolderTreeUri
            if (!uriRaw.isNullOrBlank()) {
                val status = inspectFolderStatus(context, uriRaw)
                folderStatus = status
                if (status is DiagnosticFolderStatus.Ready) {
                    runCatching {
                        val treeUri = Uri.parse(uriRaw)
                        if (treeUri.scheme == "file") {
                            File(File(treeUri.path ?: return@runCatching), SAF_MIRROR_NAME).delete()
                        } else {
                            DocumentFile.fromTreeUri(context, treeUri)?.findFile(SAF_MIRROR_NAME)?.delete()
                        }
                    }
                }
            }
        }
    }

    private fun buildSessionHeader(context: Context): String = buildString {
        appendLine("=== VISH PLAYER Local Diagnostics ===")
        appendLine("Exported: ${timestampFormat.get()?.format(Date()) ?: ""}")
        appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        appendLine("Diagnostic Logging Enabled: $isEnabled")
        appendLine("Folder Status: ${statusSummary(folderStatus)}")
        appendLine("======================================")
    }

    private fun buildCombinedLogsTextLocked(context: Context, localDir: File): String = buildString {
        append(buildSessionHeader(context))
        val files = getStoredLogFiles(context)
        if (files.isEmpty()) {
            appendLine("No runtime diagnostic events recorded.")
        } else {
            files.forEach { f ->
                appendLine("--- File: ${f.name} (${f.length()} bytes) ---")
                runCatching { append(f.readText(Charsets.UTF_8)) }
            }
        }
    }

    private fun statusSummary(status: DiagnosticFolderStatus): String = when (status) {
        DiagnosticFolderStatus.Unset -> "App Local Storage"
        is DiagnosticFolderStatus.Ready -> "SAF Ready (${status.displayName})"
        is DiagnosticFolderStatus.PermissionRevokedOrMissing -> "SAF Error (${status.reason})"
    }

    private fun localDiagnosticsDir(context: Context): File =
        File(context.filesDir, DIAGNOSTICS_DIR)

    private fun cacheDiagnosticsDir(context: Context): File =
        File(context.cacheDir, DIAGNOSTICS_DIR)

    private fun installUncaughtExceptionHandlerIfNeeded() {
        if (!crashHandlerInstalled.compareAndSet(false, true)) return
        val prior = Thread.getDefaultUncaughtExceptionHandler()
        previousUncaughtHandler = prior
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (isEnabled) {
                val ctx = appContext
                if (ctx != null) {
                    val stack = throwable.stackTraceToString().take(1500)
                    val crashLine = "${timestampFormat.get()?.format(Date()) ?: ""} [E/APP] UNCAUGHT on '${sanitizeMessage(thread.name)}': ${sanitizeMessage(stack)}"
                    enqueueLine(ctx, crashLine)
                    flushBlocking(ctx)
                }
            }
            prior?.uncaughtException(thread, throwable)
        }
    }

    @VisibleForTesting
    internal fun resetForTest(context: Context? = null) {
        isEnabled = false
        customFolderTreeUri = null
        folderStatus = DiagnosticFolderStatus.Unset
        queue.clear()
        queueSize.set(0)
        if (context != null) {
            synchronized(fileLock) {
                localDiagnosticsDir(context).deleteRecursively()
                cacheDiagnosticsDir(context).deleteRecursively()
            }
        }
    }
}
