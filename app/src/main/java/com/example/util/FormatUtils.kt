package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object FormatUtils {

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSec = ms / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatTotalDurationCompact(ms: Long): String {
        if (ms <= 0L) return "0m"
        val totalSec = ms / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${seconds}s"
            else -> "${seconds}s"
        }
    }

    fun formatSeekDelta(deltaMs: Long): String {
        val sign = if (deltaMs >= 0) "+" else "-"
        return "$sign${formatDuration(abs(deltaMs))}"
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatDateCompact(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return "—"
        val millis = if (epochSeconds > 10_000_000_000L) epochSeconds else epochSeconds * 1000L
        val formatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        return formatter.format(Date(millis))
    }

    fun formatResolution(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return ""
        val minDim = minOf(width, height)
        return when {
            minDim >= 2160 -> "4K"
            minDim >= 1440 -> "1440p"
            minDim >= 1080 -> "1080p"
            minDim >= 720 -> "720p"
            minDim >= 480 -> "480p"
            else -> "${width}×${height}"
        }
    }

    fun formatChannels(channelCount: Int): String = when (channelCount) {
        1 -> "Mono 1.0"
        2 -> "Stereo 2.0"
        3 -> "2.1"
        4 -> "Quad 4.0"
        6 -> "5.1 Surround"
        8 -> "7.1 Surround"
        in 1..32 -> "${channelCount}ch"
        else -> "Unknown"
    }

    fun friendlyCodecName(mimeType: String?): String = when (mimeType?.lowercase(Locale.US)?.substringBefore(';')?.trim()) {
        "video/avc" -> "H.264 / AVC"
        "video/hevc" -> "H.265 / HEVC"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/mp4v-es" -> "MPEG-4"
        "video/mpeg2" -> "MPEG-2"
        "video/3gpp" -> "H.263"
        "video/dolby-vision" -> "Dolby Vision"
        "video/apv" -> "APV"
        "video/vc1", "video/wvc1" -> "VC-1"
        "video/x-ms-wmv" -> "WMV"
        "video/divx" -> "DivX"
        "audio/mp4a-latm", "audio/aac" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/mpeg-l1" -> "MP1"
        "audio/mpeg-l2" -> "MP2"
        "audio/flac" -> "FLAC"
        "audio/raw" -> "PCM / WAV"
        "audio/ac3" -> "AC-3"
        "audio/eac3", "audio/eac3-joc" -> "E-AC-3"
        "audio/ac4" -> "AC-4"
        "audio/true-hd" -> "TrueHD"
        "audio/vnd.dts", "audio/vnd.dts.hd", "audio/vnd.dts.uhd" -> "DTS"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/alac" -> "ALAC"
        "audio/3gpp" -> "AMR-NB"
        "audio/amr-wb" -> "AMR-WB"
        null, "" -> "Unknown"
        else -> mimeType.substringAfter('/').substringBefore(';').uppercase(Locale.US)
    }

    fun friendlyLanguage(languageCode: String?): String {
        if (languageCode.isNullOrBlank() || languageCode.equals("und", ignoreCase = true)) {
            return "Undetermined"
        }
        val locale = Locale.forLanguageTag(languageCode)
        val display = locale.getDisplayLanguage(Locale.getDefault())
        return if (display.isNullOrBlank()) languageCode.uppercase(Locale.US) else display.replaceFirstChar { it.uppercase() }
    }

    fun formatZoomScale(scale: Float): String = String.format(Locale.US, "%.2fx", scale)

    fun formatSpeed(speed: Float): String {
        return if (speed % 1f == 0f) {
            String.format(Locale.US, "%.0fx", speed)
        } else {
            String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.') + "x"
        }
    }

    fun detectStreamProtocol(uri: String, isOnline: Boolean): String {
        if (!isOnline) return "Local File"
        val lower = uri.lowercase(Locale.US)
        return when {
            lower.contains(".m3u8") -> "HLS Stream"
            lower.contains(".mpd") -> "DASH Stream"
            lower.contains(".ism") -> "SmoothStreaming"
            lower.startsWith("https://") -> "HTTPS Direct"
            lower.startsWith("http://") -> "HTTP Direct"
            else -> "Network Stream"
        }
    }
}
