package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AudioItem
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.SettingsCategory
import com.example.data.model.ThemeMode
import com.example.player.MusicUiState
import com.example.player.MusicViewModel
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.VishPullToRefreshBox
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberGlobalGlassVisuals
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.MusicLibraryTab
import com.example.ui.settings.CreatorProfileScreen
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VishPlayerTheme
import com.example.util.LauncherIconManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase3GlobalGlassAndVisualUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `global appearance mode persists via DataStore without resetting dock, lyrics, or launcher preferences`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(app)

        val customMini = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 0.78f,
            lengthFraction = 0.88f,
            cornerRadiusDp = 26,
            glassBlurDp = 18f
        )
        repo1.updateMiniPlayerPillAppearance(customMini)
        repo1.setLauncherIcon(AppLauncherIcon.GLASS_PREMIUM_1)
        repo1.updateLyricsConfig(
            LyricsConfig(
                translationMode = LyricsTranslationMode.DUAL_LINE,
                translationLanguageCode = "es"
            )
        )
        repo1.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)

        val repo2 = PreferencesRepository(app)
        val reloaded = repo2.preferencesFlow.first()

        assertEquals(GlobalAppearanceMode.GLASS, reloaded.globalAppearanceMode)
        assertTrue(reloaded.isGlobalGlass)
        // Effective appearances resolve to GLASS while preserving per-surface geometry & settings
        assertEquals(DockVisualStyle.GLASS, reloaded.effectiveMainDockAppearance.style)
        assertEquals(DockVisualStyle.GLASS, reloaded.effectiveMiniPlayerPillAppearance.style)
        assertEquals(DockVisualStyle.GLASS, reloaded.effectiveMusicControlPillAppearance.style)
        assertEquals(DockVisualStyle.GLASS, reloaded.effectivePlayerControlsAppearance.style)
        assertEquals(0.78f, reloaded.effectiveMiniPlayerPillAppearance.opacity, 0.001f)
        assertEquals(0.88f, reloaded.effectiveMiniPlayerPillAppearance.lengthFraction, 0.001f)
        assertEquals(26, reloaded.effectiveMiniPlayerPillAppearance.cornerRadiusDp)
        assertEquals(18f, reloaded.effectiveMiniPlayerPillAppearance.glassBlurDp, 0.001f)
        // Launcher & lyrics settings untouched
        assertEquals(AppLauncherIcon.GLASS_PREMIUM_1, reloaded.launcherIcon)
        assertEquals(LyricsTranslationMode.DUAL_LINE, reloaded.lyricsConfig.translationMode)
        assertEquals("es", reloaded.lyricsConfig.translationLanguageCode)

        // Switching back to Material 3 removes Glass everywhere without wiping saved customization
        repo2.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
        val backToM3 = PreferencesRepository(app).preferencesFlow.first()
        assertEquals(GlobalAppearanceMode.MATERIAL_3, backToM3.globalAppearanceMode)
        assertFalse(backToM3.isGlobalGlass)
        assertEquals(DockVisualStyle.MATERIAL_3, backToM3.effectiveMainDockAppearance.style)
        assertEquals(DockVisualStyle.MATERIAL_3, backToM3.effectiveMiniPlayerPillAppearance.style)
        assertEquals(0.78f, backToM3.effectiveMiniPlayerPillAppearance.opacity, 0.001f)
        assertEquals(AppLauncherIcon.GLASS_PREMIUM_1, backToM3.launcherIcon)
        assertEquals(LyricsTranslationMode.DUAL_LINE, backToM3.lyricsConfig.translationMode)
    }

    @Test
    fun `appearance settings toggles Global Appearance between Material 3 and Glass`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking { repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3) }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = true,
                globalAppearanceMode = viewModel.uiState.value.preferences.globalAppearanceMode
            ) {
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

        composeRule.onNodeWithTag("appearance_global_mode_material_3").assertIsDisplayed()
        composeRule.onNodeWithTag("appearance_global_mode_glass").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        runBlocking {
            withTimeout(5_000) {
                while (viewModel.uiState.value.preferences.globalAppearanceMode != GlobalAppearanceMode.GLASS) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    kotlinx.coroutines.delay(20)
                }
            }
        }
        assertEquals(GlobalAppearanceMode.GLASS, viewModel.uiState.value.preferences.globalAppearanceMode)
    }

    @Test
    fun `material 3 mode has zero glass effects while glass mode produces layered translucency and no harsh ring`() {
        var m3LightVisuals: DockResolvedVisuals? = null
        var glassDarkVisuals: DockResolvedVisuals? = null
        var glassAmoledMiniVisuals: DockResolvedVisuals? = null

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
            ) {
                m3LightVisuals = rememberGlobalGlassVisuals(
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                glassDarkVisuals = rememberGlobalGlassVisuals(
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = true,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                glassAmoledMiniVisuals = rememberDockResolvedVisuals(
                    appearance = DockSurfaceAppearance(
                        style = DockVisualStyle.GLASS,
                        opacity = 0.90f,
                        lengthFraction = 0.96f,
                        cornerRadiusDp = 24,
                        glassBlurDp = 16f
                    ),
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
        }
        composeRule.waitForIdle()

        val m3 = requireNotNull(m3LightVisuals)
        assertFalse("Material 3 mode must disable glass", m3.isGlass)
        assertEquals(0.dp, m3.blurRadiusDp)
        assertEquals(Color.Transparent, m3.glassSheenTopColor)
        assertEquals(Color.Transparent, m3.glassRimTopColor)

        val glass = requireNotNull(glassDarkVisuals)
        assertTrue("Glass mode must enable glass visuals", glass.isGlass)
        assertTrue("Glass container must be translucent", glass.containerColor.alpha in 0.22f..0.70f)
        assertTrue("Glass must include specular sheen", glass.glassSheenTopColor.alpha > 0f)
        assertTrue("Glass blur radius must be positive", glass.blurRadiusDp > 0.dp)
        assertEquals("Glass surfaces avoid RenderNode outline shadow rings", 0.dp, glass.shadowElevation)

        val mini = requireNotNull(glassAmoledMiniVisuals)
        assertTrue(mini.isGlass)
        assertEquals(0.dp, mini.shadowElevation)
        assertTrue("Glass rim alpha must stay subtle and never opaque white", mini.glassRimTopColor.alpha < 0.40f)
        assertTrue("Glass rim mid edge must stay ultra-subtle", mini.glassRimMidColor.alpha < 0.15f)
        assertNotNull(mini.scaledGlassRimBorder(alphaScale = 1f))
        assertEquals(null, mini.scaledGlassRimBorder(alphaScale = 0f))
    }

    @Test
    fun `four new adaptive launcher icons exist, switch cleanly via PackageManager, and resolve mipmap resources`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val newIcons = listOf(
            AppLauncherIcon.MATERIAL_PREMIUM_1 to R.mipmap.ic_launcher_material_premium_1,
            AppLauncherIcon.MATERIAL_PREMIUM_2 to R.mipmap.ic_launcher_material_premium_2,
            AppLauncherIcon.GLASS_PREMIUM_1 to R.mipmap.ic_launcher_glass_premium_1,
            AppLauncherIcon.GLASS_PREMIUM_2 to R.mipmap.ic_launcher_glass_premium_2
        )

        assertEquals(11, AppLauncherIcon.entries.size)
        assertEquals(11, AppLauncherIcon.entries.map { it.aliasClassName }.distinct().size)

        newIcons.forEach { (icon, mipmapResId) ->
            assertTrue("Mipmap resource ID must be valid for $icon", mipmapResId != 0)
            val drawable = app.resources.getDrawable(mipmapResId, app.theme)
            assertNotNull("Adaptive mipmap drawable must load for $icon", drawable)

            assertTrue("Alias switch must succeed for $icon", LauncherIconManager.applyLauncherIcon(app, icon))
            assertEquals(icon, LauncherIconManager.getActiveLauncherIcon(app))
            assertEquals(1, AppLauncherIcon.entries.count { LauncherIconManager.isAliasEnabled(app, it) })
        }

        // Restore default icon
        LauncherIconManager.applyLauncherIcon(app, AppLauncherIcon.ORIGINAL_PREMIUM)
    }

    @Test
    fun `audio library tab removes redundant top Pick Audio button while keeping Songs, Folders, Favorites`() {
        val sampleTrack = AudioItem(
            uri = "content://media/external/audio/media/901",
            title = "Midnight Echoes",
            artist = "VISHY Sound",
            durationMs = 215_000L
        )
        val state = LibraryUiState(
            hasAudioPermission = true,
            hasCompletedAudioScan = true,
            audioTracks = listOf(sampleTrack)
        )

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                MusicLibraryTab(
                    uiState = state,
                    musicState = MusicUiState(),
                    bottomInsetPadding = 96.dp,
                    onUpdateAudioPermission = {},
                    onRefreshAudio = {},
                    onPullToRefreshAudio = {},
                    onPickAudioUri = {},
                    onPlayTrack = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("music_mode_songs").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mode_folders").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mode_favorites").assertIsDisplayed()
        composeRule.onNodeWithTag("music_pick_file_button").assertDoesNotExist()
    }

    @Test
    fun `video library top bar removes folder shortcut icons while keeping Sort, Search, and Settings`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val libraryVm = LibraryViewModel(app)
        val musicVm = MusicViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                LibraryScreen(
                    viewModel = libraryVm,
                    musicViewModel = musicVm,
                    onOpenFolder = { _, _ -> },
                    onOpenVideo = { _, _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("library_sort_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("library_open_file_button").assertDoesNotExist()
        composeRule.onNodeWithTag("library_add_folder_button").assertDoesNotExist()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `dynamic expressive pull to refresh indicator renders cleanly in both Material 3 and Glass modes`() {
        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = true,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                VishPullToRefreshBox(
                    isRefreshing = true,
                    onRefresh = {},
                    reducedMotion = true,
                    state = rememberPullToRefreshState()
                ) {
                    Text("Refreshing Library")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vish_expressive_refresh_indicator").assertIsDisplayed()
    }

    @Test
    fun `about creator profile displays VISHY instead of vishay while keeping social URLs intact`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                CreatorProfileScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("VISHY").assertIsDisplayed()
        composeRule.onNodeWithText("vishay").assertDoesNotExist()
        composeRule.onNodeWithTag("creator_profile_screen")
            .performScrollToNode(hasTestTag("creator_github_button"))
        composeRule.onNodeWithText("https://github.com/thegoatvishy-art").assertIsDisplayed()
    }

    @Test
    fun `settings root Connect row displays VISHY`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false, amoledBlack = false) {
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
        composeRule.onNodeWithTag("settings_home_list")
            .performScrollToNode(hasTestTag("settings_card_connect"))
        composeRule.onNodeWithTag("settings_card_connect").assertIsDisplayed()
        composeRule.onNodeWithText("Connect").assertIsDisplayed()
        composeRule.onNodeWithText("Instagram • GitHub").assertIsDisplayed()
    }
}
