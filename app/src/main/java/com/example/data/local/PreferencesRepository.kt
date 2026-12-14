package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDesignStyle
import com.example.data.model.DockDestination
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
import com.example.data.model.LyricsTranslationCatalog
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.MiniPlayerControlId
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.NewVideoLabelPolicy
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
import com.example.data.model.SubtitleFontWeight
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSourceProvider
import com.example.data.model.SubtitleTextAlignment
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.VideoPlayerControlButtonsConfig
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.ThemeMode
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.data.model.VideoDecoderMode
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.data.model.PlayerInteractionEffect
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.update.UpdatePreferences
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

private val Context.vishDataStore: DataStore<Preferences> by preferencesDataStore(name = "vish_player_prefs")

data class PlayerPreferences(
    val sortOption: SortOption = SortOption.DATE,
    val sortOrder: SortOrder = SortOrder.DESCENDING,
    val longPressSpeed: Float = 2.0f,
    val doubleTapSeekSec: Int = 10,
    val doubleTapCenterAction: DoubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
    val rememberPosition: Boolean = true,
    val defaultVideoDecoder: VideoDecoderMode = VideoDecoderMode.HW,
    val defaultAudioDecoder: AudioDecoderMode = AudioDecoderMode.SW,
    val primarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultPrimary,
    val secondarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultSecondary,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val globalAppearanceMode: GlobalAppearanceMode = GlobalAppearanceMode.MATERIAL_3,
    val launcherIcon: AppLauncherIcon = AppLauncherIcon.MINIMAL_MATERIAL,
    val dynamicColor: Boolean = false,
    val reducedMotion: Boolean = false,
    val accentPreset: AccentPalettePreset = AccentPalettePreset.VIOLET_PULSE,
    val customAccentColorHex: Long = DEFAULT_CUSTOM_ACCENT_COLOR_HEX,
    val accentColorIntensity: Float = DEFAULT_ACCENT_COLOR_INTENSITY,
    val dynamicArtworkBackground: Boolean = true,
    val musicArtworkAnimation: Boolean = true,
    val defaultOrientationMode: ScreenOrientationMode = ScreenOrientationMode.AUTO,
    val defaultAspectRatio: AspectRatioMode = AspectRatioMode.FIT,
    val defaultBackgroundPlayVideo: Boolean = false,
    val defaultBackgroundPlayMusic: Boolean = true,
    val musicPlaybackSpeed: Float = 1.0f,
    val pipEnabled: Boolean = true,
    val rememberCustomZoom: Boolean = true,
    val savedZoomState: ZoomState = ZoomState(),
    val autoScanLibrary: Boolean = true,
    val networkBufferProfile: NetworkBufferProfile = NetworkBufferProfile.BALANCED,
    val ignoreMp4EditLists: Boolean = true,
    val allowNonIdrKeyframes: Boolean = true,
    val handleAudioFocus: Boolean = true,
    val playerShortcuts: List<PlayerShortcutId> = PlayerShortcutDefaults.DEFAULT_ORDER,
    val gestureConfig: GestureSettingsConfig = GestureSettingsConfig(),
    val dockConfig: DockCustomizationConfig = DockCustomizationConfig(),
    val mainDockAppearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMainDock,
    val musicControlPillAppearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMusicControlPill,
    val miniPlayerPillAppearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMiniPlayerPill,
    val playerControlsAppearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultPlayerControls,
    val removePlayerControlsBackgroundPill: Boolean = true,
    val playerControlButtonsConfig: VideoPlayerControlButtonsConfig = VideoPlayerControlButtonsConfig(),
    val popupPlayerConfig: PopupPlayerConfig = PopupPlayerConfig(),
    val lyricsConfig: LyricsConfig = LyricsConfig(),
    val updatePreferences: UpdatePreferences = UpdatePreferences(),
    val liquidGlassConfig: LiquidGlassConfig = LiquidGlassConfig(),
    val showNewVideoLabel: Boolean = true,
    val newVideoLabelDays: Int = NewVideoLabelPolicy.DEFAULT_DAYS,
    val showVideoThumbnails: Boolean = true,
    val thumbnailGeneratorMode: ThumbnailGeneratorMode = ThumbnailGeneratorMode.ANDROID_FIRST,
    val thumbnailGenerationStrategy: ThumbnailGenerationStrategy = ThumbnailGenerationStrategy.SMART_EMBEDDED_36,
    val tapThumbnailToSelect: Boolean = false,
    val showNetworkThumbnails: Boolean = false,
    val hapticsEnabled: Boolean = true,
    // Independent Settings corner radius, live card customization & custom seekbar preferences
    val settingsCardsCornerRadiusDp: Int = DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP,
    val settingsLayoutCornerRadiusDp: Int = DEFAULT_SETTINGS_LAYOUT_CORNER_RADIUS_DP,
    val settingsCardStylePreset: SettingsCardStylePreset = SettingsCardStylePreset.BENTO,
    val settingsCardHeightScale: Float = DEFAULT_SETTINGS_CARD_HEIGHT_SCALE,
    val settingsCardWidthScale: Float = DEFAULT_SETTINGS_CARD_WIDTH_SCALE,
    val settingsCardColorIntensity: Float = DEFAULT_SETTINGS_CARD_COLOR_INTENSITY,
    val settingsBackgroundColorIntensity: Float = DEFAULT_SETTINGS_BACKGROUND_COLOR_INTENSITY,
    val customSeekBarStyle: CustomSeekBarStyle = CustomSeekBarStyle.WAVY_SEEKBAR,
    // Legacy compatibility fields (Settings UI NEVER uses opacity or universal radius coupling)
    val overallCornerRadiusDp: Int = DEFAULT_OVERALL_CORNER_RADIUS_DP,
    val overallSurfaceOpacity: Float = DEFAULT_OVERALL_SURFACE_OPACITY,
    val hideFavoriteInMusicPill: Boolean = false,
    val videoSeekBarStyle: VideoSeekBarStyle = VideoSeekBarStyle.WAVY,
    val preferredAudioLanguage: String = "hi",
    val videoTopRightControls: List<VideoTopRightControlId> = VideoTopRightControlId.DefaultOrder,
    val videoTopLeftControlScale: Float = DEFAULT_VIDEO_CONTROL_SCALE,
    val videoTopRightControlScale: Float = DEFAULT_VIDEO_CONTROL_SCALE,
    val videoBottomControlScale: Float = DEFAULT_VIDEO_CONTROL_SCALE,
    val videoVolumeBoostPercent: Int = DEFAULT_VIDEO_VOLUME_BOOST_PERCENT,
    val videoVolumeBoostWarningAcknowledged: Boolean = false,
    val musicDoubleTapCenterPlayPause: Boolean = true,
    val musicDoubleTapSeekSec: Int = 10,
    val blacklistedFolderIds: Set<String> = emptySet(),
    val scanHiddenFolders: Boolean = false,
    val minMediaFileSizeBytes: Long = 0L,
    val preferredSubtitleLanguage: String = "en",
    val overrideAssSsaSubtitles: Boolean = false,
    val subtitleFontsFolderUri: String? = null,
    val selectedSubtitleFontUri: String? = null,
    val selectedSubtitleFontName: String? = null,
    val enabledSubtitleSources: List<SubtitleSourceProvider> = SubtitleSourceProvider.entries,
    val defaultPrimarySubtitleEnabled: Boolean = true,
    val defaultSecondarySubtitleEnabled: Boolean = false,
    val defaultPrimarySubtitleDelayMs: Long = 0L,
    val defaultSecondarySubtitleDelayMs: Long = 0L,
    val includeDiagnosticsInFeedback: Boolean = false,
    val diagnosticLoggingEnabled: Boolean = false,
    val diagnosticLogsFolderUri: String? = null,
    val volumeBrightnessSliderStyle: VolumeBrightnessSliderStyle = VolumeBrightnessSliderStyle.SEGMENTED,
    val videoControlsAppearanceTuning: VideoControlsAppearanceTuning = VideoControlsAppearanceTuning(),
    val playerInteractionEffect: PlayerInteractionEffect = PlayerInteractionEffect.GLOW,
    val settingsSearchDockConfig: SettingsSearchDockConfig = SettingsSearchDockConfig()
) {
    companion object {
        const val MIN_SETTINGS_CORNER_RADIUS_DP = 8
        const val MAX_SETTINGS_CORNER_RADIUS_DP = 36
        const val DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP = 36
        const val DEFAULT_SETTINGS_LAYOUT_CORNER_RADIUS_DP = 36
        const val MIN_SETTINGS_CARD_HEIGHT_SCALE = 0.65f
        const val MAX_SETTINGS_CARD_HEIGHT_SCALE = 1.85f
        const val DEFAULT_SETTINGS_CARD_HEIGHT_SCALE = 1.09f
        const val MIN_SETTINGS_CARD_WIDTH_SCALE = 0.55f
        const val MAX_SETTINGS_CARD_WIDTH_SCALE = 1.00f
        const val DEFAULT_SETTINGS_CARD_WIDTH_SCALE = 1.0f
        const val MIN_SETTINGS_CARD_COLOR_INTENSITY = 0.0f
        const val MAX_SETTINGS_CARD_COLOR_INTENSITY = 1.0f
        const val DEFAULT_SETTINGS_CARD_COLOR_INTENSITY = 1.0f
        const val MIN_SETTINGS_BACKGROUND_COLOR_INTENSITY = 0.0f
        const val MAX_SETTINGS_BACKGROUND_COLOR_INTENSITY = 1.0f
        const val DEFAULT_SETTINGS_BACKGROUND_COLOR_INTENSITY = 0.0f
        const val DEFAULT_CUSTOM_ACCENT_COLOR_HEX = 0xFF64E8DEL
        const val MIN_ACCENT_COLOR_INTENSITY = 0.25f
        const val MAX_ACCENT_COLOR_INTENSITY = 1.0f
        const val DEFAULT_ACCENT_COLOR_INTENSITY = 0.78f
        const val MIN_OVERALL_CORNER_RADIUS_DP = 8
        const val MAX_OVERALL_CORNER_RADIUS_DP = 36
        const val DEFAULT_OVERALL_CORNER_RADIUS_DP = 24
        const val MIN_OVERALL_SURFACE_OPACITY = 0.35f
        const val MAX_OVERALL_SURFACE_OPACITY = 1.0f
        const val DEFAULT_OVERALL_SURFACE_OPACITY = 1.0f
        const val MIN_VIDEO_CONTROL_SCALE = 0.75f
        const val MAX_VIDEO_CONTROL_SCALE = 1.35f
        const val DEFAULT_VIDEO_CONTROL_SCALE = 1.0f
        const val MIN_VIDEO_VOLUME_BOOST_PERCENT = 100
        const val MAX_VIDEO_VOLUME_BOOST_PERCENT = 200
        const val DEFAULT_VIDEO_VOLUME_BOOST_PERCENT = 100
    }

    val isGlobalGlass: Boolean
        get() = globalAppearanceMode == GlobalAppearanceMode.GLASS

    /**
     * Resolves the runtime visual style for a dock/pill surface:
     * - If the surface follows Global Appearance (`followsGlobalAppearance == true`),
     *   its visual style automatically synchronizes with [globalAppearanceMode].
     * - If the user explicitly overrode the surface style (`followsGlobalAppearance == false`),
     *   the per-component style override is preserved independently of [globalAppearanceMode].
     * Independent opacity, length, corner radius, and blur preferences are always preserved.
     */
    fun resolveSurfaceAppearance(saved: DockSurfaceAppearance): DockSurfaceAppearance =
        saved.resolveWith(globalAppearanceMode)

    val effectiveMainDockAppearance: DockSurfaceAppearance
        get() = resolveSurfaceAppearance(mainDockAppearance)

    val effectiveMusicControlPillAppearance: DockSurfaceAppearance
        get() = resolveSurfaceAppearance(musicControlPillAppearance)

    val effectiveMiniPlayerPillAppearance: DockSurfaceAppearance
        get() = resolveSurfaceAppearance(miniPlayerPillAppearance)

    val effectivePlayerControlsAppearance: DockSurfaceAppearance
        get() = resolveSurfaceAppearance(playerControlsAppearance)
}

class PreferencesRepository(context: Context) {

    private val context: Context = context.applicationContext ?: context

    @Volatile
    private var cachedLatestPrefs: PlayerPreferences? = null

    fun currentCachedPreferences(): PlayerPreferences? = cachedLatestPrefs

    private object Keys {
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val LONG_PRESS_SPEED = floatPreferencesKey("long_press_speed")
        val DOUBLE_TAP_SEEK_SEC = intPreferencesKey("double_tap_seek_sec")
        val DOUBLE_TAP_CENTER_ACTION = stringPreferencesKey("double_tap_center_action")
        val REMEMBER_POSITION = booleanPreferencesKey("remember_position")
        val DEFAULT_VIDEO_DECODER = stringPreferencesKey("default_video_decoder")
        val DEFAULT_AUDIO_DECODER = stringPreferencesKey("default_audio_decoder")

        // Primary subtitle style
        val SUB1_TEXT_COLOR = longPreferencesKey("sub1_text_color")
        val SUB1_FONT_SIZE = floatPreferencesKey("sub1_font_size")
        val SUB1_BG_COLOR = longPreferencesKey("sub1_bg_color")
        val SUB1_BG_OPACITY = floatPreferencesKey("sub1_bg_opacity")
        val SUB1_EDGE_STYLE = stringPreferencesKey("sub1_edge_style")
        val SUB1_POS_Y = floatPreferencesKey("sub1_pos_y")
        val SUB1_SHADOW_COLOR = longPreferencesKey("sub1_shadow_color")
        val SUB1_SHADOW_INTENSITY = floatPreferencesKey("sub1_shadow_intensity")
        val SUB1_FONT_WEIGHT = stringPreferencesKey("sub1_font_weight")
        val SUB1_ITALIC = booleanPreferencesKey("sub1_italic")
        val SUB1_ALIGNMENT = stringPreferencesKey("sub1_alignment")
        val SUB1_FONT_URI = stringPreferencesKey("sub1_font_uri")
        val SUB1_FONT_NAME = stringPreferencesKey("sub1_font_name")

        // Secondary subtitle style
        val SUB2_TEXT_COLOR = longPreferencesKey("sub2_text_color")
        val SUB2_FONT_SIZE = floatPreferencesKey("sub2_font_size")
        val SUB2_BG_COLOR = longPreferencesKey("sub2_bg_color")
        val SUB2_BG_OPACITY = floatPreferencesKey("sub2_bg_opacity")
        val SUB2_EDGE_STYLE = stringPreferencesKey("sub2_edge_style")
        val SUB2_POS_Y = floatPreferencesKey("sub2_pos_y")
        val SUB2_SHADOW_COLOR = longPreferencesKey("sub2_shadow_color")
        val SUB2_SHADOW_INTENSITY = floatPreferencesKey("sub2_shadow_intensity")
        val SUB2_FONT_WEIGHT = stringPreferencesKey("sub2_font_weight")
        val SUB2_ITALIC = booleanPreferencesKey("sub2_italic")
        val SUB2_ALIGNMENT = stringPreferencesKey("sub2_alignment")
        val SUB2_FONT_URI = stringPreferencesKey("sub2_font_uri")
        val SUB2_FONT_NAME = stringPreferencesKey("sub2_font_name")

        // Appearance & Motion
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val GLOBAL_APPEARANCE_MODE = stringPreferencesKey("global_appearance_mode")
        val APP_LAUNCHER_ICON = stringPreferencesKey("app_launcher_icon")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val CUSTOM_ACCENT_COLOR_HEX = longPreferencesKey("custom_accent_color_hex")
        val ACCENT_COLOR_INTENSITY = floatPreferencesKey("accent_color_intensity")
        val DYNAMIC_ARTWORK_BG = booleanPreferencesKey("dynamic_artwork_bg")
        val MUSIC_ARTWORK_ANIM = booleanPreferencesKey("music_artwork_anim")

        // Liquid Glass Customization (preserved independently of GlobalAppearanceMode)
        val GLASS_FROST = floatPreferencesKey("liquid_glass_frost")
        val GLASS_BACKDROP_OPACITY = floatPreferencesKey("liquid_glass_backdrop_opacity")
        val GLASS_REFRACTION_EDGE_WIDTH = floatPreferencesKey("liquid_glass_refraction_edge_width")
        val GLASS_REFRACTION_STRENGTH = floatPreferencesKey("liquid_glass_refraction_strength")
        val GLASS_DEPTH_EFFECT = booleanPreferencesKey("liquid_glass_depth_effect")
        val GLASS_CHROMATIC_ABERRATION = booleanPreferencesKey("liquid_glass_chromatic_aberration")
        val GLASS_GLOW = booleanPreferencesKey("liquid_glass_glow")

        // New Video Labels, Thumbnails & Global Haptics
        val SHOW_NEW_VIDEO_LABEL = booleanPreferencesKey("show_new_video_label")
        val NEW_VIDEO_LABEL_DAYS = intPreferencesKey("new_video_label_days")
        val SHOW_VIDEO_THUMBNAILS = booleanPreferencesKey("show_video_thumbnails")
        val THUMBNAIL_GENERATOR_MODE = stringPreferencesKey("thumbnail_generator_mode")
        val THUMBNAIL_GENERATION_STRATEGY = stringPreferencesKey("thumbnail_generation_strategy")
        val TAP_THUMBNAIL_TO_SELECT = booleanPreferencesKey("tap_thumbnail_to_select")
        val SHOW_NETWORK_THUMBNAILS = booleanPreferencesKey("show_network_thumbnails")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")

        // Player & Playback
        val DEFAULT_ORIENTATION = stringPreferencesKey("default_orientation")
        val DEFAULT_ASPECT_RATIO = stringPreferencesKey("default_aspect_ratio")
        val DEFAULT_BG_PLAY_VIDEO = booleanPreferencesKey("default_bg_play_video")
        val DEFAULT_BG_PLAY_MUSIC = booleanPreferencesKey("default_bg_play_music")
        val MUSIC_PLAYBACK_SPEED = floatPreferencesKey("music_playback_speed")
        val PIP_ENABLED = booleanPreferencesKey("pip_enabled")
        val REMEMBER_CUSTOM_ZOOM = booleanPreferencesKey("remember_custom_zoom")
        val SAVED_ZOOM_MODE = stringPreferencesKey("saved_zoom_mode")
        val SAVED_ZOOM_UNIFORM = floatPreferencesKey("saved_zoom_uniform")
        val SAVED_ZOOM_SPLIT_X = floatPreferencesKey("saved_zoom_split_x")
        val SAVED_ZOOM_SPLIT_Y = floatPreferencesKey("saved_zoom_split_y")
        val AUTO_SCAN_LIBRARY = booleanPreferencesKey("auto_scan_library")
        val NETWORK_BUFFER_PROFILE = stringPreferencesKey("network_buffer_profile")
        val IGNORE_MP4_EDIT_LISTS = booleanPreferencesKey("ignore_mp4_edit_lists")
        val ALLOW_NON_IDR_KEYFRAMES = booleanPreferencesKey("allow_non_idr_keyframes")
        val HANDLE_AUDIO_FOCUS = booleanPreferencesKey("handle_audio_focus")
        val PLAYER_SHORTCUTS = stringPreferencesKey("player_shortcuts")
        val PLAYER_CONTROL_BUTTONS_CONFIG = stringPreferencesKey("player_control_buttons_config")
        val PLAYER_CTRL_REMOVE_BG_PILL = booleanPreferencesKey("player_controls_remove_background_pill")

        // Gestures
        val GESTURE_DOUBLE_TAP = booleanPreferencesKey("gesture_double_tap")
        val GESTURE_LONG_PRESS = booleanPreferencesKey("gesture_long_press")
        val GESTURE_BRIGHTNESS_VOL = booleanPreferencesKey("gesture_brightness_vol")
        val GESTURE_ZOOM = booleanPreferencesKey("gesture_zoom")
        val GESTURE_HORIZ_SEEK = booleanPreferencesKey("gesture_horiz_seek")
        val GESTURE_SENSITIVITY = floatPreferencesKey("gesture_sensitivity")

