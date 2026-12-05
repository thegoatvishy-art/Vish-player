package com.example

import android.app.Application
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.DockDestination
import com.example.data.model.SettingsCategory
import com.example.data.model.ThemeMode
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.library.LibraryViewModel
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AmoledBlackThemeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `theme mode enum exposes exact four supported appearance options`() {
        val modes = ThemeMode.entries
        assertEquals(4, modes.size)
        assertEquals("Light", ThemeMode.LIGHT.label)
        assertEquals("Dark", ThemeMode.DARK.label)
        assertEquals("System Default", ThemeMode.SYSTEM.label)
        assertEquals("AMOLED Black", ThemeMode.AMOLED_BLACK.label)
    }

    @Test
    fun `amoled black theme enforces pure black surfaces while preserving accents and dark light distinction`() {
        var amoledScheme: ColorScheme? = null
        var amoledFlag: Boolean? = null
        var darkScheme: ColorScheme? = null
        var darkFlag: Boolean? = null
        var lightScheme: ColorScheme? = null

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                accentPreset = AccentPalettePreset.OCEAN_BLUE,
                amoledBlack = true
            ) {
                amoledScheme = MaterialTheme.colorScheme
                amoledFlag = LocalIsAmoledBlack.current
            }
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                accentPreset = AccentPalettePreset.OCEAN_BLUE,
                amoledBlack = false
            ) {
                darkScheme = MaterialTheme.colorScheme
                darkFlag = LocalIsAmoledBlack.current
            }
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                accentPreset = AccentPalettePreset.OCEAN_BLUE,
                amoledBlack = false
            ) {
                lightScheme = MaterialTheme.colorScheme
            }
        }
        composeRule.waitForIdle()

        val amoled = requireNotNull(amoledScheme)
        val dark = requireNotNull(darkScheme)
        val light = requireNotNull(lightScheme)

        assertEquals(true, amoledFlag)
        assertEquals(false, darkFlag)

        // Pure #000000 chrome across background, surface, lowest, and low container
        assertEquals(AmoledBlack, amoled.background)
        assertEquals(AmoledBlack, amoled.surface)
        assertEquals(AmoledBlack, amoled.surfaceContainerLowest)
        assertEquals(AmoledBlack, amoled.surfaceContainerLow)

        // Elevated cards remain near-black rather than pure black to preserve visual hierarchy
        assertTrue(amoled.surfaceContainer.red < 0.05f && amoled.surfaceContainer != AmoledBlack)
        assertTrue(amoled.surfaceContainerHigh.red < 0.08f && amoled.surfaceContainerHigh != AmoledBlack)

        // Accent primary color and high-contrast text are preserved
        assertEquals(dark.primary, amoled.primary)
        assertTrue("AMOLED text must remain bright", amoled.onSurface.red > 0.90f)
        assertTrue("AMOLED secondary text must stay readable", amoled.onSurfaceVariant.red > 0.65f)

        // AMOLED Black is strictly darker than Dark mode and Light mode
        assertNotEquals(dark.background, amoled.background)
        assertNotEquals(dark.surface, amoled.surface)
        assertTrue("Light mode background remains bright", light.background.red > 0.85f)
    }

    @Test
    fun `amoled black theme preserves pure black background across all accent presets and dynamic fallback`() {
        val observedPresets = mutableListOf<Pair<AccentPalettePreset, ColorScheme>>()
        var dynamicAmoledBg: Color? = null
        var dynamicAmoledSurface: Color? = null

        composeRule.setContent {
            AccentPalettePreset.entries.forEach { preset ->
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    accentPreset = preset,
                    amoledBlack = true
                ) {
                    observedPresets.add(preset to MaterialTheme.colorScheme)
                }
            }
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = true,
                accentPreset = AccentPalettePreset.EXPRESSIVE_SAGE,
                amoledBlack = true
            ) {
                dynamicAmoledBg = MaterialTheme.colorScheme.background
                dynamicAmoledSurface = MaterialTheme.colorScheme.surface
            }
        }
        composeRule.waitForIdle()

        assertEquals(AccentPalettePreset.entries.size, observedPresets.size)
        observedPresets.forEach { (preset, scheme) ->
            assertEquals("Preset $preset background must be #000000", AmoledBlack, scheme.background)
            assertEquals("Preset $preset surface must be #000000", AmoledBlack, scheme.surface)
            assertEquals("Preset $preset surfaceContainerLow must be #000000", AmoledBlack, scheme.surfaceContainerLow)
        }
        assertEquals(AmoledBlack, dynamicAmoledBg)
        assertEquals(AmoledBlack, dynamicAmoledSurface)
    }

    @Test
    fun `preferences repository persists amoled black mode and preserves existing preferences`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(app)

        repo1.setLongPressSpeed(2.5f)
        repo1.setAccentPreset(AccentPalettePreset.VIOLET_PULSE)
        repo1.setThemeMode(ThemeMode.AMOLED_BLACK)

        val saved = repo1.preferencesFlow.first()
        assertEquals(ThemeMode.AMOLED_BLACK, saved.themeMode)
        assertEquals(2.5f, saved.longPressSpeed)
        assertEquals(AccentPalettePreset.VIOLET_PULSE, saved.accentPreset)

        // Fresh repository instance simulates app restart
        val repo2 = PreferencesRepository(app)
        val reloaded = repo2.preferencesFlow.first()
        assertEquals(ThemeMode.AMOLED_BLACK, reloaded.themeMode)
        assertEquals(2.5f, reloaded.longPressSpeed)
        assertEquals(AccentPalettePreset.VIOLET_PULSE, reloaded.accentPreset)

        // Verify all 4 modes round-trip cleanly without breaking existing Light/Dark/System
        listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM, ThemeMode.AMOLED_BLACK).forEach { mode ->
            repo2.setThemeMode(mode)
            assertEquals(mode, repo2.preferencesFlow.first().themeMode)
        }
    }

    @Test
    fun `appearance settings screen displays four theme options and updates selection immediately`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.setThemeMode(ThemeMode.LIGHT)
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                SettingsDetailScreen(
                    category = SettingsCategory.APPEARANCE,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("appearance_theme_mode_group").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_light").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_dark").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_system").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_amoled_black").assertIsDisplayed()

        composeRule.onNodeWithText("Light").assertIsDisplayed()
        composeRule.onNodeWithText("Dark").assertIsDisplayed()
        composeRule.onNodeWithText("System Default").assertIsDisplayed()
        composeRule.onNodeWithText("AMOLED Black").assertIsDisplayed()

        composeRule.onNodeWithTag("theme_mode_amoled_black").performClick()
        composeRule.waitForIdle()

        runBlocking {
            kotlinx.coroutines.withTimeout(5_000) {
                while (repo.preferencesFlow.first().themeMode != ThemeMode.AMOLED_BLACK) {
                    kotlinx.coroutines.delay(25)
                }
            }
        }
        assertEquals(ThemeMode.AMOLED_BLACK, runBlocking { repo.preferencesFlow.first().themeMode })
    }

    @Test
    fun `floating bottom dock renders inside amoled black theme without regression`() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)
        var amoledActive = false

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                amoledActive = LocalIsAmoledBlack.current
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = { selected = it },
                    reducedMotion = true
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue(amoledActive)
        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_item_music_player").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        assertFalse(selected == DockDestination.VIDEO_PLAYER)
    }
}
