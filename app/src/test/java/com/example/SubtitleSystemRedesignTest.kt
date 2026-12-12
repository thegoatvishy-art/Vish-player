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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.DiscoveredSubtitleFont
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.DownloadedSubtitleItem
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleFontWeight
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.SubtitleSourceProvider
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTextAlignment
import com.example.data.model.SubtitleTrackInfo
import com.example.data.repository.SubtitleLibraryRepository
import com.example.player.OnlineSubtitleClient
import com.example.player.OnlineSubtitleResult
import com.example.player.OnlineSubtitleSearchState
import com.example.player.PlayerViewModel
import com.example.player.SubtitleFontScanner
import com.example.player.SubtitleLanguageCatalog
import com.example.player.SubtitleParser
import com.example.player.SubtitleQueryCleaner
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.library.LibraryViewModel
import com.example.ui.player.DualSubtitleOverlay
import com.example.ui.player.HsvColor
import com.example.ui.player.SubtitleColorMath
import com.example.ui.player.SubtitleColorProperty
import com.example.ui.player.SubtitleRenderStyleResolver
import com.example.ui.player.VideoPlayerSubtitleWindow
import com.example.ui.settings.SubtitlesSettingsSection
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
import java.io.File
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitleSystemRedesignTest {

    @Before
    fun setUp() {
        PreferencesRepository.resetInstanceForTest()
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking { SubtitleLibraryRepository.getInstance(app).clearAllDownloads() }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking { SubtitleLibraryRepository.getInstance(app).clearAllDownloads() }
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
    fun subtitleColorMath_hsvRgbArgbHexRoundTrip_propertyIsolation_andAutoAlphaLift() {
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

        // Auto-lift Background opacity from 0% when picking a color on Wheel/Picker, while allowing
        // explicit Transparency slider adjustment (isAlphaAdjustment = true) to return to 0%!
        val transparentBgStyle = base.copy(backgroundOpacity = 0f)
        val liftedBg = SubtitleColorMath.applyPropertyColorPick(
            style = transparentBgStyle,
            property = SubtitleColorProperty.BACKGROUND,
            argb = 0x002244AAL,
            isAlphaAdjustment = false
        )
        assertEquals(0xFF2244AAL, liftedBg.backgroundColorArgb)
        assertTrue(liftedBg.backgroundOpacity >= 0.60f)

        val clearedBg = SubtitleColorMath.applyPropertyColorPick(
            style = liftedBg,
            property = SubtitleColorProperty.BACKGROUND,
            argb = 0x002244AAL,
            isAlphaAdjustment = true
        )
        assertEquals(0f, clearedBg.backgroundOpacity, 0.001f)

        // Reset ONLY Shadow -> Text and Background MUST remain customized!
        val shadowReset = SubtitleColorMath.resetPropertyToDefault(withBg, SubtitleSlot.PRIMARY, SubtitleColorProperty.SHADOW)
        assertEquals(SubtitleStyleConfig.DefaultPrimary.shadowColorArgb, shadowReset.shadowColorArgb)
        assertEquals(SubtitleStyleConfig.DefaultPrimary.shadowIntensity, shadowReset.shadowIntensity, 0.001f)
        assertEquals(0xCC11EE55L, shadowReset.textColorArgb)
        assertEquals(0xFF112233L, shadowReset.backgroundColorArgb)
        assertEquals(0x40 / 255f, shadowReset.backgroundOpacity, 0.005f)
    }

    @Test(timeout = 30_000)
    fun assSsaParser_andRenderStyleResolver_respectOverrideToggleLive() {
        // &H0000FFFF in ASS is &HAABBGGRR -> A=00 (opaque FF), B=00, G=FF, R=FF -> Yellow (0xFFFFFF00)
        assertEquals(0xFFFFFF00L, SubtitleParser.parseAssColorToArgb("&H0000FFFF"))

        val assScript = """
            [Script Info]
            Title: Test ASS

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Alignment
            Style: Default,Arial,20,&H0000FFFF,&H000000FF,&H00000000,&H00000000,-1,0,2

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:05.00,Default,,0,0,0,,{\i1\an1\c&H00FF8000&}Hello ASS World
        """.trimIndent()

        assertTrue(SubtitleParser.isAssOrSsaContent(assScript, "anime.ass"))
        val cues = SubtitleParser.parse(assScript, "anime.ass")
        assertEquals(1, cues.size)
        val activeFrame = SubtitleParser.getActiveCueAt(cues, playbackPositionMs = 2_000L, delayOffsetMs = 0L)
        assertNotNull(activeFrame)
        assertEquals("Hello ASS World", activeFrame!!.text)
        val assMeta = activeFrame.assStyle
        assertNotNull(assMeta)
        assertTrue(assMeta!!.isAssSsa)
        assertEquals(0xFF0080FFL, assMeta.textColorArgb) // &H00FF8000 -> R=00, G=80, B=FF
        assertEquals(true, assMeta.isBold)
        assertEquals(true, assMeta.isItalic)
        assertEquals(SubtitleTextAlignment.START, assMeta.alignment)

        val userStyle = SubtitleStyleConfig.DefaultPrimary.copy(
            textColorArgb = 0xFFFF00AAL,
            fontWeight = SubtitleFontWeight.REGULAR,
            isItalic = false,
            textAlignment = SubtitleTextAlignment.END,
            customFontUri = "file:///tmp/custom_slot.ttf"
        )

        // When overrideAssSsa == false -> native ASS style takes precedence
        val nativeResolved = SubtitleRenderStyleResolver.resolve(
            userStyle = userStyle,
            assStyle = assMeta,
            overrideAssSsa = false,
            globalFontUri = "file:///tmp/global.ttf"
        )
        assertEquals(0xFF0080FFL, nativeResolved.textColorArgb)
        assertEquals(SubtitleFontWeight.BOLD, nativeResolved.fontWeight)
        assertTrue(nativeResolved.isItalic)
        assertEquals(SubtitleTextAlignment.START, nativeResolved.textAlignment)
        assertEquals("file:///tmp/custom_slot.ttf", nativeResolved.effectiveFontUri)

        // When overrideAssSsa == true -> user customization overrides ASS styling immediately
        val overriddenResolved = SubtitleRenderStyleResolver.resolve(
            userStyle = userStyle,
            assStyle = assMeta,
            overrideAssSsa = true,
            globalFontUri = "file:///tmp/global.ttf"
        )
        assertEquals(0xFFFF00AAL, overriddenResolved.textColorArgb)
        assertEquals(SubtitleFontWeight.REGULAR, overriddenResolved.fontWeight)
        assertFalse(overriddenResolved.isItalic)
        assertEquals(SubtitleTextAlignment.END, overriddenResolved.textAlignment)
    }

    @Test(timeout = 30_000)
    fun subtitleFontScanner_discoversTtfAndOtfFiles_andIgnoresNonFonts() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val tempDir = File(app.cacheDir, "test_fonts_folder_${System.nanoTime()}").apply { mkdirs() }
        try {
            File(tempDir, "Noto_Sans-Bold.ttf").writeBytes(byteArrayOf(1, 2, 3))
            File(tempDir, "CinemaDisplay.otf").writeBytes(byteArrayOf(4, 5, 6))
            val subDir = File(tempDir, "nested").apply { mkdirs() }
            File(subDir, "Anime_Sub.TTF").writeBytes(byteArrayOf(7, 8, 9))
            File(tempDir, "readme.txt").writeText("not a font")
            File(tempDir, "cover.png").writeBytes(byteArrayOf(9, 9))

            val discovered = runWithMainLooperIdle {
                SubtitleFontScanner.scanFontsFolder(app, tempDir.absolutePath)
            }
            assertEquals(3, discovered.size)
            assertEquals(
                listOf("Anime Sub", "CinemaDisplay", "Noto Sans Bold"),
                discovered.map { it.displayName }
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test(timeout = 30_000)
    fun primaryAndSecondaryStyles_persistAllExtendedFieldsAndDefaults_andBackupRoundTrip() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)

        val customPrimary = SubtitleStyleConfig(
            textColorArgb = 0xE6FF66B2L,
            fontSizeSp = 36f,
            backgroundColorArgb = 0xFF102030L,
            backgroundOpacity = 0.45f,
            edgeStyle = SubtitleEdgeStyle.SHADOW,
            verticalPositionFraction = 0.88f,
            shadowColorArgb = 0xCC00FFEE,
            shadowIntensity = 0.85f,
            fontWeight = SubtitleFontWeight.BOLD,
            isItalic = true,
            textAlignment = SubtitleTextAlignment.START,
            customFontUri = "file:///fonts/primary.ttf",
            customFontName = "Primary Sans"
        )
        val customSecondary = SubtitleStyleConfig(
            textColorArgb = 0xCC80D8FFL,
            fontSizeSp = 14f,
            backgroundColorArgb = 0xFF331122L,
            backgroundOpacity = 0.30f,
            edgeStyle = SubtitleEdgeStyle.OUTLINE,
            verticalPositionFraction = 0.74f,
            shadowColorArgb = 0xAAFF9900L,
            shadowIntensity = 0.35f,
            fontWeight = SubtitleFontWeight.MEDIUM,
            isItalic = false,
            textAlignment = SubtitleTextAlignment.END,
            customFontUri = "file:///fonts/secondary.otf",
            customFontName = "Secondary Serif"
        )

        runWithMainLooperIdle {
            repo.setSubtitleStyle(SubtitleSlot.PRIMARY, customPrimary)
            repo.setSubtitleStyle(SubtitleSlot.SECONDARY, customSecondary)
            repo.setDefaultSubtitleEnabled(SubtitleSlot.PRIMARY, true)
            repo.setDefaultSubtitleEnabled(SubtitleSlot.SECONDARY, true)
            repo.setDefaultSubtitleDelayMs(SubtitleSlot.PRIMARY, 350L)
            repo.setDefaultSubtitleDelayMs(SubtitleSlot.SECONDARY, -450L)
            repo.setOverrideAssSsaSubtitles(true)
        }

        val loaded = runWithMainLooperIdle { repo.preferencesFlow.first() }
        assertEquals(customPrimary, loaded.primarySubtitleStyle)
        assertEquals(customSecondary, loaded.secondarySubtitleStyle)
        assertTrue(loaded.defaultPrimarySubtitleEnabled)
        assertTrue(loaded.defaultSecondarySubtitleEnabled)
        assertEquals(350L, loaded.defaultPrimarySubtitleDelayMs)
        assertEquals(-450L, loaded.defaultSecondarySubtitleDelayMs)
        assertTrue(loaded.overrideAssSsaSubtitles)
        assertNotEquals(loaded.primarySubtitleStyle.textColorArgb, loaded.secondarySubtitleStyle.textColorArgb)
        assertNotEquals(loaded.primarySubtitleStyle.fontSizeSp, loaded.secondarySubtitleStyle.fontSizeSp)

        val json = SettingsBackupManager.exportToJson(loaded)
        val validation = SettingsBackupManager.parseAndValidate(json)
        assertTrue(validation is BackupValidationResult.Valid)
        val restored = (validation as BackupValidationResult.Valid).restoredPreferences
        assertEquals(customPrimary, restored.primarySubtitleStyle)
        assertEquals(customSecondary, restored.secondarySubtitleStyle)
        assertEquals(350L, restored.defaultPrimarySubtitleDelayMs)
        assertEquals(-450L, restored.defaultSecondarySubtitleDelayMs)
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
    fun playerViewModel_rapidStyleDragNoSnapback_sharedDownloadsReuse_andDuplicatePrompt() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        val library = SubtitleLibraryRepository.getInstance(app)

        runWithMainLooperIdle {
            repo.setDefaultSubtitleDelayMs(SubtitleSlot.PRIMARY, 200L)
            repo.setDefaultSubtitleDelayMs(SubtitleSlot.SECONDARY, -150L)
        }

        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/Matrix.1999.1080p.mkv", "Matrix.1999.1080p.mkv", isOnline = false)
            waitUntil { fakeController.lastPreparedRequest != null }

            // Verify default sync offsets were loaded from preferences
            assertEquals(200L, vm.uiState.value.primarySubtitleDelayMs)
            assertEquals(-150L, vm.uiState.value.secondarySubtitleDelayMs)

            // Save ONE downloaded subtitle to the shared library
            val srtText = "1\n00:00:00,000 --> 00:00:10,000\nShared Matrix English Line\n"
            val savedItem = runWithMainLooperIdle {
                library.saveDownloadedSubtitle(
                    videoKey = "file:///tmp/Matrix.1999.1080p.mkv",
                    displayName = "Matrix.1999.English.srt",
                    languageCode = "en",
                    languageName = "English",
                    providerName = "OpenSubtitles",
                    releaseInfo = "BluRay",
                    format = "srt",
                    downloadUrl = "https://example.test/matrix_en.srt",
                    rawText = srtText,
                    cues = SubtitleParser.parse(srtText, "Matrix.1999.English.srt")
                )
            }
            waitUntil { vm.uiState.value.downloadedSubtitles.any { it.id == savedItem.id } }

            // Assign downloaded subtitle to PRIMARY
            vm.selectDownloadedSubtitle(SubtitleSlot.PRIMARY, savedItem)
            waitUntil {
                (vm.uiState.value.primarySubtitleSource as? SubtitleSource.External)?.label == "Matrix.1999.English.srt"
            }
            assertTrue(vm.uiState.value.primarySubtitleEnabled)

            // Assigning the SAME subtitle to SECONDARY MUST raise duplicateSubtitlePrompt
            vm.selectDownloadedSubtitle(SubtitleSlot.SECONDARY, savedItem)
            val prompt = vm.uiState.value.duplicateSubtitlePrompt
            assertNotNull(prompt)
            assertEquals(SubtitleSlot.SECONDARY, prompt!!.targetSlot)

            // Dismissing prompt leaves SECONDARY unchanged
            vm.dismissDuplicateSubtitlePrompt()
            assertNull(vm.uiState.value.duplicateSubtitlePrompt)
            assertFalse(vm.uiState.value.secondarySubtitleEnabled)

            // Re-selecting and confirming applies the SAME downloaded file to SECONDARY cleanly (download once, reuse)
            vm.selectDownloadedSubtitle(SubtitleSlot.SECONDARY, savedItem)
            assertNotNull(vm.uiState.value.duplicateSubtitlePrompt)
            vm.confirmDuplicateSubtitleAssignment()
            waitUntil {
                vm.uiState.value.secondarySubtitleEnabled &&
                    (vm.uiState.value.secondarySubtitleSource as? SubtitleSource.External)?.label == "Matrix.1999.English.srt"
            }
            assertEquals(1, library.getAllDownloads().size)

            // Rapid continuous slider/color drags MUST NOT snap back to stale DataStore values
            for (step in 1..15) {
                val nextSize = 18f + step
                vm.updateSubtitleStyle(
                    SubtitleSlot.PRIMARY,
                    vm.uiState.value.primarySubtitleStyle.copy(
                        fontSizeSp = nextSize,
                        textColorArgb = 0xFF000000L or (step * 0x001010L)
                    )
                )
            }
            assertEquals(33f, vm.uiState.value.primarySubtitleStyle.fontSizeSp, 0.01f)
            assertEquals(0xFF00F0F0L, vm.uiState.value.primarySubtitleStyle.textColorArgb)
            // Secondary remains strictly unaffected
            assertNotEquals(33f, vm.uiState.value.secondarySubtitleStyle.fontSizeSp)

            // Persist catches up cleanly to final dragged value
            waitUntil { repo.preferencesFlow.first().primarySubtitleStyle.fontSizeSp == 33f }

            // Live ASS/SSA override switch updates state and persists
            vm.setOverrideAssSsaSubtitles(true)
            assertTrue(vm.uiState.value.preferences.overrideAssSsaSubtitles)
            waitUntil { repo.preferencesFlow.first().overrideAssSsaSubtitles }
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

    @Test(timeout = 30_000)
    fun subtitleWindow_primarySecondarySyncNav_unifiedSearch_editor_andColorPicker() {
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
        var primaryDelayMs by mutableLongStateOf(0L)
        var secondaryDelayMs by mutableLongStateOf(0L)
        var overrideAssSsa by mutableStateOf(false)
        var externalRequestedSlot: SubtitleSlot? = null
        var assignedOnlineResultSlot: Pair<String, SubtitleSlot>? = null
        var dismissed = false

        val cachedDownload = DownloadedSubtitleItem(
            id = "dl_en_1",
            videoKey = "file:///tmp/Inception.mkv",
            filePath = "/tmp/dl_en_1.srt",
            displayName = "Inception.2010.English.srt",
            languageCode = "en",
            languageName = "English",
            providerName = "OpenSubtitles",
            releaseInfo = "1080p BluRay",
            format = "srt",
            downloadUrl = "https://dl.test/inception_en.srt",
            cueCount = 850
        )
        val onlineResult = OnlineSubtitleResult(
            id = "os_1",
            provider = SubtitleSourceProvider.OPENSUBTITLES,
            title = "Inception.2010.English.srt",
            languageCode = "en",
            languageName = "English",
            releaseInfo = "1080p BluRay",
            format = "srt",
            downloadUrl = "https://dl.test/inception_en.srt",
            downloadCount = 1200
        )
        var searchState by mutableStateOf(
            OnlineSubtitleSearchState(
                query = "Inception",
                languageCode = "en",
                hasSearched = true,
                results = listOf(onlineResult)
            )
        )

        val embeddedTracks = listOf(
            SubtitleTrackInfo(0, 1, "sub1", "English (SDH)", "en", "text/x-ssa", isSelected = true),
            SubtitleTrackInfo(0, 2, "sub2", "Hindi", "hi", "application/x-subrip", isSelected = false)
        )
        val discoveredFonts = listOf(
            DiscoveredSubtitleFont(uri = "file:///fonts/Cinema.ttf", displayName = "Cinema")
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
                Box(modifier = Modifier.size(width = 840.dp, height = 640.dp)) {
                    DualSubtitleOverlay(
                        primaryEnabled = primaryEnabled,
                        primaryText = "Primary live subtitle line",
                        primaryStyle = primaryStyle,
                        secondaryEnabled = secondaryEnabled,
                        secondaryText = "Secondary live subtitle line",
                        secondaryStyle = secondaryStyle,
                        isControlsLocked = false,
                        overrideAssSsa = overrideAssSsa,
                        onUpdateVerticalPosition = { _, _ -> },
                        modifier = Modifier.fillMaxSize()
                    )

                    VideoPlayerSubtitleWindow(
                        visible = true,
                        controlsAppearance = appearance,
                        controlsVisuals = visuals,
                        reducedMotion = true,
                        embeddedTracks = embeddedTracks,
                        downloadedSubtitles = listOf(cachedDownload),
                        discoveredFonts = discoveredFonts,
                        overrideAssSsa = overrideAssSsa,
                        duplicateSubtitlePrompt = null,
                        primaryEnabled = primaryEnabled,
                        primarySource = SubtitleSource.Embedded(0, 1, "English (SDH)", "en"),
                        primaryDelayMs = primaryDelayMs,
                        primaryStyle = primaryStyle,
                        secondaryEnabled = secondaryEnabled,
                        secondarySource = SubtitleSource.Embedded(0, 2, "Hindi", "hi"),
                        secondaryDelayMs = secondaryDelayMs,
                        secondaryStyle = secondaryStyle,
                        customFontName = null,
                        defaultOnlineQuery = "Inception",
                        onlineSearchState = searchState,
                        onToggleEnabled = { slot, en ->
                            if (slot == SubtitleSlot.PRIMARY) primaryEnabled = en else secondaryEnabled = en
                        },
                        onSelectEmbedded = { _, _ -> },
                        onSelectDownloaded = { _, _ -> },
                        onDeleteDownloaded = {},
                        onLoadExternal = { slot -> externalRequestedSlot = slot },
                        onClearSlot = {},
                        onAdjustDelay = { slot, delta ->
                            if (slot == SubtitleSlot.PRIMARY) primaryDelayMs += delta else secondaryDelayMs += delta
                        },
                        onSetDelay = { slot, delay ->
                            if (slot == SubtitleSlot.PRIMARY) primaryDelayMs = delay else secondaryDelayMs = delay
                        },
                        onResetDelay = { slot ->
                            if (slot == SubtitleSlot.PRIMARY) primaryDelayMs = 0L else secondaryDelayMs = 0L
                        },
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
                        onToggleOverrideAssSsa = { overrideAssSsa = it },
                        onConfirmDuplicatePrompt = {},
                        onDismissDuplicatePrompt = {},
                        onUpdateOnlineQuery = { q -> searchState = searchState.copy(query = q) },
                        onSelectOnlineLanguage = { lang -> searchState = searchState.copy(languageCode = lang) },
                        onTriggerOnlineSearch = { _, _ -> },
                        onSelectOnlineResult = { res, slot -> assignedOnlineResultSlot = res.id to slot },
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }

        // 1. Floating window + redesigned 3 pills (Primary | Secondary | Sync) + live DualSubtitleOverlay
        composeRule.onNodeWithTag("video_subtitle_floating_window").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_three_pill_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_pill_primary").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_pill_secondary").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_pill_sync").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_primary_box").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_secondary_box").assertIsDisplayed()

        // 2. Sync pill -> independent live Primary & Secondary delay adjustment
        composeRule.onNodeWithTag("subtitle_pill_sync").performClick()
        composeRule.onNodeWithTag("subtitle_sync_tab_page").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_sync_plus100_primary").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_sync_minus500_secondary").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(100L, primaryDelayMs)
        assertEquals(-500L, secondaryDelayMs)

        // 3. Primary action toolbar -> External targets PRIMARY
        composeRule.onNodeWithTag("subtitle_pill_primary").performClick()
        composeRule.onNodeWithTag("subtitle_primary_action_add_external").performScrollTo().performClick()
        assertEquals(SubtitleSlot.PRIMARY, externalRequestedSlot)

        // 4. Secondary pill -> Unified Search Online shows Downloaded badge & direct Primary/Secondary assignment buttons
        composeRule.onNodeWithTag("subtitle_pill_secondary").performClick()
        composeRule.onNodeWithTag("subtitle_secondary_action_search_online").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_online_search_page").assertIsDisplayed()
        composeRule.onNodeWithTag("online_result_os_1_downloaded_badge").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("online_result_os_1_assign_secondary").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("os_1" to SubtitleSlot.SECONDARY, assignedOnlineResultSlot)
        composeRule.onNodeWithTag("online_result_os_1_assign_primary").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("os_1" to SubtitleSlot.PRIMARY, assignedOnlineResultSlot)

        // Language picker works & Back returns cleanly to Secondary
        composeRule.onNodeWithTag("online_search_language_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("online_lang_hi").performScrollTo().performClick()
        assertEquals("hi", searchState.languageCode)
        composeRule.onNodeWithTag("subtitle_window_back").performClick()
        composeRule.onNodeWithTag("subtitle_manage_page_secondary").assertIsDisplayed()

        // 5. Switch to Primary -> Open Primary Subtitle Editor -> verify weight, italic, alignment, ASS override
        composeRule.onNodeWithTag("subtitle_pill_primary").performClick()
        composeRule.onNodeWithTag("subtitle_primary_action_edit").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_editor_page_primary").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_weight_bold").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_editor_italic_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_align_start").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle_editor_override_ass_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleFontWeight.BOLD, primaryStyle.fontWeight)
        assertTrue(primaryStyle.isItalic)
        assertEquals(SubtitleTextAlignment.START, primaryStyle.textAlignment)
        assertTrue(overrideAssSsa)
        assertEquals(SubtitleStyleConfig.DefaultSecondary.fontWeight, secondaryStyle.fontWeight)

        // 6. Open Advanced Color Picker -> verify Picker/Wheel/Sliders, HEX, Shadow-only intensity
        composeRule.onNodeWithTag("subtitle_editor_color_button").performClick()
        composeRule.onNodeWithTag("color_picker_sv_area").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_picker_hue_bar").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("selected_color_checkerboard_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_transparency_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("shadow_intensity_slider").assertDoesNotExist()

        composeRule.onNodeWithTag("selected_color_hex_input").performScrollTo().performTextReplacement("#25E31C77")
        composeRule.waitForIdle()
        assertEquals(0x25E31C77L, primaryStyle.textColorArgb)
        assertEquals(SubtitleStyleConfig.DefaultSecondary.textColorArgb, secondaryStyle.textColorArgb)

        composeRule.onNodeWithTag("color_prop_shadow").performScrollTo().performClick()
        composeRule.onNodeWithTag("shadow_intensity_slider").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("color_prop_background").performScrollTo().performClick()
        composeRule.onNodeWithTag("shadow_intensity_slider").assertDoesNotExist()

        composeRule.onNodeWithTag("color_mode_wheel").performScrollTo().performClick()
        composeRule.onNodeWithTag("color_picker_wheel_canvas").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_mode_sliders").performScrollTo().performClick()
        composeRule.onNodeWithTag("color_slider_hue").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_slider_red").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("color_slider_alpha").performScrollTo().assertIsDisplayed()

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

        composeRule.onNodeWithTag("subtitle_window_close").performClick()
        assertTrue(dismissed)
    }

    @Test(timeout = 30_000)
    fun subtitlesSettingsSection_fiveExpandableSections_andSharedColorPickerModal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = ViewModelStore()
        val libraryVm = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(app) as T
            }
        )[LibraryViewModel::class.java]

        var prefs by mutableStateOf(PlayerPreferences(reducedMotion = true))

        try {
            composeRule.setContent {
                VishPlayerTheme(
                    darkTheme = false,
                    dynamicColor = false,
                    accentPreset = AccentPalettePreset.CYBER
                ) {
                    Column(
                        modifier = Modifier
                            .size(width = 420.dp, height = 800.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        SubtitlesSettingsSection(
                            prefs = prefs,
                            viewModel = libraryVm
                        )
                    }
                }
            }

            // All 5 expandable sections exist inside Main Settings → Subtitles
            composeRule.onNodeWithTag("subtitles_settings_live_preview").assertIsDisplayed()
            composeRule.onNodeWithTag("subtitles_section_general").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("subtitles_section_primary").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("subtitles_section_secondary").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("subtitles_section_sources").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("subtitles_section_sync").performScrollTo().assertIsDisplayed()

            // Expand Primary Subtitle section and open the shared full SubtitleColorPickerView modal
            composeRule.onNodeWithTag("subtitles_section_primary").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("primary_subtitle_size_slider").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("primary_subtitle_color_ball").performScrollTo().performClick()
            composeRule.waitForIdle()

            // Verify shared full SubtitleColorPickerView (NOT old RGB-only dialog) is rendered!
            composeRule.onNodeWithTag("settings_shared_color_picker_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("color_picker_sv_area").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("color_transparency_slider").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("subtitle_color_apply_button").performClick()
            composeRule.waitForIdle()

            // Expand Subtitle Sources & Synchronization sections
            composeRule.onNodeWithTag("subtitles_section_sources").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("subtitle_source_opensubtitles").performScrollTo().assertIsDisplayed()

            composeRule.onNodeWithTag("subtitles_section_sync").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("primary_default_sync_slider").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("secondary_default_sync_slider").performScrollTo().assertIsDisplayed()
        } finally {
            libraryVm.clearForTest()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
