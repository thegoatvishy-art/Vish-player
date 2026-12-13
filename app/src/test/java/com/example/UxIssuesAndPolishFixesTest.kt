package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.PlayerInteractionEffect
import com.example.data.model.SettingsCategory
import com.example.data.model.ThemeMode
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.components.VishHorizontalVolumeHud
import com.example.ui.components.rememberVideoPanelInkColors
import com.example.ui.components.rememberVideoPlayerControlsVisuals
import com.example.ui.components.resolveVideoControlIconTint
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.SwipeableBrandTitleThemeSwitcher
import com.example.ui.library.coverSeekOnly
import com.example.ui.library.cycleThemeMode
import com.example.ui.library.rememberCoverSeek
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalHapticsEnabled
import com.example.ui.theme.VishPlayerTheme
import com.example.util.BackupValidationResult
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UxIssuesAndPolishFixesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun itemA_videoPlayerLiquidSliders_haveStrongExtendedOpticalIntensity_andLiteModeTurnsWhiteWithDarkInk() {
        var lowGlass: DockResolvedVisuals? = null
        var maxGlass: DockResolvedVisuals? = null
        var lightMaterial: DockResolvedVisuals? = null
        var lightInkText: Color? = null
        var lightIconTint: Color? = null

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false) {
                val glassApp = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS)
                val m3App = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
                lowGlass = rememberVideoPlayerControlsVisuals(
                    appearance = glassApp,
                    tuning = VideoControlsAppearanceTuning(
                        liquidFrost = 0.05f,
                        liquidTransparency = 0.90f,
                        liquidEffect = 0.05f
                    )
                )
                maxGlass = rememberVideoPlayerControlsVisuals(
                    appearance = glassApp,
                    tuning = VideoControlsAppearanceTuning(
                        liquidFrost = 1.0f,
                        liquidTransparency = 0.05f,
                        liquidEffect = 1.0f
                    )
                )
                lightMaterial = rememberVideoPlayerControlsVisuals(
                    appearance = m3App,
                    tuning = VideoControlsAppearanceTuning(
                        materialOpacity = 0.85f
                    )
                )
                lightInkText = rememberVideoPanelInkColors(lightMaterial!!).primaryText
                lightIconTint = resolveVideoControlIconTint(
                    isActive = false,
                    isGlass = false,
                    materialOpacity = 0.85f
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue("Extended optical intensity enabled for video player liquid glass", maxGlass!!.allowExtendedOpticalIntensity)
        assertTrue("Frost at 100% produces strong blur (${maxGlass!!.blurRadiusDp})", maxGlass!!.blurRadiusDp >= 35.dp)
        assertTrue("Frost at 100% is dramatically stronger than 5%", maxGlass!!.blurRadiusDp > lowGlass!!.blurRadiusDp * 5f)
        assertTrue("Liquidity effect at 100% boosts refraction strength significantly", maxGlass!!.refractionStrength > 2.2f)
        assertTrue("Transparency slider spans wide alpha range", maxGlass!!.containerColor.alpha - lowGlass!!.containerColor.alpha >= 0.55f)
        assertTrue("Lite mode Material UI controls background turns bright white", lightMaterial!!.containerColor.luminance() > 0.85f)
        assertTrue("Lite mode panel text switches to dark ink", lightInkText!!.luminance() < 0.15f)
        assertTrue("Lite mode control icons switch to dark ink", lightIconTint!!.luminance() < 0.25f)
    }

    @Test
    fun itemB_videoThumbnailDurationBadge_rendersWhiteTextInLightTheme() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = false) {
                VideoThumbnailBox(
                    uri = null,
                    durationMs = 125_000L,
                    modifier = Modifier.size(160.dp, 96.dp)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("02:05").assertIsDisplayed()
    }

    @Test
    fun itemC_settingsCards_expandedHeightWidthScales_andDecoupledBackgroundVsCardColorIntensity() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)

        assertTrue("Max height scale boosted above 1.75x", PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE >= 1.80f)
        assertTrue("Min width scale widened to <= 0.60x", PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE <= 0.60f)

        repo.setSettingsCardHeightScale(1.75f)
        repo.setSettingsCardWidthScale(0.60f)
        repo.setSettingsCardColorIntensity(0.82f)
        repo.setSettingsBackgroundColorIntensity(0.18f)

        val prefs = repo.preferencesFlow.first()
        assertEquals(1.75f, prefs.settingsCardHeightScale, 0.01f)
        assertEquals(0.60f, prefs.settingsCardWidthScale, 0.01f)
        assertEquals(0.82f, prefs.settingsCardColorIntensity, 0.01f)
        assertEquals(0.18f, prefs.settingsBackgroundColorIntensity, 0.01f)

        val backupJson = SettingsBackupManager.exportToJson(prefs)
        val parsed = SettingsBackupManager.parseAndValidate(backupJson) as BackupValidationResult.Valid
        assertEquals(0.82f, parsed.restoredPreferences.settingsCardColorIntensity, 0.01f)
        assertEquals(0.18f, parsed.restoredPreferences.settingsBackgroundColorIntensity, 0.01f)
    }

    @Test
    fun itemD_appearanceCornerRadiusSection_omitsDuplicateSettingsCardsRadiusSlider() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true) {
                SettingsDetailScreen(
                    category = SettingsCategory.APPEARANCE,
                    viewModel = vm,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("appearance_corner_radius_header").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_cards_radius_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_layout_radius_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dock_radius_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun itemE_musicCoverSeek_fullScreenLeftRightDoubleTap_triggersSeekAndCenterPlayPause() {
        var seekDeltaMs = 0L
        var centerToggleCount = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true) {
                val seek = rememberCoverSeek(
                    stepMs = 10_000L,
                    enableCenterPlayPause = true,
                    onCenterDoubleTap = { centerToggleCount += 1 },
                    seekBy = { delta -> seekDeltaMs += delta }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("full_music_surface")
                        .coverSeekOnly(seek, effectStyle = PlayerInteractionEffect.RIPPLE)
                )
            }
        }
        composeRule.waitForIdle()

        // Far left edge outside album artwork -> -10s
        composeRule.onNodeWithTag("full_music_surface").performTouchInput {
            doubleClick(Offset(width * 0.08f, height * 0.25f))
        }
        composeRule.waitForIdle()
        assertEquals(-10_000L, seekDeltaMs)

        // Far right edge outside album artwork -> +10s (net 0)
        composeRule.onNodeWithTag("full_music_surface").performTouchInput {
            doubleClick(Offset(width * 0.92f, height * 0.72f))
        }
        composeRule.waitForIdle()
        assertEquals(0L, seekDeltaMs)

        // Center double tap -> play/pause toggle
        composeRule.onNodeWithTag("full_music_surface").performTouchInput {
            doubleClick(Offset(width * 0.50f, height * 0.50f))
        }
        composeRule.waitForIdle()
        assertEquals(1, centerToggleCount)
    }

    @Test
    fun itemF_volumeSlider_emitsHapticsWhenEnabled_andRespectsHapticsToggleOff() {
        val recorded = mutableListOf<HapticFeedbackType>()
        val fakeHaptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                recorded.add(hapticFeedbackType)
            }
        }
        var hapticsEnabled by mutableStateOf(true)
        var volume by mutableStateOf(0.5f)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true) {
                CompositionLocalProvider(
                    LocalHapticFeedback provides fakeHaptic,
                    LocalHapticsEnabled provides hapticsEnabled
                ) {
                    val visuals = rememberVideoPlayerControlsVisuals(
                        appearance = DockSurfaceAppearance.DefaultPlayerControls,
                        tuning = VideoControlsAppearanceTuning()
                    )
                    VishHorizontalVolumeHud(
                        levelFraction = volume,
                        sliderStyle = VolumeBrightnessSliderStyle.SEGMENTED,
                        visuals = visuals,
                        onInteractiveVolumeChange = { volume = it },
                        modifier = Modifier.testTag("music_volume_horizontal_hud")
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("music_volume_horizontal_hud").performTouchInput {
            swipeRight(startX = width * 0.20f, endX = width * 0.85f)
        }
        composeRule.waitForIdle()
        assertTrue("Volume slider triggers haptic ticks when enabled", recorded.isNotEmpty())

        recorded.clear()
        hapticsEnabled = false
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("music_volume_horizontal_hud").performTouchInput {
            swipeLeft(startX = width * 0.85f, endX = width * 0.20f)
        }
        composeRule.waitForIdle()
        assertTrue("Volume slider emits zero haptics when disabled", recorded.isEmpty())
    }

    @Test
    fun itemH_settingsScreen_rendersBottomAppleDockBar_withCustomizerSearchPillAndSearchButton() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false) {
                CompositionLocalProvider(LocalGlobalAppearanceMode provides GlobalAppearanceMode.MATERIAL_3) {
                    SettingsScreen(
                        viewModel = vm,
                        onBack = {},
                        onOpenCategory = {},
                        onOpenUpdates = {},
                        onOpenCreatorProfile = {},
                        onOpenBuyMeACoffee = {}
                    )
                }
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_bottom_dock_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_cards_customizer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_bottom_search_button").assertIsDisplayed()

        // Clicking bottom-left Tune button opens Cards Settings sheet with both independent color sliders
        composeRule.onNodeWithTag("settings_cards_customizer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_background_color_intensity_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_color_intensity_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun itemI_topBarBrandTitle_swipeLeftAndRight_cyclesThemeMode() {
        assertEquals(ThemeMode.LIGHT, cycleThemeMode(ThemeMode.SYSTEM, swipeLeft = true))
        assertEquals(ThemeMode.DARK, cycleThemeMode(ThemeMode.LIGHT, swipeLeft = true))
        assertEquals(ThemeMode.AMOLED_BLACK, cycleThemeMode(ThemeMode.DARK, swipeLeft = true))
        assertEquals(ThemeMode.SYSTEM, cycleThemeMode(ThemeMode.AMOLED_BLACK, swipeLeft = true))
        assertEquals(ThemeMode.AMOLED_BLACK, cycleThemeMode(ThemeMode.SYSTEM, swipeLeft = false))

        var activeTheme by mutableStateOf(ThemeMode.DARK)
        composeRule.setContent {
            VishPlayerTheme(darkTheme = activeTheme != ThemeMode.LIGHT) {
                SwipeableBrandTitleThemeSwitcher(
                    currentThemeMode = activeTheme,
                    reducedMotion = false,
                    onSelectThemeMode = { activeTheme = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("brand_title_theme_switcher").performTouchInput {
            swipeLeft(startX = width * 0.88f, endX = width * 0.12f)
        }
        composeRule.waitForIdle()
        assertEquals(ThemeMode.AMOLED_BLACK, activeTheme)

        composeRule.onNodeWithTag("brand_title_theme_switcher").performTouchInput {
            swipeRight(startX = width * 0.12f, endX = width * 0.88f)
        }
        composeRule.waitForIdle()
        assertEquals(ThemeMode.DARK, activeTheme)
        assertFalse(activeTheme == ThemeMode.LIGHT)
    }
}
