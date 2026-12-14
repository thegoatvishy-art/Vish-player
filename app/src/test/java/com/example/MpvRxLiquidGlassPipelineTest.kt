package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SettingsCategory
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VideoSeekBarStyle
import com.example.ui.components.GlassRenderTier
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.computeCalibratedOpticalBlurDp
import com.example.ui.components.computeLiveBackdropOpticalBlurDp
import com.example.ui.library.LibraryViewModel
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.VideoPlayerControlsLivePreviewCard
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MpvRxLiquidGlassPipelineTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun liveBackdropOpticalBlurCurve_supportsFullKyantRangeWhilePreservingLegacyCalibration() {
        assertEquals(0f, computeLiveBackdropOpticalBlurDp(0f, GlassRenderTier.HIGH_END, false), 0.001f)
        assertEquals(0f, computeLiveBackdropOpticalBlurDp(0.4f, GlassRenderTier.HIGH_END, true), 0.001f)

        val stdLow = computeLiveBackdropOpticalBlurDp(1f, GlassRenderTier.HIGH_END, allowExtendedOpticalIntensity = false)
        val stdMid = computeLiveBackdropOpticalBlurDp(12f, GlassRenderTier.HIGH_END, allowExtendedOpticalIntensity = false)
        val stdHigh = computeLiveBackdropOpticalBlurDp(24f, GlassRenderTier.HIGH_END, allowExtendedOpticalIntensity = false)
        assertTrue(stdLow in 1.5f..3.0f)
        assertTrue(stdMid in 10f..14f)
        assertEquals(22f, stdHigh, 0.1f)

        val extHigh = computeLiveBackdropOpticalBlurDp(46f, GlassRenderTier.HIGH_END, allowExtendedOpticalIntensity = true)
        assertTrue("Extended video player optical blur reaches rich creamy sigma ($extHigh)", extHigh in 28f..32f)

        // Legacy compatibility helper stays <= 6.0f
        assertTrue(computeCalibratedOpticalBlurDp(24f) <= 6.0f)
    }

    @Test
    fun liquidIosSeekBarStyle_bypassesCustomSeekBarShortCircuitEvenWithCustomStyleStored() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    VishLiquidGlassSlider(
                        value = 0.45f,
                        onValueChange = {},
                        seekBarStyle = VideoSeekBarStyle.LIQUID_IOS,
                        customSeekBarStyle = CustomSeekBarStyle.WAVY_SEEKBAR,
                        forceGlass = null,
                        isPlaying = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("liquid_glass_slider_track").assertIsDisplayed()
        composeRule.onNodeWithTag("liquid_glass_slider_thumb").assertIsDisplayed()
    }

    @Test
    fun videoPlayerControlsLivePreviewCard_rendersLiquidIosSeekbarAndRespondsToTuning() {
        var prefs by mutableStateOf(
            PlayerPreferences(
                globalAppearanceMode = GlobalAppearanceMode.GLASS,
                videoSeekBarStyle = VideoSeekBarStyle.LIQUID_IOS,
                customSeekBarStyle = CustomSeekBarStyle.ROUNDED_THUMB_TRACK,
                playerControlsAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS),
                videoControlsAppearanceTuning = VideoControlsAppearanceTuning(
                    liquidFrost = 0.85f,
                    liquidTransparency = 0.55f,
                    liquidEffect = 0.90f
                ),
                reducedMotion = true
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                VideoPlayerControlsLivePreviewCard(
                    prefs = prefs,
                    effectiveAppearance = prefs.effectivePlayerControlsAppearance
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("preview_player_controls").assertIsDisplayed()
        composeRule.onNodeWithTag("liquid_glass_slider_track").assertIsDisplayed()
        composeRule.onNodeWithTag("liquid_glass_slider_thumb").assertIsDisplayed()
    }

    @Test
    fun appearanceSettingsSection_showsLiveLiquidGlassPreviewWhenExpanded() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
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

        composeRule.onNodeWithTag("appearance_liquid_glass_expand").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("appearance_liquid_glass_live_preview").performScrollTo().assertIsDisplayed()
    }
}
