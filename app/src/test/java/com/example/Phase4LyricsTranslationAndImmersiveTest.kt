package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.LyricLine
import com.example.data.model.LyricWord
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.LyricsSyncType
import com.example.data.model.LyricsTranslationCatalog
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.ParsedLyrics
import com.example.data.model.ThemeMode
import com.example.player.LrcParser
import com.example.player.TtmlLyricsParser
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.library.FullscreenLyricsScreen
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.VishPlayerTheme
import com.example.ui.theme.rememberAmoledLyricsColorScheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4LyricsTranslationAndImmersiveTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `ttml parser separates original text word spans translations and romanization cleanly`() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
              <head>
                <metadata>
                  <translations>
                    <translation xml:lang="fr">
                      <text for="L1">Bonjour le monde</text>
                    </translation>
                  </translations>
                  <transliterations>
                    <transliteration xml:lang="ja-Latn">
                      <text for="L2">Konnichiwa</text>
                    </transliteration>
                  </transliterations>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:01.00" end="00:04.00" itunes:key="L1">
                    <span begin="00:01.00" end="00:02.00">Hello </span>
                    <span begin="00:02.10" end="00:03.20">world</span>
                    <span ttm:role="x-translation" xml:lang="es">Hola mundo</span>
                  </p>
                  <p begin="00:05.00" end="00:08.00" itunes:key="L2">
                    <span begin="00:05.00" end="00:07.50">こんにちは</span>
                    <span role="x-translation" xml:lang="en">Hello</span>
                    <span role="x-roman">konnichiwa</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = TtmlLyricsParser.parse(ttml, source = LyricsSource.BETTER_LYRICS)
        assertEquals(2, parsed.lines.size)
        assertTrue(parsed.isSynchronized)
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)

        // Test 1: Original text & word spans strictly preserved without translation/romanization leaking in
        val line1 = parsed.lines[0]
        assertEquals("Hello world", line1.text)
        assertEquals(2, line1.words.size)
        assertFalse(line1.text.contains("Hola"))
        assertFalse(line1.text.contains("Bonjour"))

        // Test 2: Translation spans from both inline <span ttm:role="x-translation"> and head <translations>
        assertEquals("Hola mundo", line1.resolveTranslation("es"))
        assertEquals("Bonjour le monde", line1.resolveTranslation("fr"))

        // Test 3: Romanization stored separately from original & translation
        val line2 = parsed.lines[1]
        assertEquals("こんにちは", line2.text)
        assertEquals("Hello", line2.resolveTranslation("en"))
        assertEquals("konnichiwa", line2.romanization)
        assertFalse(line2.text.contains("konnichiwa"))
        assertTrue(parsed.availableTranslationLanguages.containsAll(listOf("es", "fr", "en")))
    }

    @Test
    fun `strict language matching refuses wrong-language translation and falls back safely`() {
        val ttmlSpanishOnly = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body>
                <div>
                  <p begin="00:01.00" end="00:03.00">
                    <span>Night falls softly</span>
                    <span ttm:role="x-translation" xml:lang="es">La noche cae suavemente</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = TtmlLyricsParser.parse(ttmlSpanishOnly, source = LyricsSource.BETTER_LYRICS)
        assertTrue(parsed.hasTranslationForLanguage("es"))
        assertFalse(parsed.hasTranslationForLanguage("en"))
        assertFalse(parsed.hasTranslationForLanguage("ja"))

        // Test 4: Missing selected language (English) must NEVER show Spanish translation
        assertNull(parsed.lines.first().resolveTranslation("en"))
        assertEquals("La noche cae suavemente", parsed.lines.first().resolveTranslation("es"))
    }

    @Test
    fun `translation modes Original Dual-line and Replace Original render and fall back accurately`() {
        val sampleLyrics = ParsedLyrics(
            lines = listOf(
                LyricLine(
                    timestampMs = 1_000L,
                    text = "Anata no koe ga kikoeru",
                    words = listOf(
                        LyricWord(1_000L, "Anata "),
                        LyricWord(1_500L, "no koe")
                    ),
                    translationsByLang = mapOf("en" to "I can hear your voice"),
                    romanization = "Anata no koe ga kikoeru"
                ),
                LyricLine(
                    timestampMs = 4_500L,
                    text = "Untranslated second line",
                    translationsByLang = emptyMap()
                )
            ),
            isSynchronized = true,
            hasWordTiming = true,
            source = LyricsSource.BETTER_LYRICS,
            sourceLabel = "BetterLyrics",
            availableTranslationLanguages = listOf("en")
        )

        var config by mutableStateOf(
            LyricsConfig(
                translationMode = LyricsTranslationMode.ORIGINAL,
                translationLanguageCode = "en"
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                FullscreenLyricsScreen(
                    lyrics = sampleLyrics,
                    currentPositionMs = 2_000L,
                    lyricsConfig = config,
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = {},
                    onDismiss = {},
                    lyricsStatus = LyricsStatus.LOADED,
                    onUpdateLyricsConfig = { config = it }
                )
            }
        }

        composeRule.waitForIdle()
        // Test 5: Original mode renders original text only
        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_translation_0", useUnmergedTree = true).assertDoesNotExist()

        // Test 6: Dual-line mode renders BOTH original & matching translation together
        config = config.copy(translationMode = LyricsTranslationMode.DUAL_LINE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_translation_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("I can hear your voice")

        // Test 7: Replace Original shows translated text where available and falls back cleanly on missing lines
        config = config.copy(translationMode = LyricsTranslationMode.REPLACE_ORIGINAL)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("lyrics_line_translation_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("I can hear your voice")
        composeRule.onNodeWithTag("lyrics_line_original_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Untranslated second line")

        // Switching to French (unavailable in this track) shows honest unavailable banner & falls back to original
        config = config.copy(translationLanguageCode = "fr")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_translation_unavailable_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_translation_0", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `datastore persists translation mode language and all four font styles without resetting unrelated preferences`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)

        repo.setThemeMode(ThemeMode.LIGHT)
        repo.setDynamicArtworkBackground(false)

        // Test 8 & 9: Persist translation mode, selected language, and every font choice
        val customConfig = LyricsConfig(
            fontSizeSp = 28f,
            fontStyle = LyricsFontStyle.SOFT_MONO,
            syncOffsetMs = 250L,
            translationMode = LyricsTranslationMode.DUAL_LINE,
            translationLanguageCode = "ja",
            selectedSource = LyricsSource.LRCLIB
        )
        repo.updateLyricsConfig(customConfig)

        val persisted = repo.preferencesFlow.first()
        assertEquals(ThemeMode.LIGHT, persisted.themeMode)
        assertFalse(persisted.dynamicArtworkBackground)
        assertEquals(LyricsTranslationMode.DUAL_LINE, persisted.lyricsConfig.translationMode)
        assertEquals("ja", persisted.lyricsConfig.translationLanguageCode)
        assertEquals(LyricsFontStyle.SOFT_MONO, persisted.lyricsConfig.fontStyle)
        assertEquals(250L, persisted.lyricsConfig.syncOffsetMs)
        assertEquals(4, LyricsFontStyle.entries.size)

        // Verify all 4 font choices persist cleanly
        LyricsFontStyle.entries.forEach { font ->
            repo.updateLyricsConfig(persisted.lyricsConfig.copy(fontStyle = font))
            assertEquals(font, repo.preferencesFlow.first().lyricsConfig.fontStyle)
        }
    }

    @Test
    fun `lyrics experience enforces pure amoled black under light dark and system default outer themes`() {
        val schemes = mutableMapOf<String, ColorScheme>()
        val amoledFlags = mutableMapOf<String, Boolean>()

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false, accentPreset = AccentPalettePreset.EXPRESSIVE_SAGE, amoledBlack = false) {
                val outerBg = MaterialTheme.colorScheme.background
                assertNotEquals(AmoledBlack, outerBg)
                val amoledLyrics = rememberAmoledLyricsColorScheme(AccentPalettePreset.EXPRESSIVE_SAGE)
                schemes["light"] = amoledLyrics
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = AccentPalettePreset.OCEAN_BLUE, amoledBlack = false) {
                val outerBg = MaterialTheme.colorScheme.background
                assertNotEquals(AmoledBlack, outerBg)
                val amoledLyrics = rememberAmoledLyricsColorScheme(AccentPalettePreset.OCEAN_BLUE)
                schemes["dark"] = amoledLyrics
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = AccentPalettePreset.VIOLET_PULSE, amoledBlack = true) {
                val amoledLyrics = rememberAmoledLyricsColorScheme(AccentPalettePreset.VIOLET_PULSE)
                schemes["amoled"] = amoledLyrics
            }
            // Verify FullscreenLyricsScreen isolates LocalIsAmoledBlack = true even inside Light outer theme
            VishPlayerTheme(darkTheme = false, dynamicColor = false, amoledBlack = false) {
                FullscreenLyricsScreen(
                    lyrics = ParsedLyrics(
                        lines = listOf(LyricLine(0L, "Pure black test")),
                        isSynchronized = true
                    ),
                    currentPositionMs = 0L,
                    lyricsConfig = LyricsConfig(),
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = {},
                    onDismiss = {},
                    onUpdateLyricsConfig = {}
                )
                amoledFlags["outer_light_unchanged"] = LocalIsAmoledBlack.current
            }
        }

        composeRule.waitForIdle()
        // Test 10: Pure #000000 across Light, Dark, and AMOLED outer themes
        listOf("light", "dark", "amoled").forEach { key ->
            val scheme = requireNotNull(schemes[key])
            assertEquals(AmoledBlack, scheme.background)
            assertEquals(AmoledBlack, scheme.surface)
            assertEquals(AmoledBlack, scheme.surfaceContainerLowest)
            assertEquals(AmoledBlack, scheme.surfaceContainerLow)
            assertTrue("Text on $key lyrics AMOLED must stay high-contrast white", scheme.onSurface.red > 0.90f)
        }
        assertEquals(false, amoledFlags["outer_light_unchanged"])
        composeRule.onNodeWithTag("fullscreen_lyrics_screen").assertIsDisplayed()
    }

    @Test
    fun `lyrics settings sheet and searchable language selector update config without leaving lyrics`() {
        val sampleLyrics = ParsedLyrics(
            lines = listOf(
                LyricLine(
                    timestampMs = 1_000L,
                    text = "Original line",
                    translationsByLang = mapOf("es" to "Línea traducida")
                )
            ),
            isSynchronized = true,
            source = LyricsSource.BETTER_LYRICS,
            sourceLabel = "BetterLyrics",
            availableTranslationLanguages = listOf("es")
        )
        var config by mutableStateOf(LyricsConfig())
        var sourceSelectCalls = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                FullscreenLyricsScreen(
                    lyrics = sampleLyrics,
                    currentPositionMs = 1_000L,
                    lyricsConfig = config,
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = {},
                    onDismiss = {},
                    onSelectSource = { sourceSelectCalls++ },
                    onUpdateLyricsConfig = { config = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_settings_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_settings_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_settings_preview_card").assertIsDisplayed()

        // Switch translation display mode to Dual-line
        composeRule.onNodeWithTag("lyrics_mode_DUAL_LINE").performClick()
        composeRule.waitForIdle()
        assertEquals(LyricsTranslationMode.DUAL_LINE, config.translationMode)

        // Open searchable language selector & filter to Spanish
        composeRule.onNodeWithTag("lyrics_language_selector_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_language_selector_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_language_search_input").performTextInput("Span")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_language_option_es").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("es", config.translationLanguageCode)

        // Select Studio Mono font inside LyricsSettingsSheet (still open underneath)
        composeRule.onNodeWithTag("lyrics_font_SOFT_MONO")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(LyricsFontStyle.SOFT_MONO, config.fontStyle)

        // No provider network refetch triggered by changing mode, language, or font
        assertEquals(0, sourceSelectCalls)
    }

    @Test
    fun `immersive mode auto-hides after timeout wakes on tap and restores immediately on exit`() {
        var visibleInUi by mutableStateOf(true)
        var latestControlsVisible = true
        var latestStatusBarVisible = true
        var seekedMs = -1L

        val lyrics = ParsedLyrics(
            lines = listOf(
                LyricLine(1_000L, "Line one"),
                LyricLine(5_000L, "Line two")
            ),
            isSynchronized = true,
            sourceLabel = "LRCLIB"
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                if (visibleInUi) {
                    FullscreenLyricsScreen(
                        lyrics = lyrics,
                        currentPositionMs = 1_200L,
                        lyricsConfig = LyricsConfig(syncOffsetMs = 200L),
                        palette = ArtworkThemePalette(),
                        dynamicArtworkBackground = false,
                        reducedMotion = true,
                        onSeekTo = { seekedMs = it },
                        onDismiss = {},
                        onUpdateLyricsConfig = {},
                        inactivityTimeoutMs = 400L,
                        onImmersiveStateChanged = { controls, status ->
                            latestControlsVisible = controls
                            latestStatusBarVisible = status
                        }
                    )
                }
            }
        }

        // Initially visible on entry
        composeRule.waitForIdle()
        assertTrue(latestControlsVisible)
        assertTrue(latestStatusBarVisible)
        composeRule.onNodeWithTag("lyrics_controls_bar").assertIsDisplayed()

        // Wait past inactivityTimeoutMs -> both controls & status bar hide cleanly
        composeRule.mainClock.advanceTimeBy(600L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        assertFalse("Controls should auto-hide after inactivity", latestControlsVisible)
        assertFalse("Status bar should auto-hide after inactivity", latestStatusBarVisible)
        composeRule.onNodeWithTag("lyrics_controls_bar").assertDoesNotExist()

        // Test 11 & 12: Tap lyric line -> immediately seeks (with offset) AND restores controls + status bar
        composeRule.onNodeWithTag("lyrics_line_1").performClick()
        composeRule.waitForIdle()
        assertEquals(4_800L, seekedMs)
        assertTrue("Tap interaction must restore controls", latestControlsVisible)
        assertTrue("Tap interaction must restore status bar", latestStatusBarVisible)
        composeRule.onNodeWithTag("lyrics_controls_bar").assertIsDisplayed()

        // Open Sync sheet -> auto-hide must NOT trigger while sheet is open
        composeRule.onNodeWithTag("lyrics_sync_button").performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(800L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        assertTrue("Controls & status bar stay visible while bottom sheet is open", latestControlsVisible)
        assertTrue(latestStatusBarVisible)

        // Leaving lyrics screen immediately restores immersive state / status bar
        visibleInUi = false
        composeRule.waitForIdle()
        assertTrue(latestControlsVisible)
        assertTrue(latestStatusBarVisible)
    }

    @Test
    fun `lrc parser remains compatible alongside ttml upgrades and catalog exposes searchable languages`() {
        val lrc = "[00:02.00]Hello\n[00:06.50]World"
        val parsedLrc = LrcParser.parse(lrc)
        assertEquals(2, parsedLrc.lines.size)
        assertEquals("Hello", parsedLrc.lines[0].text)
        assertEquals(2_000L, parsedLrc.lines[0].timestampMs)
        assertEquals(LyricsSyncType.LINE_SYNCED, parsedLrc.syncType)

        assertTrue(LyricsTranslationCatalog.SUPPORTED_LANGUAGES.size >= 25)
        assertTrue(LyricsTranslationCatalog.matchesLanguageTag("es-MX", "es"))
        assertTrue(LyricsTranslationCatalog.matchesLanguageTag("zh-CN", "zh-hans"))
        assertFalse(LyricsTranslationCatalog.matchesLanguageTag("zh-TW", "zh-hans"))
    }
}
