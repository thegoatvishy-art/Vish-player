package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.SubtitleSourceProvider
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.player.OnlineSubtitleClient
import com.example.player.OnlineSubtitleSearchState
import com.example.player.PlayerViewModel
import com.example.player.SubtitleLanguageCatalog
import com.example.player.SubtitleQueryCleaner
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.player.DualSubtitleOverlay
import com.example.ui.player.HsvColor
import com.example.ui.player.SubtitleColorMath
import com.example.ui.player.SubtitleColorProperty
import com.example.ui.player.VideoPlayerSubtitleWindow
import com.example.ui.theme.VishPlayerTheme
import com.example.util.BackupValidationResult
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitleSystemRedesignTest {

    @Before
    fun setUp() {
        PreferencesRepository.resetInstanceForTest()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        PreferencesRepository.resetInstanceForTest()
    }

    private fun <T> runWithMainLooperIdle(timeoutMs: Long = 8_000L, block: suspend () -> T): T = runBlocking {
        val deferred = CoroutineScope(Dispatchers.IO).async { block() }
        withTimeout(timeoutMs) {
            while (!deferred.isCompleted) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15L)
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        deferred.await()
    }

    private fun waitUntil(timeoutMs: Long = 8_000L, predicate: suspend () -> Boolean) {
        runWithMainLooperIdle(timeoutMs) {
            while (!predicate()) {
                delay(20L)
            }
        }
    }

    private fun createManagedViewModel(
        app: Application,
        fakeController: FakeVideoPlaybackController
    ): Pair<ViewModelStore, PlayerViewModel> {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return PlayerViewModel(app) { fakeController } as T
            }
        }
        val vm = ViewModelProvider(store, factory)[PlayerViewModel::class.java]
        return store to vm
    }

    @Test(timeout = 30_000)
    fun subtitleColorMath_hsvRgbArgbHexRoundTrip_andPropertyIsolation() {
        val sampleArgb = 0x25E31C77L
        val formatted = SubtitleColorMath.formatArgbHex(sampleArgb)
        assertEquals("#25E31C77", formatted)

        val parsed8 = SubtitleColorMath.parseHexColor("#25E31C77", fallbackAlpha = 255)
        assertEquals(sampleArgb, parsed8)

        val parsed6 = SubtitleColorMath.parseHexColor("#E31C77", fallbackAlpha = 0x25)
        assertEquals(sampleArgb, parsed6)

        val parsed3 = SubtitleColorMath.parseHexColor("#F0A", fallbackAlpha = 0x80)
        assertEquals(0x80FF00AAL, parsed3)

        assertNull(SubtitleColorMath.parseHexColor("#ZZZZZZ"))
        assertNull(SubtitleColorMath.parseHexColor("#12345"))

        // HSV <-> RGB <-> ARGB synchronization keeps alpha independent
        val hsv = SubtitleColorMath.argbToHsv(sampleArgb)
        val roundTripped = SubtitleColorMath.hsvToArgb(hsv)
        val origCh = SubtitleColorMath.argbToRgbChannels(sampleArgb)
        val rtCh = SubtitleColorMath.argbToRgbChannels(roundTripped)
        assertEquals(origCh.alpha, rtCh.alpha)
        assertTrue(kotlin.math.abs(origCh.red - rtCh.red) <= 1)
        assertTrue(kotlin.math.abs(origCh.green - rtCh.green) <= 1)
        assertTrue(kotlin.math.abs(origCh.blue - rtCh.blue) <= 1)

        // Changing Hue/Sat/Val preserves Alpha identically
        val shifted = SubtitleColorMath.hsvToArgb(HsvColor(210f, 0.75f, 0.90f, hsv.alpha))
        assertEquals(origCh.alpha, SubtitleColorMath.argbToRgbChannels(shifted).alpha)

        // Property-isolated mutations & property-only Reset
        val base = SubtitleStyleConfig.DefaultPrimary
        val withText = SubtitleColorMath.applyPropertyArgb(base, SubtitleColorProperty.TEXT, 0xCC11EE55L)
        assertEquals(0xCC11EE55L, withText.textColorArgb)
        assertEquals(base.shadowColorArgb, withText.shadowColorArgb)
        assertEquals(base.backgroundColorArgb, withText.backgroundColorArgb)
        assertEquals(base.backgroundOpacity, withText.backgroundOpacity, 0.001f)

        val withShadow = SubtitleColorMath.applyPropertyArgb(withText, SubtitleColorProperty.SHADOW, 0x88FF0022L)
        assertEquals(0xCC11EE55L, withShadow.textColorArgb)
        assertEquals(0x88FF0022L, withShadow.shadowColorArgb)
        assertEquals(base.backgroundColorArgb, withShadow.backgroundColorArgb)

        val withBg = SubtitleColorMath.applyPropertyArgb(withShadow, SubtitleColorProperty.BACKGROUND, 0x40112233L)
        assertEquals(0xCC11EE55L, withBg.textColorArgb)
        assertEquals(0x88FF0022L, withBg.shadowColorArgb)
        assertEquals(0xFF112233L, withBg.backgroundColorArgb)
        assertEquals(0x40 / 255f, withBg.backgroundOpacity, 0.005f)

        // Reset ONLY Shadow -> Text and Background MUST remain customized!
        val shadowReset = SubtitleColorMath.resetPropertyToDefault(withBg, SubtitleSlot.PRIMARY, SubtitleColorProperty.SHADOW)
        assertEquals(SubtitleStyleConfig.DefaultPrimary.shadowColorArgb, shadowReset.shadowColorArgb)
        assertEquals(SubtitleStyleConfig.DefaultPrimary.shadowIntensity, shadowReset.shadowIntensity, 0.001f)
        assertEquals(0xCC11EE55L, shadowReset.textColorArgb)
        assertEquals(0xFF112233L, shadowReset.backgroundColorArgb)
        assertEquals(0x40 / 255f, shadowReset.backgroundOpacity, 0.005f)
    }

    @Test(timeout = 30_000)
    fun primaryAndSecondaryStyles_persistShadowAndColorsIndependently_andBackupRoundTrip() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)

        val customPrimary = SubtitleStyleConfig(
            textColorArgb = 0xE6FF66B2L,
            fontSizeSp = 24f,
            backgroundColorArgb = 0xFF102030L,
            backgroundOpacity = 0.45f,
            edgeStyle = SubtitleEdgeStyle.SHADOW,
            verticalPositionFraction = 0.88f,
            shadowColorArgb = 0xCC00FFEE,
            shadowIntensity = 0.85f
        )
        val customSecondary = SubtitleStyleConfig(
            textColorArgb = 0xCC80D8FFL,
            fontSizeSp = 16f,
            backgroundColorArgb = 0xFF331122L,
            backgroundOpacity = 0.30f,
            edgeStyle = SubtitleEdgeStyle.OUTLINE,
            verticalPositionFraction = 0.74f,
            shadowColorArgb = 0xAAFF9900L,
            shadowIntensity = 0.35f
        )

        runWithMainLooperIdle {
            repo.setSubtitleStyle(SubtitleSlot.PRIMARY, customPrimary)
            repo.setSubtitleStyle(SubtitleSlot.SECONDARY, customSecondary)
        }

        val loaded = runWithMainLooperIdle { repo.preferencesFlow.first() }
        assertEquals(customPrimary, loaded.primarySubtitleStyle)
        assertEquals(customSecondary, loaded.secondarySubtitleStyle)
        assertNotEquals(loaded.primarySubtitleStyle.textColorArgb, loaded.secondarySubtitleStyle.textColorArgb)
        assertNotEquals(loaded.primarySubtitleStyle.shadowColorArgb, loaded.secondarySubtitleStyle.shadowColorArgb)
        assertNotEquals(loaded.primarySubtitleStyle.shadowIntensity, loaded.secondarySubtitleStyle.shadowIntensity)

        val json = SettingsBackupManager.exportToJson(loaded)
        val validation = SettingsBackupManager.parseAndValidate(json)
        assertTrue(validation is BackupValidationResult.Valid)
        val restored = (validation as BackupValidationResult.Valid).restoredPreferences
        assertEquals(customPrimary, restored.primarySubtitleStyle)
        assertEquals(customSecondary, restored.secondarySubtitleStyle)
    }

    @Test(timeout = 30_000)
    fun onlineSubtitleClient_queryCleaning_parsers_archiveExtraction_andHonestProviderNotes() {
        assertEquals(
            "Inception 2010",
            SubtitleQueryCleaner.extractCleanQuery("Inception.2010.1080p.BluRay.x264-SPARKS.mkv")
        )
        assertEquals(
            "Dune Part Two",
            SubtitleQueryCleaner.extractCleanQuery("[SubsPlease] Dune.Part.Two (2024) 4K HDR.mp4")
        )

        val sampleOsJson = """
            [
              {
                "IDSubtitleFile": "99123",
                "SubFileName": "Inception.2010.English.srt",
                "MovieName": "Inception",
                "MovieReleaseName": "Inception.2010.BluRay",
                "LanguageName": "English",
                "ISO639": "en",
                "SubFormat": "srt",
                "SubDownloadsCnt": "1420",
                "SubDownloadLink": "https://dl.opensubtitles.org/en/download/src-api/vrf-1/file/99123.gz"
              }
            ]
        """.trimIndent()
        val osResults = OnlineSubtitleClient.parseOpenSubtitlesJson(
            sampleOsJson,
            SubtitleLanguageCatalog.findByCode("en")
        )
        assertEquals(1, osResults.size)
        assertEquals("Inception.2010.English.srt", osResults[0].title)
        assertEquals(SubtitleSourceProvider.OPENSUBTITLES, osResults[0].provider)
        assertEquals(1420, osResults[0].downloadCount)

        val samplePodXml = """
            <results>
              <subtitle>
                <pid>abc123</pid>
                <title>Interstellar</title>
                <release>Interstellar.2014.1080p</release>
                <language>hi</language>
                <languageName>Hindi</languageName>
                <downloads>530</downloads>
              </subtitle>
            </results>
        """.trimIndent()
        val podResults = OnlineSubtitleClient.parsePodnapisiXml(
            samplePodXml,
            SubtitleLanguageCatalog.findByCode("hi")
        )
        assertEquals(1, podResults.size)
        assertEquals("Interstellar.2014.1080p", podResults[0].title)
        assertEquals(SubtitleSourceProvider.PODNAPISI, podResults[0].provider)
        assertEquals("Hindi", podResults[0].languageName)

        // GZIP extraction
        val srtBody = "1\n00:00:01,000 --> 00:00:04,000\nHello from GZIP\n"
        val gzBytes = ByteArrayOutputStream().use { out ->
            GZIPOutputStream(out).use { it.write(srtBody.toByteArray(Charsets.UTF_8)) }
            out.toByteArray()
        }
        val (gzName, gzText) = OnlineSubtitleClient.extractSubtitleContent(gzBytes, "Movie", "srt")
        assertEquals("Movie.srt", gzName)
        assertTrue(gzText.contains("Hello from GZIP"))

        // ZIP extraction
        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("nested/track_hi.srt"))
                zos.write("1\n00:00:01,000 --> 00:00:04,000\nNamaste\n".toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            out.toByteArray()
        }
        val (zipName, zipText) = OnlineSubtitleClient.extractSubtitleContent(zipBytes, "Archive", "srt")
        assertEquals("track_hi.srt", zipName)
        assertTrue(zipText.contains("Namaste"))

        // Honest reporting when SubDL (requires API key) is the only enabled online provider -> NO fake results
        val subdlOnlyOutcome = runWithMainLooperIdle {
            OnlineSubtitleClient.search(
                query = "Inception",
                languageCode = "en",
                enabledProviders = listOf(SubtitleSourceProvider.SUBDL)
            )
        }
        assertTrue(subdlOnlyOutcome.results.isEmpty())
        assertTrue(subdlOnlyOutcome.providerNotes.any { it.contains("SubDL", ignoreCase = true) })
    }

    @Test(timeout = 30_000)
    fun playerViewModel_primaryAndSecondarySubtitles_remainStrictlyIndependent() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/Matrix.1999.1080p.mkv", "Matrix.1999.1080p.mkv", isOnline = false)
            waitUntil { fakeController.lastPreparedRequest != null }

            val primarySrt = "1\n00:00:00,000 --> 00:00:10,000\nPrimary English Line\n"
            val secondarySrt = "1\n00:00:00,000 --> 00:00:10,000\nSecondary Hindi Line\n"

            assertTrue(vm.applyExternalSubtitleText(SubtitleSlot.PRIMARY, "local://p.srt", "p.srt", primarySrt))
            assertTrue(vm.applyExternalSubtitleText(SubtitleSlot.SECONDARY, "local://s.srt", "s.srt", secondarySrt))

            assertTrue(vm.uiState.value.primarySubtitleEnabled)
            assertTrue(vm.uiState.value.secondarySubtitleEnabled)
            assertEquals("p.srt", (vm.uiState.value.primarySubtitleSource as SubtitleSource.External).label)
            assertEquals("s.srt", (vm.uiState.value.secondarySubtitleSource as SubtitleSource.External).label)

            // Replace PRIMARY only -> SECONDARY MUST stay intact
            val newPrimarySrt = "1\n00:00:00,000 --> 00:00:10,000\nUpdated Primary\n"
            assertTrue(vm.applyExternalSubtitleText(SubtitleSlot.PRIMARY, "online://p2.srt", "p2.srt", newPrimarySrt))
            assertEquals("p2.srt", (vm.uiState.value.primarySubtitleSource as SubtitleSource.External).label)
            assertEquals("s.srt", (vm.uiState.value.secondarySubtitleSource as SubtitleSource.External).label)

            // Disable SECONDARY only -> PRIMARY MUST remain active
            vm.setSubtitleEnabled(SubtitleSlot.SECONDARY, false)
            assertTrue(vm.uiState.value.primarySubtitleEnabled)
            assertFalse(vm.uiState.value.secondarySubtitleEnabled)

            // Independent style updates
            val pStyle = vm.uiState.value.primarySubtitleStyle.copy(
                textColorArgb = 0xFF00FF88L,
                shadowColorArgb = 0xBB112233L,
                shadowIntensity = 0.9f
            )
            vm.updateSubtitleStyle(SubtitleSlot.PRIMARY, pStyle)
            assertEquals(0xFF00FF88L, vm.uiState.value.primarySubtitleStyle.textColorArgb)
            assertNotEquals(0xFF00FF88L, vm.uiState.value.secondarySubtitleStyle.textColorArgb)

            // Sync offset preserved independently
            vm.adjustSubtitleDelay(SubtitleSlot.PRIMARY, 250L)
            vm.adjustSubtitleDelay(SubtitleSlot.SECONDARY, -300L)
            assertEquals(250L, vm.uiState.value.primarySubtitleDelayMs)
            assertEquals(-300L, vm.uiState.value.secondarySubtitleDelayMs)

            val repo = PreferencesRepository.getInstance(app)
            waitUntil { repo.preferencesFlow.first().primarySubtitleStyle.textColorArgb == 0xFF00FF88L }
        } finally {
            vm.stopBackgroundPlayback()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitleSystemRedesignComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test(timeout = 30_000)
    fun subtitleWindow_navigation_colorPickerModes_propertyIsolation_andMaterialLiquidRendering() {
        var appearance by mutableStateOf(
            DockSurfaceAppearance.DefaultPlayerControls.copy(
                style = DockVisualStyle.MATERIAL_3,
                followsGlobalAppearance = false
            )
        )
        var primaryStyle by mutableStateOf(SubtitleStyleConfig.DefaultPrimary)
        var secondaryStyle by mutableStateOf(SubtitleStyleConfig.DefaultSecondary)
        var primaryEnabled by mutableStateOf(true)
        var secondaryEnabled by mutableStateOf(true)
        var externalRequestedSlot: SubtitleSlot? = null
        var searchState by mutableStateOf(OnlineSubtitleSearchState(query = "Inception", languageCode = "en"))
        var dismissed = false

        val embeddedTracks = listOf(
            SubtitleTrackInfo(0, 1, "sub1", "English (SDH)", "en", "text/x-ssa", isSelected = true),
            SubtitleTrackInfo(0, 2, "sub2", "Hindi", "hi", "application/x-subrip", isSelected = false)
        )

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                accentPreset = AccentPalettePreset.CYBER
            ) {
                val visuals = rememberDockResolvedVisuals(
                    appearance = appearance,
                    m3BaseColor = Color(0xFF1D2025),
                    m3BorderColor = Color.Transparent,
                    m3ShadowElevation = 0.dp,
                    m3TonalElevation = 0.dp,
                    glassTintColor = MaterialTheme.colorScheme.primary,
                    isOnDarkMediaBackdrop = true
                )
                Box(modifier = Modifier.size(width = 840.dp, height = 600.dp)) {
                    DualSubtitleOverlay(
                        primaryEnabled = primaryEnabled,
                        primaryText = "Primary live subtitle line",
                        primaryStyle = primaryStyle,
                        secondaryEnabled = secondaryEnabled,
                        secondaryText = "Secondary live subtitle line",
                        secondaryStyle = secondaryStyle,
                        isControlsLocked = false,
                        onUpdateVerticalPosition = { _, _ -> },
                        modifier = Modifier.fillMaxSize()
                    )

                    VideoPlayerSubtitleWindow(
                        visible = true,
                        controlsAppearance = appearance,
                        controlsVisuals = visuals,
                        reducedMotion = true,
                        embeddedTracks = embeddedTracks,
                        primaryEnabled = primaryEnabled,
                        primarySource = SubtitleSource.Embedded(0, 1, "English (SDH)", "en"),
                        primaryDelayMs = 0L,
                        primaryStyle = primaryStyle,
                        secondaryEnabled = secondaryEnabled,
                        secondarySource = SubtitleSource.Embedded(0, 2, "Hindi", "hi"),
                        secondaryDelayMs = 0L,
                        secondaryStyle = secondaryStyle,
                        customFontName = null,
                        defaultOnlineQuery = "Inception",
                        onlineSearchState = searchState,
                        onToggleEnabled = { slot, en ->
                            if (slot == SubtitleSlot.PRIMARY) primaryEnabled = en else secondaryEnabled = en
                        },
                        onSelectEmbedded = { _, _ -> },
                        onLoadExternal = { slot -> externalRequestedSlot = slot },
                        onClearSlot = {},
                        onAdjustDelay = { _, _ -> },
                        onResetDelay = {},
                        onUpdateStyle = { slot, style ->
                            if (slot == SubtitleSlot.PRIMARY) primaryStyle = style else secondaryStyle = style
                        },
                        onResetStyle = { slot ->
                            if (slot == SubtitleSlot.PRIMARY) {
                                primaryStyle = SubtitleStyleConfig.DefaultPrimary
                            } else {
                                secondaryStyle = SubtitleStyleConfig.DefaultSecondary
                            }
                        },
                        onUpdateOnlineQuery = { q -> searchState = searchState.copy(query = q) },
                        onSelectOnlineLanguage = { lang -> searchState = searchState.copy(languageCode = lang) },
                        onTriggerOnlineSearch = { _, _ -> },
                        onSelectOnlineResult = { _, _ -> },
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        // 1. Floating window + 3 navigation pills + live DualSubtitleOverlay displayed
        composeRule.onNodeWithTag("video_subtitle_floating_window").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_three_pill_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_pill_subtitle").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_pill_secondary").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_pill_search_online").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_primary_box").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_secondary_box").assertIsDisplayed()

        // 2. Primary action toolbar -> External button targets PRIMARY
        composeRule.onNodeWithTag("subtitle_primary_action_add_external").performScrollTo().performClick()
        assertEquals(SubtitleSlot.PRIMARY, externalRequestedSlot)

        // 3. Switch to Secondary pill -> External button targets SECONDARY
        composeRule.onNodeWithTag("subtitle_pill_secondary").performClick()
        composeRule.onNodeWithTag("subtitle_secondary_action_add_external").performScrollTo().performClick()
        assertEquals(SubtitleSlot.SECONDARY, externalRequestedSlot)

        // 4. Open Secondary Search Online -> Language selector works -> Back returns cleanly to Secondary
        composeRule.onNodeWithTag("subtitle_secondary_action_search_online").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_online_search_page").assertIsDisplayed()
        composeRule.onNodeWithTag("online_search_language_button").performClick()
        composeRule.onNodeWithTag("online_lang_hi").performScrollTo().performClick()
        assertEquals("hi", searchState.languageCode)
        composeRule.onNodeWithTag("subtitle_window_back").performClick()
        composeRule.onNodeWithTag("subtitle_manage_page_secondary").assertIsDisplayed()

        // 5. Switch to Primary -> Open Primary Subtitle Editor -> Open Advanced Color Picker
        composeRule.onNodeWithTag("subtitle_pill_subtitle").performClick()
        composeRule.onNodeWithTag("subtitle_primary_action_edit").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_editor_page_primary").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_editor_color_button").performClick()

        // 6. Verify Color Picker Picker/Wheel/Sliders modes, HEX entry, Transparency, Shadow Intensity visibility
        composeRule.onNodeWithTag("color_picker_sv_area").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_picker_hue_bar").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("selected_color_checkerboard_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_transparency_slider").performScrollTo().assertIsDisplayed()
        // Shadow Intensity MUST be hidden while Text is selected
        composeRule.onNodeWithTag("shadow_intensity_slider").assertDoesNotExist()

        // Enter ARGB HEX #25E31C77 -> updates Primary Text color live WITHOUT altering Secondary or Shadow
        composeRule.onNodeWithTag("selected_color_hex_input").performScrollTo().performTextReplacement("#25E31C77")
        composeRule.waitForIdle()
        assertEquals(0x25E31C77L, primaryStyle.textColorArgb)
        assertEquals(SubtitleStyleConfig.DefaultSecondary.textColorArgb, secondaryStyle.textColorArgb)

        // Switch to Shadow -> Shadow Intensity appears ONLY now!
        composeRule.onNodeWithTag("color_prop_shadow").performScrollTo().performClick()
        composeRule.onNodeWithTag("shadow_intensity_slider").performScrollTo().assertIsDisplayed()

        // Switch to Background -> Shadow Intensity disappears again!
        composeRule.onNodeWithTag("color_prop_background").performScrollTo().performClick()
        composeRule.onNodeWithTag("shadow_intensity_slider").assertDoesNotExist()

        // Switch to Wheel & Sliders modes
        composeRule.onNodeWithTag("color_mode_wheel").performScrollTo().performClick()
        composeRule.onNodeWithTag("color_picker_wheel_canvas").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_mode_sliders").performScrollTo().performClick()
        composeRule.onNodeWithTag("color_slider_hue").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_slider_red").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_slider_alpha").performScrollTo().assertIsDisplayed()

        // Switch to Text & press Reset -> resets ONLY Primary Text, keeps Secondary untouched
        composeRule.onNodeWithTag("color_prop_text").performScrollTo().performClick()
        composeRule.onNodeWithTag("color_prop_reset").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleStyleConfig.DefaultPrimary.textColorArgb, primaryStyle.textColorArgb)

        // 7. Live switch to Liquid Glass mode renders cleanly without crash
        composeRule.runOnIdle {
            appearance = appearance.copy(style = DockVisualStyle.GLASS)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_subtitle_floating_window").assertIsDisplayed()

        // 8. Nested Back navigation returns Color Picker -> Editor -> Root without closing window
        composeRule.onNodeWithTag("subtitle_window_back").performClick()
        composeRule.onNodeWithTag("subtitle_editor_page_primary").assertIsDisplayed()
        assertFalse(dismissed)

        composeRule.onNodeWithTag("subtitle_window_back").performClick()
        composeRule.onNodeWithTag("subtitle_manage_page_primary").assertIsDisplayed()
        assertFalse(dismissed)

        // 9. Close button closes the window cleanly
        composeRule.onNodeWithTag("subtitle_window_close").performClick()
        assertTrue(dismissed)
    }
}
