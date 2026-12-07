package com.example.util

import android.net.Uri
import java.util.Locale

sealed class RenameValidationResult {
    data class Valid(val fullFileName: String, val baseName: String) : RenameValidationResult()
    data class Invalid(val reason: String) : RenameValidationResult()
}

object FileManagementUtils {

    private val forbiddenChars = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\u0000')

    /**
     * Validates a user-entered new filename base, preserves the original file extension,
     * prevents invalid filesystem characters, and detects duplicate sibling filenames.
     */
    fun validateRename(
        rawInput: String,
        originalExtension: String,
        currentFullFileName: String,
        siblingFullFileNames: Collection<String>
    ): RenameValidationResult {
        val cleanExt = originalExtension.trim().trimStart('.').lowercase(Locale.US)
        var trimmed = rawInput.trim()

        if (trimmed.isEmpty()) {
            return RenameValidationResult.Invalid("Filename cannot be empty.")
        }

        // If user typed the same extension at the end, strip it once before re-attaching cleanly
        if (cleanExt.isNotEmpty() && trimmed.lowercase(Locale.US).endsWith(".$cleanExt")) {
            trimmed = trimmed.dropLast(cleanExt.length + 1).trim()
        }

        if (trimmed.isEmpty()) {
            return RenameValidationResult.Invalid("Filename cannot be empty.")
        }
        if (trimmed == "." || trimmed == ".." || trimmed.startsWith(".") || trimmed.endsWith(".")) {
            return RenameValidationResult.Invalid("Filename cannot start or end with a dot.")
        }
        if (trimmed.length > 180) {
            return RenameValidationResult.Invalid("Filename is too long (max 180 characters).")
        }
        if (trimmed.any { it in forbiddenChars || it.code < 32 }) {
            return RenameValidationResult.Invalid("Filename contains invalid characters (/ \\ : * ? \" < > |).")
        }

        val fullFileName = if (cleanExt.isNotEmpty()) "$trimmed.$cleanExt" else trimmed

        if (fullFileName.equals(currentFullFileName, ignoreCase = true)) {
            return RenameValidationResult.Invalid("Enter a different name.")
        }

        val isDuplicate = siblingFullFileNames.any { sibling ->
            !sibling.equals(currentFullFileName, ignoreCase = true) &&
                sibling.equals(fullFileName, ignoreCase = true)
        }
        if (isDuplicate) {
            return RenameValidationResult.Invalid("A file named \"$fullFileName\" already exists in this folder.")
        }

        return RenameValidationResult.Valid(fullFileName = fullFileName, baseName = trimmed)
    }

    /**
     * Validates a user-entered folder name, rejecting empty names, dot-prefixed/trailing names,
     * illegal path characters, and duplicate sibling folder names.
     */
    fun validateFolderRename(
        rawInput: String,
        currentFolderName: String,
        siblingFolderNames: Collection<String>
    ): RenameValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return RenameValidationResult.Invalid("Folder name cannot be empty.")
        }
        if (trimmed == "." || trimmed == ".." || trimmed.startsWith(".") || trimmed.endsWith(".")) {
            return RenameValidationResult.Invalid("Folder name cannot start or end with a dot.")
        }
        if (trimmed.length > 120) {
            return RenameValidationResult.Invalid("Folder name is too long (max 120 characters).")
        }
        if (trimmed.any { it in forbiddenChars || it.code < 32 }) {
            return RenameValidationResult.Invalid("Folder name contains invalid characters (/ \\ : * ? \" < > |).")
        }
        if (trimmed.equals(currentFolderName.trim(), ignoreCase = true)) {
            return RenameValidationResult.Invalid("Enter a different folder name.")
        }
        val isDuplicate = siblingFolderNames.any { sibling ->
            !sibling.equals(currentFolderName.trim(), ignoreCase = true) &&
                sibling.equals(trimmed, ignoreCase = true)
        }
        if (isDuplicate) {
            return RenameValidationResult.Invalid("A folder named \"$trimmed\" already exists.")
        }
        return RenameValidationResult.Valid(fullFileName = trimmed, baseName = trimmed)
    }

    fun formatReadableLocation(uriString: String, folderName: String): String {
        val decoded = Uri.decode(uriString)
        val afterPrimary = decoded.substringAfter("primary:", "")
        if (afterPrimary.isNotBlank()) {
            return "/Internal Storage/$afterPrimary"
        }
        val docSegment = decoded.substringAfter("/document/", "")
        if (docSegment.isNotBlank()) {
            return docSegment.replace(':', '/')
        }
        return if (folderName.isNotBlank()) "Device Storage / $folderName" else decoded
    }
}
