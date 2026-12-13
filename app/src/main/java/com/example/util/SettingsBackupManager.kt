package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.local.PlayerPreferences
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDesignStyle
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockIndicatorStyle
import com.example.data.model.DockLensIndicatorStyle
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSearchButtonStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GestureSettingsConfig
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.LyricsBackgroundStyle
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsHighlightStyle
import com.example.data.model.LyricsLineAnimationStyle
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.MiniPlayerControlId
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlayerShortcutDefaults
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PopupBackgroundStyle
import com.example.data.model.PopupControlOrder
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.PopupSizePreset
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SettingsCardStylePreset
import com.example.data.model.SettingsSearchDockConfig
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSourceProvider
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.ThemeMode
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoPlayerControlButtonsConfig
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.data.model.PlayerInteractionEffect
import com.example.update.UpdatePreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

@Serializable
data class DockAppearanceBackupDto(
    val style: String = DockVisualStyle.MATERIAL_3.name,
    val opacity: Float = 1.0f,
    val lengthFraction: Float = 0.76f,
    val cornerRadiusDp: Int = 36,
    val glassBlurDp: Float = DockSurfaceAppearance.DEFAULT_GLASS_BLUR_DP,
    val followsGlobalAppearance: Boolean = true
)

@Serializable
data class SubtitleStyleBackupDto(
    val textColorArgb: Long = SubtitleStyleConfig.DefaultPrimary.textColorArgb,
    val fontSizeSp: Float = SubtitleStyleConfig.DefaultPrimary.fontSizeSp,
    val backgroundColorArgb: Long = SubtitleStyleConfig.DefaultPrimary.backgroundColorArgb,
    val backgroundOpacity: Float = SubtitleStyleConfig.DefaultPrimary.backgroundOpacity,
    val edgeStyle: String = SubtitleStyleConfig.DefaultPrimary.edgeStyle.name,
    val verticalPositionFraction: Float = SubtitleStyleConfig.DefaultPrimary.verticalPositionFraction,
    val shadowColorArgb: Long = SubtitleStyleConfig.DefaultPrimary.shadowColorArgb,
    val shadowIntensity: Float = SubtitleStyleConfig.DefaultPrimary.shadowIntensity,
    val fontWeight: String = SubtitleStyleConfig.DefaultPrimary.fontWeight.name,
    val isItalic: Boolean = SubtitleStyleConfig.DefaultPrimary.isItalic,
    val textAlignment: String = SubtitleStyleConfig.DefaultPrimary.textAlignment.name,
    val customFontUri: String? = null,
    val customFontName: String? = null
)

