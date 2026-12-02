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
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.ThemeMode
import com.example.data.model.VideoDecoderMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val reducedMotion: Boolean = false
)

class PreferencesRepository(private val context: Context) {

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

        // Secondary subtitle style
        val SUB2_TEXT_COLOR = longPreferencesKey("sub2_text_color")
        val SUB2_FONT_SIZE = floatPreferencesKey("sub2_font_size")
        val SUB2_BG_COLOR = longPreferencesKey("sub2_bg_color")
        val SUB2_BG_OPACITY = floatPreferencesKey("sub2_bg_opacity")
        val SUB2_EDGE_STYLE = stringPreferencesKey("sub2_edge_style")
        val SUB2_POS_Y = floatPreferencesKey("sub2_pos_y")

        // Appearance & Motion
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
    }

    val preferencesFlow: Flow<PlayerPreferences> = context.vishDataStore.data.map { prefs ->
        val def1 = SubtitleStyleConfig.DefaultPrimary
        val def2 = SubtitleStyleConfig.DefaultSecondary

        PlayerPreferences(
            sortOption = prefs[Keys.SORT_OPTION]?.let { name ->
                SortOption.entries.find { it.name == name }
            } ?: SortOption.DATE,
            sortOrder = prefs[Keys.SORT_ORDER]?.let { name ->
                SortOrder.entries.find { it.name == name }
            } ?: SortOrder.DESCENDING,
            longPressSpeed = (prefs[Keys.LONG_PRESS_SPEED] ?: 2.0f).coerceIn(1.25f, 4.0f),
            doubleTapSeekSec = (prefs[Keys.DOUBLE_TAP_SEEK_SEC] ?: 10).coerceIn(5, 60),
            doubleTapCenterAction = prefs[Keys.DOUBLE_TAP_CENTER_ACTION]?.let { name ->
                DoubleTapCenterAction.entries.find { it.name == name }
            } ?: DoubleTapCenterAction.PLAY_PAUSE,
            rememberPosition = prefs[Keys.REMEMBER_POSITION] ?: true,
            defaultVideoDecoder = prefs[Keys.DEFAULT_VIDEO_DECODER]?.let { name ->
                VideoDecoderMode.entries.find { it.name == name }
            } ?: VideoDecoderMode.HW,
            defaultAudioDecoder = prefs[Keys.DEFAULT_AUDIO_DECODER]?.let { name ->
                AudioDecoderMode.entries.find { it.name == name }
            } ?: AudioDecoderMode.SW,
            primarySubtitleStyle = SubtitleStyleConfig(
                textColorArgb = prefs[Keys.SUB1_TEXT_COLOR] ?: def1.textColorArgb,
                fontSizeSp = (prefs[Keys.SUB1_FONT_SIZE] ?: def1.fontSizeSp).coerceIn(12f, 36f),
                backgroundColorArgb = prefs[Keys.SUB1_BG_COLOR] ?: def1.backgroundColorArgb,
                backgroundOpacity = (prefs[Keys.SUB1_BG_OPACITY] ?: def1.backgroundOpacity).coerceIn(0f, 1f),
                edgeStyle = prefs[Keys.SUB1_EDGE_STYLE]?.let { n ->
                    SubtitleEdgeStyle.entries.find { it.name == n }
                } ?: def1.edgeStyle,
                verticalPositionFraction = (prefs[Keys.SUB1_POS_Y] ?: def1.verticalPositionFraction).coerceIn(0.06f, 0.94f)
            ),
            secondarySubtitleStyle = SubtitleStyleConfig(
                textColorArgb = prefs[Keys.SUB2_TEXT_COLOR] ?: def2.textColorArgb,
                fontSizeSp = (prefs[Keys.SUB2_FONT_SIZE] ?: def2.fontSizeSp).coerceIn(12f, 36f),
                backgroundColorArgb = prefs[Keys.SUB2_BG_COLOR] ?: def2.backgroundColorArgb,
                backgroundOpacity = (prefs[Keys.SUB2_BG_OPACITY] ?: def2.backgroundOpacity).coerceIn(0f, 1f),
                edgeStyle = prefs[Keys.SUB2_EDGE_STYLE]?.let { n ->
                    SubtitleEdgeStyle.entries.find { it.name == n }
                } ?: def2.edgeStyle,
                verticalPositionFraction = (prefs[Keys.SUB2_POS_Y] ?: def2.verticalPositionFraction).coerceIn(0.06f, 0.94f)
            ),
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                ThemeMode.entries.find { it.name == name }
            } ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false
        )
    }

    suspend fun setSort(option: SortOption, order: SortOrder) {
        context.vishDataStore.edit {
            it[Keys.SORT_OPTION] = option.name
            it[Keys.SORT_ORDER] = order.name
        }
    }

    suspend fun setLongPressSpeed(speed: Float) {
        context.vishDataStore.edit {
            it[Keys.LONG_PRESS_SPEED] = speed.coerceIn(1.25f, 4.0f)
        }
    }

    suspend fun setDoubleTapSeekSec(seconds: Int) {
        context.vishDataStore.edit {
            it[Keys.DOUBLE_TAP_SEEK_SEC] = seconds.coerceIn(5, 60)
        }
    }

    suspend fun setDoubleTapCenterAction(action: DoubleTapCenterAction) {
        context.vishDataStore.edit {
            it[Keys.DOUBLE_TAP_CENTER_ACTION] = action.name
        }
    }

    suspend fun setRememberPosition(enabled: Boolean) {
        context.vishDataStore.edit {
            it[Keys.REMEMBER_POSITION] = enabled
        }
    }

    suspend fun setDefaultVideoDecoder(mode: VideoDecoderMode) {
        context.vishDataStore.edit {
            it[Keys.DEFAULT_VIDEO_DECODER] = mode.name
        }
    }

    suspend fun setDefaultAudioDecoder(mode: AudioDecoderMode) {
        context.vishDataStore.edit {
            it[Keys.DEFAULT_AUDIO_DECODER] = mode.name
        }
    }

    suspend fun setSubtitleStyle(slot: SubtitleSlot, style: SubtitleStyleConfig) {
        context.vishDataStore.edit {
            if (slot == SubtitleSlot.PRIMARY) {
                it[Keys.SUB1_TEXT_COLOR] = style.textColorArgb
                it[Keys.SUB1_FONT_SIZE] = style.fontSizeSp.coerceIn(12f, 36f)
                it[Keys.SUB1_BG_COLOR] = style.backgroundColorArgb
                it[Keys.SUB1_BG_OPACITY] = style.backgroundOpacity.coerceIn(0f, 1f)
                it[Keys.SUB1_EDGE_STYLE] = style.edgeStyle.name
                it[Keys.SUB1_POS_Y] = style.verticalPositionFraction.coerceIn(0.06f, 0.94f)
            } else {
                it[Keys.SUB2_TEXT_COLOR] = style.textColorArgb
                it[Keys.SUB2_FONT_SIZE] = style.fontSizeSp.coerceIn(12f, 36f)
                it[Keys.SUB2_BG_COLOR] = style.backgroundColorArgb
                it[Keys.SUB2_BG_OPACITY] = style.backgroundOpacity.coerceIn(0f, 1f)
                it[Keys.SUB2_EDGE_STYLE] = style.edgeStyle.name
                it[Keys.SUB2_POS_Y] = style.verticalPositionFraction.coerceIn(0.06f, 0.94f)
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vishDataStore.edit {
            it[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.vishDataStore.edit {
            it[Keys.DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.vishDataStore.edit {
            it[Keys.REDUCED_MOTION] = enabled
        }
    }
}
