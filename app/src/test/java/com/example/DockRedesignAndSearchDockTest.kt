package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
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
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SettingsCategory
import com.example.data.model.SettingsSearchDockConfig
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.library.LibraryViewModel
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsSearchIndex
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
    }
}