        // Dock Customization
        val DOCK_VISIBLE = booleanPreferencesKey("dock_visible")
        val DOCK_SHOW_LABELS = booleanPreferencesKey("dock_show_labels")
        val DOCK_SHOW_SEARCH = booleanPreferencesKey("dock_show_search")
        val DOCK_DESIGN_STYLE = stringPreferencesKey("dock_design_style")
        val DOCK_LENS_INDICATOR_STYLE = stringPreferencesKey("dock_lens_indicator_style")
        val DOCK_LENS_SIZE_SCALE = floatPreferencesKey("dock_lens_size_scale")
        val DOCK_LENS_ZOOM_INTENSITY = floatPreferencesKey("dock_lens_zoom_intensity")
        val DOCK_LENS_REFRACTION = floatPreferencesKey("dock_lens_refraction")
        val DOCK_LENS_FROST = floatPreferencesKey("dock_lens_frost")
        val DOCK_PILL_STYLE = stringPreferencesKey("dock_pill_style")
        val DOCK_INDICATOR_STYLE = stringPreferencesKey("dock_indicator_style")
        val DOCK_INDICATOR_ANIM = stringPreferencesKey("dock_indicator_anim")
        val DOCK_SPACING_DP = intPreferencesKey("dock_spacing_dp")
        val DOCK_SEARCH_STYLE = stringPreferencesKey("dock_search_style")
        val DOCK_ICON_SCALE = floatPreferencesKey("dock_icon_scale")
        val DOCK_ORDER = stringPreferencesKey("dock_order")

        // Settings Floating Search Dock
        val SETTINGS_SEARCH_DOCK_BOTTOM_OFFSET_DP = intPreferencesKey("settings_search_dock_bottom_offset_dp")
        val SETTINGS_SEARCH_DOCK_OPACITY = floatPreferencesKey("settings_search_dock_opacity")
        val SETTINGS_SEARCH_DOCK_LENGTH_FRACTION = floatPreferencesKey("settings_search_dock_length_fraction")
        val SETTINGS_SEARCH_DOCK_SIZE_SCALE = floatPreferencesKey("settings_search_dock_size_scale")

        // Independent Dock Surface Appearances (Main Bottom Dock, Music Control Pill, Mini Player Pill)
        val MAIN_DOCK_STYLE = stringPreferencesKey("main_dock_visual_style")
        val MAIN_DOCK_OPACITY = floatPreferencesKey("main_dock_opacity")
        // First-install defaults & migration safety markers
        val FIRST_INSTALL_DEFAULTS_VERSION = intPreferencesKey("first_install_defaults_version")
        val IS_LEGACY_MIGRATED_USER = booleanPreferencesKey("is_legacy_migrated_user")

        val MAIN_DOCK_FOLLOW_GLOBAL = booleanPreferencesKey("main_dock_follow_global_appearance")
        val MAIN_DOCK_LENGTH = floatPreferencesKey("main_dock_length_fraction")
        val MAIN_DOCK_CORNER_DP = intPreferencesKey("main_dock_corner_radius_dp")
        val MAIN_DOCK_GLASS_BLUR_DP = floatPreferencesKey("main_dock_glass_blur_dp")

        val MUSIC_CTRL_STYLE = stringPreferencesKey("music_control_pill_visual_style")
        val MUSIC_CTRL_FOLLOW_GLOBAL = booleanPreferencesKey("music_control_pill_follow_global_appearance")
        val MUSIC_CTRL_OPACITY = floatPreferencesKey("music_control_pill_opacity")
        val MUSIC_CTRL_LENGTH = floatPreferencesKey("music_control_pill_length_fraction")
        val MUSIC_CTRL_CORNER_DP = intPreferencesKey("music_control_pill_corner_radius_dp")
        val MUSIC_CTRL_GLASS_BLUR_DP = floatPreferencesKey("music_control_pill_glass_blur_dp")

        val MINI_PILL_STYLE = stringPreferencesKey("mini_player_pill_visual_style")
        val MINI_PILL_FOLLOW_GLOBAL = booleanPreferencesKey("mini_player_pill_follow_global_appearance")
        val MINI_PILL_OPACITY = floatPreferencesKey("mini_player_pill_opacity")
        val MINI_PILL_LENGTH = floatPreferencesKey("mini_player_pill_length_fraction")
        val MINI_PILL_CORNER_DP = intPreferencesKey("mini_player_pill_corner_radius_dp")
        val MINI_PILL_GLASS_BLUR_DP = floatPreferencesKey("mini_player_pill_glass_blur_dp")

        val PLAYER_CTRL_STYLE = stringPreferencesKey("player_controls_visual_style")
        val PLAYER_CTRL_FOLLOW_GLOBAL = booleanPreferencesKey("player_controls_follow_global_appearance")
        val PLAYER_CTRL_OPACITY = floatPreferencesKey("player_controls_opacity")
        val PLAYER_CTRL_LENGTH = floatPreferencesKey("player_controls_length_fraction")
        val PLAYER_CTRL_CORNER_DP = intPreferencesKey("player_controls_corner_radius_dp")
        val PLAYER_CTRL_GLASS_BLUR_DP = floatPreferencesKey("player_controls_glass_blur_dp")

        // Popup Mini Player Customization
        val POPUP_SHOW = booleanPreferencesKey("popup_show")
        val POPUP_ARTWORK = booleanPreferencesKey("popup_artwork")
        val POPUP_TITLE = booleanPreferencesKey("popup_title")
        val POPUP_ARTIST = booleanPreferencesKey("popup_artist")
        val POPUP_PREV = booleanPreferencesKey("popup_prev")
        val POPUP_PLAY_PAUSE = booleanPreferencesKey("popup_play_pause")
        val POPUP_NEXT = booleanPreferencesKey("popup_next")
        val POPUP_FAV = booleanPreferencesKey("popup_fav")
        val POPUP_QUEUE = booleanPreferencesKey("popup_queue")
        val POPUP_PROGRESS = booleanPreferencesKey("popup_progress")
        val POPUP_SIZE = stringPreferencesKey("popup_size")
        val POPUP_ARTWORK_SIZE = intPreferencesKey("popup_artwork_size")
        val POPUP_BG_STYLE = stringPreferencesKey("popup_bg_style")
        val POPUP_CORNER_RADIUS = intPreferencesKey("popup_corner_radius")
        val POPUP_ANIMATE_ART = booleanPreferencesKey("popup_animate_art")
        val POPUP_ANIM_INTENSITY = floatPreferencesKey("popup_anim_intensity")
        val POPUP_ANIM_SPEED = floatPreferencesKey("popup_anim_speed")
        val POPUP_CONTROL_ORDER = stringPreferencesKey("popup_control_order")
        val POPUP_SWIPE_RIGHT = booleanPreferencesKey("popup_swipe_right")
        val POPUP_SWIPE_LEFT = booleanPreferencesKey("popup_swipe_left")
        val POPUP_SWIPE_UP = booleanPreferencesKey("popup_swipe_up")
        val POPUP_SWIPE_DOWN = booleanPreferencesKey("popup_swipe_down")

        // Lyrics Customization
        val LYRICS_FONT_SIZE = floatPreferencesKey("lyrics_font_size")
        val LYRICS_FONT_STYLE = stringPreferencesKey("lyrics_font_style")
        val LYRICS_HIGHLIGHT_STYLE = stringPreferencesKey("lyrics_highlight_style")
        val LYRICS_INACTIVE_OPACITY = floatPreferencesKey("lyrics_inactive_opacity")
        val LYRICS_BOUNCE = booleanPreferencesKey("lyrics_bounce")
        val LYRICS_ANIM_INTENSITY = floatPreferencesKey("lyrics_anim_intensity")
        val LYRICS_SCROLL_SPEED = floatPreferencesKey("lyrics_scroll_speed")
        val LYRICS_BG_STYLE = stringPreferencesKey("lyrics_bg_style")
        val LYRICS_ANIMS_ENABLED = booleanPreferencesKey("lyrics_anims_enabled")
        val LYRICS_AUTO_SCROLL = booleanPreferencesKey("lyrics_auto_scroll")
        val LYRICS_SOURCE = stringPreferencesKey("lyrics_source")
        val LYRICS_SYNC_OFFSET_MS = longPreferencesKey("lyrics_sync_offset_ms")
        val LYRICS_PREFER_WORD_SYNCED = booleanPreferencesKey("lyrics_prefer_word_synced")
        val LYRICS_AUTO_FALLBACK_LINE = booleanPreferencesKey("lyrics_auto_fallback_line")
        val LYRICS_TRANSLATION_MODE = stringPreferencesKey("lyrics_translation_mode")
        val LYRICS_TRANSLATION_LANG = stringPreferencesKey("lyrics_translation_language_code")

        // In-App Updates
        val UPDATE_AUTO_CHECK = booleanPreferencesKey("update_auto_check")
        val UPDATE_LAST_CHECK_MS = longPreferencesKey("update_last_check_ms")
        val UPDATE_LAST_CHECKED_VERSION = stringPreferencesKey("update_last_checked_version")
        val UPDATE_SKIPPED_TAG = stringPreferencesKey("update_skipped_tag")
        val UPDATE_SKIPPED_CODE = longPreferencesKey("update_skipped_code")
        val UPDATE_LAST_KNOWN_VERSION = stringPreferencesKey("update_last_known_version")
        val UPDATE_LAST_KNOWN_URL = stringPreferencesKey("update_last_known_url")
        val UPDATE_PENDING_APK_PATH = stringPreferencesKey("update_pending_apk_path")
        val UPDATE_PENDING_APK_VERSION = stringPreferencesKey("update_pending_apk_version")

        // Complete Settings Architecture keys
        val SETTINGS_CARDS_CORNER_RADIUS_DP = intPreferencesKey("settings_cards_corner_radius_dp")
        val SETTINGS_LAYOUT_CORNER_RADIUS_DP = intPreferencesKey("settings_layout_corner_radius_dp")
        val SETTINGS_CARD_STYLE_PRESET = stringPreferencesKey("settings_card_style_preset")
        val SETTINGS_CARD_HEIGHT_SCALE = floatPreferencesKey("settings_card_height_scale")
        val SETTINGS_CARD_WIDTH_SCALE = floatPreferencesKey("settings_card_width_scale")
        val SETTINGS_CARD_COLOR_INTENSITY = floatPreferencesKey("settings_card_color_intensity")
        val SETTINGS_BACKGROUND_COLOR_INTENSITY = floatPreferencesKey("settings_background_color_intensity")
        val CUSTOM_SEEK_BAR_STYLE = stringPreferencesKey("custom_seek_bar_style")
        val OVERALL_CORNER_RADIUS_DP = intPreferencesKey("overall_corner_radius_dp")
        val OVERALL_SURFACE_OPACITY = floatPreferencesKey("overall_surface_opacity")
        val DOCK_BOTTOM_OFFSET_DP = intPreferencesKey("dock_bottom_offset_dp")
        val POPUP_HEIGHT_DP = intPreferencesKey("popup_height_dp")
        val POPUP_PROGRESS_INTENSITY = floatPreferencesKey("popup_progress_intensity")
        val POPUP_CONTROL_ORDER_LIST = stringPreferencesKey("popup_control_order_list")
        val HIDE_FAV_IN_MUSIC_PILL = booleanPreferencesKey("hide_fav_in_music_pill")
        val VIDEO_SEEK_BAR_STYLE = stringPreferencesKey("video_seek_bar_style")
        val PREFERRED_AUDIO_LANGUAGE = stringPreferencesKey("preferred_audio_language")
        val VIDEO_TOP_RIGHT_CONTROLS = stringPreferencesKey("video_top_right_controls")
        val VIDEO_TOP_LEFT_CONTROL_SCALE = floatPreferencesKey("video_top_left_control_scale")
        val VIDEO_TOP_RIGHT_CONTROL_SCALE = floatPreferencesKey("video_top_right_control_scale")
        val VIDEO_BOTTOM_CONTROL_SCALE = floatPreferencesKey("video_bottom_control_scale")
        val VIDEO_VOLUME_BOOST_PERCENT = intPreferencesKey("video_volume_boost_percent")
        val VIDEO_VOLUME_BOOST_WARNING_ACK = booleanPreferencesKey("video_volume_boost_warning_ack")
        val LYRICS_LINE_ANIMATION_STYLE = stringPreferencesKey("lyrics_line_animation_style")
        val MUSIC_DOUBLE_TAP_CENTER = booleanPreferencesKey("music_double_tap_center_play_pause")
        val MUSIC_DOUBLE_TAP_SEEK_SEC = intPreferencesKey("music_double_tap_seek_sec")
        val BLACKLISTED_FOLDERS = stringPreferencesKey("blacklisted_folder_ids")
        val SCAN_HIDDEN_FOLDERS = booleanPreferencesKey("scan_hidden_folders")
        val MIN_MEDIA_FILE_SIZE_BYTES = longPreferencesKey("min_media_file_size_bytes")
        val PREFERRED_SUBTITLE_LANGUAGE = stringPreferencesKey("preferred_subtitle_language")
        val OVERRIDE_ASS_SSA_SUBTITLES = booleanPreferencesKey("override_ass_ssa_subtitles")
        val SUBTITLE_FONTS_FOLDER_URI = stringPreferencesKey("subtitle_fonts_folder_uri")
        val SELECTED_SUBTITLE_FONT_URI = stringPreferencesKey("selected_subtitle_font_uri")
        val SELECTED_SUBTITLE_FONT_NAME = stringPreferencesKey("selected_subtitle_font_name")
        val ENABLED_SUBTITLE_SOURCES = stringPreferencesKey("enabled_subtitle_sources")
        val DEFAULT_PRIMARY_SUB_ENABLED = booleanPreferencesKey("default_primary_sub_enabled")
        val DEFAULT_SECONDARY_SUB_ENABLED = booleanPreferencesKey("default_secondary_sub_enabled")
        val DEFAULT_PRIMARY_SUB_DELAY_MS = longPreferencesKey("default_primary_sub_delay_ms")
        val DEFAULT_SECONDARY_SUB_DELAY_MS = longPreferencesKey("default_secondary_sub_delay_ms")
        val INCLUDE_DIAGNOSTICS_IN_FEEDBACK = booleanPreferencesKey("include_diagnostics_in_feedback")
        val DIAGNOSTIC_LOGGING_ENABLED = booleanPreferencesKey("diagnostic_logging_enabled")
        val DIAGNOSTIC_LOGS_FOLDER_URI = stringPreferencesKey("diagnostic_logs_folder_uri")
        val VOLUME_BRIGHTNESS_SLIDER_STYLE = stringPreferencesKey("volume_brightness_slider_style")
        val VIDEO_CTRL_MATERIAL_OPACITY = floatPreferencesKey("video_ctrl_material_opacity")
        val VIDEO_CTRL_LIQUID_FROST = floatPreferencesKey("video_ctrl_liquid_frost")
        val VIDEO_CTRL_LIQUID_TRANSPARENCY = floatPreferencesKey("video_ctrl_liquid_transparency")
        val VIDEO_CTRL_LIQUID_EFFECT = floatPreferencesKey("video_ctrl_liquid_effect")
        val PLAYER_INTERACTION_EFFECT = stringPreferencesKey("player_interaction_effect")
    }

