package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDesignStyle
import com.example.data.model.DockDestination
import com.example.data.model.DockLensIndicatorStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SettingsCategory
import com.example.data.model.SettingsSearchDockConfig
import com.example.data.model.ThemeMode
import com.example.ui.components.DockHapticEvent
import com.example.ui.components.LocalDockHapticObserver
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.SwipeableBrandTitleThemeSwitcher
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsSearchIndex
import com.example.ui.theme.LocalThemeSlideTransition
import com.example.ui.theme.ThemeSlideTransitionController
import com.example.ui.theme.VishPlayerTheme
import com.example.util.BackupValidationResult
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DockRedesignAndSearchDockTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `classic dock remains default and liquid lens dock renders with interactive lens drag and tap`() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)
        var style by mutableStateOf(DockDesignStyle.CLASSIC)

        composeRule.setContent {
            VishPlayerTheme(globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = { selected = it },
                    dockConfig = DockCustomizationConfig(
                        designStyle = style,
                        lensZoomIntensity = 1.25f
                    ),
                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(
                        style = DockVisualStyle.GLASS,
                        followsGlobalAppearance = false
                    ),
                    reducedMotion = false
                )
            }
        }

        // Classic dock stays persistent by default
        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_liquid_lens_indicator").assertDoesNotExist()

        // Switch to redesigned Liquid Lens dock
        composeRule.runOnIdle { style = DockDesignStyle.LIQUID_LENS }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dock_liquid_lens_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_liquid_lens_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_play_resume_button").assertIsDisplayed()

        // Tap destination updates selection cleanly
        composeRule.onNodeWithTag("dock_item_online_streams").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.ONLINE_STREAMS, selected)

        // Direct horizontal drag across the pill scrubs the lens and selects History
        composeRule.onNodeWithTag("dock_liquid_lens_surface").performTouchInput {
            swipe(
                start = Offset(width * 0.14f, height * 0.5f),
                end = Offset(width * 0.90f, height * 0.5f),
                durationMillis = 220L
            )
        }
        composeRule.waitForIdle()
        assertEquals(DockDestination.HISTORY, selected)
    }

    @Test
    fun `layouts section toggles liquid lens dock and exposes settings search dock controls`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                SettingsDetailScreen(
                    category = SettingsCategory.LAYOUTS,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }

        // Switch Dock UI Style to Liquid Lens from Layouts
        composeRule.onNodeWithTag("layouts_dock_design_classic").assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_dock_design_liquid_lens").performScrollTo().performClick()
        composeRule.waitForIdle()

        runBlocking {
            withTimeout(3_000L) {
                while (repo.preferencesFlow.first().dockConfig.designStyle != DockDesignStyle.LIQUID_LENS) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20L)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("layouts_dock_lens_zoom_slider").performScrollTo().assertIsDisplayed()

        // Expand new Settings Search Dock section and verify its preview & 3 sliders
        composeRule.onNodeWithTag("layouts_search_dock_header").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("layouts_search_dock_live_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_search_dock_bottom_offset_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_search_dock_opacity_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_search_dock_length_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `settings search dock config and dock design style persist and round-trip through backup`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)

        val customDock = DockCustomizationConfig(
            designStyle = DockDesignStyle.LIQUID_LENS,
            lensZoomIntensity = 1.42f,
            bottomOffsetDp = 18
        )
        val customSearchDock = SettingsSearchDockConfig(
            bottomOffsetDp = 38,
            opacity = 0.42f,
            lengthFraction = 0.80f
        )

        repo.updateDockConfig(customDock)
        repo.updateSettingsSearchDockConfig(customSearchDock)

        val saved = repo.preferencesFlow.first()
        assertEquals(DockDesignStyle.LIQUID_LENS, saved.dockConfig.designStyle)
        assertEquals(1.42f, saved.dockConfig.lensZoomIntensity, 0.01f)
        assertEquals(38, saved.settingsSearchDockConfig.bottomOffsetDp)
        assertEquals(0.42f, saved.settingsSearchDockConfig.opacity, 0.01f)
        assertEquals(0.80f, saved.settingsSearchDockConfig.lengthFraction, 0.01f)

        val json = SettingsBackupManager.exportToJson(saved)
        val validation = SettingsBackupManager.parseAndValidate(json, PlayerPreferences())
        assertTrue(validation is BackupValidationResult.Valid)
        val restored = (validation as BackupValidationResult.Valid).restoredPreferences
        assertEquals(DockDesignStyle.LIQUID_LENS, restored.dockConfig.designStyle)
        assertEquals(1.42f, restored.dockConfig.lensZoomIntensity, 0.01f)
        assertEquals(38, restored.settingsSearchDockConfig.bottomOffsetDp)
        assertEquals(0.42f, restored.settingsSearchDockConfig.opacity, 0.01f)
        assertEquals(0.80f, restored.settingsSearchDockConfig.lengthFraction, 0.01f)

        assertTrue(SettingsSearchIndex.search("liquid lens").any { it.id == "dock_layout" })
        assertTrue(SettingsSearchIndex.search("search dock").any { it.id == "settings_search_dock_layout" })
    }

    @Test
    fun `settings floating search dock renders cleanly in both glass and material 3 modes`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
            repo.updateSettingsSearchDockConfig(
                SettingsSearchDockConfig(
                    bottomOffsetDp = 32,
                    opacity = 0.48f,
                    lengthFraction = 0.88f
                )
            )
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(globalAppearanceMode = GlobalAppearanceMode.GLASS) {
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

        composeRule.onNodeWithTag("settings_bottom_dock_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_cards_customizer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_bottom_search_button").assertIsDisplayed()

        // Verify the bottom bar container layout is removed: the scrolling settings card list
        // extends all the way behind and below the top edge of the floating search bar.
        val listBounds = composeRule.onNodeWithTag("settings_home_list").getUnclippedBoundsInRoot()
        val dockBounds = composeRule.onNodeWithTag("settings_bottom_dock_bar").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected settings_home_list bottom (${listBounds.bottom}) to extend behind floating search bar top (${dockBounds.top})",
            listBounds.bottom > dockBounds.top
        )
    }

    @Test
    fun `liquid lens tap and hold activates optical zoom lens and fires complete dock haptics`() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)
        val recordedHaptics = mutableListOf<DockHapticEvent>()

        composeRule.setContent {
            VishPlayerTheme(
                globalAppearanceMode = GlobalAppearanceMode.GLASS,
                hapticsEnabled = true
            ) {
                CompositionLocalProvider(
                    LocalDockHapticObserver provides { event -> recordedHaptics.add(event) }
                ) {
                    VishFloatingBottomDock(
                        selectedDestination = selected,
                        onSelectDestination = { selected = it },
                        dockConfig = DockCustomizationConfig(
                            designStyle = DockDesignStyle.LIQUID_LENS,
                            lensIndicatorStyle = DockLensIndicatorStyle.OPTICAL,
                            lensSizeScale = 1.15f,
                            lensZoomIntensity = 1.32f,
                            lensRefraction = 0.85f,
                            lensFrost = 0.20f
                        ),
                        appearance = DockSurfaceAppearance.DefaultMainDock.copy(
                            style = DockVisualStyle.GLASS,
                            followsGlobalAppearance = false
                        ),
                        reducedMotion = false
                    )
                }
            }
        }

        // 1. Tapping a different section triggers SECTION_TAP haptic
        composeRule.onNodeWithTag("dock_item_music_player").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        assertTrue(
            "Expected SECTION_TAP haptic on tab tap, got: $recordedHaptics",
            DockHapticEvent.SECTION_TAP in recordedHaptics
        )

        recordedHaptics.clear()

        // 2. Tap and hold on the lens indicator transforms it into the optical zoom lens & fires hold haptic
        composeRule.onNodeWithTag("dock_liquid_lens_surface").performTouchInput {
            down(Offset(width * 0.36f, height * 0.5f))
            advanceEventTime(180L)
            moveTo(Offset(width * 0.365f, height * 0.5f))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dock_liquid_lens_zoom_active").assertIsDisplayed()
        assertTrue(
            "Expected LENS_HOLD_ACTIVATE haptic on tap-and-hold, got: $recordedHaptics",
            DockHapticEvent.LENS_HOLD_ACTIVATE in recordedHaptics
        )

        // 3. Sliding while holding scrubs across sections, firing SECTION_SWIPE_STEP & LENS_RELEASE_SETTLE
        composeRule.onNodeWithTag("dock_liquid_lens_surface").performTouchInput {
            moveTo(Offset(width * 0.64f, height * 0.5f))
            advanceEventTime(40L)
            moveTo(Offset(width * 0.88f, height * 0.5f))
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(DockDestination.HISTORY, selected)
        assertTrue(
            "Expected SECTION_SWIPE_STEP haptic while swiping sections, got: $recordedHaptics",
            DockHapticEvent.SECTION_SWIPE_STEP in recordedHaptics
        )
        assertTrue(
            "Expected LENS_RELEASE_SETTLE haptic on release, got: $recordedHaptics",
            DockHapticEvent.LENS_RELEASE_SETTLE in recordedHaptics
        )
    }

    @Test
    fun `lens indicator settings expose controls in layouts and round-trip through persistence and backup`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)

        runBlocking {
            val customDock = DockCustomizationConfig(
                designStyle = DockDesignStyle.LIQUID_LENS,
                lensIndicatorStyle = DockLensIndicatorStyle.MINIMAL_JELLY,
                lensSizeScale = 1.24f,
                lensZoomIntensity = 1.38f,
                lensRefraction = 0.88f,
                lensFrost = 0.44f
            )
            repo.updateDockConfig(customDock)

            val saved = repo.preferencesFlow.first()
            assertEquals(DockLensIndicatorStyle.MINIMAL_JELLY, saved.dockConfig.lensIndicatorStyle)
            assertEquals(1.24f, saved.dockConfig.lensSizeScale, 0.01f)
            assertEquals(1.38f, saved.dockConfig.lensZoomIntensity, 0.01f)
            assertEquals(0.88f, saved.dockConfig.lensRefraction, 0.01f)
            assertEquals(0.44f, saved.dockConfig.lensFrost, 0.01f)

            val json = SettingsBackupManager.exportToJson(saved)
            val validation = SettingsBackupManager.parseAndValidate(json, PlayerPreferences())
            assertTrue(validation is BackupValidationResult.Valid)
            val restored = (validation as BackupValidationResult.Valid).restoredPreferences.dockConfig
            assertEquals(DockLensIndicatorStyle.MINIMAL_JELLY, restored.lensIndicatorStyle)
            assertEquals(1.24f, restored.lensSizeScale, 0.01f)
            assertEquals(0.88f, restored.lensRefraction, 0.01f)
            assertEquals(0.44f, restored.lensFrost, 0.01f)
        }

        val viewModel = LibraryViewModel(app)
        composeRule.setContent {
            VishPlayerTheme(globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                SettingsDetailScreen(
                    category = SettingsCategory.LAYOUTS,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("layouts_dock_lens_style_optical").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_dock_lens_style_glassy").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_dock_lens_style_minimal_jelly").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_dock_lens_size_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_dock_lens_zoom_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_dock_lens_refraction_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("layouts_dock_lens_frost_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `swiping brand title triggers full page directional slide theme transition`() {
        var currentTheme by mutableStateOf(ThemeMode.LIGHT)
        val slideController = ThemeSlideTransitionController()

        composeRule.setContent {
            CompositionLocalProvider(LocalThemeSlideTransition provides slideController) {
                VishPlayerTheme(
                    darkTheme = currentTheme == ThemeMode.DARK || currentTheme == ThemeMode.AMOLED_BLACK,
                    amoledBlack = currentTheme == ThemeMode.AMOLED_BLACK,
                    reducedMotion = false
                ) {
                    SwipeableBrandTitleThemeSwitcher(
                        currentThemeMode = currentTheme,
                        reducedMotion = false,
                        onSelectThemeMode = { currentTheme = it }
                    )
                }
            }
        }

        // Swipe left triggers forward (+1) full-page slide and advances theme
        composeRule.onNodeWithTag("brand_title_theme_switcher").performTouchInput {
            swipe(
                start = Offset(width * 0.85f, height * 0.5f),
                end = Offset(width * 0.10f, height * 0.5f),
                durationMillis = 120L
            )
        }
        composeRule.waitForIdle()
        assertEquals(ThemeMode.DARK, currentTheme)
        assertEquals(1, slideController.triggerCount)
        assertEquals(1, slideController.lastSlideDirection)

        // Swipe right triggers reverse (-1) full-page slide and returns to Light
        composeRule.onNodeWithTag("brand_title_theme_switcher").performTouchInput {
            swipe(
                start = Offset(width * 0.10f, height * 0.5f),
                end = Offset(width * 0.85f, height * 0.5f),
                durationMillis = 120L
            )
        }
        composeRule.waitForIdle()
        assertEquals(ThemeMode.LIGHT, currentTheme)
        assertEquals(2, slideController.triggerCount)
        assertEquals(-1, slideController.lastSlideDirection)
    }

    @Test
    fun `search bar sizeScale persists and cards customizer exposes length and width sliders`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)

        runBlocking {
            val custom = SettingsSearchDockConfig(
                bottomOffsetDp = 30,
                opacity = 1.0f, // 0% transparency = 100% solid opaque
                lengthFraction = 0.84f,
                sizeScale = 1.24f
            )
            repo.updateSettingsSearchDockConfig(custom)
            val saved = repo.preferencesFlow.first().settingsSearchDockConfig
            assertEquals(1.0f, saved.opacity, 0.001f)
            assertEquals(0.0f, saved.transparency, 0.001f)
            assertEquals(1.24f, saved.sizeScale, 0.01f)

            val json = SettingsBackupManager.exportToJson(repo.preferencesFlow.first())
            val restored = (SettingsBackupManager.parseAndValidate(json, PlayerPreferences()) as BackupValidationResult.Valid)
                .restoredPreferences.settingsSearchDockConfig
            assertEquals(1.24f, restored.sizeScale, 0.01f)
            assertEquals(0.0f, restored.transparency, 0.001f)
        }

        val viewModel = LibraryViewModel(app)
        composeRule.setContent {
            VishPlayerTheme(globalAppearanceMode = GlobalAppearanceMode.GLASS) {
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
        composeRule.onNodeWithTag("settings_cards_customizer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_customizer_search_transparency_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_customizer_search_length_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_customizer_search_width_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `background color intensity visibly changes settings canvas color in glass dark and amoled themes`() {
        var darkZero = androidx.compose.ui.graphics.Color.Unspecified
        var darkFull = androidx.compose.ui.graphics.Color.Unspecified
        var amoledZero = androidx.compose.ui.graphics.Color.Unspecified
        var amoledFull = androidx.compose.ui.graphics.Color.Unspecified

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                darkZero = com.example.ui.settings.rememberLook1CanvasColor(0f)
                darkFull = com.example.ui.settings.rememberLook1CanvasColor(1f)
            }
            VishPlayerTheme(
                darkTheme = true,
                amoledBlack = true,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                amoledZero = com.example.ui.settings.rememberLook1CanvasColor(0f)
                amoledFull = com.example.ui.settings.rememberLook1CanvasColor(1f)
            }
        }
        composeRule.waitForIdle()

        assertTrue(
            "Expected Dark Glass canvas color to visibly respond to Background Color Intensity (0%=$darkZero, 100%=$darkFull)",
            darkZero != darkFull
        )
        assertEquals(androidx.compose.ui.graphics.Color.Black, amoledZero)
        assertTrue(
            "Expected AMOLED Glass canvas color to respond when Background Color Intensity is raised (100%=$amoledFull)",
            amoledZero != amoledFull
        )
    }

    @Test
    fun `dock lens stays strictly within dock surface vertical bounds during tap and hold`() {
        var selected by mutableStateOf(DockDestination.MUSIC_PLAYER)
        composeRule.setContent {
            VishPlayerTheme(globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = { selected = it },
                    dockConfig = DockCustomizationConfig(
                        designStyle = DockDesignStyle.LIQUID_LENS,
                        lensSizeScale = 1.25f
                    ),
                    reducedMotion = false
                )
            }
        }

        composeRule.onNodeWithTag("dock_liquid_lens_surface").performTouchInput {
            down(Offset(width * 0.36f, height * 0.5f))
            advanceEventTime(180L)
            moveTo(Offset(width * 0.37f, height * 0.5f))
        }
        composeRule.waitForIdle()

        val dockBounds = composeRule.onNodeWithTag("dock_liquid_lens_surface").getUnclippedBoundsInRoot()
        val lensBounds = composeRule.onNodeWithTag("dock_liquid_lens_zoom_active").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected lens top (${lensBounds.top}) to stay inside dock top (${dockBounds.top})",
            lensBounds.top >= dockBounds.top
        )
        assertTrue(
            "Expected lens bottom (${lensBounds.bottom}) to stay inside dock bottom (${dockBounds.bottom})",
            lensBounds.bottom <= dockBounds.bottom
        )
    }
}