@Serializable
data class SettingsBackupData(
    val themeMode: String = ThemeMode.DARK.name,
    val globalAppearanceMode: String = GlobalAppearanceMode.MATERIAL_3.name,
    val dynamicColor: Boolean = false,
    val accentPreset: String = AccentPalettePreset.VIOLET_PULSE.name,
    val customAccentColorHex: Long = PlayerPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_HEX,
    val accentColorIntensity: Float = PlayerPreferences.DEFAULT_ACCENT_COLOR_INTENSITY,
    val launcherIcon: String = AppLauncherIcon.MINIMAL_MATERIAL.name,
    val reducedMotion: Boolean = false,
    val dynamicArtworkBackground: Boolean = true,
    val musicArtworkAnimation: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val settingsCardsCornerRadiusDp: Int = PlayerPreferences.DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP,
    val settingsLayoutCornerRadiusDp: Int = PlayerPreferences.DEFAULT_SETTINGS_LAYOUT_CORNER_RADIUS_DP,
    val settingsCardStylePreset: String = SettingsCardStylePreset.BENTO.name,
    val settingsCardHeightScale: Float = PlayerPreferences.DEFAULT_SETTINGS_CARD_HEIGHT_SCALE,
    val settingsCardWidthScale: Float = PlayerPreferences.DEFAULT_SETTINGS_CARD_WIDTH_SCALE,
    val settingsCardColorIntensity: Float = PlayerPreferences.DEFAULT_SETTINGS_CARD_COLOR_INTENSITY,
    val settingsBackgroundColorIntensity: Float = PlayerPreferences.DEFAULT_SETTINGS_BACKGROUND_COLOR_INTENSITY,
    val customSeekBarStyle: String = CustomSeekBarStyle.WAVY_SEEKBAR.name,
    val playerInteractionEffect: String = PlayerInteractionEffect.RIPPLE.name,
    val overallCornerRadiusDp: Int = PlayerPreferences.DEFAULT_OVERALL_CORNER_RADIUS_DP,
    val overallSurfaceOpacity: Float = PlayerPreferences.DEFAULT_OVERALL_SURFACE_OPACITY,
    val showNewVideoLabel: Boolean = true,
    val newVideoLabelDays: Int = 7,
    val showVideoThumbnails: Boolean = true,
    val thumbnailGeneratorMode: String = ThumbnailGeneratorMode.ANDROID_FIRST.name,
    val thumbnailGenerationStrategy: String = ThumbnailGenerationStrategy.SMART_EMBEDDED_36.name,
    val tapThumbnailToSelect: Boolean = false,
    val showNetworkThumbnails: Boolean = false,
    val glassFrost: Float = LiquidGlassConfig.DEFAULT_FROST,
    val glassBackdropOpacity: Float = LiquidGlassConfig.DEFAULT_BACKDROP_OPACITY,
    val glassRefractionEdgeWidth: Float = LiquidGlassConfig.DEFAULT_REFRACTION_EDGE_WIDTH,
    val glassRefractionStrength: Float = LiquidGlassConfig.DEFAULT_REFRACTION_STRENGTH,
    val glassDepthEffect: Boolean = true,
    val glassChromaticAberration: Boolean = true,
    val glassGlow: Boolean = true,
    val dockVisible: Boolean = true,
    val dockShowLabels: Boolean = false,
    val dockShowPlayResume: Boolean = true,
    val dockDesignStyle: String = DockDesignStyle.CLASSIC.name,
    val dockLensIndicatorStyle: String = DockLensIndicatorStyle.GLASSY.name,
    val dockLensSizeScale: Float = DockCustomizationConfig.DEFAULT_LENS_SIZE_SCALE,
    val dockLensZoomIntensity: Float = DockCustomizationConfig.DEFAULT_LENS_ZOOM_INTENSITY,
    val dockLensRefraction: Float = DockCustomizationConfig.DEFAULT_LENS_REFRACTION,
    val dockLensFrost: Float = DockCustomizationConfig.DEFAULT_LENS_FROST,
    val dockPillStyle: String = DockPillStyle.SOFT_CAPSULE.name,
    val dockIndicatorStyle: String = DockIndicatorStyle.PILL.name,
    val dockIndicatorAnimation: String = DockIndicatorAnimation.JELLY_SPRING.name,
    val dockSpacingDp: Int = 16,
    val dockSearchButtonStyle: String = DockSearchButtonStyle.PRIMARY_CIRCLE.name,
    val dockIconScale: Float = 1.16f,
    val dockBottomOffsetDp: Int = 10,
    val settingsSearchDockBottomOffsetDp: Int = SettingsSearchDockConfig.DEFAULT_BOTTOM_OFFSET_DP,
    val settingsSearchDockOpacity: Float = SettingsSearchDockConfig.DEFAULT_OPACITY,
    val settingsSearchDockLengthFraction: Float = SettingsSearchDockConfig.DEFAULT_LENGTH_FRACTION,
    val settingsSearchDockSizeScale: Float = SettingsSearchDockConfig.DEFAULT_SIZE_SCALE,
    val mainDockAppearance: DockAppearanceBackupDto = DockAppearanceBackupDto(),
    val musicControlPillAppearance: DockAppearanceBackupDto = DockAppearanceBackupDto(),
    val miniPlayerPillAppearance: DockAppearanceBackupDto = DockAppearanceBackupDto(),
    val playerControlsAppearance: DockAppearanceBackupDto = DockAppearanceBackupDto(),
    val hideFavoriteInMusicPill: Boolean = false,
    val removePlayerControlsBackgroundPill: Boolean = true,
    val playerControlButtonsSerialized: String = "",
    val playerShortcuts: List<String> = PlayerShortcutDefaults.DEFAULT_ORDER.map { it.name },
    val videoTopRightControls: List<String> = VideoTopRightControlId.DefaultOrder.map { it.name },
    val videoTopLeftControlScale: Float = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE,
    val videoTopRightControlScale: Float = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE,
    val videoBottomControlScale: Float = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE,
    val videoVolumeBoostPercent: Int = PlayerPreferences.DEFAULT_VIDEO_VOLUME_BOOST_PERCENT,
    val videoVolumeBoostWarningAcknowledged: Boolean = false,
    val videoSeekBarStyle: String = VideoSeekBarStyle.WAVY.name,
    val volumeBrightnessSliderStyle: String = VolumeBrightnessSliderStyle.CURRENT.name,
    val videoControlsMaterialOpacity: Float = VideoControlsAppearanceTuning.DEFAULT_MATERIAL_OPACITY,
    val videoControlsLiquidFrost: Float = VideoControlsAppearanceTuning.DEFAULT_LIQUID_FROST,
    val videoControlsLiquidTransparency: Float = VideoControlsAppearanceTuning.DEFAULT_LIQUID_TRANSPARENCY,
    val videoControlsLiquidEffect: Float = VideoControlsAppearanceTuning.DEFAULT_LIQUID_EFFECT,
    val preferredAudioLanguage: String = "hi",
    val longPressSpeed: Float = 2.0f,
    val doubleTapSeekSec: Int = 10,
    val doubleTapCenterAction: String = DoubleTapCenterAction.PLAY_PAUSE.name,
    val rememberPosition: Boolean = true,
    val pipEnabled: Boolean = true,
    val rememberCustomZoom: Boolean = true,
    val defaultBackgroundPlayVideo: Boolean = false,
    val defaultBackgroundPlayMusic: Boolean = true,
    val handleAudioFocus: Boolean = true,
    val defaultVideoDecoder: String = VideoDecoderMode.HW.name,
    val defaultAudioDecoder: String = AudioDecoderMode.SW.name,
    val networkBufferProfile: String = NetworkBufferProfile.BALANCED.name,
    val ignoreMp4EditLists: Boolean = true,
    val allowNonIdrKeyframes: Boolean = true,
    val gestureDoubleTapSeek: Boolean = true,
    val gestureLongPressSpeed: Boolean = true,
    val gestureBrightnessVolume: Boolean = true,
    val gestureZoom: Boolean = true,
    val gestureHorizontalSeek: Boolean = true,
    val gestureSensitivity: Float = 1.0f,
    val popupShow: Boolean = true,
    val popupShowArtwork: Boolean = true,
    val popupShowTitle: Boolean = true,
    val popupShowArtist: Boolean = true,
    val popupShowPrevious: Boolean = false,
    val popupShowPlayPause: Boolean = true,
    val popupShowNext: Boolean = true,
    val popupShowFavourite: Boolean = false,
    val popupShowQueue: Boolean = false,
    val popupShowProgress: Boolean = true,
    val popupSizePreset: String = PopupSizePreset.STANDARD.name,
    val popupHeightDp: Int = 66,
    val popupArtworkSizeDp: Int = 46,
    val popupBackgroundStyle: String = PopupBackgroundStyle.ARTWORK_TINT.name,
    val popupCornerRadiusDp: Int = 26,
    val popupAnimateArtwork: Boolean = true,
    val popupAnimationIntensity: Float = 1.0f,
    val popupAnimationSpeed: Float = 1.0f,
    val popupProgressIntensity: Float = 0.72f,
    val popupControlOrder: String = PopupControlOrder.PLAY_THEN_NEXT.name,
    val popupControlOrderList: List<String> = MiniPlayerControlId.DefaultOrder.map { it.name },
    val lyricsFontSizeSp: Float = 26f,
    val lyricsFontStyle: String = LyricsFontStyle.BOLD_EXPRESSIVE.name,
    val lyricsHighlightStyle: String = LyricsHighlightStyle.GLOW_AND_SCALE.name,
    val lyricsLineAnimationStyle: String = LyricsLineAnimationStyle.FLUID_SLIDE.name,
    val lyricsInactiveOpacity: Float = 0.42f,
    val lyricsBounceAnimation: Boolean = true,
    val lyricsAnimationIntensity: Float = 1.0f,
    val lyricsScrollSpeed: Float = 1.0f,
    val lyricsBackgroundStyle: String = LyricsBackgroundStyle.ARTWORK_GRADIENT.name,
    val lyricsAnimationsEnabled: Boolean = true,
    val lyricsAutoScrollEnabled: Boolean = true,
    val lyricsSource: String = LyricsSource.AUTO.name,
    val lyricsSyncOffsetMs: Long = 0L,
    val lyricsPreferWordSynced: Boolean = true,
    val lyricsAutoFallbackLineSynced: Boolean = true,
    val lyricsTranslationMode: String = LyricsTranslationMode.ORIGINAL.name,
    val lyricsTranslationLanguageCode: String = "en",
    val musicDoubleTapCenterPlayPause: Boolean = true,
    val musicDoubleTapSeekSec: Int = 10,
    val preferredSubtitleLanguage: String = "en",
    val overrideAssSsaSubtitles: Boolean = false,
    val enabledSubtitleSources: List<String> = SubtitleSourceProvider.entries.map { it.name },
    val defaultPrimarySubtitleEnabled: Boolean = true,
    val defaultSecondarySubtitleEnabled: Boolean = false,
    val defaultPrimarySubtitleDelayMs: Long = 0L,
    val defaultSecondarySubtitleDelayMs: Long = 0L,
    val primarySubtitleStyle: SubtitleStyleBackupDto = SubtitleStyleBackupDto(),
    val secondarySubtitleStyle: SubtitleStyleBackupDto = SubtitleStyleBackupDto(
        textColorArgb = SubtitleStyleConfig.DefaultSecondary.textColorArgb,
        fontSizeSp = SubtitleStyleConfig.DefaultSecondary.fontSizeSp,
        backgroundColorArgb = SubtitleStyleConfig.DefaultSecondary.backgroundColorArgb,
        backgroundOpacity = SubtitleStyleConfig.DefaultSecondary.backgroundOpacity,
        edgeStyle = SubtitleStyleConfig.DefaultSecondary.edgeStyle.name,
        verticalPositionFraction = SubtitleStyleConfig.DefaultSecondary.verticalPositionFraction,
        shadowColorArgb = SubtitleStyleConfig.DefaultSecondary.shadowColorArgb,
        shadowIntensity = SubtitleStyleConfig.DefaultSecondary.shadowIntensity,
        fontWeight = SubtitleStyleConfig.DefaultSecondary.fontWeight.name,
        isItalic = SubtitleStyleConfig.DefaultSecondary.isItalic,
        textAlignment = SubtitleStyleConfig.DefaultSecondary.textAlignment.name
    ),
    val sortOption: String = SortOption.DATE.name,
    val sortOrder: String = SortOrder.DESCENDING.name,
    val autoScanLibrary: Boolean = true,
    val blacklistedFolderIds: List<String> = emptyList(),
    val scanHiddenFolders: Boolean = false,
    val minMediaFileSizeBytes: Long = 0L,
    val updateAutoCheckEnabled: Boolean = true,
    val includeDiagnosticsInFeedback: Boolean = false,
    val diagnosticLoggingEnabled: Boolean = false
)

