package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.AudioItem
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.DockDesignStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.LyricsConfig
import com.example.data.model.ParsedLyrics
import com.example.data.model.PlayerInteractionEffect
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.SettingsCardStylePreset
import com.example.data.model.SettingsCategory
import com.example.data.model.SettingsSearchDockConfig
import com.example.data.model.SubtitleFontWeight
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.ThemeMode
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.player.MusicUiState
import com.example.player.SubtitleFontScanner
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.resolveVideoControlIconTint
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.LyricsSettingsSheet
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.player.SubtitleEditorView
import com.example.ui.player.VideoPlayerControlsEditorPanel
import com.example.ui.settings.SettingsCardsCustomizerSheet
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SubtitlesSettingsSection
import com.example.ui.theme.ThemeSlideTransitionBackdropHost
import com.example.ui.theme.ThemeSlideTransitionController
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * Comprehensive Robolectric verification suite for the Settings, Appearance, Player Controls
 * & Default Configuration Update (Phases 1 through 8).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsAppearancePlayerDefaultsUpdateTest {

    @get:Rule
    val composeRule = createComposeRule()

    // -------------------------------------------------------------------------
    // Phase 1 (Items 1, 2, 3, 4)
    // -------------------------------------------------------------------------

    @Test
    fun item1_settingsCardsCustomizer_opensFullWindowWithLivePreviewAndAllControls() {
        var prefs by mutableStateOf(PlayerPreferences(reducedMotion = true))
        var dismissed = false

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                SettingsCardsCustomizerSheet(
                    preferences = prefs,
                    onDismiss = { dismissed = true },
                    onSelectStylePreset = { prefs = prefs.copy(settingsCardStylePreset = it) },
                    onHeightScaleChange = { prefs = prefs.copy(settingsCardHeightScale = it) },
                    onWidthScaleChange = { prefs = prefs.copy(settingsCardWidthScale = it) },
                    onCornerRadiusChange = { prefs = prefs.copy(settingsCardsCornerRadiusDp = it) },
                    onColorIntensityChange = { prefs = prefs.copy(settingsCardColorIntensity = it) },
                    onBackgroundColorIntensityChange = { prefs = prefs.copy(settingsBackgroundColorIntensity = it) },
                    onSearchDockConfigChange = { prefs = prefs.copy(settingsSearchDockConfig = it) },
                    onReset = { prefs = PlayerPreferences(reducedMotion = true) }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_cards_customizer_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_cards_customizer_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_cards_customizer_back").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_cards_customizer_reset").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_style_bento").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_height_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_width_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_customizer_radius_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_background_color_intensity_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_color_intensity_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_customizer_search_transparency_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_customizer_search_length_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_customizer_search_width_slider").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("settings_cards_customizer_back").performClick()
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun items2_3_4_appearanceReusesSubtitleColorPicker_andOmitsCornerRadiusControls() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.clearAllPreferencesForTest()
            repo.ensureFirstInstallDefaultsInitialized()
        }
        val vm = LibraryViewModel(app)

        try {
            composeRule.setContent {
                VishPlayerTheme(darkTheme = true, dynamicColor = false) {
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

            // Items 3 & 4: Appearance Corner Radius & duplicate Settings Cards Radius controls removed
            composeRule.onNodeWithTag("appearance_corner_radius_header").assertDoesNotExist()
            composeRule.onNodeWithTag("settings_cards_radius_slider").assertDoesNotExist()
            composeRule.onNodeWithTag("settings_layout_radius_slider").assertDoesNotExist()

            // Item 2: Custom Color Profile opens the exact shared subtitle color picker UI
            composeRule.onNodeWithTag("monet_palette_strip").performScrollTo()
            composeRule.onNodeWithTag("accent_preset_custom").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("custom_palette_picker_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("color_mode_picker").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("color_mode_wheel").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("color_mode_sliders").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("color_picker_sv_area").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("selected_color_hex_input").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("custom_palette_apply_button").performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitForIdle()
        } finally {
            vm.clearForTest()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // -------------------------------------------------------------------------
    // Phase 2 (Item 5)
    // -------------------------------------------------------------------------

    @Test
    fun item5_themeTransitionHost_neverRendersFullPageSlideBackdrop() {
        val controller = ThemeSlideTransitionController()
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                ThemeSlideTransitionBackdropHost(
                    controller = controller,
                    targetBackgroundColor = MaterialTheme.colorScheme.background,
                    targetSurfaceColor = MaterialTheme.colorScheme.surface,
                    reducedMotion = false,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Text("Stationary Page Content")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        controller.triggerThemeSlide(
            fromBackground = Color.White,
            fromSurface = Color.White,
            direction = 1
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("full_page_theme_slide_backdrop").assertDoesNotExist()
    }

    // -------------------------------------------------------------------------
    // Phase 3 (Item 6)
    // -------------------------------------------------------------------------

    @Test
    fun item6_videoPlayerPreview_placesPlaybackControlsBelowSeekbarOnRight() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LibraryViewModel(app)
        try {
            composeRule.setContent {
                VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                    SettingsDetailScreen(
                        category = SettingsCategory.VIDEO_PLAYER,
                        viewModel = vm,
                        onBack = {},
                        onOpenUpdates = {},
                        onOpenCreatorProfile = {},
                        onOpenBuyMeACoffee = {}
                    )
                }
            }
            composeRule.waitForIdle()

            val previewBounds = composeRule.onNodeWithTag("video_player_interactive_preview")
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            val transportBounds = composeRule.onNodeWithTag("video_preview_bottom_right_transport")
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()

            val previewMidX = (previewBounds.left.value + previewBounds.right.value) / 2f
            val previewMidY = (previewBounds.top.value + previewBounds.bottom.value) / 2f
            val transportCenterX = (transportBounds.left.value + transportBounds.right.value) / 2f
            val transportCenterY = (transportBounds.top.value + transportBounds.bottom.value) / 2f

            assertTrue(
                "Playback controls must be aligned to the right half of preview (centerX=$transportCenterX, midX=$previewMidX)",
                transportCenterX > previewMidX
            )
            assertTrue(
                "Playback controls must sit in the bottom half below the seekbar (centerY=$transportCenterY, midY=$previewMidY)",
                transportCenterY > previewMidY
            )
        } finally {
            vm.clearForTest()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // -------------------------------------------------------------------------
    // Phase 4 (Items 8 & 9)
    // -------------------------------------------------------------------------

    @Test
    fun item8_oswaldSubtitleFont_isBundledLocally_andSupportsWeights200Through700() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Built-in Oswald font is always included even with no external font folder
        val available = SubtitleFontScanner.withBuiltInFonts(emptyList())
        val oswald = available.find { it.uri == SubtitleFontScanner.BUILT_IN_OSWALD_URI }
        assertNotNull("Built-in Oswald font must be available offline", oswald)
        assertEquals("Oswald", oswald!!.displayName)
        assertTrue(SubtitleFontScanner.isBuiltInFontUri(oswald.uri))

        // All 6 weights from 200 to 700 exist and resolve offline FontFamily
        val expectedWeights = listOf(200, 300, 400, 500, 600, 700)
        assertEquals(expectedWeights, SubtitleFontWeight.entries.map { it.numericWeight })
        SubtitleFontWeight.entries.forEach { weight ->
            val family = SubtitleFontScanner.resolveComposeFontFamily(
                context = app,
                fontUriString = SubtitleFontScanner.BUILT_IN_OSWALD_URI,
                fontWeight = weight,
                isItalic = false
            )
            assertNotNull("Oswald must resolve offline for weight ${weight.numericWeight}", family)
        }

        // Subtitle Editor surfaces Oswald + weights 200..700 + player Subtitle Sync controls
        var editedStyle by mutableStateOf(SubtitleStyleConfig.DefaultPrimary)
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Column(modifier = Modifier.size(520.dp, 860.dp).verticalScroll(rememberScrollState())) {
                    SubtitleEditorView(
                        slot = SubtitleSlot.PRIMARY,
                        style = editedStyle,
                        delayMs = 0L,
                        globalFontName = null,
                        discoveredFonts = emptyList(),
                        overrideAssSsa = false,
                        sectionCardBg = MaterialTheme.colorScheme.surfaceContainer,
                        onUpdateStyle = { editedStyle = it },
                        onResetStyle = {},
                        onToggleOverrideAssSsa = {},
                        onAdjustDelay = {},
                        onResetDelay = {},
                        onOpenColorPicker = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("subtitle_edge_none").performScrollTo()
        composeRule.onNodeWithTag("subtitle_editor_font_oswald").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleFontScanner.BUILT_IN_OSWALD_URI, editedStyle.customFontUri)
        assertEquals("Oswald", editedStyle.customFontName)

        // All weights 200..700 exist and are selectable; Subtitle Sync remains intact inside Video Player
        SubtitleFontWeight.entries.forEach { weight ->
            composeRule.onNodeWithTag("subtitle_weight_${weight.name.lowercase()}").assertExists()
        }
        composeRule.onNodeWithTag("subtitle_weight_extra_light").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleFontWeight.EXTRA_LIGHT, editedStyle.fontWeight)
        composeRule.onNodeWithTag("subtitle_editor_delay_value").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_editor_delay_reset").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun item9_subtitleSync_removedFromSettings_preservedInVideoPlayer() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LibraryViewModel(app)
        try {
            composeRule.setContent {
                VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                    Column(modifier = Modifier.size(400.dp, 800.dp).verticalScroll(rememberScrollState())) {
                        SubtitlesSettingsSection(
                            prefs = PlayerPreferences(reducedMotion = true),
                            viewModel = vm
                        )
                    }
                }
            }
            composeRule.waitForIdle()

            // Settings → Subtitles must NOT show Subtitle Sync
            composeRule.onNodeWithTag("subtitles_section_sync").assertDoesNotExist()
            composeRule.onNodeWithTag("primary_default_sync_slider").assertDoesNotExist()
            composeRule.onNodeWithTag("secondary_default_sync_slider").assertDoesNotExist()
        } finally {
            vm.clearForTest()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // -------------------------------------------------------------------------
    // Phase 5 (Item 10)
    // -------------------------------------------------------------------------

    @Test
    fun item10_threeDotSliders_followPlayerControlsModeAcrossAllFourAppAndControlsCombinations() {
        data class Combo(
            val label: String,
            val appMode: GlobalAppearanceMode,
            val controlsStyle: DockVisualStyle
        )

        val combos = listOf(
            Combo("GlassApp_MaterialControls", GlobalAppearanceMode.GLASS, DockVisualStyle.MATERIAL_3),
            Combo("GlassApp_GlassControls", GlobalAppearanceMode.GLASS, DockVisualStyle.GLASS),
            Combo("MaterialApp_GlassControls", GlobalAppearanceMode.MATERIAL_3, DockVisualStyle.GLASS),
            Combo("MaterialApp_MaterialControls", GlobalAppearanceMode.MATERIAL_3, DockVisualStyle.MATERIAL_3)
        )

        var activeCombo by mutableStateOf(combos.first())

        composeRule.setContent {
            val combo = activeCombo
            val prefs = PlayerPreferences(
                globalAppearanceMode = combo.appMode,
                playerControlsAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(
                    style = combo.controlsStyle,
                    followsGlobalAppearance = false
                ),
                reducedMotion = true
            )
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                globalAppearanceMode = combo.appMode
            ) {
                val windowAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(
                    style = if (combo.appMode == GlobalAppearanceMode.GLASS) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3,
                    followsGlobalAppearance = true
                )
                val windowVisuals = rememberDockResolvedVisuals(
                    appearance = windowAppearance,
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    isOnDarkMediaBackdrop = true
                )
                val controlsAreGlass = combo.controlsStyle == DockVisualStyle.GLASS
                VideoPlayerControlsEditorPanel(
                    visible = true,
                    preferences = prefs,
                    controlsAppearance = windowAppearance,
                    controlsVisuals = windowVisuals,
                    isPlayerControlsGlass = controlsAreGlass,
                    reducedMotion = true,
                    onToggleVideoGlassUi = {},
                    onSelectCustomSeekBarStyle = {},
                    onSelectLiquidIosSeekBar = {},
                    onUpdateTopRightControls = {},
                    onResetTopRightControls = {},
                    onUpdateBottomShortcuts = {},
                    onResetBottomShortcuts = {},
                    onTopLeftScaleChange = {},
                    onTopRightScaleChange = {},
                    onBottomScaleChange = {},
                    onResetControlSizes = {},
                    onVolumeBoostPercentChange = {},
                    onRequestVolumeBoostWarning = {},
                    onDismiss = {}
                )
            }
        }

        combos.forEach { combo ->
            activeCombo = combo
            composeRule.waitForIdle()
            if (combo.controlsStyle == DockVisualStyle.MATERIAL_3) {
                composeRule.onNodeWithTag("editor_material_opacity_slider").assertIsDisplayed()
                composeRule.onNodeWithTag("editor_liquid_frost_slider").assertDoesNotExist()
                composeRule.onNodeWithTag("editor_liquid_transparency_slider").assertDoesNotExist()
                composeRule.onNodeWithTag("editor_liquid_effect_slider").assertDoesNotExist()
            } else {
                composeRule.onNodeWithTag("editor_material_opacity_slider").assertDoesNotExist()
                composeRule.onNodeWithTag("editor_liquid_frost_slider").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("editor_liquid_transparency_slider").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("editor_liquid_effect_slider").performScrollTo().assertIsDisplayed()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Phase 6 (Item 11)
    // -------------------------------------------------------------------------

    @Test
    fun item11_playerControlIconTints_remainConsistentAcrossThemesAndModes() {
        var lightMaterialTint = Color.Unspecified
        var darkMaterialTint = Color.Unspecified
        var glassInactive = Color.Unspecified
        var glassActive = Color.Unspecified

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                lightMaterialTint = resolveVideoControlIconTint(
                    isActive = false,
                    isGlass = false,
                    materialOpacity = 1f,
                    surfaceBaseColor = Color(0xFFF3EFF7)
                )
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                darkMaterialTint = resolveVideoControlIconTint(
                    isActive = false,
                    isGlass = false,
                    materialOpacity = 1f,
                    surfaceBaseColor = Color(0xFF14161A)
                )
                glassInactive = resolveVideoControlIconTint(
                    isActive = false,
                    isGlass = true,
                    surfaceBaseColor = Color(0xFF1A1B1E)
                )
                glassActive = resolveVideoControlIconTint(
                    isActive = true,
                    isGlass = true,
                    surfaceBaseColor = Color(0xFF1A1B1E)
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue("Light Material icon tint must be dark legible ink", lightMaterialTint.luminance() < 0.25f)
        assertTrue("Dark Material icon tint must be bright legible ink", darkMaterialTint.luminance() > 0.75f)
        assertTrue("Glass inactive icon tint must be bright legible ink", glassInactive.luminance() > 0.85f)
        assertNotEquals(glassInactive, glassActive)
    }

    // -------------------------------------------------------------------------
    // Phase 7 (Items 12, 13, 14)
    // -------------------------------------------------------------------------

    @Test
    fun items12_13_14_miniPlayerAndLyricsSettings_renderCleanlyAcrossLightDarkAmoledAndGlass() {
        val sampleTrack = AudioItem(
            uri = "content://media/external/audio/media/42",
            title = "Midnight Skyline",
            artist = "Vish Ensemble",
            album = "Neon Nights",
            durationMs = 210_000L
        )
        val musicState = MusicUiState(
            currentTrack = sampleTrack,
            isPlaying = true,
            currentPositionMs = 105_000L,
            durationMs = 210_000L
        )

        data class ThemeCase(val dark: Boolean, val amoled: Boolean, val mode: GlobalAppearanceMode)
        val cases = listOf(
            ThemeCase(dark = false, amoled = false, mode = GlobalAppearanceMode.MATERIAL_3),
            ThemeCase(dark = true, amoled = false, mode = GlobalAppearanceMode.MATERIAL_3),
            ThemeCase(dark = true, amoled = true, mode = GlobalAppearanceMode.MATERIAL_3),
            ThemeCase(dark = false, amoled = false, mode = GlobalAppearanceMode.GLASS),
            ThemeCase(dark = true, amoled = false, mode = GlobalAppearanceMode.GLASS),
            ThemeCase(dark = true, amoled = true, mode = GlobalAppearanceMode.GLASS)
        )
        var currentCase by mutableStateOf(cases.first())

        composeRule.setContent {
            val tc = currentCase
            val appearance = DockSurfaceAppearance.DefaultMiniPlayerPill.copy(
                style = if (tc.mode == GlobalAppearanceMode.GLASS) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3,
                followsGlobalAppearance = false
            )
            VishPlayerTheme(
                darkTheme = tc.dark,
                dynamicColor = false,
                amoledBlack = tc.amoled,
                globalAppearanceMode = tc.mode
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    MusicMiniPlayerBar(
                        musicState = musicState,
                        onTogglePlayPause = {},
                        onPlayNext = {},
                        onExpand = {},
                        onDismiss = {},
                        popupConfig = PopupPlayerConfig(showProgress = true),
                        miniPillAppearance = appearance,
                        dynamicArtworkBackground = true,
                        reducedMotion = true
                    )
                    LyricsSettingsSheet(
                        lyrics = ParsedLyrics(),
                        lyricsConfig = LyricsConfig(),
                        onUpdateLyricsConfig = {},
                        onOpenLanguageSelector = {},
                        onDismiss = {}
                    )
                }
            }
        }

        cases.forEach { tc ->
            currentCase = tc
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("music_mini_player_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("music_mini_play_pause").assertIsDisplayed()
            composeRule.onNodeWithTag("lyrics_settings_sheet").assertIsDisplayed()
        }
    }

    // -------------------------------------------------------------------------
    // Phase 8 + Item 7: Exact Fresh-Install Defaults, Reset & Upgrade Safety
    // -------------------------------------------------------------------------

    @Test
    fun phase8_freshInstallDefaults_resetToDefaults_andV2UpgradePreservation() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()

        // 1. Fresh install initializes every exact Phase 8 + Item 7 default
        val fresh = repo.ensureFirstInstallDefaultsInitialized()

        // A. Settings Cards Customization
        assertEquals(SettingsCardStylePreset.BENTO, fresh.settingsCardStylePreset)
        assertEquals(109, (fresh.settingsCardHeightScale * 100f).roundToInt())
        assertEquals(100, (fresh.settingsCardWidthScale * 100f).roundToInt())
        assertEquals(36, fresh.settingsCardsCornerRadiusDp)
        assertEquals(36, fresh.settingsLayoutCornerRadiusDp)
        assertEquals(0, (fresh.settingsBackgroundColorIntensity * 100f).roundToInt())
        assertEquals(100, (fresh.settingsCardColorIntensity * 100f).roundToInt())
        assertEquals(19, (fresh.settingsSearchDockConfig.transparency * 100f).roundToInt())
        assertEquals(100, (fresh.settingsSearchDockConfig.lengthFraction * 100f).roundToInt())
        assertEquals(100, (fresh.settingsSearchDockConfig.sizeScale * 100f).roundToInt())

        // B. Appearance (Material default + Glass defaults ready when switching to Glass)
        assertEquals(GlobalAppearanceMode.MATERIAL_3, fresh.globalAppearanceMode)
        assertEquals(36, (fresh.liquidGlassConfig.backdropOpacity * 100f).roundToInt())
        assertEquals(100, ((fresh.liquidGlassConfig.frost / LiquidGlassConfig.MAX_FROST) * 100f).roundToInt())
        assertEquals(0, (fresh.liquidGlassConfig.refractionStrength * 100f).roundToInt())
        assertEquals(
            100,
            ((fresh.liquidGlassConfig.refractionEdgeWidth / LiquidGlassConfig.MAX_REFRACTION_EDGE_WIDTH) * 100f).roundToInt()
        )

        // Switching Material <-> Glass preserves independent LiquidGlassConfig tuning
        val customGlass = fresh.liquidGlassConfig.copy(backdropOpacity = 0.62f, frost = 12f)
        repo.updateLiquidGlassConfig(customGlass)
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        val afterToggle = repo.preferencesFlow.first()
        assertEquals(0.62f, afterToggle.liquidGlassConfig.backdropOpacity, 0.001f)
        assertEquals(12f, afterToggle.liquidGlassConfig.frost, 0.01f)

        // C. Customization & Item 7
        assertEquals(CustomSeekBarStyle.WAVY_SEEKBAR, fresh.customSeekBarStyle)
        assertEquals(VideoSeekBarStyle.WAVY, fresh.videoSeekBarStyle)
        assertEquals(PlayerInteractionEffect.GLOW, fresh.playerInteractionEffect)
        assertEquals(VolumeBrightnessSliderStyle.SEGMENTED, fresh.volumeBrightnessSliderStyle)

        // D. Layouts — Dock UI
        assertEquals(DockDesignStyle.CLASSIC, fresh.dockConfig.designStyle)
        assertEquals(83, (fresh.mainDockAppearance.lengthFraction * 100f).roundToInt())
        assertEquals(21, fresh.dockConfig.bottomOffsetDp)
        assertEquals(119, (fresh.dockConfig.iconScale * 100f).roundToInt())
        assertEquals(36, fresh.mainDockAppearance.cornerRadiusDp)
        assertEquals(100, (fresh.mainDockAppearance.opacity * 100f).roundToInt())

        // 2. Reset to Defaults restores every single Phase 8 default
        repo.setSettingsCardStylePreset(SettingsCardStylePreset.COMPACT)
        repo.setSettingsCardHeightScale(1.40f)
        repo.setSettingsCardsCornerRadiusDp(12)
        repo.setSettingsBackgroundColorIntensity(0.75f)
        repo.setSettingsCardColorIntensity(0.20f)
        repo.updateSettingsSearchDockConfig(SettingsSearchDockConfig(opacity = 0.25f, lengthFraction = 0.70f, sizeScale = 0.85f))
        repo.resetSettingsCardsCustomization()
        repo.resetSettingsSearchDockConfig()
        repo.resetLiquidGlassConfig()
        repo.resetMainDockSettings()

        val afterReset = repo.preferencesFlow.first()
        assertEquals(SettingsCardStylePreset.BENTO, afterReset.settingsCardStylePreset)
        assertEquals(1.09f, afterReset.settingsCardHeightScale, 0.001f)
        assertEquals(1.00f, afterReset.settingsCardWidthScale, 0.001f)
        assertEquals(36, afterReset.settingsCardsCornerRadiusDp)
        assertEquals(0.0f, afterReset.settingsBackgroundColorIntensity, 0.001f)
        assertEquals(1.0f, afterReset.settingsCardColorIntensity, 0.001f)
        assertEquals(0.81f, afterReset.settingsSearchDockConfig.opacity, 0.001f)
        assertEquals(1.0f, afterReset.settingsSearchDockConfig.lengthFraction, 0.001f)
        assertEquals(1.0f, afterReset.settingsSearchDockConfig.sizeScale, 0.001f)
        assertEquals(0.36f, afterReset.liquidGlassConfig.backdropOpacity, 0.001f)
        assertEquals(24f, afterReset.liquidGlassConfig.frost, 0.01f)
        assertEquals(0.0f, afterReset.liquidGlassConfig.refractionStrength, 0.001f)
        assertEquals(0.48f, afterReset.liquidGlassConfig.refractionEdgeWidth, 0.001f)
        assertEquals(DockDesignStyle.CLASSIC, afterReset.dockConfig.designStyle)
        assertEquals(0.83f, afterReset.mainDockAppearance.lengthFraction, 0.001f)
        assertEquals(21, afterReset.dockConfig.bottomOffsetDp)
        assertEquals(1.19f, afterReset.dockConfig.iconScale, 0.001f)
        assertEquals(36, afterReset.mainDockAppearance.cornerRadiusDp)
        assertEquals(1.0f, afterReset.mainDockAppearance.opacity, 0.001f)

        // 3. Existing v2 installation preserves saved preferences & prior defaults on upgrade
        repo.seedPhase2InstallForTest(savedThemeMode = ThemeMode.LIGHT, savedMainDockOpacity = 0.78f)
        val upgraded = repo.ensureFirstInstallDefaultsInitialized()
        assertEquals(ThemeMode.LIGHT, upgraded.themeMode)
        assertEquals(0.78f, upgraded.mainDockAppearance.opacity, 0.001f)
        assertEquals(0.76f, upgraded.mainDockAppearance.lengthFraction, 0.001f)
        assertEquals(10, upgraded.dockConfig.bottomOffsetDp)
        assertEquals(1.16f, upgraded.dockConfig.iconScale, 0.001f)
        assertEquals(24, upgraded.settingsCardsCornerRadiusDp)
        assertEquals(VolumeBrightnessSliderStyle.CURRENT, upgraded.volumeBrightnessSliderStyle)
        assertEquals(PlayerInteractionEffect.RIPPLE, upgraded.playerInteractionEffect)
        assertEquals(0.86f, upgraded.liquidGlassConfig.backdropOpacity, 0.001f)
    }
}
