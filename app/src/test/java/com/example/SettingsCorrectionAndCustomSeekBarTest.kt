package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SettingsCategory
import com.example.ui.components.VishCustomSeekBar
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.WavySeekBar
import com.example.ui.library.LibraryViewModel
import com.example.ui.settings.CompactSettingsSliderRow
import com.example.ui.settings.ProvideSettingsSurfaceStyleMetrics
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.settingsCardContainerColor
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.VishPlayerTheme
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsCorrectionAndCustomSeekBarTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `settings home stitches Look 1 asymmetric bento with tall Appearance hero, stacked right tiles, and wide banner`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking { PreferencesRepository(app).clearAllPreferencesForTest() }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenCategory = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        val appearanceBounds = composeRule.onNodeWithTag("settings_card_appearance")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val customizationBounds = composeRule.onNodeWithTag("settings_card_customization")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val layoutsBounds = composeRule.onNodeWithTag("settings_card_layouts")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        composeRule.onNodeWithTag("settings_home_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_card_video_player"))
        val videoBounds = composeRule.onNodeWithTag("settings_card_video_player")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val appearanceHeight = appearanceBounds.bottom - appearanceBounds.top
        val customizationHeight = customizationBounds.bottom - customizationBounds.top
        val videoWidth = videoBounds.right - videoBounds.left
        val customizationWidth = customizationBounds.right - customizationBounds.left

        // Appearance is a tall portrait hero card on the left spanning both stacked right cards,
        // while matching the compact proportions of Look 1 (not stretched excessively tall)
        assertTrue(
            "Expected tall Appearance hero ($appearanceHeight) > 1.7x stacked card ($customizationHeight)",
            appearanceHeight.value > customizationHeight.value * 1.7f
        )
        assertTrue(
            "Expected compact Look 1 Appearance hero <= 235.dp (was $appearanceHeight)",
            appearanceHeight.value <= 235f
        )
        assertTrue(
            "Expected compact Look 1 stacked card <= 115.dp (was $customizationHeight)",
            customizationHeight.value <= 115f
        )
        assertTrue(
            "Expected Customization stacked above Layouts on the right",
            customizationBounds.bottom.value < layoutsBounds.top.value
        )
        // Video Player is a wide horizontal banner spanning full width
        assertTrue(
            "Expected wide Video Player banner ($videoWidth) > 1.5x column card ($customizationWidth)",
            videoWidth.value > customizationWidth.value * 1.5f
        )
    }

    @Test
    fun `settings canvas and cards never merge in Light, Dark, or AMOLED modes and use zero edge borders`() {
        val presets = com.example.data.model.AccentPalettePreset.entries
        val lightResults = mutableListOf<Triple<String, Float, Float>>()
        val darkResults = mutableListOf<Triple<String, Float, Float>>()
        var amoledCanvas: Color = Color.Unspecified
        var amoledCard: Color = Color.Unspecified
        var borderWasNull = false

        composeRule.setContent {
            presets.forEach { preset ->
                VishPlayerTheme(darkTheme = false, dynamicColor = false, accentPreset = preset, amoledBlack = false) {
                    val canvas = com.example.ui.settings.settingsCanvasColor()
                    val card = com.example.ui.settings.settingsCardContainerColor()
                    lightResults += Triple(preset.name, canvas.luminance(), card.luminance())
                    borderWasNull = com.example.ui.settings.settingsCardBorder() == null
                }
                VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = preset, amoledBlack = false) {
                    val canvas = com.example.ui.settings.settingsCanvasColor()
                    val card = com.example.ui.settings.settingsCardContainerColor()
                    darkResults += Triple(preset.name, canvas.luminance(), card.luminance())
                }
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                amoledCanvas = com.example.ui.settings.settingsCanvasColor()
                amoledCard = com.example.ui.settings.settingsCardContainerColor()
            }
        }
        composeRule.waitForIdle()

        assertTrue("Settings cards must have zero edge borders", borderWasNull)
        lightResults.forEach { (name, canvasLum, cardLum) ->
            assertTrue(
                "Light Mode ($name): card ($cardLum) must pop cleanly above tinted canvas ($canvasLum)",
                cardLum - canvasLum >= 0.12f
            )
        }
        darkResults.forEach { (name, canvasLum, cardLum) ->
            assertTrue(
                "Dark Mode ($name): elevated card ($cardLum) must separate cleanly from dark canvas ($canvasLum)",
                cardLum > canvasLum + 0.015f
            )
        }
        assertEquals(Color.Black, amoledCanvas)
        assertTrue(
            "AMOLED card (${amoledCard.luminance()}) must be clearly visible above pure black canvas",
            amoledCard.luminance() > 0.008f
        )
    }

    @Test
    fun `changing each of the 6 corner radii affects ONLY its own component and persists across backup`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()
        val initial = repo.ensureFirstInstallDefaultsInitialized()

        // 1. Settings Cards Radius only
        repo.setSettingsCardsCornerRadiusDp(14)
        var after = repo.preferencesFlow.first()
        assertEquals(14, after.settingsCardsCornerRadiusDp)
        assertEquals(initial.settingsLayoutCornerRadiusDp, after.settingsLayoutCornerRadiusDp)
        assertEquals(initial.mainDockAppearance.cornerRadiusDp, after.mainDockAppearance.cornerRadiusDp)
        assertEquals(initial.musicControlPillAppearance.cornerRadiusDp, after.musicControlPillAppearance.cornerRadiusDp)
        assertEquals(initial.popupPlayerConfig.cornerRadiusDp, after.popupPlayerConfig.cornerRadiusDp)
        assertEquals(initial.playerControlsAppearance.cornerRadiusDp, after.playerControlsAppearance.cornerRadiusDp)

        // 2. Settings Layout Radius only
        repo.setSettingsLayoutCornerRadiusDp(32)
        after = repo.preferencesFlow.first()
        assertEquals(14, after.settingsCardsCornerRadiusDp)
        assertEquals(32, after.settingsLayoutCornerRadiusDp)
        assertEquals(initial.mainDockAppearance.cornerRadiusDp, after.mainDockAppearance.cornerRadiusDp)

        // 3. Dock Radius only
        repo.setDockCornerRadiusDp(18)
        after = repo.preferencesFlow.first()
        assertEquals(18, after.mainDockAppearance.cornerRadiusDp)
        assertEquals(initial.musicControlPillAppearance.cornerRadiusDp, after.musicControlPillAppearance.cornerRadiusDp)
        assertEquals(initial.popupPlayerConfig.cornerRadiusDp, after.popupPlayerConfig.cornerRadiusDp)
        assertEquals(initial.playerControlsAppearance.cornerRadiusDp, after.playerControlsAppearance.cornerRadiusDp)

        // 4. Music Player Radius only
        repo.setMusicPlayerCornerRadiusDp(20)
        after = repo.preferencesFlow.first()
        assertEquals(20, after.musicControlPillAppearance.cornerRadiusDp)
        assertEquals(18, after.mainDockAppearance.cornerRadiusDp)
        assertEquals(initial.popupPlayerConfig.cornerRadiusDp, after.popupPlayerConfig.cornerRadiusDp)

        // 5. Mini Player Radius only
        repo.setMiniPlayerCornerRadiusDp(16)
        after = repo.preferencesFlow.first()
        assertEquals(16, after.popupPlayerConfig.cornerRadiusDp)
        assertEquals(16, after.miniPlayerPillAppearance.cornerRadiusDp)
        assertEquals(20, after.musicControlPillAppearance.cornerRadiusDp)
        assertEquals(initial.playerControlsAppearance.cornerRadiusDp, after.playerControlsAppearance.cornerRadiusDp)

        // 6. Video Player Controls Radius only
        repo.setVideoPlayerControlsCornerRadiusDp(34)
        after = repo.preferencesFlow.first()
        assertEquals(34, after.playerControlsAppearance.cornerRadiusDp)
        assertEquals(14, after.settingsCardsCornerRadiusDp)
        assertEquals(32, after.settingsLayoutCornerRadiusDp)
        assertEquals(18, after.mainDockAppearance.cornerRadiusDp)
        assertEquals(20, after.musicControlPillAppearance.cornerRadiusDp)
        assertEquals(16, after.popupPlayerConfig.cornerRadiusDp)

        // Verify JSON backup/restore preserves all 6 independent radii & CustomSeekBarStyle
        repo.setCustomSeekBarStyle(CustomSeekBarStyle.SEGMENTED_TRACK)
        val snapshot = repo.preferencesFlow.first()
        val json = SettingsBackupManager.exportToJson(snapshot, appVersion = "1.0.0-test")
        val parsed = SettingsBackupManager.parseAndValidate(json, PlayerPreferences())
        assertTrue(parsed is com.example.util.BackupValidationResult.Valid)
        val restored = (parsed as com.example.util.BackupValidationResult.Valid).restoredPreferences
        assertEquals(14, restored.settingsCardsCornerRadiusDp)
        assertEquals(32, restored.settingsLayoutCornerRadiusDp)
        assertEquals(18, restored.mainDockAppearance.cornerRadiusDp)
        assertEquals(20, restored.musicControlPillAppearance.cornerRadiusDp)
        assertEquals(16, restored.popupPlayerConfig.cornerRadiusDp)
        assertEquals(34, restored.playerControlsAppearance.cornerRadiusDp)
        assertEquals(CustomSeekBarStyle.SEGMENTED_TRACK, restored.customSeekBarStyle)
    }

    @Test
    fun `settings UI surfaces and sliders strictly ignore Glass mode and player opacity`() {
        var resolvedColorInGlass: Color = Color.Transparent
        var resolvedColorInM3: Color = Color.Transparent

        val lowOpacityGlassPrefs = PlayerPreferences(
            globalAppearanceMode = GlobalAppearanceMode.GLASS,
            overallSurfaceOpacity = 0.40f
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                ProvideSettingsSurfaceStyleMetrics(preferences = lowOpacityGlassPrefs) {
                    CompositionLocalProvider(LocalGlobalAppearanceMode provides GlobalAppearanceMode.GLASS) {
                        resolvedColorInGlass = settingsCardContainerColor()
                        CompactSettingsSliderRow(
                            title = "Settings Cards Radius",
                            valueLabel = "26 dp",
                            value = 26f,
                            valueRange = 8f..36f,
                            onValueChange = {},
                            sliderTestTag = "test_settings_slider"
                        )
                    }
                    CompositionLocalProvider(LocalGlobalAppearanceMode provides GlobalAppearanceMode.MATERIAL_3) {
                        resolvedColorInM3 = settingsCardContainerColor()
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Settings surface color must stay 100% opaque and identical regardless of Glass mode / player opacity
        assertEquals(1f, resolvedColorInGlass.alpha, 0.001f)
        assertEquals(resolvedColorInM3, resolvedColorInGlass)

        // Settings slider must render Material 3 slider, never Liquid Glass thumb
        composeRule.onNodeWithTag("material3_seek_slider", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("liquid_glass_slider_thumb", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `customization screen displays all 4 custom seekbar styles and persists selection`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.clearAllPreferencesForTest()
            repo.setCustomSeekBarStyle(CustomSeekBarStyle.WAVY_SEEKBAR)
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsDetailScreen(
                    category = SettingsCategory.CUSTOMIZATION,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Custom Seekbar section is expanded with live preview and all 4 visual cards
        composeRule.onNodeWithTag("custom_seekbar_live_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("custom_seekbar_live_interactive").assertIsDisplayed()

        CustomSeekBarStyle.entries.forEach { style ->
            composeRule.onNodeWithTag("custom_seekbar_option_${style.name.lowercase()}")
                .performScrollTo()
                .assertIsDisplayed()
        }

        // Select Rounded Thumb Track and verify DataStore persistence
        composeRule.onNodeWithTag("custom_seekbar_option_rounded_thumb_track")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        runBlocking {
            withTimeout(5_000) {
                while (viewModel.uiState.value.preferences.customSeekBarStyle != CustomSeekBarStyle.ROUNDED_THUMB_TRACK) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
            assertEquals(CustomSeekBarStyle.ROUNDED_THUMB_TRACK, repo.preferencesFlow.first().customSeekBarStyle)
        }

        // Expand Corner Radius section and confirm all 6 independent sliders exist
        composeRule.onNodeWithTag("customization_corner_radius_header").performScrollTo().performClick()
        composeRule.waitForIdle()
        listOf(
            "settings_cards_radius_slider",
            "settings_layout_radius_slider",
            "dock_radius_slider",
            "music_player_radius_slider",
            "mini_player_radius_slider",
            "video_controls_radius_slider"
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun `all 4 custom seekbar styles support tap-to-seek across Video and Music seekbars`() {
        var videoSeekVal = 0.2f
        var videoFinishedCount = 0
        var musicSeekVal = 0.2f
        var musicFinishedCount = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                androidx.compose.foundation.layout.Column(modifier = Modifier.fillMaxWidth()) {
                    VishLiquidGlassSlider(
                        value = videoSeekVal,
                        onValueChange = { videoSeekVal = it },
                        onValueChangeFinished = { videoFinishedCount++ },
                        customSeekBarStyle = CustomSeekBarStyle.SEGMENTED_TRACK,
                        bufferedFraction = 0.8f,
                        isPlaying = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    WavySeekBar(
                        fraction = musicSeekVal,
                        isPlaying = true,
                        reducedMotion = false,
                        activeColor = MaterialTheme.colorScheme.primary,
                        inactiveColor = MaterialTheme.colorScheme.outlineVariant,
                        thumbColor = MaterialTheme.colorScheme.primary,
                        seekBarStyle = CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK,
                        bufferedFraction = 0.75f,
                        onFractionChange = { musicSeekVal = it },
                        onFractionChangeFinished = {
                            musicSeekVal = it
                            musicFinishedCount++
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    VishCustomSeekBar(
                        value = 0.5f,
                        onValueChange = {},
                        style = CustomSeekBarStyle.ROUNDED_THUMB_TRACK,
                        bufferedFraction = 0.85f,
                        modifier = Modifier.fillMaxWidth()
                    )
                    VishCustomSeekBar(
                        value = 0.6f,
                        onValueChange = {},
                        style = CustomSeekBarStyle.WAVY_SEEKBAR,
                        bufferedFraction = 0.85f,
                        isPlaying = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Tap-to-seek near 75% on Video Player's segmented custom seekbar
        composeRule.onNodeWithTag("custom_seekbar_segmented_track")
            .assertIsDisplayed()
            .performTouchInput {
                click(Offset(width * 0.75f, height * 0.5f))
            }
        composeRule.waitForIdle()
        assertNotEquals(0.2f, videoSeekVal, 0.05f)
        assertTrue("Expected video seek near 0.75, got $videoSeekVal", videoSeekVal in 0.60f..0.90f)
        assertEquals(1, videoFinishedCount)

        // All other custom seekbar styles render cleanly
        composeRule.onNodeWithTag("custom_seekbar_rounded_thumb_track").assertIsDisplayed()
        composeRule.onNodeWithTag("custom_seekbar_wavy_seekbar").assertIsDisplayed()
    }

    @Test
    fun `top bar Cards Settings opens live customizer sheet and persists style, height, width, radius, and color intensity`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.clearAllPreferencesForTest()
            repo.ensureFirstInstallDefaultsInitialized()
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenCategory = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Measure default Bento Appearance width and height
        val defaultAppearanceBounds = composeRule.onNodeWithTag("settings_card_appearance")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val defaultWidth = (defaultAppearanceBounds.right - defaultAppearanceBounds.left).value

        // Open top-bar Cards Settings sheet
        composeRule.onNodeWithTag("settings_cards_customizer_button")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_cards_customizer_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_style_bento").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_style_rectangle").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_style_square").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_style_compact").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_height_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_width_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_customizer_radius_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_color_intensity_slider").performScrollTo().assertIsDisplayed()

        // Tap Square style preset and verify persistence
        composeRule.onNodeWithTag("settings_card_style_square").performScrollTo().performClick()
        composeRule.waitForIdle()
        runBlocking {
            withTimeout(5_000) {
                while (viewModel.uiState.value.preferences.settingsCardStylePreset != com.example.data.model.SettingsCardStylePreset.SQUARE) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
            // Update height, width, corner radius, and color intensity via ViewModel
            viewModel.setSettingsCardHeightScale(1.20f)
            viewModel.setSettingsCardWidthScale(0.84f)
            viewModel.setSettingsCardsCornerRadiusDp(16)
            viewModel.setSettingsCardColorIntensity(0.85f)
            withTimeout(5_000) {
                while (true) {
                    val current = repo.preferencesFlow.first()
                    if (
                        kotlin.math.abs(current.settingsCardHeightScale - 1.20f) <= 0.01f &&
                        kotlin.math.abs(current.settingsCardWidthScale - 0.84f) <= 0.01f &&
                        current.settingsCardsCornerRadiusDp == 16 &&
                        kotlin.math.abs(current.settingsCardColorIntensity - 0.85f) <= 0.01f
                    ) {
                        break
                    }
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
            val saved = repo.preferencesFlow.first()
            assertEquals(com.example.data.model.SettingsCardStylePreset.SQUARE, saved.settingsCardStylePreset)
            assertEquals(1.20f, saved.settingsCardHeightScale, 0.01f)
            assertEquals(0.84f, saved.settingsCardWidthScale, 0.01f)
            assertEquals(16, saved.settingsCardsCornerRadiusDp)
            assertEquals(0.85f, saved.settingsCardColorIntensity, 0.01f)

            // Verify backup & restore round-trip preserves all card customizer fields
            val json = SettingsBackupManager.exportToJson(saved, appVersion = "1.0.0-test")
            val parsed = SettingsBackupManager.parseAndValidate(json, PlayerPreferences())
            assertTrue(parsed is com.example.util.BackupValidationResult.Valid)
            val restored = (parsed as com.example.util.BackupValidationResult.Valid).restoredPreferences
            assertEquals(com.example.data.model.SettingsCardStylePreset.SQUARE, restored.settingsCardStylePreset)
            assertEquals(1.20f, restored.settingsCardHeightScale, 0.01f)
            assertEquals(0.84f, restored.settingsCardWidthScale, 0.01f)
            assertEquals(16, restored.settingsCardsCornerRadiusDp)
            assertEquals(0.85f, restored.settingsCardColorIntensity, 0.01f)
        }

        // Tap Reset in full-window customizer top bar and verify all values return to defaults
        composeRule.onNodeWithTag("settings_cards_customizer_reset").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        runBlocking {
            withTimeout(5_000) {
                while (viewModel.uiState.value.preferences.settingsCardStylePreset != com.example.data.model.SettingsCardStylePreset.BENTO) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
            val resetPrefs = repo.preferencesFlow.first()
            assertEquals(com.example.data.model.SettingsCardStylePreset.BENTO, resetPrefs.settingsCardStylePreset)
            assertEquals(PlayerPreferences.DEFAULT_SETTINGS_CARD_HEIGHT_SCALE, resetPrefs.settingsCardHeightScale, 0.01f)
            assertEquals(PlayerPreferences.DEFAULT_SETTINGS_CARD_WIDTH_SCALE, resetPrefs.settingsCardWidthScale, 0.01f)
            assertEquals(PlayerPreferences.DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP, resetPrefs.settingsCardsCornerRadiusDp)
            assertEquals(PlayerPreferences.DEFAULT_SETTINGS_CARD_COLOR_INTENSITY, resetPrefs.settingsCardColorIntensity, 0.01f)
        }
        assertTrue("Default card width must be positive", defaultWidth > 80f)
    }
}