    val preferencesFlow: Flow<PlayerPreferences> = context.vishDataStore.data.map { prefs ->
        val def1 = SubtitleStyleConfig.DefaultPrimary
        val def2 = SubtitleStyleConfig.DefaultSecondary
        val defDock = DockCustomizationConfig()
        val defPopup = PopupPlayerConfig()
        val defLyrics = LyricsConfig()
        val defGesture = GestureSettingsConfig()

        val shortcutsRaw = prefs[Keys.PLAYER_SHORTCUTS]
        val parsedShortcuts = when {
            shortcutsRaw == null -> PlayerShortcutDefaults.DEFAULT_ORDER
            shortcutsRaw == "__NONE__" -> emptyList()
            shortcutsRaw.isBlank() -> PlayerShortcutDefaults.DEFAULT_ORDER
            else -> shortcutsRaw.split(',')
                .mapNotNull { token -> PlayerShortcutId.entries.find { it.name == token.trim() } }
                .distinct()
                .ifEmpty { PlayerShortcutDefaults.DEFAULT_ORDER }
        }

        val parsedDockOrder = DockDestination.DEFAULT_ORDER

        val isLegacyFallback = prefs[Keys.IS_LEGACY_MIGRATED_USER] == true ||
            (prefs.asMap().isNotEmpty() && prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] == null)
        val isPhase1Fallback = !isLegacyFallback &&
            prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] == 1
        val isPhase2Fallback = !isLegacyFallback &&
            prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] == 2
        val isPrePhase3Fallback = isLegacyFallback || isPhase1Fallback || isPhase2Fallback

        val fallbackThemeMode = if (isLegacyFallback) ThemeMode.SYSTEM else ThemeMode.DARK
        val fallbackGlobalAppearance = when {
            isLegacyFallback -> GlobalAppearanceMode.MATERIAL_3
            isPhase1Fallback -> GlobalAppearanceMode.GLASS
            else -> GlobalAppearanceMode.MATERIAL_3
        }
        val fallbackLauncherIcon = when {
            isLegacyFallback -> AppLauncherIcon.ORIGINAL_PREMIUM
            isPhase1Fallback -> AppLauncherIcon.GLASS_PREMIUM_2
            else -> AppLauncherIcon.MINIMAL_MATERIAL
        }
        val fallbackDynamicColor = isLegacyFallback || isPhase1Fallback
        val fallbackAccentPreset = if (isLegacyFallback || isPhase1Fallback) {
            AccentPalettePreset.EXPRESSIVE_SAGE
        } else {
            AccentPalettePreset.VIOLET_PULSE
        }
        val fallbackPillStyle = if (isLegacyFallback || isPhase1Fallback) {
            DockPillStyle.FLOATING_PILL
        } else {
            defDock.pillStyle
        }
        val fallbackDockSpacingDp = if (isLegacyFallback || isPhase1Fallback) 12 else defDock.dockSpacingDp
        val fallbackIconScale = when {
            isLegacyFallback || isPhase1Fallback -> 1.0f
            isPhase2Fallback -> 1.16f
            else -> defDock.iconScale
        }
        val fallbackDockBottomOffsetDp = if (isPrePhase3Fallback) 10 else defDock.bottomOffsetDp
        val fallbackRemovePlayerBgPill = !(isLegacyFallback || isPhase1Fallback)

        val fallbackMainDock = when {
            isLegacyFallback -> DockSurfaceAppearance.LegacyMainDock
            isPhase1Fallback -> DockSurfaceAppearance.Phase1MainDock
            isPhase2Fallback -> DockSurfaceAppearance.Phase2MainDock
            else -> DockSurfaceAppearance.DefaultMainDock
        }
        val fallbackMusicCtrl = when {
            isLegacyFallback -> DockSurfaceAppearance.LegacyMusicControlPill
            isPhase1Fallback -> DockSurfaceAppearance.Phase1MusicControlPill
            else -> DockSurfaceAppearance.DefaultMusicControlPill
        }
        val fallbackMiniPill = when {
            isLegacyFallback -> DockSurfaceAppearance.LegacyMiniPlayerPill
            isPhase1Fallback -> DockSurfaceAppearance.Phase1MiniPlayerPill
            else -> DockSurfaceAppearance.DefaultMiniPlayerPill
        }
        val fallbackPlayerCtrl = when {
            isLegacyFallback -> DockSurfaceAppearance.LegacyPlayerControls
            isPhase1Fallback -> DockSurfaceAppearance.Phase1PlayerControls
            else -> DockSurfaceAppearance.DefaultPlayerControls
        }
        val fallbackLiquidGlass = if (isPrePhase3Fallback) {
            LiquidGlassConfig.Phase2Default
        } else {
            LiquidGlassConfig()
        }
        val fallbackSettingsCardsCornerDp = if (isPrePhase3Fallback) {
            24
        } else {
            PlayerPreferences.DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP
        }
        val fallbackSettingsLayoutCornerDp = if (isPrePhase3Fallback) {
            24
        } else {
            PlayerPreferences.DEFAULT_SETTINGS_LAYOUT_CORNER_RADIUS_DP
        }
        val fallbackSettingsCardHeightScale = if (isPrePhase3Fallback) {
            1.0f
        } else {
            PlayerPreferences.DEFAULT_SETTINGS_CARD_HEIGHT_SCALE
        }
        val fallbackSettingsCardColorIntensity = if (isPrePhase3Fallback) {
            0.45f
        } else {
            PlayerPreferences.DEFAULT_SETTINGS_CARD_COLOR_INTENSITY
        }
        val fallbackSettingsBgColorIntensity = if (isPrePhase3Fallback) {
            0.45f
        } else {
            PlayerPreferences.DEFAULT_SETTINGS_BACKGROUND_COLOR_INTENSITY
        }
        val fallbackSearchDock = if (isPrePhase3Fallback) {
            SettingsSearchDockConfig.Phase2Default
        } else {
            SettingsSearchDockConfig()
        }
        val fallbackVolumeBrightnessSliderStyle = if (isPrePhase3Fallback) {
            VolumeBrightnessSliderStyle.CURRENT
        } else {
            VolumeBrightnessSliderStyle.SEGMENTED
        }
        val fallbackPlayerInteractionEffect = if (isPrePhase3Fallback) {
            PlayerInteractionEffect.RIPPLE
        } else {
            PlayerInteractionEffect.GLOW
        }

        PlayerPreferences(
            sortOption = prefs[Keys.SORT_OPTION]?.let { n -> SortOption.entries.find { it.name == n } } ?: SortOption.DATE,
            sortOrder = prefs[Keys.SORT_ORDER]?.let { n -> SortOrder.entries.find { it.name == n } } ?: SortOrder.DESCENDING,
            longPressSpeed = (prefs[Keys.LONG_PRESS_SPEED] ?: 2.0f).coerceIn(1.25f, 4.0f),
            doubleTapSeekSec = (prefs[Keys.DOUBLE_TAP_SEEK_SEC] ?: 10).coerceIn(5, 60),
            doubleTapCenterAction = prefs[Keys.DOUBLE_TAP_CENTER_ACTION]?.let { n ->
                DoubleTapCenterAction.entries.find { it.name == n }
            } ?: DoubleTapCenterAction.PLAY_PAUSE,
            rememberPosition = prefs[Keys.REMEMBER_POSITION] ?: true,
            defaultVideoDecoder = prefs[Keys.DEFAULT_VIDEO_DECODER]?.let { n ->
                VideoDecoderMode.entries.find { it.name == n }
            } ?: VideoDecoderMode.HW,
            defaultAudioDecoder = prefs[Keys.DEFAULT_AUDIO_DECODER]?.let { n ->
                AudioDecoderMode.entries.find { it.name == n }
            } ?: AudioDecoderMode.SW,
            primarySubtitleStyle = SubtitleStyleConfig(
                textColorArgb = prefs[Keys.SUB1_TEXT_COLOR] ?: def1.textColorArgb,
                fontSizeSp = (prefs[Keys.SUB1_FONT_SIZE] ?: def1.fontSizeSp).coerceIn(
                    SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                    SubtitleStyleConfig.MAX_FONT_SIZE_SP
                ),
                backgroundColorArgb = prefs[Keys.SUB1_BG_COLOR] ?: def1.backgroundColorArgb,
                backgroundOpacity = (prefs[Keys.SUB1_BG_OPACITY] ?: def1.backgroundOpacity).coerceIn(0f, 1f),
                edgeStyle = prefs[Keys.SUB1_EDGE_STYLE]?.let { n ->
                    SubtitleEdgeStyle.entries.find { it.name == n }
                } ?: def1.edgeStyle,
                verticalPositionFraction = (prefs[Keys.SUB1_POS_Y] ?: def1.verticalPositionFraction).coerceIn(0.06f, 0.94f),
                shadowColorArgb = prefs[Keys.SUB1_SHADOW_COLOR] ?: def1.shadowColorArgb,
                shadowIntensity = (prefs[Keys.SUB1_SHADOW_INTENSITY] ?: def1.shadowIntensity).coerceIn(0f, 1f),
                fontWeight = prefs[Keys.SUB1_FONT_WEIGHT]?.let { n ->
                    SubtitleFontWeight.entries.find { it.name == n }
                } ?: def1.fontWeight,
                isItalic = prefs[Keys.SUB1_ITALIC] ?: def1.isItalic,
                textAlignment = prefs[Keys.SUB1_ALIGNMENT]?.let { n ->
                    SubtitleTextAlignment.entries.find { it.name == n }
                } ?: def1.textAlignment,
                customFontUri = prefs[Keys.SUB1_FONT_URI]?.takeIf { it.isNotBlank() },
                customFontName = prefs[Keys.SUB1_FONT_NAME]?.takeIf { it.isNotBlank() }
            ),
            secondarySubtitleStyle = SubtitleStyleConfig(
                textColorArgb = prefs[Keys.SUB2_TEXT_COLOR] ?: def2.textColorArgb,
                fontSizeSp = (prefs[Keys.SUB2_FONT_SIZE] ?: def2.fontSizeSp).coerceIn(
                    SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                    SubtitleStyleConfig.MAX_FONT_SIZE_SP
                ),
                backgroundColorArgb = prefs[Keys.SUB2_BG_COLOR] ?: def2.backgroundColorArgb,
                backgroundOpacity = (prefs[Keys.SUB2_BG_OPACITY] ?: def2.backgroundOpacity).coerceIn(0f, 1f),
                edgeStyle = prefs[Keys.SUB2_EDGE_STYLE]?.let { n ->
                    SubtitleEdgeStyle.entries.find { it.name == n }
                } ?: def2.edgeStyle,
                verticalPositionFraction = (prefs[Keys.SUB2_POS_Y] ?: def2.verticalPositionFraction).coerceIn(0.06f, 0.94f),
                shadowColorArgb = prefs[Keys.SUB2_SHADOW_COLOR] ?: def2.shadowColorArgb,
                shadowIntensity = (prefs[Keys.SUB2_SHADOW_INTENSITY] ?: def2.shadowIntensity).coerceIn(0f, 1f),
                fontWeight = prefs[Keys.SUB2_FONT_WEIGHT]?.let { n ->
                    SubtitleFontWeight.entries.find { it.name == n }
                } ?: def2.fontWeight,
                isItalic = prefs[Keys.SUB2_ITALIC] ?: def2.isItalic,
                textAlignment = prefs[Keys.SUB2_ALIGNMENT]?.let { n ->
                    SubtitleTextAlignment.entries.find { it.name == n }
                } ?: def2.textAlignment,
                customFontUri = prefs[Keys.SUB2_FONT_URI]?.takeIf { it.isNotBlank() },
                customFontName = prefs[Keys.SUB2_FONT_NAME]?.takeIf { it.isNotBlank() }
            ),
            themeMode = prefs[Keys.THEME_MODE]?.let { n -> ThemeMode.entries.find { it.name == n } } ?: fallbackThemeMode,
            globalAppearanceMode = prefs[Keys.GLOBAL_APPEARANCE_MODE]?.let { n ->
                GlobalAppearanceMode.entries.find { it.name == n }
            } ?: fallbackGlobalAppearance,
            launcherIcon = prefs[Keys.APP_LAUNCHER_ICON]?.let { n ->
                AppLauncherIcon.entries.find { it.name == n }
            } ?: fallbackLauncherIcon,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: fallbackDynamicColor,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { n ->
                AccentPalettePreset.entries.find { it.name == n }
            } ?: fallbackAccentPreset,
            customAccentColorHex = (prefs[Keys.CUSTOM_ACCENT_COLOR_HEX] ?: PlayerPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_HEX) or 0xFF000000L,
            accentColorIntensity = (prefs[Keys.ACCENT_COLOR_INTENSITY] ?: PlayerPreferences.DEFAULT_ACCENT_COLOR_INTENSITY)
                .coerceIn(PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY, PlayerPreferences.MAX_ACCENT_COLOR_INTENSITY),
            dynamicArtworkBackground = prefs[Keys.DYNAMIC_ARTWORK_BG] ?: true,
            musicArtworkAnimation = prefs[Keys.MUSIC_ARTWORK_ANIM] ?: true,
            defaultOrientationMode = prefs[Keys.DEFAULT_ORIENTATION]?.let { n ->
                ScreenOrientationMode.entries.find { it.name == n }
            } ?: ScreenOrientationMode.AUTO,
            defaultAspectRatio = prefs[Keys.DEFAULT_ASPECT_RATIO]?.let { n ->
                AspectRatioMode.entries.find { it.name == n }
            } ?: AspectRatioMode.FIT,
            defaultBackgroundPlayVideo = prefs[Keys.DEFAULT_BG_PLAY_VIDEO] ?: false,
            defaultBackgroundPlayMusic = prefs[Keys.DEFAULT_BG_PLAY_MUSIC] ?: true,
            musicPlaybackSpeed = (prefs[Keys.MUSIC_PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 4.0f),
            pipEnabled = prefs[Keys.PIP_ENABLED] ?: true,
            rememberCustomZoom = prefs[Keys.REMEMBER_CUSTOM_ZOOM] ?: true,
            savedZoomState = ZoomState(
                mode = prefs[Keys.SAVED_ZOOM_MODE]?.let { n -> ZoomMode.entries.find { it.name == n } } ?: ZoomMode.UNIFORM,
                uniformScale = (prefs[Keys.SAVED_ZOOM_UNIFORM] ?: ZoomMath.DEFAULT_SCALE).coerceIn(ZoomMath.MIN_SCALE, ZoomMath.MAX_SCALE),
                splitScaleX = (prefs[Keys.SAVED_ZOOM_SPLIT_X] ?: ZoomMath.DEFAULT_SCALE).coerceIn(ZoomMath.MIN_SCALE, ZoomMath.MAX_SCALE),
                splitScaleY = (prefs[Keys.SAVED_ZOOM_SPLIT_Y] ?: ZoomMath.DEFAULT_SCALE).coerceIn(ZoomMath.MIN_SCALE, ZoomMath.MAX_SCALE)
            ),
            autoScanLibrary = prefs[Keys.AUTO_SCAN_LIBRARY] ?: true,
            networkBufferProfile = prefs[Keys.NETWORK_BUFFER_PROFILE]?.let { n ->
                NetworkBufferProfile.entries.find { it.name == n }
            } ?: NetworkBufferProfile.BALANCED,
            ignoreMp4EditLists = prefs[Keys.IGNORE_MP4_EDIT_LISTS] ?: true,
            allowNonIdrKeyframes = prefs[Keys.ALLOW_NON_IDR_KEYFRAMES] ?: true,
            handleAudioFocus = prefs[Keys.HANDLE_AUDIO_FOCUS] ?: true,
            playerShortcuts = parsedShortcuts,
            gestureConfig = GestureSettingsConfig(
                doubleTapSeekEnabled = prefs[Keys.GESTURE_DOUBLE_TAP] ?: defGesture.doubleTapSeekEnabled,
                longPressSpeedEnabled = prefs[Keys.GESTURE_LONG_PRESS] ?: defGesture.longPressSpeedEnabled,
                brightnessVolumeEnabled = prefs[Keys.GESTURE_BRIGHTNESS_VOL] ?: defGesture.brightnessVolumeEnabled,
                zoomGesturesEnabled = prefs[Keys.GESTURE_ZOOM] ?: defGesture.zoomGesturesEnabled,
                horizontalSeekEnabled = prefs[Keys.GESTURE_HORIZ_SEEK] ?: defGesture.horizontalSeekEnabled,
                gestureSensitivity = (prefs[Keys.GESTURE_SENSITIVITY] ?: defGesture.gestureSensitivity).coerceIn(0.5f, 1.8f)
            ),
            dockConfig = DockCustomizationConfig(
                isVisible = prefs[Keys.DOCK_VISIBLE] ?: defDock.isVisible,
                showLabels = prefs[Keys.DOCK_SHOW_LABELS] ?: defDock.showLabels,
                showSearchButton = prefs[Keys.DOCK_SHOW_SEARCH] ?: defDock.showSearchButton,
                designStyle = prefs[Keys.DOCK_DESIGN_STYLE]?.let { n ->
                    DockDesignStyle.entries.find { it.name == n }
                } ?: defDock.designStyle,
                lensIndicatorStyle = prefs[Keys.DOCK_LENS_INDICATOR_STYLE]?.let { n ->
                    DockLensIndicatorStyle.entries.find { it.name == n }
                } ?: defDock.lensIndicatorStyle,
                lensSizeScale = (prefs[Keys.DOCK_LENS_SIZE_SCALE] ?: defDock.lensSizeScale)
                    .coerceIn(
                        DockCustomizationConfig.MIN_LENS_SIZE_SCALE,
                        DockCustomizationConfig.MAX_LENS_SIZE_SCALE
                    ),
                lensZoomIntensity = (prefs[Keys.DOCK_LENS_ZOOM_INTENSITY] ?: defDock.lensZoomIntensity)
                    .coerceIn(
                        DockCustomizationConfig.MIN_LENS_ZOOM_INTENSITY,
                        DockCustomizationConfig.MAX_LENS_ZOOM_INTENSITY
                    ),
                lensRefraction = (prefs[Keys.DOCK_LENS_REFRACTION] ?: defDock.lensRefraction)
                    .coerceIn(
                        DockCustomizationConfig.MIN_LENS_REFRACTION,
                        DockCustomizationConfig.MAX_LENS_REFRACTION
                    ),
                lensFrost = (prefs[Keys.DOCK_LENS_FROST] ?: defDock.lensFrost)
                    .coerceIn(
                        DockCustomizationConfig.MIN_LENS_FROST,
                        DockCustomizationConfig.MAX_LENS_FROST
                    ),
                pillStyle = prefs[Keys.DOCK_PILL_STYLE]?.let { n -> DockPillStyle.entries.find { it.name == n } } ?: fallbackPillStyle,
                indicatorStyle = prefs[Keys.DOCK_INDICATOR_STYLE]?.let { n -> DockIndicatorStyle.entries.find { it.name == n } } ?: defDock.indicatorStyle,
                indicatorAnimation = prefs[Keys.DOCK_INDICATOR_ANIM]?.let { n -> DockIndicatorAnimation.entries.find { it.name == n } } ?: defDock.indicatorAnimation,
                dockSpacingDp = (prefs[Keys.DOCK_SPACING_DP] ?: fallbackDockSpacingDp).coerceIn(6, 24),
                searchButtonStyle = prefs[Keys.DOCK_SEARCH_STYLE]?.let { n -> DockSearchButtonStyle.entries.find { it.name == n } } ?: defDock.searchButtonStyle,
                iconScale = (prefs[Keys.DOCK_ICON_SCALE] ?: fallbackIconScale).coerceIn(0.85f, 1.25f),
                bottomOffsetDp = (prefs[Keys.DOCK_BOTTOM_OFFSET_DP] ?: fallbackDockBottomOffsetDp)
                    .coerceIn(DockCustomizationConfig.MIN_BOTTOM_OFFSET_DP, DockCustomizationConfig.MAX_BOTTOM_OFFSET_DP),
                dockOrder = parsedDockOrder
            ),
            mainDockAppearance = readDockAppearance(
                prefs = prefs,
                styleKey = Keys.MAIN_DOCK_STYLE,
                followGlobalKey = Keys.MAIN_DOCK_FOLLOW_GLOBAL,
                opacityKey = Keys.MAIN_DOCK_OPACITY,
                lengthKey = Keys.MAIN_DOCK_LENGTH,
                cornerKey = Keys.MAIN_DOCK_CORNER_DP,
                blurKey = Keys.MAIN_DOCK_GLASS_BLUR_DP,
                defaults = fallbackMainDock
            ),
            musicControlPillAppearance = readDockAppearance(
                prefs = prefs,
                styleKey = Keys.MUSIC_CTRL_STYLE,
                followGlobalKey = Keys.MUSIC_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.MUSIC_CTRL_OPACITY,
                lengthKey = Keys.MUSIC_CTRL_LENGTH,
                cornerKey = Keys.MUSIC_CTRL_CORNER_DP,
                blurKey = Keys.MUSIC_CTRL_GLASS_BLUR_DP,
                defaults = fallbackMusicCtrl
            ),
            miniPlayerPillAppearance = readDockAppearance(
                prefs = prefs,
                styleKey = Keys.MINI_PILL_STYLE,
                followGlobalKey = Keys.MINI_PILL_FOLLOW_GLOBAL,
                opacityKey = Keys.MINI_PILL_OPACITY,
                lengthKey = Keys.MINI_PILL_LENGTH,
                cornerKey = Keys.MINI_PILL_CORNER_DP,
                blurKey = Keys.MINI_PILL_GLASS_BLUR_DP,
                defaults = fallbackMiniPill
            ),
            playerControlsAppearance = readDockAppearance(
                prefs = prefs,
                styleKey = Keys.PLAYER_CTRL_STYLE,
                followGlobalKey = Keys.PLAYER_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.PLAYER_CTRL_OPACITY,
                lengthKey = Keys.PLAYER_CTRL_LENGTH,
                cornerKey = Keys.PLAYER_CTRL_CORNER_DP,
                blurKey = Keys.PLAYER_CTRL_GLASS_BLUR_DP,
                defaults = fallbackPlayerCtrl
            ),
            removePlayerControlsBackgroundPill = prefs[Keys.PLAYER_CTRL_REMOVE_BG_PILL] ?: fallbackRemovePlayerBgPill,
            playerControlButtonsConfig = VideoPlayerControlButtonsConfig.deserialize(
                prefs[Keys.PLAYER_CONTROL_BUTTONS_CONFIG]
            ),
            popupPlayerConfig = PopupPlayerConfig(
                showPopupPlayer = prefs[Keys.POPUP_SHOW] ?: defPopup.showPopupPlayer,
                showArtwork = prefs[Keys.POPUP_ARTWORK] ?: defPopup.showArtwork,
                showTitle = prefs[Keys.POPUP_TITLE] ?: defPopup.showTitle,
                showArtist = prefs[Keys.POPUP_ARTIST] ?: defPopup.showArtist,
                showPrevious = prefs[Keys.POPUP_PREV] ?: defPopup.showPrevious,
                showPlayPause = prefs[Keys.POPUP_PLAY_PAUSE] ?: defPopup.showPlayPause,
                showNext = prefs[Keys.POPUP_NEXT] ?: defPopup.showNext,
                showFavourite = prefs[Keys.POPUP_FAV] ?: defPopup.showFavourite,
                showQueue = prefs[Keys.POPUP_QUEUE] ?: defPopup.showQueue,
                showProgress = prefs[Keys.POPUP_PROGRESS] ?: defPopup.showProgress,
                sizePreset = prefs[Keys.POPUP_SIZE]?.let { n -> PopupSizePreset.entries.find { it.name == n } } ?: defPopup.sizePreset,
                heightDp = (prefs[Keys.POPUP_HEIGHT_DP] ?: defPopup.heightDp)
                    .coerceIn(PopupPlayerConfig.MIN_HEIGHT_DP, PopupPlayerConfig.MAX_HEIGHT_DP),
                artworkSizeDp = (prefs[Keys.POPUP_ARTWORK_SIZE] ?: defPopup.artworkSizeDp).coerceIn(38, 64),
                backgroundStyle = prefs[Keys.POPUP_BG_STYLE]?.let { n -> PopupBackgroundStyle.entries.find { it.name == n } } ?: defPopup.backgroundStyle,
                cornerRadiusDp = (prefs[Keys.POPUP_CORNER_RADIUS] ?: defPopup.cornerRadiusDp).coerceIn(14, 36),
                animateArtwork = prefs[Keys.POPUP_ANIMATE_ART] ?: defPopup.animateArtwork,
                animationIntensity = (prefs[Keys.POPUP_ANIM_INTENSITY] ?: defPopup.animationIntensity).coerceIn(0.2f, 1.5f),
                animationSpeed = (prefs[Keys.POPUP_ANIM_SPEED] ?: defPopup.animationSpeed).coerceIn(0.5f, 2.0f),
                progressColorIntensity = (prefs[Keys.POPUP_PROGRESS_INTENSITY] ?: defPopup.progressColorIntensity).coerceIn(0.15f, 1.0f),
                controlOrder = prefs[Keys.POPUP_CONTROL_ORDER]?.let { n -> PopupControlOrder.entries.find { it.name == n } } ?: defPopup.controlOrder,
                controlOrderList = prefs[Keys.POPUP_CONTROL_ORDER_LIST]?.let { raw ->
                    MiniPlayerControlId.normalizeOrder(
                        raw.split(',').mapNotNull { t -> MiniPlayerControlId.entries.find { it.name == t.trim() } }
                    )
                } ?: defPopup.controlOrderList,
                swipeRightNext = true,
                swipeLeftPrev = true,
                swipeUpExpand = true,
                swipeDownCollapse = true
            ),
            lyricsConfig = LyricsConfig(
                fontSizeSp = (prefs[Keys.LYRICS_FONT_SIZE] ?: defLyrics.fontSizeSp).coerceIn(16f, 40f),
                fontStyle = prefs[Keys.LYRICS_FONT_STYLE]?.let { n -> LyricsFontStyle.entries.find { it.name == n } } ?: defLyrics.fontStyle,
                highlightStyle = prefs[Keys.LYRICS_HIGHLIGHT_STYLE]?.let { n -> LyricsHighlightStyle.entries.find { it.name == n } } ?: defLyrics.highlightStyle,
                lineAnimationStyle = prefs[Keys.LYRICS_LINE_ANIMATION_STYLE]?.let { n ->
                    LyricsLineAnimationStyle.entries.find { it.name == n }
                } ?: defLyrics.lineAnimationStyle,
                inactiveOpacity = (prefs[Keys.LYRICS_INACTIVE_OPACITY] ?: defLyrics.inactiveOpacity).coerceIn(0.15f, 0.75f),
                bounceAnimation = prefs[Keys.LYRICS_BOUNCE] ?: defLyrics.bounceAnimation,
                animationIntensity = (prefs[Keys.LYRICS_ANIM_INTENSITY] ?: defLyrics.animationIntensity).coerceIn(0.2f, 1.5f),
                scrollSpeed = (prefs[Keys.LYRICS_SCROLL_SPEED] ?: defLyrics.scrollSpeed).coerceIn(0.5f, 2.0f),
                backgroundStyle = prefs[Keys.LYRICS_BG_STYLE]?.let { n -> LyricsBackgroundStyle.entries.find { it.name == n } } ?: defLyrics.backgroundStyle,
                animationsEnabled = prefs[Keys.LYRICS_ANIMS_ENABLED] ?: defLyrics.animationsEnabled,
                autoScrollEnabled = prefs[Keys.LYRICS_AUTO_SCROLL] ?: defLyrics.autoScrollEnabled,
                selectedSource = prefs[Keys.LYRICS_SOURCE]?.let { n ->
                    com.example.data.model.LyricsSource.entries.find { it.name == n }
                } ?: defLyrics.selectedSource,
                syncOffsetMs = (prefs[Keys.LYRICS_SYNC_OFFSET_MS] ?: defLyrics.syncOffsetMs).coerceIn(-10_000L, 10_000L),
                preferWordSynced = prefs[Keys.LYRICS_PREFER_WORD_SYNCED] ?: defLyrics.preferWordSynced,
                autoFallbackLineSynced = prefs[Keys.LYRICS_AUTO_FALLBACK_LINE] ?: defLyrics.autoFallbackLineSynced,
                translationMode = prefs[Keys.LYRICS_TRANSLATION_MODE]?.let { n ->
                    LyricsTranslationMode.entries.find { it.name == n }
                } ?: defLyrics.translationMode,
                translationLanguageCode = prefs[Keys.LYRICS_TRANSLATION_LANG]?.let { raw ->
                    LyricsTranslationCatalog.normalizeCode(raw).takeIf { it.isNotBlank() }
                } ?: defLyrics.translationLanguageCode
            ),
            updatePreferences = UpdatePreferences(
                autoCheckEnabled = prefs[Keys.UPDATE_AUTO_CHECK] ?: true,
                lastCheckTimestampMs = prefs[Keys.UPDATE_LAST_CHECK_MS] ?: 0L,
                lastCheckedVersion = prefs[Keys.UPDATE_LAST_CHECKED_VERSION].orEmpty(),
                skippedVersionTag = prefs[Keys.UPDATE_SKIPPED_TAG].orEmpty(),
                skippedVersionCode = prefs[Keys.UPDATE_SKIPPED_CODE] ?: 0L,
                lastKnownLatestVersion = prefs[Keys.UPDATE_LAST_KNOWN_VERSION].orEmpty(),
                lastKnownReleaseUrl = prefs[Keys.UPDATE_LAST_KNOWN_URL].orEmpty(),
                pendingDownloadedApkPath = prefs[Keys.UPDATE_PENDING_APK_PATH].orEmpty(),
                pendingDownloadedVersion = prefs[Keys.UPDATE_PENDING_APK_VERSION].orEmpty()
            ),
            liquidGlassConfig = LiquidGlassConfig(
                frost = (prefs[Keys.GLASS_FROST] ?: fallbackLiquidGlass.frost)
                    .coerceIn(LiquidGlassConfig.MIN_FROST, LiquidGlassConfig.MAX_FROST),
                backdropOpacity = (prefs[Keys.GLASS_BACKDROP_OPACITY] ?: fallbackLiquidGlass.backdropOpacity)
                    .coerceIn(LiquidGlassConfig.MIN_BACKDROP_OPACITY, LiquidGlassConfig.MAX_BACKDROP_OPACITY),
                refractionEdgeWidth = (prefs[Keys.GLASS_REFRACTION_EDGE_WIDTH] ?: fallbackLiquidGlass.refractionEdgeWidth)
                    .coerceIn(LiquidGlassConfig.MIN_REFRACTION_EDGE_WIDTH, LiquidGlassConfig.MAX_REFRACTION_EDGE_WIDTH),
                refractionStrength = (prefs[Keys.GLASS_REFRACTION_STRENGTH] ?: fallbackLiquidGlass.refractionStrength)
                    .coerceIn(LiquidGlassConfig.MIN_REFRACTION_STRENGTH, LiquidGlassConfig.MAX_REFRACTION_STRENGTH),
                depthEffect = prefs[Keys.GLASS_DEPTH_EFFECT] ?: fallbackLiquidGlass.depthEffect,
                chromaticAberration = prefs[Keys.GLASS_CHROMATIC_ABERRATION] ?: fallbackLiquidGlass.chromaticAberration,
                glassGlow = prefs[Keys.GLASS_GLOW] ?: fallbackLiquidGlass.glassGlow
            ),
            showNewVideoLabel = prefs[Keys.SHOW_NEW_VIDEO_LABEL] ?: true,
            newVideoLabelDays = (prefs[Keys.NEW_VIDEO_LABEL_DAYS] ?: NewVideoLabelPolicy.DEFAULT_DAYS)
                .coerceIn(NewVideoLabelPolicy.MIN_DAYS, NewVideoLabelPolicy.MAX_DAYS),
            showVideoThumbnails = prefs[Keys.SHOW_VIDEO_THUMBNAILS] ?: true,
            thumbnailGeneratorMode = prefs[Keys.THUMBNAIL_GENERATOR_MODE]?.let { n ->
                ThumbnailGeneratorMode.entries.find { it.name == n }
            } ?: ThumbnailGeneratorMode.ANDROID_FIRST,
            thumbnailGenerationStrategy = prefs[Keys.THUMBNAIL_GENERATION_STRATEGY]?.let { n ->
                ThumbnailGenerationStrategy.entries.find { it.name == n }
            } ?: ThumbnailGenerationStrategy.SMART_EMBEDDED_36,
            tapThumbnailToSelect = prefs[Keys.TAP_THUMBNAIL_TO_SELECT] ?: false,
            showNetworkThumbnails = prefs[Keys.SHOW_NETWORK_THUMBNAILS] ?: false,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            settingsCardsCornerRadiusDp = (prefs[Keys.SETTINGS_CARDS_CORNER_RADIUS_DP]
                ?: fallbackSettingsCardsCornerDp)
                .coerceIn(
                    PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
                    PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
                ),
            settingsLayoutCornerRadiusDp = (prefs[Keys.SETTINGS_LAYOUT_CORNER_RADIUS_DP]
                ?: fallbackSettingsLayoutCornerDp)
                .coerceIn(
                    PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
                    PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
                ),
            settingsCardStylePreset = prefs[Keys.SETTINGS_CARD_STYLE_PRESET]?.let { n ->
                SettingsCardStylePreset.entries.find { it.name == n }
            } ?: SettingsCardStylePreset.BENTO,
            settingsCardHeightScale = (prefs[Keys.SETTINGS_CARD_HEIGHT_SCALE]
                ?: fallbackSettingsCardHeightScale)
                .coerceIn(
                    PlayerPreferences.MIN_SETTINGS_CARD_HEIGHT_SCALE,
                    PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE
                ),
            settingsCardWidthScale = (prefs[Keys.SETTINGS_CARD_WIDTH_SCALE]
                ?: PlayerPreferences.DEFAULT_SETTINGS_CARD_WIDTH_SCALE)
                .coerceIn(
                    PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE,
                    PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE
                ),
            settingsCardColorIntensity = (prefs[Keys.SETTINGS_CARD_COLOR_INTENSITY]
                ?: fallbackSettingsCardColorIntensity)
                .coerceIn(
                    PlayerPreferences.MIN_SETTINGS_CARD_COLOR_INTENSITY,
                    PlayerPreferences.MAX_SETTINGS_CARD_COLOR_INTENSITY
                ),
            settingsBackgroundColorIntensity = (prefs[Keys.SETTINGS_BACKGROUND_COLOR_INTENSITY]
                ?: fallbackSettingsBgColorIntensity)
                .coerceIn(
                    PlayerPreferences.MIN_SETTINGS_BACKGROUND_COLOR_INTENSITY,
                    PlayerPreferences.MAX_SETTINGS_BACKGROUND_COLOR_INTENSITY
                ),
            customSeekBarStyle = prefs[Keys.CUSTOM_SEEK_BAR_STYLE]?.let { n ->
                CustomSeekBarStyle.entries.find { it.name == n }
            } ?: CustomSeekBarStyle.WAVY_SEEKBAR,
            overallCornerRadiusDp = (prefs[Keys.OVERALL_CORNER_RADIUS_DP] ?: PlayerPreferences.DEFAULT_OVERALL_CORNER_RADIUS_DP)
                .coerceIn(PlayerPreferences.MIN_OVERALL_CORNER_RADIUS_DP, PlayerPreferences.MAX_OVERALL_CORNER_RADIUS_DP),
            overallSurfaceOpacity = (prefs[Keys.OVERALL_SURFACE_OPACITY] ?: PlayerPreferences.DEFAULT_OVERALL_SURFACE_OPACITY)
                .coerceIn(PlayerPreferences.MIN_OVERALL_SURFACE_OPACITY, PlayerPreferences.MAX_OVERALL_SURFACE_OPACITY),
            hideFavoriteInMusicPill = prefs[Keys.HIDE_FAV_IN_MUSIC_PILL] ?: false,
            videoSeekBarStyle = prefs[Keys.VIDEO_SEEK_BAR_STYLE]?.let { n ->
                VideoSeekBarStyle.entries.find { it.name == n }
            } ?: VideoSeekBarStyle.WAVY,
            preferredAudioLanguage = prefs[Keys.PREFERRED_AUDIO_LANGUAGE]
                ?.takeIf { it.isNotBlank() } ?: "hi",
            videoTopRightControls = prefs[Keys.VIDEO_TOP_RIGHT_CONTROLS]?.let { raw ->
                when {
                    raw == "__NONE__" -> emptyList()
                    raw.isBlank() -> VideoTopRightControlId.DefaultOrder
                    else -> raw.split(',')
                        .mapNotNull { t -> VideoTopRightControlId.entries.find { it.name == t.trim() } }
                        .distinct()
                        .ifEmpty { VideoTopRightControlId.DefaultOrder }
                }
            } ?: VideoTopRightControlId.DefaultOrder,
            videoTopLeftControlScale = (prefs[Keys.VIDEO_TOP_LEFT_CONTROL_SCALE]
                ?: PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE)
                .coerceIn(
                    PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
                    PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
                ),
            videoTopRightControlScale = (prefs[Keys.VIDEO_TOP_RIGHT_CONTROL_SCALE]
                ?: PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE)
                .coerceIn(
                    PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
                    PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
                ),
            videoBottomControlScale = (prefs[Keys.VIDEO_BOTTOM_CONTROL_SCALE]
                ?: PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE)
                .coerceIn(
                    PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
                    PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
                ),
            videoVolumeBoostPercent = (prefs[Keys.VIDEO_VOLUME_BOOST_PERCENT]
                ?: PlayerPreferences.DEFAULT_VIDEO_VOLUME_BOOST_PERCENT)
                .coerceIn(
                    PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
                    PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
                ),
            videoVolumeBoostWarningAcknowledged = prefs[Keys.VIDEO_VOLUME_BOOST_WARNING_ACK] ?: false,
            musicDoubleTapCenterPlayPause = prefs[Keys.MUSIC_DOUBLE_TAP_CENTER] ?: true,
            musicDoubleTapSeekSec = (prefs[Keys.MUSIC_DOUBLE_TAP_SEEK_SEC] ?: 10).coerceIn(5, 30),
            blacklistedFolderIds = prefs[Keys.BLACKLISTED_FOLDERS]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet(),
            scanHiddenFolders = prefs[Keys.SCAN_HIDDEN_FOLDERS] ?: false,
            minMediaFileSizeBytes = (prefs[Keys.MIN_MEDIA_FILE_SIZE_BYTES] ?: 0L).coerceAtLeast(0L),
            preferredSubtitleLanguage = prefs[Keys.PREFERRED_SUBTITLE_LANGUAGE]
                ?.takeIf { it.isNotBlank() } ?: "en",
            overrideAssSsaSubtitles = prefs[Keys.OVERRIDE_ASS_SSA_SUBTITLES] ?: false,
            subtitleFontsFolderUri = prefs[Keys.SUBTITLE_FONTS_FOLDER_URI]?.takeIf { it.isNotBlank() },
            selectedSubtitleFontUri = prefs[Keys.SELECTED_SUBTITLE_FONT_URI]?.takeIf { it.isNotBlank() },
            selectedSubtitleFontName = prefs[Keys.SELECTED_SUBTITLE_FONT_NAME]?.takeIf { it.isNotBlank() },
            enabledSubtitleSources = prefs[Keys.ENABLED_SUBTITLE_SOURCES]?.let { raw ->
                if (raw == "__NONE__") {
                    emptyList()
                } else {
                    raw.split(',')
                        .mapNotNull { t -> SubtitleSourceProvider.entries.find { it.name == t.trim() } }
                        .distinct()
                        .ifEmpty { SubtitleSourceProvider.entries }
                }
            } ?: SubtitleSourceProvider.entries,
            defaultPrimarySubtitleEnabled = prefs[Keys.DEFAULT_PRIMARY_SUB_ENABLED] ?: true,
            defaultSecondarySubtitleEnabled = prefs[Keys.DEFAULT_SECONDARY_SUB_ENABLED] ?: false,
            defaultPrimarySubtitleDelayMs = (prefs[Keys.DEFAULT_PRIMARY_SUB_DELAY_MS] ?: 0L).coerceIn(-15_000L, 15_000L),
            defaultSecondarySubtitleDelayMs = (prefs[Keys.DEFAULT_SECONDARY_SUB_DELAY_MS] ?: 0L).coerceIn(-15_000L, 15_000L),
            includeDiagnosticsInFeedback = prefs[Keys.INCLUDE_DIAGNOSTICS_IN_FEEDBACK] ?: false,
            diagnosticLoggingEnabled = prefs[Keys.DIAGNOSTIC_LOGGING_ENABLED] ?: false,
            diagnosticLogsFolderUri = prefs[Keys.DIAGNOSTIC_LOGS_FOLDER_URI]?.takeIf { it.isNotBlank() },
            volumeBrightnessSliderStyle = prefs[Keys.VOLUME_BRIGHTNESS_SLIDER_STYLE]?.let { n ->
                VolumeBrightnessSliderStyle.entries.find { it.name == n }
            } ?: fallbackVolumeBrightnessSliderStyle,
            videoControlsAppearanceTuning = VideoControlsAppearanceTuning(
                materialOpacity = prefs[Keys.VIDEO_CTRL_MATERIAL_OPACITY]
                    ?: VideoControlsAppearanceTuning.DEFAULT_MATERIAL_OPACITY,
                liquidFrost = prefs[Keys.VIDEO_CTRL_LIQUID_FROST]
                    ?: VideoControlsAppearanceTuning.DEFAULT_LIQUID_FROST,
                liquidTransparency = prefs[Keys.VIDEO_CTRL_LIQUID_TRANSPARENCY]
                    ?: VideoControlsAppearanceTuning.DEFAULT_LIQUID_TRANSPARENCY,
                liquidEffect = prefs[Keys.VIDEO_CTRL_LIQUID_EFFECT]
                    ?: VideoControlsAppearanceTuning.DEFAULT_LIQUID_EFFECT
            ).normalized(),
            playerInteractionEffect = prefs[Keys.PLAYER_INTERACTION_EFFECT]?.let { n ->
                PlayerInteractionEffect.entries.find { it.name == n }
            } ?: fallbackPlayerInteractionEffect,
            settingsSearchDockConfig = SettingsSearchDockConfig(
                bottomOffsetDp = prefs[Keys.SETTINGS_SEARCH_DOCK_BOTTOM_OFFSET_DP]
                    ?: fallbackSearchDock.bottomOffsetDp,
                opacity = prefs[Keys.SETTINGS_SEARCH_DOCK_OPACITY]
                    ?: fallbackSearchDock.opacity,
                lengthFraction = prefs[Keys.SETTINGS_SEARCH_DOCK_LENGTH_FRACTION]
                    ?: fallbackSearchDock.lengthFraction,
                sizeScale = prefs[Keys.SETTINGS_SEARCH_DOCK_SIZE_SCALE]
                    ?: fallbackSearchDock.sizeScale
            ).normalized()
        )
    }.onEach { cachedLatestPrefs = it }

    suspend fun setSort(option: SortOption, order: SortOrder) {
        context.vishDataStore.edit {
            it[Keys.SORT_OPTION] = option.name
            it[Keys.SORT_ORDER] = order.name
        }
    }

    suspend fun setLongPressSpeed(speed: Float) {
        context.vishDataStore.edit { it[Keys.LONG_PRESS_SPEED] = speed.coerceIn(1.25f, 4.0f) }
    }

    suspend fun setDoubleTapSeekSec(seconds: Int) {
        context.vishDataStore.edit { it[Keys.DOUBLE_TAP_SEEK_SEC] = seconds.coerceIn(5, 60) }
    }

    suspend fun setDoubleTapCenterAction(action: DoubleTapCenterAction) {
        context.vishDataStore.edit { it[Keys.DOUBLE_TAP_CENTER_ACTION] = action.name }
    }

    suspend fun setRememberPosition(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.REMEMBER_POSITION] = enabled }
    }

    suspend fun setDefaultVideoDecoder(mode: VideoDecoderMode) {
        context.vishDataStore.edit { it[Keys.DEFAULT_VIDEO_DECODER] = mode.name }
    }

    suspend fun setDefaultAudioDecoder(mode: AudioDecoderMode) {
        context.vishDataStore.edit { it[Keys.DEFAULT_AUDIO_DECODER] = mode.name }
    }

    suspend fun setSubtitleStyle(slot: SubtitleSlot, style: SubtitleStyleConfig) {
        context.vishDataStore.edit {
            if (slot == SubtitleSlot.PRIMARY) {
                it[Keys.SUB1_TEXT_COLOR] = style.textColorArgb
                it[Keys.SUB1_FONT_SIZE] = style.fontSizeSp.coerceIn(
                    SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                    SubtitleStyleConfig.MAX_FONT_SIZE_SP
                )
                it[Keys.SUB1_BG_COLOR] = style.backgroundColorArgb
                it[Keys.SUB1_BG_OPACITY] = style.backgroundOpacity.coerceIn(0f, 1f)
                it[Keys.SUB1_EDGE_STYLE] = style.edgeStyle.name
                it[Keys.SUB1_POS_Y] = style.verticalPositionFraction.coerceIn(0.06f, 0.94f)
                it[Keys.SUB1_SHADOW_COLOR] = style.shadowColorArgb
                it[Keys.SUB1_SHADOW_INTENSITY] = style.shadowIntensity.coerceIn(0f, 1f)
                it[Keys.SUB1_FONT_WEIGHT] = style.fontWeight.name
                it[Keys.SUB1_ITALIC] = style.isItalic
                it[Keys.SUB1_ALIGNMENT] = style.textAlignment.name
                if (style.customFontUri.isNullOrBlank()) {
                    it.remove(Keys.SUB1_FONT_URI)
                    it.remove(Keys.SUB1_FONT_NAME)
                } else {
                    it[Keys.SUB1_FONT_URI] = style.customFontUri.trim()
                    it[Keys.SUB1_FONT_NAME] = style.customFontName?.trim().orEmpty().ifBlank { "Custom Font" }
                }
            } else {
                it[Keys.SUB2_TEXT_COLOR] = style.textColorArgb
                it[Keys.SUB2_FONT_SIZE] = style.fontSizeSp.coerceIn(
                    SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                    SubtitleStyleConfig.MAX_FONT_SIZE_SP
                )
                it[Keys.SUB2_BG_COLOR] = style.backgroundColorArgb
                it[Keys.SUB2_BG_OPACITY] = style.backgroundOpacity.coerceIn(0f, 1f)
                it[Keys.SUB2_EDGE_STYLE] = style.edgeStyle.name
                it[Keys.SUB2_POS_Y] = style.verticalPositionFraction.coerceIn(0.06f, 0.94f)
                it[Keys.SUB2_SHADOW_COLOR] = style.shadowColorArgb
                it[Keys.SUB2_SHADOW_INTENSITY] = style.shadowIntensity.coerceIn(0f, 1f)
                it[Keys.SUB2_FONT_WEIGHT] = style.fontWeight.name
                it[Keys.SUB2_ITALIC] = style.isItalic
                it[Keys.SUB2_ALIGNMENT] = style.textAlignment.name
                if (style.customFontUri.isNullOrBlank()) {
                    it.remove(Keys.SUB2_FONT_URI)
                    it.remove(Keys.SUB2_FONT_NAME)
                } else {
                    it[Keys.SUB2_FONT_URI] = style.customFontUri.trim()
                    it[Keys.SUB2_FONT_NAME] = style.customFontName?.trim().orEmpty().ifBlank { "Custom Font" }
                }
            }
        }
    }

    suspend fun setDefaultSubtitleEnabled(slot: SubtitleSlot, enabled: Boolean) {
        context.vishDataStore.edit {
            if (slot == SubtitleSlot.PRIMARY) {
                it[Keys.DEFAULT_PRIMARY_SUB_ENABLED] = enabled
            } else {
                it[Keys.DEFAULT_SECONDARY_SUB_ENABLED] = enabled
            }
        }
    }

    suspend fun setDefaultSubtitleDelayMs(slot: SubtitleSlot, delayMs: Long) {
        val clamped = delayMs.coerceIn(-15_000L, 15_000L)
        context.vishDataStore.edit {
            if (slot == SubtitleSlot.PRIMARY) {
                it[Keys.DEFAULT_PRIMARY_SUB_DELAY_MS] = clamped
            } else {
                it[Keys.DEFAULT_SECONDARY_SUB_DELAY_MS] = clamped
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vishDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setGlobalAppearanceMode(mode: GlobalAppearanceMode) {
        context.vishDataStore.edit { it[Keys.GLOBAL_APPEARANCE_MODE] = mode.name }
    }

    suspend fun setLauncherIcon(icon: AppLauncherIcon) {
        context.vishDataStore.edit { it[Keys.APP_LAUNCHER_ICON] = icon.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setAccentPreset(preset: AccentPalettePreset) {
        context.vishDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun setCustomAccentColorHex(colorHex: Long) {
        val opaqueHex = colorHex or 0xFF000000L
        context.vishDataStore.edit {
            it[Keys.CUSTOM_ACCENT_COLOR_HEX] = opaqueHex
            it[Keys.ACCENT_PRESET] = AccentPalettePreset.CUSTOM.name
            it[Keys.DYNAMIC_COLOR] = false
        }
    }

    suspend fun setAccentColorIntensity(intensity: Float) {
        context.vishDataStore.edit {
            it[Keys.ACCENT_COLOR_INTENSITY] = intensity.coerceIn(
                PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY,
                PlayerPreferences.MAX_ACCENT_COLOR_INTENSITY
            )
        }
    }

    suspend fun setDynamicArtworkBackground(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.DYNAMIC_ARTWORK_BG] = enabled }
    }

    suspend fun setMusicArtworkAnimation(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.MUSIC_ARTWORK_ANIM] = enabled }
    }

    suspend fun setDefaultOrientation(mode: ScreenOrientationMode) {
        context.vishDataStore.edit { it[Keys.DEFAULT_ORIENTATION] = mode.name }
    }

    suspend fun setDefaultAspectRatio(mode: AspectRatioMode) {
        context.vishDataStore.edit { it[Keys.DEFAULT_ASPECT_RATIO] = mode.name }
    }

    suspend fun setDefaultBackgroundPlayVideo(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.DEFAULT_BG_PLAY_VIDEO] = enabled }
    }

    suspend fun setDefaultBackgroundPlayMusic(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.DEFAULT_BG_PLAY_MUSIC] = enabled }
    }

    suspend fun setMusicPlaybackSpeed(speed: Float) {
        context.vishDataStore.edit { it[Keys.MUSIC_PLAYBACK_SPEED] = speed.coerceIn(0.5f, 4.0f) }
    }

    suspend fun setPipEnabled(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.PIP_ENABLED] = enabled }
    }

    suspend fun setRememberCustomZoom(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.REMEMBER_CUSTOM_ZOOM] = enabled }
    }

    suspend fun saveZoomState(zoomState: ZoomState) {
        context.vishDataStore.edit {
            it[Keys.SAVED_ZOOM_MODE] = zoomState.mode.name
            it[Keys.SAVED_ZOOM_UNIFORM] = zoomState.uniformScale.coerceIn(ZoomMath.MIN_SCALE, ZoomMath.MAX_SCALE)
            it[Keys.SAVED_ZOOM_SPLIT_X] = zoomState.splitScaleX.coerceIn(ZoomMath.MIN_SCALE, ZoomMath.MAX_SCALE)
            it[Keys.SAVED_ZOOM_SPLIT_Y] = zoomState.splitScaleY.coerceIn(ZoomMath.MIN_SCALE, ZoomMath.MAX_SCALE)
        }
    }

    suspend fun setAutoScanLibrary(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.AUTO_SCAN_LIBRARY] = enabled }
    }

    suspend fun setNetworkBufferProfile(profile: NetworkBufferProfile) {
        context.vishDataStore.edit { it[Keys.NETWORK_BUFFER_PROFILE] = profile.name }
    }

    suspend fun setIgnoreMp4EditLists(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.IGNORE_MP4_EDIT_LISTS] = enabled }
    }

    suspend fun setAllowNonIdrKeyframes(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.ALLOW_NON_IDR_KEYFRAMES] = enabled }
    }

    suspend fun setHandleAudioFocus(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.HANDLE_AUDIO_FOCUS] = enabled }
    }

    suspend fun setPlayerShortcuts(shortcuts: List<PlayerShortcutId>) {
        val safe = shortcuts.distinct()
        context.vishDataStore.edit {
            it[Keys.PLAYER_SHORTCUTS] = if (safe.isEmpty()) "__NONE__" else safe.joinToString(",") { s -> s.name }
        }
    }

    suspend fun updateGestureConfig(config: GestureSettingsConfig) {
        context.vishDataStore.edit {
            it[Keys.GESTURE_DOUBLE_TAP] = config.doubleTapSeekEnabled
            it[Keys.GESTURE_LONG_PRESS] = config.longPressSpeedEnabled
            it[Keys.GESTURE_BRIGHTNESS_VOL] = config.brightnessVolumeEnabled
            it[Keys.GESTURE_ZOOM] = config.zoomGesturesEnabled
            it[Keys.GESTURE_HORIZ_SEEK] = config.horizontalSeekEnabled
            it[Keys.GESTURE_SENSITIVITY] = config.gestureSensitivity.coerceIn(0.5f, 1.8f)
        }
    }

    suspend fun updateDockConfig(config: DockCustomizationConfig) {
        val fixedOrder = DockDestination.DEFAULT_ORDER
        context.vishDataStore.edit {
            it[Keys.DOCK_VISIBLE] = config.isVisible
            it[Keys.DOCK_SHOW_LABELS] = config.showLabels
            it[Keys.DOCK_SHOW_SEARCH] = config.showSearchButton
            it[Keys.DOCK_DESIGN_STYLE] = config.designStyle.name
            it[Keys.DOCK_LENS_INDICATOR_STYLE] = config.lensIndicatorStyle.name
            it[Keys.DOCK_LENS_SIZE_SCALE] = config.clampedLensSizeScale
            it[Keys.DOCK_LENS_ZOOM_INTENSITY] = config.clampedLensZoomIntensity
            it[Keys.DOCK_LENS_REFRACTION] = config.clampedLensRefraction
            it[Keys.DOCK_LENS_FROST] = config.clampedLensFrost
            it[Keys.DOCK_PILL_STYLE] = config.pillStyle.name
            it[Keys.DOCK_INDICATOR_STYLE] = config.indicatorStyle.name
            it[Keys.DOCK_INDICATOR_ANIM] = config.indicatorAnimation.name
            it[Keys.DOCK_SPACING_DP] = config.dockSpacingDp.coerceIn(6, 24)
            it[Keys.DOCK_SEARCH_STYLE] = config.searchButtonStyle.name
            it[Keys.DOCK_ICON_SCALE] = config.iconScale.coerceIn(0.85f, 1.25f)
            it[Keys.DOCK_BOTTOM_OFFSET_DP] = config.clampedBottomOffsetDp
            it[Keys.DOCK_ORDER] = fixedOrder.joinToString(",") { d -> d.name }
        }
    }

    suspend fun updateSettingsSearchDockConfig(config: SettingsSearchDockConfig) {
        val norm = config.normalized()
        context.vishDataStore.edit {
            it[Keys.SETTINGS_SEARCH_DOCK_BOTTOM_OFFSET_DP] = norm.bottomOffsetDp
            it[Keys.SETTINGS_SEARCH_DOCK_OPACITY] = norm.opacity
            it[Keys.SETTINGS_SEARCH_DOCK_LENGTH_FRACTION] = norm.lengthFraction
            it[Keys.SETTINGS_SEARCH_DOCK_SIZE_SCALE] = norm.sizeScale
        }
    }

    suspend fun resetSettingsSearchDockConfig() {
        updateSettingsSearchDockConfig(SettingsSearchDockConfig())
    }

    suspend fun setDockOrder(@Suppress("UNUSED_PARAMETER") order: List<DockDestination>) {
        context.vishDataStore.edit {
            it[Keys.DOCK_ORDER] = DockDestination.DEFAULT_ORDER.joinToString(",") { d -> d.name }
        }
    }

    /**
     * Atomically seeds Pre-Phase-2 first-install defaults ONLY when DataStore has zero saved keys.
     * Existing installations (v0 legacy or v1 Phase 1-1.6) that already contain saved keys or a
     * prior defaults version are preserved untouched without overwriting any user preferences, and
     * missing keys continue resolving using their respective era fallbacks.
     */
    suspend fun ensureFirstInstallDefaultsInitialized(): PlayerPreferences {
        val current = context.vishDataStore.data.first()
        if (current[Keys.FIRST_INSTALL_DEFAULTS_VERSION] != null) {
            return preferencesFlow.first()
        }
        context.vishDataStore.edit { prefs ->
            if (prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] != null) return@edit
            if (prefs.asMap().isEmpty()) {
                val defDock = DockCustomizationConfig()
                val defGlass = LiquidGlassConfig()
                val defSearchDock = SettingsSearchDockConfig()
                prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] = CURRENT_FIRST_INSTALL_DEFAULTS_VERSION
                prefs[Keys.IS_LEGACY_MIGRATED_USER] = false
                prefs[Keys.GLOBAL_APPEARANCE_MODE] = GlobalAppearanceMode.MATERIAL_3.name
                prefs[Keys.THEME_MODE] = ThemeMode.DARK.name
                prefs[Keys.ACCENT_PRESET] = AccentPalettePreset.VIOLET_PULSE.name
                prefs[Keys.DYNAMIC_COLOR] = false
                prefs[Keys.APP_LAUNCHER_ICON] = AppLauncherIcon.MINIMAL_MATERIAL.name
                prefs[Keys.DOCK_DESIGN_STYLE] = defDock.designStyle.name
                prefs[Keys.DOCK_PILL_STYLE] = defDock.pillStyle.name
                prefs[Keys.DOCK_ICON_SCALE] = defDock.iconScale
                prefs[Keys.DOCK_BOTTOM_OFFSET_DP] = defDock.clampedBottomOffsetDp
                prefs[Keys.DOCK_SPACING_DP] = defDock.dockSpacingDp
                prefs[Keys.PLAYER_CTRL_REMOVE_BG_PILL] = true
                // Phase 8 fresh-install defaults: Glass, Settings Cards, Search Bar, Seekbar & Slider
                prefs[Keys.GLASS_FROST] = defGlass.frost
                prefs[Keys.GLASS_BACKDROP_OPACITY] = defGlass.backdropOpacity
                prefs[Keys.GLASS_REFRACTION_EDGE_WIDTH] = defGlass.refractionEdgeWidth
                prefs[Keys.GLASS_REFRACTION_STRENGTH] = defGlass.refractionStrength
                prefs[Keys.GLASS_DEPTH_EFFECT] = defGlass.depthEffect
                prefs[Keys.GLASS_CHROMATIC_ABERRATION] = defGlass.chromaticAberration
                prefs[Keys.GLASS_GLOW] = defGlass.glassGlow
                prefs[Keys.SETTINGS_CARD_STYLE_PRESET] = SettingsCardStylePreset.BENTO.name
                prefs[Keys.SETTINGS_CARD_HEIGHT_SCALE] = PlayerPreferences.DEFAULT_SETTINGS_CARD_HEIGHT_SCALE
                prefs[Keys.SETTINGS_CARD_WIDTH_SCALE] = PlayerPreferences.DEFAULT_SETTINGS_CARD_WIDTH_SCALE
                prefs[Keys.SETTINGS_CARDS_CORNER_RADIUS_DP] = PlayerPreferences.DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP
                prefs[Keys.SETTINGS_LAYOUT_CORNER_RADIUS_DP] = PlayerPreferences.DEFAULT_SETTINGS_LAYOUT_CORNER_RADIUS_DP
                prefs[Keys.SETTINGS_BACKGROUND_COLOR_INTENSITY] = PlayerPreferences.DEFAULT_SETTINGS_BACKGROUND_COLOR_INTENSITY
                prefs[Keys.SETTINGS_CARD_COLOR_INTENSITY] = PlayerPreferences.DEFAULT_SETTINGS_CARD_COLOR_INTENSITY
                prefs[Keys.SETTINGS_SEARCH_DOCK_BOTTOM_OFFSET_DP] = defSearchDock.bottomOffsetDp
                prefs[Keys.SETTINGS_SEARCH_DOCK_OPACITY] = defSearchDock.opacity
                prefs[Keys.SETTINGS_SEARCH_DOCK_LENGTH_FRACTION] = defSearchDock.lengthFraction
                prefs[Keys.SETTINGS_SEARCH_DOCK_SIZE_SCALE] = defSearchDock.sizeScale
                prefs[Keys.CUSTOM_SEEK_BAR_STYLE] = CustomSeekBarStyle.WAVY_SEEKBAR.name
                prefs[Keys.VIDEO_SEEK_BAR_STYLE] = VideoSeekBarStyle.WAVY.name
                prefs[Keys.PLAYER_INTERACTION_EFFECT] = PlayerInteractionEffect.GLOW.name
                prefs[Keys.VOLUME_BRIGHTNESS_SLIDER_STYLE] = VolumeBrightnessSliderStyle.SEGMENTED.name
                writeDockAppearance(
                    prefs = prefs,
                    styleKey = Keys.MAIN_DOCK_STYLE,
                    followGlobalKey = Keys.MAIN_DOCK_FOLLOW_GLOBAL,
                    opacityKey = Keys.MAIN_DOCK_OPACITY,
                    lengthKey = Keys.MAIN_DOCK_LENGTH,
                    cornerKey = Keys.MAIN_DOCK_CORNER_DP,
                    blurKey = Keys.MAIN_DOCK_GLASS_BLUR_DP,
                    appearance = DockSurfaceAppearance.DefaultMainDock
                )
                writeDockAppearance(
                    prefs = prefs,
                    styleKey = Keys.MUSIC_CTRL_STYLE,
                    followGlobalKey = Keys.MUSIC_CTRL_FOLLOW_GLOBAL,
                    opacityKey = Keys.MUSIC_CTRL_OPACITY,
                    lengthKey = Keys.MUSIC_CTRL_LENGTH,
                    cornerKey = Keys.MUSIC_CTRL_CORNER_DP,
                    blurKey = Keys.MUSIC_CTRL_GLASS_BLUR_DP,
                    appearance = DockSurfaceAppearance.DefaultMusicControlPill
                )
                writeDockAppearance(
                    prefs = prefs,
                    styleKey = Keys.MINI_PILL_STYLE,
                    followGlobalKey = Keys.MINI_PILL_FOLLOW_GLOBAL,
                    opacityKey = Keys.MINI_PILL_OPACITY,
                    lengthKey = Keys.MINI_PILL_LENGTH,
                    cornerKey = Keys.MINI_PILL_CORNER_DP,
                    blurKey = Keys.MINI_PILL_GLASS_BLUR_DP,
                    appearance = DockSurfaceAppearance.DefaultMiniPlayerPill
                )
                writeDockAppearance(
                    prefs = prefs,
                    styleKey = Keys.PLAYER_CTRL_STYLE,
                    followGlobalKey = Keys.PLAYER_CTRL_FOLLOW_GLOBAL,
                    opacityKey = Keys.PLAYER_CTRL_OPACITY,
                    lengthKey = Keys.PLAYER_CTRL_LENGTH,
                    cornerKey = Keys.PLAYER_CTRL_CORNER_DP,
                    blurKey = Keys.PLAYER_CTRL_GLASS_BLUR_DP,
                    appearance = DockSurfaceAppearance.DefaultPlayerControls
                )
            } else {
                prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] = CURRENT_FIRST_INSTALL_DEFAULTS_VERSION
                prefs[Keys.IS_LEGACY_MIGRATED_USER] = true
            }
        }
        return preferencesFlow.first()
    }

    /**
     * Loads initial preferences synchronously on startup (with first-install seeding/migration)
     * so frame 1 renders with the exact persisted theme and appearance mode (zero flicker).
     */
    fun initializeAndReadBlocking(): PlayerPreferences {
        cachedLatestPrefs?.let { return it }
        return kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ensureFirstInstallDefaultsInitialized() }
                .getOrElse { PlayerPreferences() }
                .also { cachedLatestPrefs = it }
        }
    }

    internal suspend fun clearAllPreferencesForTest() {
        cachedLatestPrefs = null
        context.vishDataStore.edit { it.clear() }
    }

    internal suspend fun seedPhase2InstallForTest(
        savedThemeMode: ThemeMode? = ThemeMode.DARK,
        savedMainDockOpacity: Float? = 0.85f
    ) {
        cachedLatestPrefs = null
        context.vishDataStore.edit { prefs ->
            prefs.clear()
            prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] = 2
            prefs[Keys.IS_LEGACY_MIGRATED_USER] = false
            if (savedThemeMode != null) {
                prefs[Keys.THEME_MODE] = savedThemeMode.name
            }
            if (savedMainDockOpacity != null) {
                prefs[Keys.MAIN_DOCK_OPACITY] = savedMainDockOpacity
            }
        }
    }

    internal suspend fun seedPhase1InstallForTest(
        savedThemeMode: ThemeMode? = ThemeMode.LIGHT,
        savedMainDockOpacity: Float? = 0.8f
    ) {
        cachedLatestPrefs = null
        context.vishDataStore.edit { prefs ->
            prefs.clear()
            prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] = 1
            prefs[Keys.IS_LEGACY_MIGRATED_USER] = false
            if (savedThemeMode != null) {
                prefs[Keys.THEME_MODE] = savedThemeMode.name
            }
            if (savedMainDockOpacity != null) {
                prefs[Keys.MAIN_DOCK_OPACITY] = savedMainDockOpacity
            }
        }
    }

    internal suspend fun removeMainDockBlurKeyForTest() {
        context.vishDataStore.edit { prefs ->
            prefs.remove(Keys.MAIN_DOCK_GLASS_BLUR_DP)
        }
    }

    suspend fun updateMainDockAppearance(appearance: DockSurfaceAppearance) {
        val norm = appearance.normalized()
        context.vishDataStore.edit {
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.MAIN_DOCK_STYLE,
                followGlobalKey = Keys.MAIN_DOCK_FOLLOW_GLOBAL,
                opacityKey = Keys.MAIN_DOCK_OPACITY,
                lengthKey = Keys.MAIN_DOCK_LENGTH,
                cornerKey = Keys.MAIN_DOCK_CORNER_DP,
                blurKey = Keys.MAIN_DOCK_GLASS_BLUR_DP,
                appearance = norm
            )
        }
    }

    suspend fun updateMusicControlPillAppearance(appearance: DockSurfaceAppearance) {
        val norm = appearance.normalized()
        context.vishDataStore.edit {
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.MUSIC_CTRL_STYLE,
                followGlobalKey = Keys.MUSIC_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.MUSIC_CTRL_OPACITY,
                lengthKey = Keys.MUSIC_CTRL_LENGTH,
                cornerKey = Keys.MUSIC_CTRL_CORNER_DP,
                blurKey = Keys.MUSIC_CTRL_GLASS_BLUR_DP,
                appearance = norm
            )
        }
    }

    suspend fun updateMiniPlayerPillAppearance(appearance: DockSurfaceAppearance) {
        val norm = appearance.normalized()
        context.vishDataStore.edit {
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.MINI_PILL_STYLE,
                followGlobalKey = Keys.MINI_PILL_FOLLOW_GLOBAL,
                opacityKey = Keys.MINI_PILL_OPACITY,
                lengthKey = Keys.MINI_PILL_LENGTH,
                cornerKey = Keys.MINI_PILL_CORNER_DP,
                blurKey = Keys.MINI_PILL_GLASS_BLUR_DP,
                appearance = norm
            )
        }
    }

    suspend fun updatePlayerControlsAppearance(appearance: DockSurfaceAppearance) {
        val norm = appearance.normalized()
        context.vishDataStore.edit {
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.PLAYER_CTRL_STYLE,
                followGlobalKey = Keys.PLAYER_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.PLAYER_CTRL_OPACITY,
                lengthKey = Keys.PLAYER_CTRL_LENGTH,
                cornerKey = Keys.PLAYER_CTRL_CORNER_DP,
                blurKey = Keys.PLAYER_CTRL_GLASS_BLUR_DP,
                appearance = norm
            )
        }
    }

    suspend fun resetMainDockSettings() {
        val defDock = DockCustomizationConfig()
        context.vishDataStore.edit {
            it[Keys.DOCK_VISIBLE] = defDock.isVisible
            it[Keys.DOCK_SHOW_LABELS] = defDock.showLabels
            it[Keys.DOCK_SHOW_SEARCH] = defDock.showSearchButton
            it[Keys.DOCK_DESIGN_STYLE] = defDock.designStyle.name
            it[Keys.DOCK_LENS_INDICATOR_STYLE] = defDock.lensIndicatorStyle.name
            it[Keys.DOCK_LENS_SIZE_SCALE] = defDock.clampedLensSizeScale
            it[Keys.DOCK_LENS_ZOOM_INTENSITY] = defDock.clampedLensZoomIntensity
            it[Keys.DOCK_LENS_REFRACTION] = defDock.clampedLensRefraction
            it[Keys.DOCK_LENS_FROST] = defDock.clampedLensFrost
            it[Keys.DOCK_PILL_STYLE] = defDock.pillStyle.name
            it[Keys.DOCK_INDICATOR_STYLE] = defDock.indicatorStyle.name
            it[Keys.DOCK_INDICATOR_ANIM] = defDock.indicatorAnimation.name
            it[Keys.DOCK_SPACING_DP] = defDock.dockSpacingDp
            it[Keys.DOCK_SEARCH_STYLE] = defDock.searchButtonStyle.name
            it[Keys.DOCK_ICON_SCALE] = defDock.iconScale
            it[Keys.DOCK_BOTTOM_OFFSET_DP] = defDock.clampedBottomOffsetDp
            it[Keys.DOCK_ORDER] = DockDestination.DEFAULT_ORDER.joinToString(",") { d -> d.name }
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.MAIN_DOCK_STYLE,
                followGlobalKey = Keys.MAIN_DOCK_FOLLOW_GLOBAL,
                opacityKey = Keys.MAIN_DOCK_OPACITY,
                lengthKey = Keys.MAIN_DOCK_LENGTH,
                cornerKey = Keys.MAIN_DOCK_CORNER_DP,
                blurKey = Keys.MAIN_DOCK_GLASS_BLUR_DP,
                appearance = DockSurfaceAppearance.DefaultMainDock
            )
        }
    }

    suspend fun resetMusicControlPillAppearance() {
        updateMusicControlPillAppearance(DockSurfaceAppearance.DefaultMusicControlPill)
    }

    suspend fun resetMiniPlayerPillAppearance() {
        updateMiniPlayerPillAppearance(DockSurfaceAppearance.DefaultMiniPlayerPill)
    }

    suspend fun resetPlayerControlsAppearance() {
        updatePlayerControlsAppearance(DockSurfaceAppearance.DefaultPlayerControls)
    }

    suspend fun setRemovePlayerControlsBackgroundPill(remove: Boolean) {
        context.vishDataStore.edit {
            it[Keys.PLAYER_CTRL_REMOVE_BG_PILL] = remove
        }
    }

    suspend fun updatePlayerControlButtonsConfig(config: VideoPlayerControlButtonsConfig) {
        context.vishDataStore.edit {
            it[Keys.PLAYER_CONTROL_BUTTONS_CONFIG] = config.serialize()
        }
    }

    suspend fun updatePlayerControlButtonConfig(
        id: VideoPlayerControlButtonId,
        config: VideoPlayerButtonConfig
    ) {
        context.vishDataStore.edit { prefs ->
            val current = VideoPlayerControlButtonsConfig.deserialize(prefs[Keys.PLAYER_CONTROL_BUTTONS_CONFIG])
            prefs[Keys.PLAYER_CONTROL_BUTTONS_CONFIG] = current.withUpdated(id, config).serialize()
        }
    }

    suspend fun resetPlayerControlButtonConfig(id: VideoPlayerControlButtonId) {
        context.vishDataStore.edit { prefs ->
            val current = VideoPlayerControlButtonsConfig.deserialize(prefs[Keys.PLAYER_CONTROL_BUTTONS_CONFIG])
            prefs[Keys.PLAYER_CONTROL_BUTTONS_CONFIG] = current.withReset(id).serialize()
        }
    }

    suspend fun resetAllPlayerControlButtonsConfig() {
        context.vishDataStore.edit {
            it.remove(Keys.PLAYER_CONTROL_BUTTONS_CONFIG)
        }
    }

    suspend fun resetAllDockSettings() {
        val defDock = DockCustomizationConfig()
        context.vishDataStore.edit {
            it[Keys.DOCK_VISIBLE] = defDock.isVisible
            it[Keys.DOCK_SHOW_LABELS] = defDock.showLabels
            it[Keys.DOCK_SHOW_SEARCH] = defDock.showSearchButton
            it[Keys.DOCK_DESIGN_STYLE] = defDock.designStyle.name
            it[Keys.DOCK_LENS_INDICATOR_STYLE] = defDock.lensIndicatorStyle.name
            it[Keys.DOCK_LENS_SIZE_SCALE] = defDock.clampedLensSizeScale
            it[Keys.DOCK_LENS_ZOOM_INTENSITY] = defDock.clampedLensZoomIntensity
            it[Keys.DOCK_LENS_REFRACTION] = defDock.clampedLensRefraction
            it[Keys.DOCK_LENS_FROST] = defDock.clampedLensFrost
            it[Keys.DOCK_PILL_STYLE] = defDock.pillStyle.name
            it[Keys.DOCK_INDICATOR_STYLE] = defDock.indicatorStyle.name
            it[Keys.DOCK_INDICATOR_ANIM] = defDock.indicatorAnimation.name
            it[Keys.DOCK_SPACING_DP] = defDock.dockSpacingDp
            it[Keys.DOCK_SEARCH_STYLE] = defDock.searchButtonStyle.name
            it[Keys.DOCK_ICON_SCALE] = defDock.iconScale
            it[Keys.DOCK_BOTTOM_OFFSET_DP] = defDock.clampedBottomOffsetDp
            it[Keys.DOCK_ORDER] = DockDestination.DEFAULT_ORDER.joinToString(",") { d -> d.name }
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.MAIN_DOCK_STYLE,
                followGlobalKey = Keys.MAIN_DOCK_FOLLOW_GLOBAL,
                opacityKey = Keys.MAIN_DOCK_OPACITY,
                lengthKey = Keys.MAIN_DOCK_LENGTH,
                cornerKey = Keys.MAIN_DOCK_CORNER_DP,
                blurKey = Keys.MAIN_DOCK_GLASS_BLUR_DP,
                appearance = DockSurfaceAppearance.DefaultMainDock
            )
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.MUSIC_CTRL_STYLE,
                followGlobalKey = Keys.MUSIC_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.MUSIC_CTRL_OPACITY,
                lengthKey = Keys.MUSIC_CTRL_LENGTH,
                cornerKey = Keys.MUSIC_CTRL_CORNER_DP,
                blurKey = Keys.MUSIC_CTRL_GLASS_BLUR_DP,
                appearance = DockSurfaceAppearance.DefaultMusicControlPill
            )
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.MINI_PILL_STYLE,
                followGlobalKey = Keys.MINI_PILL_FOLLOW_GLOBAL,
                opacityKey = Keys.MINI_PILL_OPACITY,
                lengthKey = Keys.MINI_PILL_LENGTH,
                cornerKey = Keys.MINI_PILL_CORNER_DP,
                blurKey = Keys.MINI_PILL_GLASS_BLUR_DP,
                appearance = DockSurfaceAppearance.DefaultMiniPlayerPill
            )
            writeDockAppearance(
                prefs = it,
                styleKey = Keys.PLAYER_CTRL_STYLE,
                followGlobalKey = Keys.PLAYER_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.PLAYER_CTRL_OPACITY,
                lengthKey = Keys.PLAYER_CTRL_LENGTH,
                cornerKey = Keys.PLAYER_CTRL_CORNER_DP,
                blurKey = Keys.PLAYER_CTRL_GLASS_BLUR_DP,
                appearance = DockSurfaceAppearance.DefaultPlayerControls
            )
            it[Keys.PLAYER_CTRL_REMOVE_BG_PILL] = true
            it.remove(Keys.PLAYER_CONTROL_BUTTONS_CONFIG)
        }
    }

    private fun readDockAppearance(
        prefs: Preferences,
        styleKey: Preferences.Key<String>,
        followGlobalKey: Preferences.Key<Boolean>,
        opacityKey: Preferences.Key<Float>,
        lengthKey: Preferences.Key<Float>,
        cornerKey: Preferences.Key<Int>,
        blurKey: Preferences.Key<Float>,
        defaults: DockSurfaceAppearance
    ): DockSurfaceAppearance = DockSurfaceAppearance(
        style = prefs[styleKey]?.let { n -> DockVisualStyle.entries.find { it.name == n } } ?: defaults.style,
        opacity = prefs[opacityKey] ?: defaults.opacity,
        lengthFraction = prefs[lengthKey] ?: defaults.lengthFraction,
        cornerRadiusDp = prefs[cornerKey] ?: defaults.cornerRadiusDp,
        glassBlurDp = prefs[blurKey] ?: defaults.glassBlurDp,
        followsGlobalAppearance = prefs[followGlobalKey] ?: defaults.followsGlobalAppearance
    ).normalized()

    private fun writeDockAppearance(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        styleKey: Preferences.Key<String>,
        followGlobalKey: Preferences.Key<Boolean>,
        opacityKey: Preferences.Key<Float>,
        lengthKey: Preferences.Key<Float>,
        cornerKey: Preferences.Key<Int>,
        blurKey: Preferences.Key<Float>,
        appearance: DockSurfaceAppearance
    ) {
        prefs[styleKey] = appearance.style.name
        prefs[followGlobalKey] = appearance.followsGlobalAppearance
        prefs[opacityKey] = appearance.opacity
        prefs[lengthKey] = appearance.lengthFraction
        prefs[cornerKey] = appearance.cornerRadiusDp
        prefs[blurKey] = appearance.glassBlurDp
    }

    companion object {
        internal const val CURRENT_FIRST_INSTALL_DEFAULTS_VERSION = 3

        private val instanceLock = Any()
        @Volatile
        private var sharedInstance: PreferencesRepository? = null
        @Volatile
        private var sharedAppContext: Context? = null

        fun getInstance(context: Context): PreferencesRepository {
            val appCtx = context.applicationContext ?: context
            sharedInstance?.let { existing ->
                if (sharedAppContext === appCtx) return existing
            }
            return synchronized(instanceLock) {
                val existing = sharedInstance
                if (existing != null && sharedAppContext === appCtx) {
                    existing
                } else {
                    PreferencesRepository(appCtx).also {
                        sharedInstance = it
                        sharedAppContext = appCtx
                    }
                }
            }
        }

        @VisibleForTesting
        fun resetInstanceForTest() {
            synchronized(instanceLock) {
                sharedInstance = null
                sharedAppContext = null
            }
        }
    }

    suspend fun updatePopupPlayerConfig(config: PopupPlayerConfig) {
        context.vishDataStore.edit {
            it[Keys.POPUP_SHOW] = config.showPopupPlayer
            it[Keys.POPUP_ARTWORK] = config.showArtwork
            it[Keys.POPUP_TITLE] = config.showTitle
            it[Keys.POPUP_ARTIST] = config.showArtist
            it[Keys.POPUP_PREV] = config.showPrevious
            it[Keys.POPUP_PLAY_PAUSE] = config.showPlayPause
            it[Keys.POPUP_NEXT] = config.showNext
            it[Keys.POPUP_FAV] = config.showFavourite
            it[Keys.POPUP_QUEUE] = config.showQueue
            it[Keys.POPUP_PROGRESS] = config.showProgress
            it[Keys.POPUP_SIZE] = config.sizePreset.name
            it[Keys.POPUP_HEIGHT_DP] = config.clampedHeightDp
            it[Keys.POPUP_ARTWORK_SIZE] = config.artworkSizeDp.coerceIn(38, 64)
            it[Keys.POPUP_BG_STYLE] = config.backgroundStyle.name
            it[Keys.POPUP_CORNER_RADIUS] = config.cornerRadiusDp.coerceIn(14, 36)
            it[Keys.POPUP_ANIMATE_ART] = config.animateArtwork
            it[Keys.POPUP_ANIM_INTENSITY] = config.animationIntensity.coerceIn(0.2f, 1.5f)
            it[Keys.POPUP_ANIM_SPEED] = config.animationSpeed.coerceIn(0.5f, 2.0f)
            it[Keys.POPUP_PROGRESS_INTENSITY] = config.clampedProgressIntensity
            it[Keys.POPUP_CONTROL_ORDER] = config.controlOrder.name
            it[Keys.POPUP_CONTROL_ORDER_LIST] = config.normalizedControlOrder.joinToString(",") { c -> c.name }
            it[Keys.POPUP_SWIPE_RIGHT] = true
            it[Keys.POPUP_SWIPE_LEFT] = true
            it[Keys.POPUP_SWIPE_UP] = true
            it[Keys.POPUP_SWIPE_DOWN] = true
        }
    }

    suspend fun updateLyricsConfig(config: LyricsConfig) {
        context.vishDataStore.edit {
            it[Keys.LYRICS_FONT_SIZE] = config.fontSizeSp.coerceIn(16f, 40f)
            it[Keys.LYRICS_FONT_STYLE] = config.fontStyle.name
            it[Keys.LYRICS_HIGHLIGHT_STYLE] = config.highlightStyle.name
            it[Keys.LYRICS_LINE_ANIMATION_STYLE] = config.lineAnimationStyle.name
            it[Keys.LYRICS_INACTIVE_OPACITY] = config.inactiveOpacity.coerceIn(0.15f, 0.75f)
            it[Keys.LYRICS_BOUNCE] = config.bounceAnimation
            it[Keys.LYRICS_ANIM_INTENSITY] = config.animationIntensity.coerceIn(0.2f, 1.5f)
            it[Keys.LYRICS_SCROLL_SPEED] = config.scrollSpeed.coerceIn(0.5f, 2.0f)
            it[Keys.LYRICS_BG_STYLE] = config.backgroundStyle.name
            it[Keys.LYRICS_ANIMS_ENABLED] = config.animationsEnabled
            it[Keys.LYRICS_AUTO_SCROLL] = config.autoScrollEnabled
            it[Keys.LYRICS_SOURCE] = config.selectedSource.name
            it[Keys.LYRICS_SYNC_OFFSET_MS] = config.syncOffsetMs.coerceIn(-10_000L, 10_000L)
            it[Keys.LYRICS_PREFER_WORD_SYNCED] = config.preferWordSynced
            it[Keys.LYRICS_AUTO_FALLBACK_LINE] = config.autoFallbackLineSynced
            it[Keys.LYRICS_TRANSLATION_MODE] = config.translationMode.name
            it[Keys.LYRICS_TRANSLATION_LANG] = LyricsTranslationCatalog.normalizeCode(config.translationLanguageCode)
                .ifBlank { LyricsConfig().translationLanguageCode }
        }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.UPDATE_AUTO_CHECK] = enabled }
    }

    suspend fun recordUpdateCheck(
        checkedAtMs: Long,
        installedVersion: String,
        latestVersion: String? = null,
        latestReleaseUrl: String? = null
    ) {
        context.vishDataStore.edit {
            it[Keys.UPDATE_LAST_CHECK_MS] = checkedAtMs
            it[Keys.UPDATE_LAST_CHECKED_VERSION] = installedVersion
            if (!latestVersion.isNullOrBlank()) {
                it[Keys.UPDATE_LAST_KNOWN_VERSION] = latestVersion
            }
            if (!latestReleaseUrl.isNullOrBlank()) {
                it[Keys.UPDATE_LAST_KNOWN_URL] = latestReleaseUrl
            }
        }
    }

    suspend fun setSkippedUpdateVersion(tagName: String, versionCode: Long) {
        context.vishDataStore.edit {
            it[Keys.UPDATE_SKIPPED_TAG] = tagName
            it[Keys.UPDATE_SKIPPED_CODE] = versionCode
        }
    }

    suspend fun clearSkippedUpdateVersion() {
        context.vishDataStore.edit {
            it[Keys.UPDATE_SKIPPED_TAG] = ""
            it[Keys.UPDATE_SKIPPED_CODE] = 0L
        }
    }

    suspend fun savePendingDownloadedApk(filePath: String, versionName: String) {
        context.vishDataStore.edit {
            it[Keys.UPDATE_PENDING_APK_PATH] = filePath
            it[Keys.UPDATE_PENDING_APK_VERSION] = versionName
        }
    }

    suspend fun clearPendingDownloadedApk() {
        context.vishDataStore.edit {
            it[Keys.UPDATE_PENDING_APK_PATH] = ""
            it[Keys.UPDATE_PENDING_APK_VERSION] = ""
        }
    }

    suspend fun updateLiquidGlassConfig(config: LiquidGlassConfig) {
        val norm = config.normalized()
        context.vishDataStore.edit {
            it[Keys.GLASS_FROST] = norm.frost
            it[Keys.GLASS_BACKDROP_OPACITY] = norm.backdropOpacity
            it[Keys.GLASS_REFRACTION_EDGE_WIDTH] = norm.refractionEdgeWidth
            it[Keys.GLASS_REFRACTION_STRENGTH] = norm.refractionStrength
            it[Keys.GLASS_DEPTH_EFFECT] = norm.depthEffect
            it[Keys.GLASS_CHROMATIC_ABERRATION] = norm.chromaticAberration
            it[Keys.GLASS_GLOW] = norm.glassGlow
        }
    }

    suspend fun resetLiquidGlassConfig() {
        updateLiquidGlassConfig(LiquidGlassConfig())
    }

    suspend fun setShowNewVideoLabel(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.SHOW_NEW_VIDEO_LABEL] = enabled }
    }

    suspend fun setNewVideoLabelDays(days: Int) {
        context.vishDataStore.edit {
            it[Keys.NEW_VIDEO_LABEL_DAYS] = days.coerceIn(NewVideoLabelPolicy.MIN_DAYS, NewVideoLabelPolicy.MAX_DAYS)
        }
    }

    suspend fun setShowVideoThumbnails(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.SHOW_VIDEO_THUMBNAILS] = enabled }
    }

    suspend fun setThumbnailGeneratorMode(mode: ThumbnailGeneratorMode) {
        context.vishDataStore.edit { it[Keys.THUMBNAIL_GENERATOR_MODE] = mode.name }
    }

    suspend fun setThumbnailGenerationStrategy(strategy: ThumbnailGenerationStrategy) {
        context.vishDataStore.edit { it[Keys.THUMBNAIL_GENERATION_STRATEGY] = strategy.name }
    }

    suspend fun setTapThumbnailToSelect(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.TAP_THUMBNAIL_TO_SELECT] = enabled }
    }

    suspend fun setShowNetworkThumbnails(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.SHOW_NETWORK_THUMBNAILS] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    // --- 6 Completely Independent Corner Radius Setters (zero cross-coupling) ---

    suspend fun setSettingsCardsCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
            PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
        )
        context.vishDataStore.edit { it[Keys.SETTINGS_CARDS_CORNER_RADIUS_DP] = clamped }
    }

    suspend fun setSettingsCardStylePreset(preset: SettingsCardStylePreset) {
        context.vishDataStore.edit { it[Keys.SETTINGS_CARD_STYLE_PRESET] = preset.name }
    }

    suspend fun setSettingsCardHeightScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CARD_HEIGHT_SCALE,
            PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE
        )
        context.vishDataStore.edit { it[Keys.SETTINGS_CARD_HEIGHT_SCALE] = clamped }
    }

    suspend fun setSettingsCardWidthScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE,
            PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE
        )
        context.vishDataStore.edit { it[Keys.SETTINGS_CARD_WIDTH_SCALE] = clamped }
    }

    suspend fun setSettingsCardColorIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CARD_COLOR_INTENSITY,
            PlayerPreferences.MAX_SETTINGS_CARD_COLOR_INTENSITY
        )
        context.vishDataStore.edit { it[Keys.SETTINGS_CARD_COLOR_INTENSITY] = clamped }
    }

    suspend fun setSettingsBackgroundColorIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(
            PlayerPreferences.MIN_SETTINGS_BACKGROUND_COLOR_INTENSITY,
            PlayerPreferences.MAX_SETTINGS_BACKGROUND_COLOR_INTENSITY
        )
        context.vishDataStore.edit { it[Keys.SETTINGS_BACKGROUND_COLOR_INTENSITY] = clamped }
    }

    suspend fun resetSettingsCardsCustomization() {
        context.vishDataStore.edit {
            it[Keys.SETTINGS_CARD_STYLE_PRESET] = SettingsCardStylePreset.BENTO.name
            it[Keys.SETTINGS_CARD_HEIGHT_SCALE] = PlayerPreferences.DEFAULT_SETTINGS_CARD_HEIGHT_SCALE
            it[Keys.SETTINGS_CARD_WIDTH_SCALE] = PlayerPreferences.DEFAULT_SETTINGS_CARD_WIDTH_SCALE
            it[Keys.SETTINGS_CARDS_CORNER_RADIUS_DP] = PlayerPreferences.DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP
            it[Keys.SETTINGS_CARD_COLOR_INTENSITY] = PlayerPreferences.DEFAULT_SETTINGS_CARD_COLOR_INTENSITY
            it[Keys.SETTINGS_BACKGROUND_COLOR_INTENSITY] = PlayerPreferences.DEFAULT_SETTINGS_BACKGROUND_COLOR_INTENSITY
        }
    }

    suspend fun setSettingsLayoutCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(
            PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
            PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
        )
        context.vishDataStore.edit { it[Keys.SETTINGS_LAYOUT_CORNER_RADIUS_DP] = clamped }
    }

    suspend fun setDockCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(
            DockSurfaceAppearance.MIN_CORNER_DP,
            DockSurfaceAppearance.MAX_CORNER_DP
        )
        context.vishDataStore.edit { it[Keys.MAIN_DOCK_CORNER_DP] = clamped }
    }

    suspend fun setMusicPlayerCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(
            DockSurfaceAppearance.MIN_CORNER_DP,
            DockSurfaceAppearance.MAX_CORNER_DP
        )
        context.vishDataStore.edit { it[Keys.MUSIC_CTRL_CORNER_DP] = clamped }
    }

    suspend fun setMiniPlayerCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(
            DockSurfaceAppearance.MIN_CORNER_DP,
            DockSurfaceAppearance.MAX_CORNER_DP
        )
        context.vishDataStore.edit {
            it[Keys.MINI_PILL_CORNER_DP] = clamped
            it[Keys.POPUP_CORNER_RADIUS] = clamped
        }
    }

    suspend fun setVideoPlayerControlsCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(
            DockSurfaceAppearance.MIN_CORNER_DP,
            DockSurfaceAppearance.MAX_CORNER_DP
        )
        context.vishDataStore.edit { it[Keys.PLAYER_CTRL_CORNER_DP] = clamped }
    }

    suspend fun setCustomSeekBarStyle(style: CustomSeekBarStyle) {
        context.vishDataStore.edit {
            it[Keys.CUSTOM_SEEK_BAR_STYLE] = style.name
            // Keep legacy videoSeekBarStyle aligned when switching to/from wavy/segmented
            it[Keys.VIDEO_SEEK_BAR_STYLE] = when (style) {
                CustomSeekBarStyle.WAVY_SEEKBAR -> VideoSeekBarStyle.WAVY.name
                CustomSeekBarStyle.SEGMENTED_TRACK -> VideoSeekBarStyle.THICK.name
                CustomSeekBarStyle.ROUNDED_THUMB_TRACK,
                CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK -> VideoSeekBarStyle.THICK.name
            }
        }
    }

    suspend fun setOverallCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(
            PlayerPreferences.MIN_OVERALL_CORNER_RADIUS_DP,
            PlayerPreferences.MAX_OVERALL_CORNER_RADIUS_DP
        )
        context.vishDataStore.edit {
            it[Keys.OVERALL_CORNER_RADIUS_DP] = clamped
        }
    }

    suspend fun setOverallSurfaceOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(
            PlayerPreferences.MIN_OVERALL_SURFACE_OPACITY,
            PlayerPreferences.MAX_OVERALL_SURFACE_OPACITY
        )
        val dockClamped = clamped.coerceIn(
            DockSurfaceAppearance.MIN_OPACITY,
            DockSurfaceAppearance.MAX_OPACITY
        )
        // Applies ONLY to supported player & dock surfaces — NEVER Settings UI.
        context.vishDataStore.edit {
            it[Keys.OVERALL_SURFACE_OPACITY] = clamped
            it[Keys.MAIN_DOCK_OPACITY] = dockClamped
            it[Keys.MINI_PILL_OPACITY] = dockClamped
            it[Keys.MUSIC_CTRL_OPACITY] = dockClamped
            it[Keys.PLAYER_CTRL_OPACITY] = dockClamped
        }
    }

    suspend fun setHideFavoriteInMusicPill(hide: Boolean) {
        context.vishDataStore.edit { it[Keys.HIDE_FAV_IN_MUSIC_PILL] = hide }
    }

    suspend fun setVideoSeekBarStyle(style: VideoSeekBarStyle) {
        context.vishDataStore.edit {
            it[Keys.VIDEO_SEEK_BAR_STYLE] = style.name
            val mapped = when (style) {
                VideoSeekBarStyle.WAVY -> CustomSeekBarStyle.WAVY_SEEKBAR
                VideoSeekBarStyle.THICK -> CustomSeekBarStyle.SEGMENTED_TRACK
                VideoSeekBarStyle.LIQUID_IOS -> CustomSeekBarStyle.ROUNDED_THUMB_TRACK
            }
            it[Keys.CUSTOM_SEEK_BAR_STYLE] = mapped.name
        }
    }

    suspend fun setPreferredAudioLanguage(langCode: String) {
        val norm = langCode.trim().lowercase(java.util.Locale.ROOT).ifBlank { "hi" }
        context.vishDataStore.edit { it[Keys.PREFERRED_AUDIO_LANGUAGE] = norm }
    }

    suspend fun setVideoTopRightControls(controls: List<VideoTopRightControlId>) {
        context.vishDataStore.edit {
            it[Keys.VIDEO_TOP_RIGHT_CONTROLS] = if (controls.isEmpty()) {
                "__NONE__"
            } else {
                controls.distinct().joinToString(",") { c -> c.name }
            }
        }
    }

    suspend fun setVideoTopLeftControlScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        )
        context.vishDataStore.edit { it[Keys.VIDEO_TOP_LEFT_CONTROL_SCALE] = clamped }
    }

    suspend fun setVideoTopRightControlScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        )
        context.vishDataStore.edit { it[Keys.VIDEO_TOP_RIGHT_CONTROL_SCALE] = clamped }
    }

    suspend fun setVideoBottomControlScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        )
        context.vishDataStore.edit { it[Keys.VIDEO_BOTTOM_CONTROL_SCALE] = clamped }
    }

    suspend fun resetVideoControlSizes() {
        context.vishDataStore.edit {
            it[Keys.VIDEO_TOP_LEFT_CONTROL_SCALE] = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE
            it[Keys.VIDEO_TOP_RIGHT_CONTROL_SCALE] = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE
            it[Keys.VIDEO_BOTTOM_CONTROL_SCALE] = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE
        }
    }

    suspend fun setVideoVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(
            PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
            PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
        )
        context.vishDataStore.edit { it[Keys.VIDEO_VOLUME_BOOST_PERCENT] = clamped }
    }

    suspend fun setVideoVolumeBoostWarningAcknowledged(acknowledged: Boolean) {
        context.vishDataStore.edit { it[Keys.VIDEO_VOLUME_BOOST_WARNING_ACK] = acknowledged }
    }

    suspend fun acknowledgeAndSetVideoVolumeBoost(percent: Int) {
        val clamped = percent.coerceIn(
            PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
            PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
        )
        context.vishDataStore.edit {
            it[Keys.VIDEO_VOLUME_BOOST_WARNING_ACK] = true
            it[Keys.VIDEO_VOLUME_BOOST_PERCENT] = clamped
        }
    }

    suspend fun setMusicDoubleTapCenterPlayPause(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.MUSIC_DOUBLE_TAP_CENTER] = enabled }
    }

    suspend fun setMusicDoubleTapSeekSec(seconds: Int) {
        val valid = listOf(5, 10, 15, 20, 30)
        val snapped = valid.minByOrNull { kotlin.math.abs(it - seconds) } ?: 10
        context.vishDataStore.edit { it[Keys.MUSIC_DOUBLE_TAP_SEEK_SEC] = snapped }
    }

    suspend fun setBlacklistedFolderIds(folderIds: Set<String>) {
        val cleaned = folderIds.map { it.trim() }.filter { it.isNotBlank() }.toSortedSet()
        context.vishDataStore.edit {
            if (cleaned.isEmpty()) {
                it.remove(Keys.BLACKLISTED_FOLDERS)
            } else {
                it[Keys.BLACKLISTED_FOLDERS] = cleaned.joinToString("\n")
            }
        }
    }

    suspend fun setScanHiddenFolders(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.SCAN_HIDDEN_FOLDERS] = enabled }
    }

    suspend fun setMinMediaFileSizeBytes(bytes: Long) {
        context.vishDataStore.edit { it[Keys.MIN_MEDIA_FILE_SIZE_BYTES] = bytes.coerceAtLeast(0L) }
    }

    suspend fun setPreferredSubtitleLanguage(langCode: String) {
        val norm = langCode.trim().lowercase(java.util.Locale.ROOT).ifBlank { "en" }
        context.vishDataStore.edit { it[Keys.PREFERRED_SUBTITLE_LANGUAGE] = norm }
    }

    suspend fun setOverrideAssSsaSubtitles(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.OVERRIDE_ASS_SSA_SUBTITLES] = enabled }
    }

    suspend fun setSubtitleFontsFolderUri(uri: String?) {
        context.vishDataStore.edit {
            if (uri.isNullOrBlank()) {
                it.remove(Keys.SUBTITLE_FONTS_FOLDER_URI)
            } else {
                it[Keys.SUBTITLE_FONTS_FOLDER_URI] = uri.trim()
            }
        }
    }

    suspend fun setSelectedSubtitleFont(uri: String?, displayName: String?) {
        context.vishDataStore.edit {
            if (uri.isNullOrBlank()) {
                it.remove(Keys.SELECTED_SUBTITLE_FONT_URI)
                it.remove(Keys.SELECTED_SUBTITLE_FONT_NAME)
            } else {
                it[Keys.SELECTED_SUBTITLE_FONT_URI] = uri.trim()
                it[Keys.SELECTED_SUBTITLE_FONT_NAME] = displayName?.trim().orEmpty().ifBlank { "Custom Font" }
            }
        }
    }

    suspend fun setEnabledSubtitleSources(sources: List<SubtitleSourceProvider>) {
        context.vishDataStore.edit {
            it[Keys.ENABLED_SUBTITLE_SOURCES] = if (sources.isEmpty()) {
                "__NONE__"
            } else {
                sources.distinct().joinToString(",") { s -> s.name }
            }
        }
    }

    suspend fun setIncludeDiagnosticsInFeedback(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.INCLUDE_DIAGNOSTICS_IN_FEEDBACK] = enabled }
    }

    suspend fun setDiagnosticLoggingEnabled(enabled: Boolean) {
        context.vishDataStore.edit { it[Keys.DIAGNOSTIC_LOGGING_ENABLED] = enabled }
    }

    suspend fun setDiagnosticLogsFolderUri(uri: String?) {
        context.vishDataStore.edit {
            if (uri.isNullOrBlank()) {
                it.remove(Keys.DIAGNOSTIC_LOGS_FOLDER_URI)
            } else {
                it[Keys.DIAGNOSTIC_LOGS_FOLDER_URI] = uri.trim()
            }
        }
    }

    suspend fun setVolumeBrightnessSliderStyle(style: VolumeBrightnessSliderStyle) {
        context.vishDataStore.edit { it[Keys.VOLUME_BRIGHTNESS_SLIDER_STYLE] = style.name }
    }

    suspend fun setPlayerInteractionEffect(effect: PlayerInteractionEffect) {
        context.vishDataStore.edit { it[Keys.PLAYER_INTERACTION_EFFECT] = effect.name }
    }

    suspend fun setVideoControlsMaterialOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        context.vishDataStore.edit { it[Keys.VIDEO_CTRL_MATERIAL_OPACITY] = clamped }
    }

    suspend fun setVideoControlsLiquidFrost(frost: Float) {
        val clamped = frost.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        context.vishDataStore.edit { it[Keys.VIDEO_CTRL_LIQUID_FROST] = clamped }
    }

    suspend fun setVideoControlsLiquidTransparency(transparency: Float) {
        val clamped = transparency.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        context.vishDataStore.edit { it[Keys.VIDEO_CTRL_LIQUID_TRANSPARENCY] = clamped }
    }

    suspend fun setVideoControlsLiquidEffect(effect: Float) {
        val clamped = effect.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        context.vishDataStore.edit { it[Keys.VIDEO_CTRL_LIQUID_EFFECT] = clamped }
    }

    suspend fun resetVideoControlsAppearanceTuning() {
        context.vishDataStore.edit {
            it[Keys.VIDEO_CTRL_MATERIAL_OPACITY] = VideoControlsAppearanceTuning.DEFAULT_MATERIAL_OPACITY
            it[Keys.VIDEO_CTRL_LIQUID_FROST] = VideoControlsAppearanceTuning.DEFAULT_LIQUID_FROST
            it[Keys.VIDEO_CTRL_LIQUID_TRANSPARENCY] = VideoControlsAppearanceTuning.DEFAULT_LIQUID_TRANSPARENCY
            it[Keys.VIDEO_CTRL_LIQUID_EFFECT] = VideoControlsAppearanceTuning.DEFAULT_LIQUID_EFFECT
        }
    }

    suspend fun restoreAllPreferences(snapshot: PlayerPreferences) {
        context.vishDataStore.edit { prefs ->
            prefs[Keys.FIRST_INSTALL_DEFAULTS_VERSION] = CURRENT_FIRST_INSTALL_DEFAULTS_VERSION
            prefs[Keys.SORT_OPTION] = snapshot.sortOption.name
            prefs[Keys.SORT_ORDER] = snapshot.sortOrder.name
            prefs[Keys.LONG_PRESS_SPEED] = snapshot.longPressSpeed.coerceIn(1.25f, 4.0f)
            prefs[Keys.DOUBLE_TAP_SEEK_SEC] = snapshot.doubleTapSeekSec.coerceIn(5, 60)
            prefs[Keys.DOUBLE_TAP_CENTER_ACTION] = snapshot.doubleTapCenterAction.name
            prefs[Keys.REMEMBER_POSITION] = snapshot.rememberPosition
            prefs[Keys.DEFAULT_VIDEO_DECODER] = snapshot.defaultVideoDecoder.name
            prefs[Keys.DEFAULT_AUDIO_DECODER] = snapshot.defaultAudioDecoder.name
            prefs[Keys.SUB1_TEXT_COLOR] = snapshot.primarySubtitleStyle.textColorArgb
            prefs[Keys.SUB1_FONT_SIZE] = snapshot.primarySubtitleStyle.fontSizeSp.coerceIn(
                SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                SubtitleStyleConfig.MAX_FONT_SIZE_SP
            )
            prefs[Keys.SUB1_BG_COLOR] = snapshot.primarySubtitleStyle.backgroundColorArgb
            prefs[Keys.SUB1_BG_OPACITY] = snapshot.primarySubtitleStyle.backgroundOpacity.coerceIn(0f, 1f)
            prefs[Keys.SUB1_EDGE_STYLE] = snapshot.primarySubtitleStyle.edgeStyle.name
            prefs[Keys.SUB1_POS_Y] = snapshot.primarySubtitleStyle.verticalPositionFraction.coerceIn(0.06f, 0.94f)
            prefs[Keys.SUB1_SHADOW_COLOR] = snapshot.primarySubtitleStyle.shadowColorArgb
            prefs[Keys.SUB1_SHADOW_INTENSITY] = snapshot.primarySubtitleStyle.shadowIntensity.coerceIn(0f, 1f)
            prefs[Keys.SUB1_FONT_WEIGHT] = snapshot.primarySubtitleStyle.fontWeight.name
            prefs[Keys.SUB1_ITALIC] = snapshot.primarySubtitleStyle.isItalic
            prefs[Keys.SUB1_ALIGNMENT] = snapshot.primarySubtitleStyle.textAlignment.name
            if (snapshot.primarySubtitleStyle.customFontUri.isNullOrBlank()) {
                prefs.remove(Keys.SUB1_FONT_URI)
                prefs.remove(Keys.SUB1_FONT_NAME)
            } else {
                prefs[Keys.SUB1_FONT_URI] = snapshot.primarySubtitleStyle.customFontUri
                prefs[Keys.SUB1_FONT_NAME] = snapshot.primarySubtitleStyle.customFontName ?: "Custom Font"
            }
            prefs[Keys.SUB2_TEXT_COLOR] = snapshot.secondarySubtitleStyle.textColorArgb
            prefs[Keys.SUB2_FONT_SIZE] = snapshot.secondarySubtitleStyle.fontSizeSp.coerceIn(
                SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                SubtitleStyleConfig.MAX_FONT_SIZE_SP
            )
            prefs[Keys.SUB2_BG_COLOR] = snapshot.secondarySubtitleStyle.backgroundColorArgb
            prefs[Keys.SUB2_BG_OPACITY] = snapshot.secondarySubtitleStyle.backgroundOpacity.coerceIn(0f, 1f)
            prefs[Keys.SUB2_EDGE_STYLE] = snapshot.secondarySubtitleStyle.edgeStyle.name
            prefs[Keys.SUB2_POS_Y] = snapshot.secondarySubtitleStyle.verticalPositionFraction.coerceIn(0.06f, 0.94f)
            prefs[Keys.SUB2_SHADOW_COLOR] = snapshot.secondarySubtitleStyle.shadowColorArgb
            prefs[Keys.SUB2_SHADOW_INTENSITY] = snapshot.secondarySubtitleStyle.shadowIntensity.coerceIn(0f, 1f)
            prefs[Keys.SUB2_FONT_WEIGHT] = snapshot.secondarySubtitleStyle.fontWeight.name
            prefs[Keys.SUB2_ITALIC] = snapshot.secondarySubtitleStyle.isItalic
            prefs[Keys.SUB2_ALIGNMENT] = snapshot.secondarySubtitleStyle.textAlignment.name
            if (snapshot.secondarySubtitleStyle.customFontUri.isNullOrBlank()) {
                prefs.remove(Keys.SUB2_FONT_URI)
                prefs.remove(Keys.SUB2_FONT_NAME)
            } else {
                prefs[Keys.SUB2_FONT_URI] = snapshot.secondarySubtitleStyle.customFontUri
                prefs[Keys.SUB2_FONT_NAME] = snapshot.secondarySubtitleStyle.customFontName ?: "Custom Font"
            }
            prefs[Keys.THEME_MODE] = snapshot.themeMode.name
            prefs[Keys.GLOBAL_APPEARANCE_MODE] = snapshot.globalAppearanceMode.name
            prefs[Keys.APP_LAUNCHER_ICON] = snapshot.launcherIcon.name
            prefs[Keys.DYNAMIC_COLOR] = snapshot.dynamicColor
            prefs[Keys.REDUCED_MOTION] = snapshot.reducedMotion
            prefs[Keys.ACCENT_PRESET] = snapshot.accentPreset.name
            prefs[Keys.CUSTOM_ACCENT_COLOR_HEX] = snapshot.customAccentColorHex or 0xFF000000L
            prefs[Keys.ACCENT_COLOR_INTENSITY] = snapshot.accentColorIntensity.coerceIn(
                PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY,
                PlayerPreferences.MAX_ACCENT_COLOR_INTENSITY
            )
            prefs[Keys.DYNAMIC_ARTWORK_BG] = snapshot.dynamicArtworkBackground
            prefs[Keys.MUSIC_ARTWORK_ANIM] = snapshot.musicArtworkAnimation
            prefs[Keys.DEFAULT_ORIENTATION] = snapshot.defaultOrientationMode.name
            prefs[Keys.DEFAULT_ASPECT_RATIO] = snapshot.defaultAspectRatio.name
            prefs[Keys.DEFAULT_BG_PLAY_VIDEO] = snapshot.defaultBackgroundPlayVideo
            prefs[Keys.DEFAULT_BG_PLAY_MUSIC] = snapshot.defaultBackgroundPlayMusic
            prefs[Keys.MUSIC_PLAYBACK_SPEED] = snapshot.musicPlaybackSpeed.coerceIn(0.5f, 4.0f)
            prefs[Keys.PIP_ENABLED] = snapshot.pipEnabled
            prefs[Keys.REMEMBER_CUSTOM_ZOOM] = snapshot.rememberCustomZoom
            prefs[Keys.AUTO_SCAN_LIBRARY] = snapshot.autoScanLibrary
            prefs[Keys.NETWORK_BUFFER_PROFILE] = snapshot.networkBufferProfile.name
            prefs[Keys.IGNORE_MP4_EDIT_LISTS] = snapshot.ignoreMp4EditLists
            prefs[Keys.ALLOW_NON_IDR_KEYFRAMES] = snapshot.allowNonIdrKeyframes
            prefs[Keys.HANDLE_AUDIO_FOCUS] = snapshot.handleAudioFocus
            prefs[Keys.PLAYER_SHORTCUTS] = if (snapshot.playerShortcuts.isEmpty()) {
                "__NONE__"
            } else {
                snapshot.playerShortcuts.distinct().joinToString(",") { s -> s.name }
            }
            prefs[Keys.GESTURE_DOUBLE_TAP] = snapshot.gestureConfig.doubleTapSeekEnabled
            prefs[Keys.GESTURE_LONG_PRESS] = snapshot.gestureConfig.longPressSpeedEnabled
            prefs[Keys.GESTURE_BRIGHTNESS_VOL] = snapshot.gestureConfig.brightnessVolumeEnabled
            prefs[Keys.GESTURE_ZOOM] = snapshot.gestureConfig.zoomGesturesEnabled
            prefs[Keys.GESTURE_HORIZ_SEEK] = snapshot.gestureConfig.horizontalSeekEnabled
            prefs[Keys.GESTURE_SENSITIVITY] = snapshot.gestureConfig.gestureSensitivity.coerceIn(0.5f, 1.8f)
            prefs[Keys.DOCK_VISIBLE] = snapshot.dockConfig.isVisible
            prefs[Keys.DOCK_SHOW_LABELS] = snapshot.dockConfig.showLabels
            prefs[Keys.DOCK_SHOW_SEARCH] = snapshot.dockConfig.showSearchButton
            prefs[Keys.DOCK_DESIGN_STYLE] = snapshot.dockConfig.designStyle.name
            prefs[Keys.DOCK_LENS_INDICATOR_STYLE] = snapshot.dockConfig.lensIndicatorStyle.name
            prefs[Keys.DOCK_LENS_SIZE_SCALE] = snapshot.dockConfig.clampedLensSizeScale
            prefs[Keys.DOCK_LENS_ZOOM_INTENSITY] = snapshot.dockConfig.clampedLensZoomIntensity
            prefs[Keys.DOCK_LENS_REFRACTION] = snapshot.dockConfig.clampedLensRefraction
            prefs[Keys.DOCK_LENS_FROST] = snapshot.dockConfig.clampedLensFrost
            prefs[Keys.DOCK_PILL_STYLE] = snapshot.dockConfig.pillStyle.name
            prefs[Keys.DOCK_INDICATOR_STYLE] = snapshot.dockConfig.indicatorStyle.name
            prefs[Keys.DOCK_INDICATOR_ANIM] = snapshot.dockConfig.indicatorAnimation.name
            prefs[Keys.DOCK_SPACING_DP] = snapshot.dockConfig.dockSpacingDp.coerceIn(6, 24)
            prefs[Keys.DOCK_SEARCH_STYLE] = snapshot.dockConfig.searchButtonStyle.name
            prefs[Keys.DOCK_ICON_SCALE] = snapshot.dockConfig.iconScale.coerceIn(0.85f, 1.25f)
            prefs[Keys.DOCK_BOTTOM_OFFSET_DP] = snapshot.dockConfig.clampedBottomOffsetDp
            writeDockAppearance(
                prefs = prefs,
                styleKey = Keys.MAIN_DOCK_STYLE,
                followGlobalKey = Keys.MAIN_DOCK_FOLLOW_GLOBAL,
                opacityKey = Keys.MAIN_DOCK_OPACITY,
                lengthKey = Keys.MAIN_DOCK_LENGTH,
                cornerKey = Keys.MAIN_DOCK_CORNER_DP,
                blurKey = Keys.MAIN_DOCK_GLASS_BLUR_DP,
                appearance = snapshot.mainDockAppearance.normalized()
            )
            writeDockAppearance(
                prefs = prefs,
                styleKey = Keys.MUSIC_CTRL_STYLE,
                followGlobalKey = Keys.MUSIC_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.MUSIC_CTRL_OPACITY,
                lengthKey = Keys.MUSIC_CTRL_LENGTH,
                cornerKey = Keys.MUSIC_CTRL_CORNER_DP,
                blurKey = Keys.MUSIC_CTRL_GLASS_BLUR_DP,
                appearance = snapshot.musicControlPillAppearance.normalized()
            )
            writeDockAppearance(
                prefs = prefs,
                styleKey = Keys.MINI_PILL_STYLE,
                followGlobalKey = Keys.MINI_PILL_FOLLOW_GLOBAL,
                opacityKey = Keys.MINI_PILL_OPACITY,
                lengthKey = Keys.MINI_PILL_LENGTH,
                cornerKey = Keys.MINI_PILL_CORNER_DP,
                blurKey = Keys.MINI_PILL_GLASS_BLUR_DP,
                appearance = snapshot.miniPlayerPillAppearance.normalized()
            )
            writeDockAppearance(
                prefs = prefs,
                styleKey = Keys.PLAYER_CTRL_STYLE,
                followGlobalKey = Keys.PLAYER_CTRL_FOLLOW_GLOBAL,
                opacityKey = Keys.PLAYER_CTRL_OPACITY,
                lengthKey = Keys.PLAYER_CTRL_LENGTH,
                cornerKey = Keys.PLAYER_CTRL_CORNER_DP,
                blurKey = Keys.PLAYER_CTRL_GLASS_BLUR_DP,
                appearance = snapshot.playerControlsAppearance.normalized()
            )
            prefs[Keys.PLAYER_CTRL_REMOVE_BG_PILL] = snapshot.removePlayerControlsBackgroundPill
            prefs[Keys.PLAYER_CONTROL_BUTTONS_CONFIG] = snapshot.playerControlButtonsConfig.serialize()
            prefs[Keys.POPUP_SHOW] = snapshot.popupPlayerConfig.showPopupPlayer
            prefs[Keys.POPUP_ARTWORK] = snapshot.popupPlayerConfig.showArtwork
            prefs[Keys.POPUP_TITLE] = snapshot.popupPlayerConfig.showTitle
            prefs[Keys.POPUP_ARTIST] = snapshot.popupPlayerConfig.showArtist
            prefs[Keys.POPUP_PREV] = snapshot.popupPlayerConfig.showPrevious
            prefs[Keys.POPUP_PLAY_PAUSE] = snapshot.popupPlayerConfig.showPlayPause
            prefs[Keys.POPUP_NEXT] = snapshot.popupPlayerConfig.showNext
            prefs[Keys.POPUP_FAV] = snapshot.popupPlayerConfig.showFavourite
            prefs[Keys.POPUP_QUEUE] = snapshot.popupPlayerConfig.showQueue
            prefs[Keys.POPUP_PROGRESS] = snapshot.popupPlayerConfig.showProgress
            prefs[Keys.POPUP_SIZE] = snapshot.popupPlayerConfig.sizePreset.name
            prefs[Keys.POPUP_HEIGHT_DP] = snapshot.popupPlayerConfig.clampedHeightDp
            prefs[Keys.POPUP_ARTWORK_SIZE] = snapshot.popupPlayerConfig.artworkSizeDp.coerceIn(38, 64)
            prefs[Keys.POPUP_BG_STYLE] = snapshot.popupPlayerConfig.backgroundStyle.name
            prefs[Keys.POPUP_CORNER_RADIUS] = snapshot.popupPlayerConfig.cornerRadiusDp.coerceIn(14, 36)
            prefs[Keys.POPUP_ANIMATE_ART] = snapshot.popupPlayerConfig.animateArtwork
            prefs[Keys.POPUP_ANIM_INTENSITY] = snapshot.popupPlayerConfig.animationIntensity.coerceIn(0.2f, 1.5f)
            prefs[Keys.POPUP_ANIM_SPEED] = snapshot.popupPlayerConfig.animationSpeed.coerceIn(0.5f, 2.0f)
            prefs[Keys.POPUP_PROGRESS_INTENSITY] = snapshot.popupPlayerConfig.clampedProgressIntensity
            prefs[Keys.POPUP_CONTROL_ORDER] = snapshot.popupPlayerConfig.controlOrder.name
            prefs[Keys.POPUP_CONTROL_ORDER_LIST] = snapshot.popupPlayerConfig.normalizedControlOrder.joinToString(",") { it.name }
            prefs[Keys.LYRICS_FONT_SIZE] = snapshot.lyricsConfig.fontSizeSp.coerceIn(16f, 40f)
            prefs[Keys.LYRICS_FONT_STYLE] = snapshot.lyricsConfig.fontStyle.name
            prefs[Keys.LYRICS_HIGHLIGHT_STYLE] = snapshot.lyricsConfig.highlightStyle.name
            prefs[Keys.LYRICS_LINE_ANIMATION_STYLE] = snapshot.lyricsConfig.lineAnimationStyle.name
            prefs[Keys.LYRICS_INACTIVE_OPACITY] = snapshot.lyricsConfig.inactiveOpacity.coerceIn(0.15f, 0.75f)
            prefs[Keys.LYRICS_BOUNCE] = snapshot.lyricsConfig.bounceAnimation
            prefs[Keys.LYRICS_ANIM_INTENSITY] = snapshot.lyricsConfig.animationIntensity.coerceIn(0.2f, 1.5f)
            prefs[Keys.LYRICS_SCROLL_SPEED] = snapshot.lyricsConfig.scrollSpeed.coerceIn(0.5f, 2.0f)
            prefs[Keys.LYRICS_BG_STYLE] = snapshot.lyricsConfig.backgroundStyle.name
            prefs[Keys.LYRICS_ANIMS_ENABLED] = snapshot.lyricsConfig.animationsEnabled
            prefs[Keys.LYRICS_AUTO_SCROLL] = snapshot.lyricsConfig.autoScrollEnabled
            prefs[Keys.LYRICS_SOURCE] = snapshot.lyricsConfig.selectedSource.name
            prefs[Keys.LYRICS_SYNC_OFFSET_MS] = snapshot.lyricsConfig.syncOffsetMs.coerceIn(-10_000L, 10_000L)
            prefs[Keys.LYRICS_PREFER_WORD_SYNCED] = snapshot.lyricsConfig.preferWordSynced
            prefs[Keys.LYRICS_AUTO_FALLBACK_LINE] = snapshot.lyricsConfig.autoFallbackLineSynced
            prefs[Keys.LYRICS_TRANSLATION_MODE] = snapshot.lyricsConfig.translationMode.name
            prefs[Keys.LYRICS_TRANSLATION_LANG] = snapshot.lyricsConfig.translationLanguageCode
            val glass = snapshot.liquidGlassConfig.normalized()
            prefs[Keys.GLASS_FROST] = glass.frost
            prefs[Keys.GLASS_BACKDROP_OPACITY] = glass.backdropOpacity
            prefs[Keys.GLASS_REFRACTION_EDGE_WIDTH] = glass.refractionEdgeWidth
            prefs[Keys.GLASS_REFRACTION_STRENGTH] = glass.refractionStrength
            prefs[Keys.GLASS_DEPTH_EFFECT] = glass.depthEffect
            prefs[Keys.GLASS_CHROMATIC_ABERRATION] = glass.chromaticAberration
            prefs[Keys.GLASS_GLOW] = glass.glassGlow
            prefs[Keys.SHOW_NEW_VIDEO_LABEL] = snapshot.showNewVideoLabel
            prefs[Keys.NEW_VIDEO_LABEL_DAYS] = snapshot.newVideoLabelDays.coerceIn(
                NewVideoLabelPolicy.MIN_DAYS,
                NewVideoLabelPolicy.MAX_DAYS
            )
            prefs[Keys.SHOW_VIDEO_THUMBNAILS] = snapshot.showVideoThumbnails
            prefs[Keys.THUMBNAIL_GENERATOR_MODE] = snapshot.thumbnailGeneratorMode.name
            prefs[Keys.THUMBNAIL_GENERATION_STRATEGY] = snapshot.thumbnailGenerationStrategy.name
            prefs[Keys.TAP_THUMBNAIL_TO_SELECT] = snapshot.tapThumbnailToSelect
            prefs[Keys.SHOW_NETWORK_THUMBNAILS] = snapshot.showNetworkThumbnails
            prefs[Keys.HAPTICS_ENABLED] = snapshot.hapticsEnabled
            prefs[Keys.SETTINGS_CARDS_CORNER_RADIUS_DP] = snapshot.settingsCardsCornerRadiusDp.coerceIn(
                PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
                PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
            )
            prefs[Keys.SETTINGS_LAYOUT_CORNER_RADIUS_DP] = snapshot.settingsLayoutCornerRadiusDp.coerceIn(
                PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
                PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
            )
            prefs[Keys.SETTINGS_CARD_STYLE_PRESET] = snapshot.settingsCardStylePreset.name
            prefs[Keys.SETTINGS_CARD_HEIGHT_SCALE] = snapshot.settingsCardHeightScale.coerceIn(
                PlayerPreferences.MIN_SETTINGS_CARD_HEIGHT_SCALE,
                PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE
            )
            prefs[Keys.SETTINGS_CARD_WIDTH_SCALE] = snapshot.settingsCardWidthScale.coerceIn(
                PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE,
                PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE
            )
            prefs[Keys.SETTINGS_CARD_COLOR_INTENSITY] = snapshot.settingsCardColorIntensity.coerceIn(
                PlayerPreferences.MIN_SETTINGS_CARD_COLOR_INTENSITY,
                PlayerPreferences.MAX_SETTINGS_CARD_COLOR_INTENSITY
            )
            prefs[Keys.SETTINGS_BACKGROUND_COLOR_INTENSITY] = snapshot.settingsBackgroundColorIntensity.coerceIn(
                PlayerPreferences.MIN_SETTINGS_BACKGROUND_COLOR_INTENSITY,
                PlayerPreferences.MAX_SETTINGS_BACKGROUND_COLOR_INTENSITY
            )
            prefs[Keys.CUSTOM_SEEK_BAR_STYLE] = snapshot.customSeekBarStyle.name
            prefs[Keys.OVERALL_CORNER_RADIUS_DP] = snapshot.overallCornerRadiusDp.coerceIn(
                PlayerPreferences.MIN_OVERALL_CORNER_RADIUS_DP,
                PlayerPreferences.MAX_OVERALL_CORNER_RADIUS_DP
            )
            prefs[Keys.OVERALL_SURFACE_OPACITY] = snapshot.overallSurfaceOpacity.coerceIn(
                PlayerPreferences.MIN_OVERALL_SURFACE_OPACITY,
                PlayerPreferences.MAX_OVERALL_SURFACE_OPACITY
            )
            prefs[Keys.HIDE_FAV_IN_MUSIC_PILL] = snapshot.hideFavoriteInMusicPill
            prefs[Keys.VIDEO_SEEK_BAR_STYLE] = snapshot.videoSeekBarStyle.name
            prefs[Keys.PREFERRED_AUDIO_LANGUAGE] = snapshot.preferredAudioLanguage.ifBlank { "hi" }
            prefs[Keys.VIDEO_TOP_RIGHT_CONTROLS] = if (snapshot.videoTopRightControls.isEmpty()) {
                "__NONE__"
            } else {
                snapshot.videoTopRightControls.distinct().joinToString(",") { it.name }
            }
            prefs[Keys.VIDEO_TOP_LEFT_CONTROL_SCALE] = snapshot.videoTopLeftControlScale.coerceIn(
                PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
                PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
            )
            prefs[Keys.VIDEO_TOP_RIGHT_CONTROL_SCALE] = snapshot.videoTopRightControlScale.coerceIn(
                PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
                PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
            )
            prefs[Keys.VIDEO_BOTTOM_CONTROL_SCALE] = snapshot.videoBottomControlScale.coerceIn(
                PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
                PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
            )
            prefs[Keys.VIDEO_VOLUME_BOOST_PERCENT] = snapshot.videoVolumeBoostPercent.coerceIn(
                PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
                PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
            )
            prefs[Keys.VIDEO_VOLUME_BOOST_WARNING_ACK] = snapshot.videoVolumeBoostWarningAcknowledged
            prefs[Keys.MUSIC_DOUBLE_TAP_CENTER] = snapshot.musicDoubleTapCenterPlayPause
            prefs[Keys.MUSIC_DOUBLE_TAP_SEEK_SEC] = snapshot.musicDoubleTapSeekSec.coerceIn(5, 30)
            if (snapshot.blacklistedFolderIds.isEmpty()) {
                prefs.remove(Keys.BLACKLISTED_FOLDERS)
            } else {
                prefs[Keys.BLACKLISTED_FOLDERS] = snapshot.blacklistedFolderIds.toSortedSet().joinToString("\n")
            }
            prefs[Keys.SCAN_HIDDEN_FOLDERS] = snapshot.scanHiddenFolders
            prefs[Keys.MIN_MEDIA_FILE_SIZE_BYTES] = snapshot.minMediaFileSizeBytes.coerceAtLeast(0L)
            prefs[Keys.PREFERRED_SUBTITLE_LANGUAGE] = snapshot.preferredSubtitleLanguage.ifBlank { "en" }
            prefs[Keys.OVERRIDE_ASS_SSA_SUBTITLES] = snapshot.overrideAssSsaSubtitles
            if (snapshot.subtitleFontsFolderUri.isNullOrBlank()) {
                prefs.remove(Keys.SUBTITLE_FONTS_FOLDER_URI)
            } else {
                prefs[Keys.SUBTITLE_FONTS_FOLDER_URI] = snapshot.subtitleFontsFolderUri
            }
            if (snapshot.selectedSubtitleFontUri.isNullOrBlank()) {
                prefs.remove(Keys.SELECTED_SUBTITLE_FONT_URI)
                prefs.remove(Keys.SELECTED_SUBTITLE_FONT_NAME)
            } else {
                prefs[Keys.SELECTED_SUBTITLE_FONT_URI] = snapshot.selectedSubtitleFontUri
                prefs[Keys.SELECTED_SUBTITLE_FONT_NAME] = snapshot.selectedSubtitleFontName ?: "Custom Font"
            }
            prefs[Keys.ENABLED_SUBTITLE_SOURCES] = if (snapshot.enabledSubtitleSources.isEmpty()) {
                "__NONE__"
            } else {
                snapshot.enabledSubtitleSources.distinct().joinToString(",") { it.name }
            }
            prefs[Keys.DEFAULT_PRIMARY_SUB_ENABLED] = snapshot.defaultPrimarySubtitleEnabled
            prefs[Keys.DEFAULT_SECONDARY_SUB_ENABLED] = snapshot.defaultSecondarySubtitleEnabled
            prefs[Keys.DEFAULT_PRIMARY_SUB_DELAY_MS] = snapshot.defaultPrimarySubtitleDelayMs.coerceIn(-15_000L, 15_000L)
            prefs[Keys.DEFAULT_SECONDARY_SUB_DELAY_MS] = snapshot.defaultSecondarySubtitleDelayMs.coerceIn(-15_000L, 15_000L)
            prefs[Keys.INCLUDE_DIAGNOSTICS_IN_FEEDBACK] = snapshot.includeDiagnosticsInFeedback
            prefs[Keys.DIAGNOSTIC_LOGGING_ENABLED] = snapshot.diagnosticLoggingEnabled
            if (snapshot.diagnosticLogsFolderUri.isNullOrBlank()) {
                prefs.remove(Keys.DIAGNOSTIC_LOGS_FOLDER_URI)
            } else {
                prefs[Keys.DIAGNOSTIC_LOGS_FOLDER_URI] = snapshot.diagnosticLogsFolderUri
            }
            prefs[Keys.VOLUME_BRIGHTNESS_SLIDER_STYLE] = snapshot.volumeBrightnessSliderStyle.name
            val tuning = snapshot.videoControlsAppearanceTuning.normalized()
            prefs[Keys.VIDEO_CTRL_MATERIAL_OPACITY] = tuning.materialOpacity
            prefs[Keys.VIDEO_CTRL_LIQUID_FROST] = tuning.liquidFrost
            prefs[Keys.VIDEO_CTRL_LIQUID_TRANSPARENCY] = tuning.liquidTransparency
            prefs[Keys.VIDEO_CTRL_LIQUID_EFFECT] = tuning.liquidEffect
            prefs[Keys.PLAYER_INTERACTION_EFFECT] = snapshot.playerInteractionEffect.name
            val searchDock = snapshot.settingsSearchDockConfig.normalized()
            prefs[Keys.SETTINGS_SEARCH_DOCK_BOTTOM_OFFSET_DP] = searchDock.bottomOffsetDp
            prefs[Keys.SETTINGS_SEARCH_DOCK_OPACITY] = searchDock.opacity
            prefs[Keys.SETTINGS_SEARCH_DOCK_LENGTH_FRACTION] = searchDock.lengthFraction
            prefs[Keys.SETTINGS_SEARCH_DOCK_SIZE_SCALE] = searchDock.sizeScale
            prefs[Keys.UPDATE_AUTO_CHECK] = snapshot.updatePreferences.autoCheckEnabled
        }
    }
}