@Serializable
data class SettingsBackupEnvelope(
    val app: String = APP_SIGNATURE,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val appVersion: String = "1.0",
    val checksumSha256: String = "",
    val data: SettingsBackupData = SettingsBackupData()
) {
    companion object {
        const val APP_SIGNATURE = "VISH_PLAYER_SETTINGS_BACKUP"
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

sealed class BackupValidationResult {
    data class Valid(
        val envelope: SettingsBackupEnvelope,
        val restoredPreferences: PlayerPreferences,
        val summaryLines: List<String>
    ) : BackupValidationResult()

    data class Invalid(val reason: String) : BackupValidationResult()
}

object SettingsBackupManager {

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val canonicalJson = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportToJson(
        preferences: PlayerPreferences,
        appVersion: String = "1.0",
        exportedAtEpochMs: Long = System.currentTimeMillis()
    ): String {
        val data = preferences.toBackupData()
        val checksum = computeDataChecksum(data)
        val envelope = SettingsBackupEnvelope(
            app = SettingsBackupEnvelope.APP_SIGNATURE,
            schemaVersion = SettingsBackupEnvelope.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = exportedAtEpochMs,
            appVersion = appVersion,
            checksumSha256 = checksum,
            data = data
        )
        return prettyJson.encodeToString(envelope)
    }

    fun parseAndValidate(
        rawJson: String,
        currentPreferences: PlayerPreferences = PlayerPreferences()
    ): BackupValidationResult {
        if (rawJson.isBlank()) {
            return BackupValidationResult.Invalid("The selected backup file is empty.")
        }
        val envelope = try {
            prettyJson.decodeFromString<SettingsBackupEnvelope>(rawJson)
        } catch (_: Exception) {
            return BackupValidationResult.Invalid("Invalid or corrupted backup file format.")
        }
        if (envelope.app != SettingsBackupEnvelope.APP_SIGNATURE) {
            return BackupValidationResult.Invalid("This file is not a valid VISH PLAYER backup.")
        }
        if (envelope.schemaVersion < 1 || envelope.schemaVersion > SettingsBackupEnvelope.CURRENT_SCHEMA_VERSION) {
            return BackupValidationResult.Invalid(
                "Unsupported backup version (v${envelope.schemaVersion}). Please update VISH PLAYER."
            )
        }
        if (envelope.checksumSha256.isNotBlank()) {
            val expected = computeDataChecksum(envelope.data)
            if (!envelope.checksumSha256.equals(expected, ignoreCase = true)) {
                return BackupValidationResult.Invalid(
                    "Backup checksum mismatch. The file appears modified or corrupted."
                )
            }
        }
        val restored = envelope.data.toPlayerPreferences(currentPreferences)
        val summary = buildList {
            add("Theme & Appearance: ${restored.themeMode.label} • ${restored.globalAppearanceMode.label}")
            add("Layouts: Corner ${restored.overallCornerRadiusDp}dp, Opacity ${(restored.overallSurfaceOpacity * 100).toInt()}%")
            add("Video Player: ${restored.videoSeekBarStyle.label} seek bar, ${restored.playerShortcuts.size} shortcuts")
            add("Music & Subtitles: ${restored.lyricsConfig.selectedSource.displayName}, ${restored.enabledSubtitleSources.size} subtitle sources")
            add("Folders & Codecs: ${restored.blacklistedFolderIds.size} blacklisted, ${restored.defaultVideoDecoder.code} decoder")
        }
        return BackupValidationResult.Valid(
            envelope = envelope,
            restoredPreferences = restored,
            summaryLines = summary
        )
    }

    fun writeBackupToUri(context: Context, uri: Uri, jsonText: String): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(jsonText.toByteArray(Charsets.UTF_8))
            stream.flush()
        } ?: error("Unable to open destination file for writing.")
    }

    fun readBackupFromUri(context: Context, uri: Uri): Result<String> = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("Unable to open selected backup file.")
    }

    internal fun computeDataChecksum(data: SettingsBackupData): String {
        val canonical = canonicalJson.encodeToString(data)
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun DockSurfaceAppearance.toDto() = DockAppearanceBackupDto(
        style = style.name,
        opacity = opacity,
        lengthFraction = lengthFraction,
        cornerRadiusDp = cornerRadiusDp,
        glassBlurDp = glassBlurDp,
        followsGlobalAppearance = followsGlobalAppearance
    )

    private fun DockAppearanceBackupDto.toModel() = DockSurfaceAppearance(
        style = DockVisualStyle.entries.find { it.name == style } ?: DockVisualStyle.MATERIAL_3,
        opacity = opacity,
        lengthFraction = lengthFraction,
        cornerRadiusDp = cornerRadiusDp,
        glassBlurDp = glassBlurDp,
        followsGlobalAppearance = followsGlobalAppearance
    ).normalized()

    private fun SubtitleStyleConfig.toDto() = SubtitleStyleBackupDto(
        textColorArgb = textColorArgb,
        fontSizeSp = fontSizeSp,
        backgroundColorArgb = backgroundColorArgb,
        backgroundOpacity = backgroundOpacity,
        edgeStyle = edgeStyle.name,
        verticalPositionFraction = verticalPositionFraction,
        shadowColorArgb = shadowColorArgb,
        shadowIntensity = shadowIntensity,
        fontWeight = fontWeight.name,
        isItalic = isItalic,
        textAlignment = textAlignment.name,
        customFontUri = customFontUri,
        customFontName = customFontName
    )

    private fun SubtitleStyleBackupDto.toModel(fallback: SubtitleStyleConfig) = SubtitleStyleConfig(
        textColorArgb = textColorArgb,
        fontSizeSp = fontSizeSp.coerceIn(
            SubtitleStyleConfig.MIN_FONT_SIZE_SP,
            SubtitleStyleConfig.MAX_FONT_SIZE_SP
        ),
        backgroundColorArgb = backgroundColorArgb,
        backgroundOpacity = backgroundOpacity.coerceIn(0f, 1f),
        edgeStyle = SubtitleEdgeStyle.entries.find { it.name == edgeStyle } ?: fallback.edgeStyle,
        verticalPositionFraction = verticalPositionFraction.coerceIn(0.06f, 0.94f),
        shadowColorArgb = shadowColorArgb,
        shadowIntensity = shadowIntensity.coerceIn(0f, 1f),
        fontWeight = com.example.data.model.SubtitleFontWeight.entries.find { it.name == fontWeight } ?: fallback.fontWeight,
        isItalic = isItalic,
        textAlignment = com.example.data.model.SubtitleTextAlignment.entries.find { it.name == textAlignment } ?: fallback.textAlignment,
        customFontUri = customFontUri?.takeIf { it.isNotBlank() },
        customFontName = customFontName?.takeIf { it.isNotBlank() }
    )

    private fun PlayerPreferences.toBackupData(): SettingsBackupData = SettingsBackupData(
        themeMode = themeMode.name,
        globalAppearanceMode = globalAppearanceMode.name,
        dynamicColor = dynamicColor,
        accentPreset = accentPreset.name,
        customAccentColorHex = customAccentColorHex,
        accentColorIntensity = accentColorIntensity,
        launcherIcon = launcherIcon.name,
        reducedMotion = reducedMotion,
        dynamicArtworkBackground = dynamicArtworkBackground,
        musicArtworkAnimation = musicArtworkAnimation,
        hapticsEnabled = hapticsEnabled,
        settingsCardsCornerRadiusDp = settingsCardsCornerRadiusDp,
        settingsLayoutCornerRadiusDp = settingsLayoutCornerRadiusDp,
        settingsCardStylePreset = settingsCardStylePreset.name,
        settingsCardHeightScale = settingsCardHeightScale,
        settingsCardWidthScale = settingsCardWidthScale,
        settingsCardColorIntensity = settingsCardColorIntensity,
        settingsBackgroundColorIntensity = settingsBackgroundColorIntensity,
        customSeekBarStyle = customSeekBarStyle.name,
        overallCornerRadiusDp = overallCornerRadiusDp,
        overallSurfaceOpacity = overallSurfaceOpacity,
        showNewVideoLabel = showNewVideoLabel,
        newVideoLabelDays = newVideoLabelDays,
        showVideoThumbnails = showVideoThumbnails,
        thumbnailGeneratorMode = thumbnailGeneratorMode.name,
        thumbnailGenerationStrategy = thumbnailGenerationStrategy.name,
        tapThumbnailToSelect = tapThumbnailToSelect,
        showNetworkThumbnails = showNetworkThumbnails,
        glassFrost = liquidGlassConfig.frost,
        glassBackdropOpacity = liquidGlassConfig.backdropOpacity,
        glassRefractionEdgeWidth = liquidGlassConfig.refractionEdgeWidth,
        glassRefractionStrength = liquidGlassConfig.refractionStrength,
        glassDepthEffect = liquidGlassConfig.depthEffect,
        glassChromaticAberration = liquidGlassConfig.chromaticAberration,
        glassGlow = liquidGlassConfig.glassGlow,
        dockVisible = dockConfig.isVisible,
        dockShowLabels = dockConfig.showLabels,
        dockShowPlayResume = dockConfig.showSearchButton,
        dockDesignStyle = dockConfig.designStyle.name,
        dockLensIndicatorStyle = dockConfig.lensIndicatorStyle.name,
        dockLensSizeScale = dockConfig.clampedLensSizeScale,
        dockLensZoomIntensity = dockConfig.clampedLensZoomIntensity,
        dockLensRefraction = dockConfig.clampedLensRefraction,
        dockLensFrost = dockConfig.clampedLensFrost,
        dockPillStyle = dockConfig.pillStyle.name,
        dockIndicatorStyle = dockConfig.indicatorStyle.name,
        dockIndicatorAnimation = dockConfig.indicatorAnimation.name,
        dockSpacingDp = dockConfig.dockSpacingDp,
        dockSearchButtonStyle = dockConfig.searchButtonStyle.name,
        dockIconScale = dockConfig.iconScale,
        dockBottomOffsetDp = dockConfig.clampedBottomOffsetDp,
        settingsSearchDockBottomOffsetDp = settingsSearchDockConfig.normalized().bottomOffsetDp,
        settingsSearchDockOpacity = settingsSearchDockConfig.normalized().opacity,
        settingsSearchDockLengthFraction = settingsSearchDockConfig.normalized().lengthFraction,
        settingsSearchDockSizeScale = settingsSearchDockConfig.normalized().sizeScale,
        mainDockAppearance = mainDockAppearance.toDto(),
        musicControlPillAppearance = musicControlPillAppearance.toDto(),
        miniPlayerPillAppearance = miniPlayerPillAppearance.toDto(),
        playerControlsAppearance = playerControlsAppearance.toDto(),
        hideFavoriteInMusicPill = hideFavoriteInMusicPill,
        removePlayerControlsBackgroundPill = removePlayerControlsBackgroundPill,
        playerControlButtonsSerialized = playerControlButtonsConfig.serialize(),
        playerShortcuts = playerShortcuts.map { it.name },
        videoTopRightControls = videoTopRightControls.map { it.name },
        videoTopLeftControlScale = videoTopLeftControlScale,
        videoTopRightControlScale = videoTopRightControlScale,
        videoBottomControlScale = videoBottomControlScale,
        videoVolumeBoostPercent = videoVolumeBoostPercent,
        videoVolumeBoostWarningAcknowledged = videoVolumeBoostWarningAcknowledged,
        videoSeekBarStyle = videoSeekBarStyle.name,
        volumeBrightnessSliderStyle = volumeBrightnessSliderStyle.name,
        videoControlsMaterialOpacity = videoControlsAppearanceTuning.materialOpacity,
        videoControlsLiquidFrost = videoControlsAppearanceTuning.liquidFrost,
        videoControlsLiquidTransparency = videoControlsAppearanceTuning.liquidTransparency,
        videoControlsLiquidEffect = videoControlsAppearanceTuning.liquidEffect,
        preferredAudioLanguage = preferredAudioLanguage,
        longPressSpeed = longPressSpeed,
        doubleTapSeekSec = doubleTapSeekSec,
        doubleTapCenterAction = doubleTapCenterAction.name,
        rememberPosition = rememberPosition,
        pipEnabled = pipEnabled,
        rememberCustomZoom = rememberCustomZoom,
        defaultBackgroundPlayVideo = defaultBackgroundPlayVideo,
        defaultBackgroundPlayMusic = defaultBackgroundPlayMusic,
        handleAudioFocus = handleAudioFocus,
        defaultVideoDecoder = defaultVideoDecoder.name,
        defaultAudioDecoder = defaultAudioDecoder.name,
        networkBufferProfile = networkBufferProfile.name,
        ignoreMp4EditLists = ignoreMp4EditLists,
        allowNonIdrKeyframes = allowNonIdrKeyframes,
        gestureDoubleTapSeek = gestureConfig.doubleTapSeekEnabled,
        gestureLongPressSpeed = gestureConfig.longPressSpeedEnabled,
        gestureBrightnessVolume = gestureConfig.brightnessVolumeEnabled,
        gestureZoom = gestureConfig.zoomGesturesEnabled,
        gestureHorizontalSeek = gestureConfig.horizontalSeekEnabled,
        gestureSensitivity = gestureConfig.gestureSensitivity,
        popupShow = popupPlayerConfig.showPopupPlayer,
        popupShowArtwork = popupPlayerConfig.showArtwork,
        popupShowTitle = popupPlayerConfig.showTitle,
        popupShowArtist = popupPlayerConfig.showArtist,
        popupShowPrevious = popupPlayerConfig.showPrevious,
        popupShowPlayPause = popupPlayerConfig.showPlayPause,
        popupShowNext = popupPlayerConfig.showNext,
        popupShowFavourite = popupPlayerConfig.showFavourite,
        popupShowQueue = popupPlayerConfig.showQueue,
        popupShowProgress = popupPlayerConfig.showProgress,
        popupSizePreset = popupPlayerConfig.sizePreset.name,
        popupHeightDp = popupPlayerConfig.clampedHeightDp,
        popupArtworkSizeDp = popupPlayerConfig.artworkSizeDp,
        popupBackgroundStyle = popupPlayerConfig.backgroundStyle.name,
        popupCornerRadiusDp = popupPlayerConfig.cornerRadiusDp,
        popupAnimateArtwork = popupPlayerConfig.animateArtwork,
        popupAnimationIntensity = popupPlayerConfig.animationIntensity,
        popupAnimationSpeed = popupPlayerConfig.animationSpeed,
        popupProgressIntensity = popupPlayerConfig.clampedProgressIntensity,
        popupControlOrder = popupPlayerConfig.controlOrder.name,
        popupControlOrderList = popupPlayerConfig.normalizedControlOrder.map { it.name },
        lyricsFontSizeSp = lyricsConfig.fontSizeSp,
        lyricsFontStyle = lyricsConfig.fontStyle.name,
        lyricsHighlightStyle = lyricsConfig.highlightStyle.name,
        lyricsLineAnimationStyle = lyricsConfig.lineAnimationStyle.name,
        lyricsInactiveOpacity = lyricsConfig.inactiveOpacity,
        lyricsBounceAnimation = lyricsConfig.bounceAnimation,
        lyricsAnimationIntensity = lyricsConfig.animationIntensity,
        lyricsScrollSpeed = lyricsConfig.scrollSpeed,
        lyricsBackgroundStyle = lyricsConfig.backgroundStyle.name,
        lyricsAnimationsEnabled = lyricsConfig.animationsEnabled,
        lyricsAutoScrollEnabled = lyricsConfig.autoScrollEnabled,
        lyricsSource = lyricsConfig.selectedSource.name,
        lyricsSyncOffsetMs = lyricsConfig.syncOffsetMs,
        lyricsPreferWordSynced = lyricsConfig.preferWordSynced,
        lyricsAutoFallbackLineSynced = lyricsConfig.autoFallbackLineSynced,
        lyricsTranslationMode = lyricsConfig.translationMode.name,
        lyricsTranslationLanguageCode = lyricsConfig.translationLanguageCode,
        musicDoubleTapCenterPlayPause = musicDoubleTapCenterPlayPause,
        musicDoubleTapSeekSec = musicDoubleTapSeekSec,
        preferredSubtitleLanguage = preferredSubtitleLanguage,
        overrideAssSsaSubtitles = overrideAssSsaSubtitles,
        enabledSubtitleSources = enabledSubtitleSources.map { it.name },
        defaultPrimarySubtitleEnabled = defaultPrimarySubtitleEnabled,
        defaultSecondarySubtitleEnabled = defaultSecondarySubtitleEnabled,
        defaultPrimarySubtitleDelayMs = defaultPrimarySubtitleDelayMs,
        defaultSecondarySubtitleDelayMs = defaultSecondarySubtitleDelayMs,
        primarySubtitleStyle = primarySubtitleStyle.toDto(),
        secondarySubtitleStyle = secondarySubtitleStyle.toDto(),
        sortOption = sortOption.name,
        sortOrder = sortOrder.name,
        autoScanLibrary = autoScanLibrary,
        blacklistedFolderIds = blacklistedFolderIds.sorted(),
        scanHiddenFolders = scanHiddenFolders,
        minMediaFileSizeBytes = minMediaFileSizeBytes,
        updateAutoCheckEnabled = updatePreferences.autoCheckEnabled,
        includeDiagnosticsInFeedback = includeDiagnosticsInFeedback,
        diagnosticLoggingEnabled = diagnosticLoggingEnabled,
        playerInteractionEffect = playerInteractionEffect.name
    )

    private fun SettingsBackupData.toPlayerPreferences(base: PlayerPreferences): PlayerPreferences = base.copy(
        themeMode = ThemeMode.entries.find { it.name == themeMode } ?: base.themeMode,
        globalAppearanceMode = GlobalAppearanceMode.entries.find { it.name == globalAppearanceMode } ?: base.globalAppearanceMode,
        dynamicColor = dynamicColor,
        accentPreset = AccentPalettePreset.entries.find { it.name == accentPreset } ?: base.accentPreset,
        customAccentColorHex = customAccentColorHex or 0xFF000000L,
        accentColorIntensity = accentColorIntensity.coerceIn(
            PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY,
            PlayerPreferences.MAX_ACCENT_COLOR_INTENSITY
        ),
        launcherIcon = AppLauncherIcon.entries.find { it.name == launcherIcon } ?: base.launcherIcon,
        reducedMotion = reducedMotion,
        dynamicArtworkBackground = dynamicArtworkBackground,
        musicArtworkAnimation = musicArtworkAnimation,
        hapticsEnabled = hapticsEnabled,
        settingsCardsCornerRadiusDp = settingsCardsCornerRadiusDp.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
            PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
        ),
        settingsLayoutCornerRadiusDp = settingsLayoutCornerRadiusDp.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
            PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
        ),
        settingsCardStylePreset = SettingsCardStylePreset.entries.find { it.name == settingsCardStylePreset }
            ?: base.settingsCardStylePreset,
        settingsCardHeightScale = settingsCardHeightScale.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CARD_HEIGHT_SCALE,
            PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE
        ),
        settingsCardWidthScale = settingsCardWidthScale.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE,
            PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE
        ),
        settingsCardColorIntensity = settingsCardColorIntensity.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CARD_COLOR_INTENSITY,
            PlayerPreferences.MAX_SETTINGS_CARD_COLOR_INTENSITY
        ),
        settingsBackgroundColorIntensity = settingsBackgroundColorIntensity.coerceIn(
            PlayerPreferences.MIN_SETTINGS_BACKGROUND_COLOR_INTENSITY,
            PlayerPreferences.MAX_SETTINGS_BACKGROUND_COLOR_INTENSITY
        ),
        customSeekBarStyle = CustomSeekBarStyle.entries.find { it.name == customSeekBarStyle }
            ?: base.customSeekBarStyle,
        playerInteractionEffect = PlayerInteractionEffect.entries.find { it.name == playerInteractionEffect }
            ?: base.playerInteractionEffect,
        overallCornerRadiusDp = overallCornerRadiusDp.coerceIn(
            PlayerPreferences.MIN_OVERALL_CORNER_RADIUS_DP,
            PlayerPreferences.MAX_OVERALL_CORNER_RADIUS_DP
        ),
        overallSurfaceOpacity = overallSurfaceOpacity.coerceIn(
            PlayerPreferences.MIN_OVERALL_SURFACE_OPACITY,
            PlayerPreferences.MAX_OVERALL_SURFACE_OPACITY
        ),
        showNewVideoLabel = showNewVideoLabel,
        newVideoLabelDays = newVideoLabelDays,
        showVideoThumbnails = showVideoThumbnails,
        thumbnailGeneratorMode = ThumbnailGeneratorMode.entries.find { it.name == thumbnailGeneratorMode } ?: base.thumbnailGeneratorMode,
        thumbnailGenerationStrategy = ThumbnailGenerationStrategy.entries.find { it.name == thumbnailGenerationStrategy } ?: base.thumbnailGenerationStrategy,
        tapThumbnailToSelect = tapThumbnailToSelect,
        showNetworkThumbnails = showNetworkThumbnails,
        liquidGlassConfig = LiquidGlassConfig(
            frost = glassFrost,
            backdropOpacity = glassBackdropOpacity,
            refractionEdgeWidth = glassRefractionEdgeWidth,
            refractionStrength = glassRefractionStrength,
            depthEffect = glassDepthEffect,
            chromaticAberration = glassChromaticAberration,
            glassGlow = glassGlow
        ).normalized(),
        dockConfig = base.dockConfig.copy(
            isVisible = dockVisible,
            showLabels = dockShowLabels,
            showSearchButton = dockShowPlayResume,
            designStyle = DockDesignStyle.entries.find { it.name == dockDesignStyle } ?: base.dockConfig.designStyle,
            lensIndicatorStyle = DockLensIndicatorStyle.entries.find { it.name == dockLensIndicatorStyle } ?: base.dockConfig.lensIndicatorStyle,
            lensSizeScale = dockLensSizeScale.coerceIn(
                DockCustomizationConfig.MIN_LENS_SIZE_SCALE,
                DockCustomizationConfig.MAX_LENS_SIZE_SCALE
            ),
            lensZoomIntensity = dockLensZoomIntensity.coerceIn(
                DockCustomizationConfig.MIN_LENS_ZOOM_INTENSITY,
                DockCustomizationConfig.MAX_LENS_ZOOM_INTENSITY
            ),
            lensRefraction = dockLensRefraction.coerceIn(
                DockCustomizationConfig.MIN_LENS_REFRACTION,
                DockCustomizationConfig.MAX_LENS_REFRACTION
            ),
            lensFrost = dockLensFrost.coerceIn(
                DockCustomizationConfig.MIN_LENS_FROST,
                DockCustomizationConfig.MAX_LENS_FROST
            ),
            pillStyle = DockPillStyle.entries.find { it.name == dockPillStyle } ?: base.dockConfig.pillStyle,
            indicatorStyle = DockIndicatorStyle.entries.find { it.name == dockIndicatorStyle } ?: base.dockConfig.indicatorStyle,
            indicatorAnimation = DockIndicatorAnimation.entries.find { it.name == dockIndicatorAnimation } ?: base.dockConfig.indicatorAnimation,
            dockSpacingDp = dockSpacingDp.coerceIn(6, 24),
            searchButtonStyle = DockSearchButtonStyle.entries.find { it.name == dockSearchButtonStyle } ?: base.dockConfig.searchButtonStyle,
            iconScale = dockIconScale.coerceIn(0.85f, 1.25f),
            bottomOffsetDp = dockBottomOffsetDp.coerceIn(
                DockCustomizationConfig.MIN_BOTTOM_OFFSET_DP,
                DockCustomizationConfig.MAX_BOTTOM_OFFSET_DP
            )
        ),
        settingsSearchDockConfig = SettingsSearchDockConfig(
            bottomOffsetDp = settingsSearchDockBottomOffsetDp,
            opacity = settingsSearchDockOpacity,
            lengthFraction = settingsSearchDockLengthFraction,
            sizeScale = settingsSearchDockSizeScale
        ).normalized(),
        mainDockAppearance = mainDockAppearance.toModel(),
        musicControlPillAppearance = musicControlPillAppearance.toModel(),
        miniPlayerPillAppearance = miniPlayerPillAppearance.toModel(),
        playerControlsAppearance = playerControlsAppearance.toModel(),
        hideFavoriteInMusicPill = hideFavoriteInMusicPill,
        removePlayerControlsBackgroundPill = removePlayerControlsBackgroundPill,
        playerControlButtonsConfig = VideoPlayerControlButtonsConfig.deserialize(playerControlButtonsSerialized),
        playerShortcuts = playerShortcuts
            .mapNotNull { t -> PlayerShortcutId.entries.find { it.name == t } }
            .distinct(),
        videoTopRightControls = videoTopRightControls
            .mapNotNull { t -> VideoTopRightControlId.entries.find { it.name == t } }
            .distinct(),
        videoTopLeftControlScale = videoTopLeftControlScale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        ),
        videoTopRightControlScale = videoTopRightControlScale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        ),
        videoBottomControlScale = videoBottomControlScale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        ),
        videoVolumeBoostPercent = videoVolumeBoostPercent.coerceIn(
            PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
            PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
        ),
        videoVolumeBoostWarningAcknowledged = videoVolumeBoostWarningAcknowledged,
        videoSeekBarStyle = VideoSeekBarStyle.entries.find { it.name == videoSeekBarStyle } ?: VideoSeekBarStyle.WAVY,
        volumeBrightnessSliderStyle = VolumeBrightnessSliderStyle.entries.find { it.name == volumeBrightnessSliderStyle }
            ?: VolumeBrightnessSliderStyle.CURRENT,
        videoControlsAppearanceTuning = VideoControlsAppearanceTuning(
            materialOpacity = videoControlsMaterialOpacity,
            liquidFrost = videoControlsLiquidFrost,
            liquidTransparency = videoControlsLiquidTransparency,
            liquidEffect = videoControlsLiquidEffect
        ).normalized(),
        preferredAudioLanguage = preferredAudioLanguage.ifBlank { "hi" },
        longPressSpeed = longPressSpeed.coerceIn(1.25f, 4.0f),
        doubleTapSeekSec = doubleTapSeekSec.coerceIn(5, 60),
        doubleTapCenterAction = DoubleTapCenterAction.entries.find { it.name == doubleTapCenterAction } ?: DoubleTapCenterAction.PLAY_PAUSE,
        rememberPosition = rememberPosition,
        pipEnabled = pipEnabled,
        rememberCustomZoom = rememberCustomZoom,
        defaultOrientationMode = ScreenOrientationMode.AUTO,
        defaultAspectRatio = AspectRatioMode.FIT,
        defaultBackgroundPlayVideo = defaultBackgroundPlayVideo,
        defaultBackgroundPlayMusic = defaultBackgroundPlayMusic,
        handleAudioFocus = handleAudioFocus,
        defaultVideoDecoder = VideoDecoderMode.entries.find { it.name == defaultVideoDecoder } ?: VideoDecoderMode.HW,
        defaultAudioDecoder = AudioDecoderMode.entries.find { it.name == defaultAudioDecoder } ?: AudioDecoderMode.SW,
        networkBufferProfile = NetworkBufferProfile.entries.find { it.name == networkBufferProfile } ?: NetworkBufferProfile.BALANCED,
        ignoreMp4EditLists = ignoreMp4EditLists,
        allowNonIdrKeyframes = allowNonIdrKeyframes,
        gestureConfig = GestureSettingsConfig(
            doubleTapSeekEnabled = gestureDoubleTapSeek,
            longPressSpeedEnabled = gestureLongPressSpeed,
            brightnessVolumeEnabled = gestureBrightnessVolume,
            zoomGesturesEnabled = gestureZoom,
            horizontalSeekEnabled = gestureHorizontalSeek,
            gestureSensitivity = gestureSensitivity.coerceIn(0.5f, 1.8f)
        ),
        popupPlayerConfig = PopupPlayerConfig(
            showPopupPlayer = popupShow,
            showArtwork = popupShowArtwork,
            showTitle = popupShowTitle,
            showArtist = popupShowArtist,
            showPrevious = popupShowPrevious,
            showPlayPause = popupShowPlayPause,
            showNext = popupShowNext,
            showFavourite = popupShowFavourite,
            showQueue = popupShowQueue,
            showProgress = popupShowProgress,
            sizePreset = PopupSizePreset.entries.find { it.name == popupSizePreset } ?: PopupSizePreset.STANDARD,
            heightDp = popupHeightDp.coerceIn(PopupPlayerConfig.MIN_HEIGHT_DP, PopupPlayerConfig.MAX_HEIGHT_DP),
            artworkSizeDp = popupArtworkSizeDp.coerceIn(38, 64),
            backgroundStyle = PopupBackgroundStyle.entries.find { it.name == popupBackgroundStyle } ?: PopupBackgroundStyle.ARTWORK_TINT,
            cornerRadiusDp = popupCornerRadiusDp.coerceIn(14, 36),
            animateArtwork = popupAnimateArtwork,
            animationIntensity = popupAnimationIntensity.coerceIn(0.2f, 1.5f),
            animationSpeed = popupAnimationSpeed.coerceIn(0.5f, 2.0f),
            progressColorIntensity = popupProgressIntensity.coerceIn(0.15f, 1.0f),
            controlOrder = PopupControlOrder.entries.find { it.name == popupControlOrder } ?: PopupControlOrder.PLAY_THEN_NEXT,
            controlOrderList = MiniPlayerControlId.normalizeOrder(
                popupControlOrderList.mapNotNull { t -> MiniPlayerControlId.entries.find { it.name == t } }
            ),
            swipeRightNext = true,
            swipeLeftPrev = true,
            swipeUpExpand = true,
            swipeDownCollapse = true
        ),
        lyricsConfig = LyricsConfig(
            fontSizeSp = lyricsFontSizeSp.coerceIn(16f, 40f),
            fontStyle = LyricsFontStyle.entries.find { it.name == lyricsFontStyle } ?: LyricsFontStyle.BOLD_EXPRESSIVE,
            highlightStyle = LyricsHighlightStyle.entries.find { it.name == lyricsHighlightStyle } ?: LyricsHighlightStyle.GLOW_AND_SCALE,
            lineAnimationStyle = LyricsLineAnimationStyle.entries.find { it.name == lyricsLineAnimationStyle } ?: LyricsLineAnimationStyle.FLUID_SLIDE,
            inactiveOpacity = lyricsInactiveOpacity.coerceIn(0.15f, 0.75f),
            bounceAnimation = lyricsBounceAnimation,
            animationIntensity = lyricsAnimationIntensity.coerceIn(0.2f, 1.5f),
            scrollSpeed = lyricsScrollSpeed.coerceIn(0.5f, 2.0f),
            backgroundStyle = LyricsBackgroundStyle.entries.find { it.name == lyricsBackgroundStyle } ?: LyricsBackgroundStyle.ARTWORK_GRADIENT,
            animationsEnabled = lyricsAnimationsEnabled,
            autoScrollEnabled = lyricsAutoScrollEnabled,
            selectedSource = LyricsSource.entries.find { it.name == lyricsSource } ?: LyricsSource.AUTO,
            syncOffsetMs = lyricsSyncOffsetMs.coerceIn(-10_000L, 10_000L),
            preferWordSynced = lyricsPreferWordSynced,
            autoFallbackLineSynced = lyricsAutoFallbackLineSynced,
            translationMode = LyricsTranslationMode.entries.find { it.name == lyricsTranslationMode } ?: LyricsTranslationMode.ORIGINAL,
            translationLanguageCode = lyricsTranslationLanguageCode.ifBlank { "en" }
        ),
        musicDoubleTapCenterPlayPause = musicDoubleTapCenterPlayPause,
        musicDoubleTapSeekSec = musicDoubleTapSeekSec.coerceIn(5, 30),
        preferredSubtitleLanguage = preferredSubtitleLanguage.ifBlank { "en" },
        overrideAssSsaSubtitles = overrideAssSsaSubtitles,
        enabledSubtitleSources = enabledSubtitleSources
            .mapNotNull { t -> SubtitleSourceProvider.entries.find { it.name == t } }
            .distinct(),
        defaultPrimarySubtitleEnabled = defaultPrimarySubtitleEnabled,
        defaultSecondarySubtitleEnabled = defaultSecondarySubtitleEnabled,
        defaultPrimarySubtitleDelayMs = defaultPrimarySubtitleDelayMs.coerceIn(-15_000L, 15_000L),
        defaultSecondarySubtitleDelayMs = defaultSecondarySubtitleDelayMs.coerceIn(-15_000L, 15_000L),
        primarySubtitleStyle = primarySubtitleStyle.toModel(SubtitleStyleConfig.DefaultPrimary),
        secondarySubtitleStyle = secondarySubtitleStyle.toModel(SubtitleStyleConfig.DefaultSecondary),
        sortOption = SortOption.entries.find { it.name == sortOption } ?: SortOption.DATE,
        sortOrder = SortOrder.entries.find { it.name == sortOrder } ?: SortOrder.DESCENDING,
        autoScanLibrary = autoScanLibrary,
        blacklistedFolderIds = blacklistedFolderIds.filter { it.isNotBlank() }.toSet(),
        scanHiddenFolders = scanHiddenFolders,
        minMediaFileSizeBytes = minMediaFileSizeBytes.coerceAtLeast(0L),
        updatePreferences = base.updatePreferences.copy(autoCheckEnabled = updateAutoCheckEnabled),
        includeDiagnosticsInFeedback = includeDiagnosticsInFeedback,
        diagnosticLoggingEnabled = diagnosticLoggingEnabled
    )
}
