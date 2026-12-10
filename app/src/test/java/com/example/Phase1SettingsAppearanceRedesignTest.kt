package com.example

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AppLauncherIcon
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.NewVideoLabelPolicy
import com.example.data.model.SettingsCategory
import com.example.data.model.ThemeMode
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.data.model.VideoItem
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.VideoRowCard
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VishPlayerTheme
import com.example.util.ThumbnailStrategyMath
import com.example.util.VideoThumbnailEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
@Config(sdk = [34])
class Phase1SettingsAppearanceRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `settings home displays compact expressive grid categories and routes cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = LibraryViewModel(app)
        val opened = mutableListOf<SettingsCategory>()
        var backClicks = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { backClicks++ },
                    onOpenCategory = { opened += it },
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_back_button").assertIsDisplayed().performClick()
        assertEquals(1, backClicks)

        composeRule.onNodeWithTag("settings_category_appearance").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_root_list")
            .performScrollToNode(hasTestTag("settings_category_player"))
        composeRule.onNodeWithTag("settings_category_player").assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("settings_root_list")
            .performScrollToNode(hasTestTag("settings_category_about"))
        composeRule.onNodeWithTag("settings_category_about").assertIsDisplayed().performClick()

        assertEquals(
            listOf(SettingsCategory.APPEARANCE, SettingsCategory.PLAYER, SettingsCategory.ABOUT),
            opened
        )
    }

    @Test
    fun `liquid glass toggle reveals and hides 7 customization controls while preserving saved settings`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        val customGlass = LiquidGlassConfig(
            frost = 20f,
            backdropOpacity = 0.62f,
            refractionEdgeWidth = 0.42f,
            refractionStrength = 1.35f,
            depthEffect = false,
            chromaticAberration = false,
            glassGlow = false
        )
        runBlocking {
            repo.updateLiquidGlassConfig(customGlass)
            repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        }

        val viewModel = LibraryViewModel(app)
        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = viewModel.uiState.value.preferences.globalAppearanceMode,
                liquidGlassConfig = viewModel.uiState.value.preferences.liquidGlassConfig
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

        val list = composeRule.onNodeWithTag("settings_detail_appearance")

        // When Liquid Glass is ON, customization panels and all 7 controls exist
        composeRule.onNodeWithTag("liquid_glass_master_switch").assertIsDisplayed().assertIsOn()
        composeRule.onNodeWithTag("glass_live_preview").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("glass_customization_panel"))
        composeRule.onNodeWithTag("glass_customization_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("glass_frost_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("glass_opacity_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("glass_refraction_edge_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("glass_refraction_strength_slider").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("glass_effects_panel"))
        composeRule.onNodeWithTag("glass_depth_switch").assertIsDisplayed().assertIsOff()
        composeRule.onNodeWithTag("glass_chromatic_switch").assertIsDisplayed().assertIsOff()
        composeRule.onNodeWithTag("glass_glow_switch").assertIsDisplayed().assertIsOff()

        // Scroll back to master toggle and turn Liquid Glass OFF -> switches to Material 3 and hides Glass controls
        list.performScrollToNode(hasTestTag("liquid_glass_master_switch"))
        composeRule.onNodeWithTag("liquid_glass_master_switch").performClick()
        composeRule.waitForIdle()
        runBlocking {
            withTimeout(5_000) {
                while (viewModel.uiState.value.preferences.globalAppearanceMode != GlobalAppearanceMode.MATERIAL_3) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("liquid_glass_master_switch").assertIsOff()
        composeRule.onNodeWithTag("glass_customization_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("glass_effects_panel").assertDoesNotExist()

        // All 7 saved Glass preferences must remain intact in DataStore!
        val reloaded = runBlocking { PreferencesRepository(app).preferencesFlow.first() }
        assertEquals(GlobalAppearanceMode.MATERIAL_3, reloaded.globalAppearanceMode)
        assertEquals(20f, reloaded.liquidGlassConfig.frost, 0.01f)
        assertEquals(0.62f, reloaded.liquidGlassConfig.backdropOpacity, 0.01f)
        assertEquals(0.42f, reloaded.liquidGlassConfig.refractionEdgeWidth, 0.01f)
        assertEquals(1.35f, reloaded.liquidGlassConfig.refractionStrength, 0.01f)
        assertFalse(reloaded.liquidGlassConfig.depthEffect)
        assertFalse(reloaded.liquidGlassConfig.chromaticAberration)
        assertFalse(reloaded.liquidGlassConfig.glassGlow)
    }

    @Test
    fun `all 7 liquid glass settings live-affect resolved glass surface visuals`() {
        var lowGlass: DockResolvedVisuals? = null
        var highGlass: DockResolvedVisuals? = null

        val appearance = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.85f,
            lengthFraction = 0.92f,
            cornerRadiusDp = 24,
            glassBlurDp = 16f
        )

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS,
                liquidGlassConfig = LiquidGlassConfig(
                    frost = 4f,
                    backdropOpacity = 0.40f,
                    refractionEdgeWidth = 0.14f,
                    refractionStrength = 0.25f,
                    depthEffect = false,
                    chromaticAberration = false,
                    glassGlow = false
                )
            ) {
                lowGlass = rememberDockResolvedVisuals(
                    appearance = appearance,
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS,
                liquidGlassConfig = LiquidGlassConfig(
                    frost = 22f,
                    backdropOpacity = 0.96f,
                    refractionEdgeWidth = 0.46f,
                    refractionStrength = 1.45f,
                    depthEffect = true,
                    chromaticAberration = true,
                    glassGlow = true
                )
            ) {
                highGlass = rememberDockResolvedVisuals(
                    appearance = appearance,
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
        }
        composeRule.waitForIdle()

        val low = requireNotNull(lowGlass)
        val high = requireNotNull(highGlass)
        assertTrue(high.blurRadiusDp > low.blurRadiusDp)
        assertTrue(high.containerColor.alpha > low.containerColor.alpha)
        assertTrue(high.refractionEdgeWidth > low.refractionEdgeWidth)
        assertTrue(high.refractionStrength > low.refractionStrength)
        assertFalse(low.depthEffectEnabled)
        assertTrue(high.depthEffectEnabled)
        assertFalse(low.chromaticAberrationEnabled)
        assertTrue(high.chromaticAberrationEnabled)
        assertFalse(low.glassGlowEnabled)
        assertTrue(high.glassGlowEnabled)
        assertEquals(0f, low.glassSheenTopColor.alpha, 0.001f)
        assertTrue(high.glassSheenTopColor.alpha > 0f)
    }

    @Test
    fun `theme selection, new video labels, thumbnails, and haptics persist cleanly`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(app)

        repo1.setThemeMode(ThemeMode.AMOLED_BLACK)
        repo1.setDynamicColor(false)
        repo1.setAccentPreset(AccentPalettePreset.AMBER_GOLD)
        repo1.setReducedMotion(true)
        repo1.setShowNewVideoLabel(true)
        repo1.setNewVideoLabelDays(14)
        repo1.setShowVideoThumbnails(false)
        repo1.setThumbnailGeneratorMode(ThumbnailGeneratorMode.NATIVE_FALLBACK_ONLY)
        repo1.setThumbnailGenerationStrategy(ThumbnailGenerationStrategy.MIDPOINT)
        repo1.setTapThumbnailToSelect(true)
        repo1.setShowNetworkThumbnails(true)
        repo1.setHapticsEnabled(false)

        val reloaded = PreferencesRepository(app).preferencesFlow.first()
        assertEquals(ThemeMode.AMOLED_BLACK, reloaded.themeMode)
        assertFalse(reloaded.dynamicColor)
        assertEquals(AccentPalettePreset.AMBER_GOLD, reloaded.accentPreset)
        assertTrue(reloaded.reducedMotion)
        assertTrue(reloaded.showNewVideoLabel)
        assertEquals(14, reloaded.newVideoLabelDays)
        assertFalse(reloaded.showVideoThumbnails)
        assertEquals(ThumbnailGeneratorMode.NATIVE_FALLBACK_ONLY, reloaded.thumbnailGeneratorMode)
        assertEquals(ThumbnailGenerationStrategy.MIDPOINT, reloaded.thumbnailGenerationStrategy)
        assertTrue(reloaded.tapThumbnailToSelect)
        assertTrue(reloaded.showNetworkThumbnails)
        assertFalse(reloaded.hapticsEnabled)
    }

    @Test
    fun `new video label policy shows NEW only on unplayed videos within configured days`() {
        val nowSec = 1_750_000_000L
        val twoDaysAgo = nowSec - (2L * 86_400L)
        val tenDaysAgo = nowSec - (10L * 86_400L)

        val recentUnplayed = VideoItem(
            uri = "content://media/video/1",
            title = "Recent Clip",
            folderId = "folder_1",
            folderName = "Movies",
            dateAddedSec = twoDaysAgo,
            hasBeenPlayed = false,
            lastPositionMs = 0L
        )
        val recentPlayedByFlag = recentUnplayed.copy(uri = "content://media/video/2", hasBeenPlayed = true)
        val recentPlayedByPos = recentUnplayed.copy(uri = "content://media/video/3", lastPositionMs = 5_000L)
        val oldUnplayed = recentUnplayed.copy(uri = "content://media/video/4", dateAddedSec = tenDaysAgo)

        assertTrue(NewVideoLabelPolicy.shouldShowNewLabel(recentUnplayed, showNewVideoLabel = true, newVideoLabelDays = 7, nowEpochSec = nowSec))
        assertFalse(NewVideoLabelPolicy.shouldShowNewLabel(recentUnplayed, showNewVideoLabel = false, newVideoLabelDays = 7, nowEpochSec = nowSec))
        assertFalse(NewVideoLabelPolicy.shouldShowNewLabel(recentPlayedByFlag, showNewVideoLabel = true, newVideoLabelDays = 7, nowEpochSec = nowSec))
        assertFalse(NewVideoLabelPolicy.shouldShowNewLabel(recentPlayedByPos, showNewVideoLabel = true, newVideoLabelDays = 7, nowEpochSec = nowSec))
        assertFalse(NewVideoLabelPolicy.shouldShowNewLabel(oldUnplayed, showNewVideoLabel = true, newVideoLabelDays = 7, nowEpochSec = nowSec))
        assertTrue(NewVideoLabelPolicy.shouldShowNewLabel(oldUnplayed, showNewVideoLabel = true, newVideoLabelDays = 14, nowEpochSec = nowSec))
    }

    @Test
    fun `thumbnail strategy math computes Smart 36 percent, Early 1_5s, and Midpoint 50 percent`() {
        val durationMs = 100_000L // 100s
        assertEquals(36_000L, ThumbnailStrategyMath.computeFrameTimeMs(durationMs, ThumbnailGenerationStrategy.SMART_EMBEDDED_36))
        assertEquals(1_500L, ThumbnailStrategyMath.computeFrameTimeMs(durationMs, ThumbnailGenerationStrategy.EARLY_FRAME))
        assertEquals(50_000L, ThumbnailStrategyMath.computeFrameTimeMs(durationMs, ThumbnailGenerationStrategy.MIDPOINT))
    }

    @Test
    fun `switching thumbnail generator clears thumbnail cache and bumps cache epoch`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.setThumbnailGeneratorMode(ThumbnailGeneratorMode.ANDROID_FIRST)
        val viewModel = LibraryViewModel(app)

        // Seed cache with a synthetic bitmap
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.RGB_565)
        VideoThumbnailEngine.putCachedForTest("synthetic_key", bmp)
        assertTrue(VideoThumbnailEngine.getCachedCountForTest() >= 1)
        val initialClearCount = VideoThumbnailEngine.getCacheClearCountForTest()
        val initialEpoch = viewModel.uiState.value.thumbnailCacheEpoch

        viewModel.setThumbnailGeneratorMode(ThumbnailGeneratorMode.NATIVE_FALLBACK_ONLY)
        withTimeout(5_000) {
            while (viewModel.uiState.value.thumbnailCacheEpoch == initialEpoch) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }

        assertEquals(0, VideoThumbnailEngine.getCachedCountForTest())
        assertTrue(VideoThumbnailEngine.getCacheClearCountForTest() > initialClearCount)
        assertTrue(viewModel.uiState.value.thumbnailCacheEpoch > initialEpoch)
    }

    @Test
    fun `video row card displays NEW badge and routes thumbnail tap to selection instead of playback`() {
        val sampleVideo = VideoItem(
            uri = "content://media/video/42",
            title = "Holiday Movie",
            folderId = "folder_2",
            folderName = "Trips",
            durationMs = 120_000L,
            width = 1920,
            height = 1080,
            extension = "MP4"
        )
        var playClicks = 0
        var thumbSelectClicks = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                VideoRowCard(
                    video = sampleVideo,
                    showNewLabel = true,
                    showThumbnails = false,
                    onClick = { playClicks++ },
                    onThumbnailClick = { thumbSelectClicks++ }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("video_new_badge_Holiday Movie", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("NEW", useUnmergedTree = true).assertIsDisplayed()

        // Tapping thumbnail selects instead of playing
        composeRule.onNodeWithTag("video_thumbnail_Holiday Movie").performClick()
        assertEquals(1, thumbSelectClicks)
        assertEquals(0, playClicks)

        // Tapping row text plays normally
        composeRule.onNodeWithText("Holiday Movie", useUnmergedTree = true).performClick()
        assertEquals(1, playClicks)
    }

    @Test
    fun `appearance screen displays all four theme options in one row plus thumbnails and haptics controls`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
            repo.setThemeMode(ThemeMode.SYSTEM)
            repo.setShowVideoThumbnails(true)
            repo.setShowNewVideoLabel(true)
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false, amoledBlack = false) {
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

        val list = composeRule.onNodeWithTag("settings_detail_appearance")
        list.performScrollToNode(hasTestTag("appearance_theme_mode_group"))
        composeRule.onNodeWithTag("theme_mode_light").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_system").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("theme_mode_dark").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_mode_amoled_black").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("haptics_enabled_switch"))
        composeRule.onNodeWithTag("haptics_enabled_switch").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("new_video_label_switch"))
        composeRule.onNodeWithTag("new_video_label_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("new_video_days_7").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("show_video_thumbnails_switch"))
        composeRule.onNodeWithTag("show_video_thumbnails_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("thumb_gen_android_first").assertIsDisplayed()
        composeRule.onNodeWithTag("thumb_gen_native_fallback_only").assertIsDisplayed()
        composeRule.onNodeWithTag("thumb_strategy_smart_embedded_36").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("tap_thumbnail_to_select_switch"))
        composeRule.onNodeWithTag("tap_thumbnail_to_select_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("show_network_thumbnails_switch").assertIsDisplayed()
    }
}
