package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.data.local.PlayerPreferences
import com.example.data.model.DecoderCapabilities

object FeedbackDiagnosticsHelper {

    const val GITHUB_ISSUES_URL = "https://github.com/thegoatvishy-art/Vish-player/issues/new"
    const val GITHUB_DISCUSSIONS_URL = "https://github.com/thegoatvishy-art/Vish-player/issues/new"

    fun buildDiagnosticSummary(
        appVersion: String,
        preferences: PlayerPreferences,
        capabilities: DecoderCapabilities
    ): String = buildString {
        appendLine("--- VISH PLAYER Diagnostics (Opt-In) ---")
        appendLine("App Version: $appVersion")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        appendLine("Theme: ${preferences.themeMode.label} | Style: ${preferences.globalAppearanceMode.label}")
        appendLine("Decoders: Video=${preferences.defaultVideoDecoder.code}, Audio=${preferences.defaultAudioDecoder.code}")
        appendLine("HW/SW Decoders: Video HW=${capabilities.videoHwDecoderCount} SW=${capabilities.videoSwDecoderCount}, Audio HW=${capabilities.audioHwDecoderCount} SW=${capabilities.audioSwDecoderCount}")
        appendLine("Video Codecs: ${capabilities.supportedVideoCodecs.take(8).joinToString(", ")}")
        appendLine("Buffer Profile: ${preferences.networkBufferProfile.label}")
    }

    fun buildFeedbackUri(
        appVersion: String,
        includeDiagnostics: Boolean,
        preferences: PlayerPreferences,
        capabilities: DecoderCapabilities
    ): Uri {
        val body = buildString {
            appendLine("### Feedback for VISH PLAYER")
            appendLine("Describe your suggestion or experience:")
            appendLine()
            if (includeDiagnostics) {
                appendLine(buildDiagnosticSummary(appVersion, preferences, capabilities))
            }
        }
        return Uri.parse(GITHUB_DISCUSSIONS_URL).buildUpon()
            .appendQueryParameter("title", "[Feedback] VISH PLAYER v$appVersion")
            .appendQueryParameter("body", body)
            .build()
    }

    fun buildBugReportUri(
        appVersion: String,
        includeDiagnostics: Boolean,
        preferences: PlayerPreferences,
        capabilities: DecoderCapabilities
    ): Uri {
        val body = buildString {
            appendLine("### Bug Report")
            appendLine("**Steps to reproduce:**")
            appendLine("1. ")
            appendLine()
            appendLine("**Expected behavior:**")
            appendLine()
            appendLine("**Observed behavior:**")
            appendLine()
            if (includeDiagnostics) {
                appendLine(buildDiagnosticSummary(appVersion, preferences, capabilities))
            }
        }
        return Uri.parse(GITHUB_ISSUES_URL).buildUpon()
            .appendQueryParameter("title", "[Bug] VISH PLAYER v$appVersion")
            .appendQueryParameter("body", body)
            .build()
    }

    fun openExternalUri(context: Context, uri: Uri): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
