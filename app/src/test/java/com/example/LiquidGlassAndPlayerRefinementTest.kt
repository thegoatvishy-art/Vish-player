package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.VideoSeekBarStyle
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.VishCustomSeekBar
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.rememberDockClosePopupStyle
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.icons.VishIcons
import com.example.ui.player.VideoPlayerActionControlButton
import com.example.ui.player.VideoPlayerDecoderCircleButton
import com.example.ui.player.VideoPlayerPlayPauseButton
import com.example.ui.player.VideoPlayerTransportCircleButton
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.VishPlayerTheme
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiquidGlassAndPlayerRefinementTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun monetThreeColorPalettes_customColorAndIntensity_persistAndBackupRoundTrip() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)

        // Verify 3-color Monet row contains exact Cyber, Midnight, Lime, Cocoa presets with 3 distinct segments
        assertEquals(
            listOf(
                AccentPalettePreset.CYBER,
                AccentPalettePreset.MIDNIGHT,
                AccentPalettePreset.LIME,
                AccentPalettePreset.COCOA
            ),
            AccentPalettePreset.MONET_PALETTE_ROW
        )
        AccentPalettePreset.MONET_PALETTE_ROW.forEach { preset ->
            assertNotEquals(preset.topHex, preset.bottomLeftHex)
            assertNotEquals(preset.topHex, preset.bottomRightHex)
            assertNotEquals(preset.bottomLeftHex, preset.bottomRightHex)
        }

        // Persist custom palette + custom hex + intensity
        repo.setAccentPreset(AccentPalettePreset.CUSTOM)
        repo.setCustomAccentColorHex(0xFF00E5FFL)
        repo.setAccentColorIntensity(0.45f)

        val persisted = repo.preferencesFlow.first()
        assertEquals(AccentPalettePreset.CUSTOM, persisted.accentPreset)
        assertEquals(0xFF00E5FFL, persisted.customAccentColorHex)
        assertEquals(0.45f, persisted.accentColorIntensity, 0.001f)

        // Round-trip through JSON backup & restore
        val json = SettingsBackupManager.exportToJson(persisted)
        val parsed = SettingsBackupManager.parseAndValidate(json)
        assertTrue(parsed is com.example.util.BackupValidationResult.Valid)
        val restored = (parsed as com.example.util.BackupValidationResult.Valid).restoredPreferences
        assertEquals(AccentPalettePreset.CUSTOM, restored.accentPreset)
        assertEquals(0xFF00E5FFL, restored.customAccentColorHex)
        assertEquals(0.45f, restored.accentColorIntensity, 0.001f)
    }

    @Test
    fun monetPaletteAndIntensity_updateThemeColorsAcrossLightDarkAndAmoled() {
        var cyberPrimary: Color? = null
        var limePrimary: Color? = null
        var customHighPrimary: Color? = null
        var customLowPrimary: Color? = null
        var amoledBg: Color? = null

        composeRule.setContent {
            Column {
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    accentPreset = AccentPalettePreset.CYBER,
                    accentColorIntensity = 0.85f
                ) {
                    cyberPrimary = MaterialTheme.colorScheme.primary
                }
                VishPlayerTheme(
                    darkTheme = false,
                    dynamicColor = false,
                    accentPreset = AccentPalettePreset.LIME,
                    accentColorIntensity = 0.85f
                ) {
                    limePrimary = MaterialTheme.colorScheme.primary
                }
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    amoledBlack = true,
                    accentPreset = AccentPalettePreset.CUSTOM,
                    customAccentColorHex = 0xFFFF5252L,
                    accentColorIntensity = 1.0f
                ) {
                    customHighPrimary = MaterialTheme.colorScheme.primary
                    amoledBg = MaterialTheme.colorScheme.background
                }
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    amoledBlack = true,
                    accentPreset = AccentPalettePreset.CUSTOM,
                    customAccentColorHex = 0xFFFF5252L,
                    accentColorIntensity = 0.25f
                ) {
                    customLowPrimary = MaterialTheme.colorScheme.primary
                }
            }
        }
        composeRule.waitForIdle()

        assertNotEquals(cyberPrimary, limePrimary)
        assertNotEquals(customHighPrimary, customLowPrimary)
        assertEquals(AmoledBlack, amoledBg)
    }

    @Test
    fun dockPlayerAndClosePopupVisuals_areBorderlessInBothMaterialAndLiquidModes() {
        var m3Visuals: DockResolvedVisuals? = null
        var glassVisuals: DockResolvedVisuals? = null
        var closeIdleM3Border: Any? = "sentinel"
        var closeHighlightGlassBorder: Any? = "sentinel"

        composeRule.setContent {
            Column {
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
                ) {
                    val m3App = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
                    m3Visuals = rememberDockResolvedVisuals(
                        appearance = m3App,
                        m3BaseColor = Color(0xFF26282C),
                        isOnDarkMediaBackdrop = true
                    )
                    closeIdleM3Border = rememberDockClosePopupStyle(m3App, isHighlighted = false).borderStroke
                }
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    globalAppearanceMode = GlobalAppearanceMode.GLASS
                ) {
                    val glassApp = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS)
                    glassVisuals = rememberDockResolvedVisuals(
                        appearance = glassApp,
                        m3BaseColor = Color(0xFF26282C),
                        isOnDarkMediaBackdrop = true
                    )
                    closeHighlightGlassBorder = rememberDockClosePopupStyle(glassApp, isHighlighted = true).borderStroke
                }
            }
        }
        composeRule.waitForIdle()

        assertNull("Material controls must have no border stroke", requireNotNull(m3Visuals).borderStroke)
        assertNull("Liquid Glass controls must have no border stroke", requireNotNull(glassVisuals).borderStroke)
        assertNull("Dock close popup must have no border in M3", closeIdleM3Border)
        assertNull("Dock close popup must have no border in Liquid Glass", closeHighlightGlassBorder)
    }

    @Test
    fun videoPlayerControlsSeekbarsAndDock_renderCleanlyAcrossMaterialAndLiquidModes() {
        val m3App = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
        val glassApp = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                accentPreset = AccentPalettePreset.CYBER,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                Column {
                    VideoPlayerDecoderCircleButton(
                        decoderMode = VideoDecoderMode.HW_PLUS,
                        barEffectiveAppearance = glassApp,
                        buttonConfig = VideoPlayerButtonConfig(),
                        onClick = {},
                        testTag = "test_decoder_glass"
                    )
                    VideoPlayerPlayPauseButton(
                        isPlaying = true,
                        barEffectiveAppearance = m3App,
                        buttonConfig = VideoPlayerButtonConfig(),
                        playContentDescription = "Play",
                        pauseContentDescription = "Pause",
                        onClick = {},
                        testTag = "test_play_m3"
                    )
                    VideoPlayerTransportCircleButton(
                        id = VideoPlayerControlButtonId.NEXT,
                        icon = VishIcons.SkipNext,
                        contentDescription = "Next",
                        enabled = true,
                        barEffectiveAppearance = glassApp,
                        buttonConfig = VideoPlayerButtonConfig(),
                        onClick = {},
                        testTag = "test_next_glass"
                    )
                    VideoPlayerActionControlButton(
                        id = VideoPlayerControlButtonId.SPEED,
                        icon = VishIcons.Speed,
                        contentDescription = "Speed",
                        active = true,
                        barEffectiveAppearance = glassApp,
                        buttonConfig = VideoPlayerButtonConfig(),
                        onClick = {},
                        testTag = "test_speed_glass"
                    )
                    VishCustomSeekBar(
                        value = 0.55f,
                        onValueChange = {},
                        style = CustomSeekBarStyle.WAVY_SEEKBAR,
                        isLiquidGlass = true
                    )
                    VishLiquidGlassSlider(
                        value = 0.42f,
                        onValueChange = {},
                        seekBarStyle = VideoSeekBarStyle.LIQUID_IOS,
                        customSeekBarStyle = CustomSeekBarStyle.ROUNDED_THUMB_TRACK,
                        forceGlass = true
                    )
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.VIDEO_PLAYER,
                        onSelectDestination = {},
                        appearance = glassApp,
                        miniPlayerAppearance = m3App,
                        hasResumableMedia = true,
                        isResumeActivePlaying = false
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("test_decoder_glass").assertIsDisplayed()
        composeRule.onNodeWithTag("test_play_m3").assertIsDisplayed()
        composeRule.onNodeWithTag("test_next_glass").assertIsDisplayed()
        composeRule.onNodeWithTag("test_speed_glass").assertIsDisplayed()
        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_play_resume_button").assertIsDisplayed()
    }

    @Test
    fun glassSettingsPerComponent_stayStrictlyIndependent() {
        val prefs = PlayerPreferences(
            globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3,
            mainDockAppearance = DockSurfaceAppearance.DefaultMainDock.copy(
                style = DockVisualStyle.GLASS,
                followsGlobalAppearance = false,
                opacity = 0.70f
            ),
            miniPlayerPillAppearance = DockSurfaceAppearance.DefaultMiniPlayerPill.copy(
                style = DockVisualStyle.MATERIAL_3,
                followsGlobalAppearance = false,
                opacity = 0.90f
            ),
            musicControlPillAppearance = DockSurfaceAppearance.DefaultMusicControlPill.copy(
                style = DockVisualStyle.GLASS,
                followsGlobalAppearance = false,
                opacity = 0.55f
            ),
            playerControlsAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(
                style = DockVisualStyle.MATERIAL_3,
                followsGlobalAppearance = false,
                opacity = 0.80f
            )
        )

        assertEquals(DockVisualStyle.GLASS, prefs.effectiveMainDockAppearance.style)
        assertEquals(DockVisualStyle.MATERIAL_3, prefs.effectiveMiniPlayerPillAppearance.style)
        assertEquals(DockVisualStyle.GLASS, prefs.effectiveMusicControlPillAppearance.style)
        assertEquals(DockVisualStyle.MATERIAL_3, prefs.effectivePlayerControlsAppearance.style)
        assertTrue(prefs.effectiveMainDockAppearance.opacity != prefs.effectiveMusicControlPillAppearance.opacity)
    }
}
