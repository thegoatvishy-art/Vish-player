package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AudioItem
import com.example.data.model.LyricLine
import com.example.data.model.LyricWord
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.LyricsSyncType
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.ParsedLyrics
import com.example.player.DefaultLyricsHttpTransport
import com.example.player.GoogleTranslateGtxProvider
import com.example.player.HttpOutcome
import com.example.player.LyricsHttpClient
import com.example.player.LyricsHttpTransport
import com.example.player.LyricsTranslationEngine
import com.example.player.LyricsTranslationState
import com.example.player.LyricsTranslationStatus
import com.example.player.MusicViewModel
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.library.FullscreenLyricsScreen
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2LyricsTranslationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        LyricsTranslationEngine.clearCache()
        LyricsTranslationEngine.provider = GoogleTranslateGtxProvider
        LyricsHttpClient.transport = DefaultLyricsHttpTransport
    }

    @After
    fun tearDown() {
        LyricsTranslationEngine.clearCache()
        LyricsTranslationEngine.provider = GoogleTranslateGtxProvider
        LyricsHttpClient.transport = DefaultLyricsHttpTransport
    }

    private fun buildGtxResponse(translatedText: String, sourceLang: String = "en"): String {
        val segment = JSONArray().apply {
            put(translatedText)
            put("src")
        }
        val sentences = JSONArray().apply { put(segment) }
        return JSONArray().apply {
            put(sentences)
            put(org.json.JSONObject.NULL)
            put(sourceLang)
        }.toString()
    }

    private fun sampleActiveWordSyncedLyrics(): ParsedLyrics = ParsedLyrics(
        lines = listOf(
            LyricLine(
                timestampMs = 1_000L,
                text = "Hold on to the night",
                words = listOf(
                    LyricWord(1_000L, "Hold "),
                    LyricWord(1_400L, "on "),
                    LyricWord(1_700L, "to "),
                    LyricWord(2_000L, "the "),
                    LyricWord(2_300L, "night")
                )
            ),
            LyricLine(
                timestampMs = 4_000L,
                text = "♪"
            ),
            LyricLine(
                timestampMs = 6_500L,
                text = "We shine like stars in the quiet sky",
                words = listOf(
                    LyricWord(6_500L, "We "),
                    LyricWord(7_000L, "shine "),
                    LyricWord(7_600L, "like "),
                    LyricWord(8_200L, "stars "),
                    LyricWord(8_900L, "in the quiet sky")
                )
            )
        ),
        isSynchronized = true,
        sourceLabel = "LRCLIB",
        source = LyricsSource.LRCLIB,
        hasWordTiming = true
    )

    @Test
    fun translateActiveLyrics_translatesToHindi_preservingTimestampsWordsOrderAndActiveSource() = runBlocking {
        val requestedUrls = CopyOnWriteArrayList<String>()
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                requestedUrls.add(url)
                assertTrue("Only translation endpoint may be called", url.startsWith("https://translate.googleapis.com/translate_a/single"))
                assertTrue("Hindi target language must be requested", url.contains("tl=hi"))
                val translatedBatch = "रात को थामे रहो\nहम शांत आसमान में सितारों की तरह चमकते हैं"
                return HttpOutcome.Success(200, buildGtxResponse(translatedBatch))
            }
        }

        val active = sampleActiveWordSyncedLyrics()
        val outcome = LyricsTranslationEngine.translateActiveLyrics(active, "hi")

        assertTrue(outcome is LyricsTranslationEngine.TranslateOutcome.Success)
        val success = outcome as LyricsTranslationEngine.TranslateOutcome.Success
        assertEquals(1, requestedUrls.size)
        assertFalse(success.fromCache)
        assertFalse(success.isFromEmbeddedTrack)

        val merged = success.lyrics
        // Active source and sync metadata remain untouched
        assertEquals(LyricsSource.LRCLIB, merged.source)
        assertEquals("LRCLIB", merged.sourceLabel)
        assertEquals(LyricsSyncType.WORD_SYNCED, merged.syncType)
        assertTrue(merged.hasWordTiming)
        assertTrue(merged.isSynchronized)

        // Exact line count, order, original text, timestamps, and word timing preserved
        assertEquals(active.lines.size, merged.lines.size)
        active.lines.forEachIndexed { idx, originalLine ->
            val mergedLine = merged.lines[idx]
            assertEquals(originalLine.text, mergedLine.text)
            assertEquals(originalLine.timestampMs, mergedLine.timestampMs)
            assertEquals(originalLine.words, mergedLine.words)
        }

        // Exact 1:1 Hindi line mapping (skipping instrumental line 1 cleanly)
        assertEquals("रात को थामे रहो", merged.lines[0].resolveTranslation("hi"))
        assertEquals(null, merged.lines[1].resolveTranslation("hi"))
        assertEquals("हम शांत आसमान में सितारों की तरह चमकते हैं", merged.lines[2].resolveTranslation("hi"))
        assertTrue(merged.hasTranslationForLanguage("hi"))
    }

    @Test
    fun googleTranslateGtxProvider_fallsBackPerLineWhenBatchMergesNewlines_withoutShiftingTimestamps() = runBlocking {
        val requests = CopyOnWriteArrayList<String>()
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                requests.add(url)
                val queryParam = url.substringAfter("q=").substringBefore("&")
                val decoded = URLDecoder.decode(queryParam, "UTF-8")
                return if (decoded.contains("\n")) {
                    // Simulate upstream collapsing the newline so split count mismatches
                    HttpOutcome.Success(200, buildGtxResponse("एक ही पंक्ति में मिल गया"))
                } else {
                    val mapped = when (decoded) {
                        "Hold on to the night" -> "रात को थामे रहो"
                        "We shine like stars in the quiet sky" -> "हम शांत आसमान में चमकते हैं"
                        else -> ""
                    }
                    HttpOutcome.Success(200, buildGtxResponse(mapped))
                }
            }
        }

        val active = sampleActiveWordSyncedLyrics()
        val outcome = LyricsTranslationEngine.translateActiveLyrics(active, "hi")
        assertTrue(outcome is LyricsTranslationEngine.TranslateOutcome.Success)
        val merged = (outcome as LyricsTranslationEngine.TranslateOutcome.Success).lyrics

        // 1 batch attempt + 2 per-line fallback calls = 3 total
        assertEquals(3, requests.size)
        assertEquals("रात को थामे रहो", merged.lines[0].resolveTranslation("hi"))
        assertEquals(1_000L, merged.lines[0].timestampMs)
        assertEquals(null, merged.lines[1].resolveTranslation("hi"))
        assertEquals(4_000L, merged.lines[1].timestampMs)
        assertEquals("हम शांत आसमान में चमकते हैं", merged.lines[2].resolveTranslation("hi"))
        assertEquals(6_500L, merged.lines[2].timestampMs)
    }

    @Test
    fun translationEngine_cachesByContentAndTargetLanguage_andSkipsNetworkForEmbeddedTranslations() = runBlocking {
        var httpCalls = 0
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                httpCalls++
                val response = if (url.contains("tl=hi")) {
                    "रात को थामे रहो\nहम सितारों की तरह चमकते हैं"
                } else {
                    "Aférrate a la noche\nBrillamos como estrellas"
                }
                return HttpOutcome.Success(200, buildGtxResponse(response))
            }
        }

        val active = sampleActiveWordSyncedLyrics()

        // First Hindi call hits network
        val firstHi = LyricsTranslationEngine.translateActiveLyrics(active, "hi")
        assertTrue(firstHi is LyricsTranslationEngine.TranslateOutcome.Success)
        assertFalse((firstHi as LyricsTranslationEngine.TranslateOutcome.Success).fromCache)
        assertEquals(1, httpCalls)

        // Second Hindi call for identical source content hits cache with 0 network calls
        val secondHi = LyricsTranslationEngine.translateActiveLyrics(active, "hi")
        assertTrue(secondHi is LyricsTranslationEngine.TranslateOutcome.Success)
        assertTrue((secondHi as LyricsTranslationEngine.TranslateOutcome.Success).fromCache)
        assertEquals(1, httpCalls)

        // Different language (Spanish) translates and caches separately
        val firstEs = LyricsTranslationEngine.translateActiveLyrics(active, "es")
        assertTrue(firstEs is LyricsTranslationEngine.TranslateOutcome.Success)
        assertFalse((firstEs as LyricsTranslationEngine.TranslateOutcome.Success).fromCache)
        assertEquals(2, httpCalls)

        // Embedded track translation bypasses network entirely
        val embeddedLyrics = ParsedLyrics(
            lines = listOf(
                LyricLine(
                    timestampMs = 1_000L,
                    text = "Hello world",
                    translationsByLang = mapOf("ja" to "こんにちは世界")
                )
            ),
            isSynchronized = true,
            sourceLabel = "Apple TTML",
            availableTranslationLanguages = listOf("ja")
        )
        val embeddedOutcome = LyricsTranslationEngine.translateActiveLyrics(embeddedLyrics, "ja")
        assertTrue(embeddedOutcome is LyricsTranslationEngine.TranslateOutcome.Success)
        val embeddedSuccess = embeddedOutcome as LyricsTranslationEngine.TranslateOutcome.Success
        assertTrue(embeddedSuccess.isFromEmbeddedTrack)
        assertEquals(2, httpCalls)
    }

    @Test
    fun translationEngine_handlesRateLimitNetworkFailureAndMalformedBody_honestly() = runBlocking {
        val active = sampleActiveWordSyncedLyrics()

        // 1. HTTP 429 rate limit
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome = HttpOutcome.HttpError(429, "Too Many Requests")
        }
        val rateLimited = LyricsTranslationEngine.translateActiveLyrics(active, "hi")
        assertTrue(rateLimited is LyricsTranslationEngine.TranslateOutcome.Failure)
        assertEquals(
            LyricsTranslationStatus.RATE_LIMITED,
            (rateLimited as LyricsTranslationEngine.TranslateOutcome.Failure).status
        )
        assertEquals(0, LyricsTranslationEngine.cacheSize())

        // 2. Network timeout
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome = HttpOutcome.NetworkFailure("Socket timeout", isTimeout = true)
        }
        val networkErr = LyricsTranslationEngine.translateActiveLyrics(active, "hi")
        assertTrue(networkErr is LyricsTranslationEngine.TranslateOutcome.Failure)
        assertEquals(
            LyricsTranslationStatus.NETWORK_ERROR,
            (networkErr as LyricsTranslationEngine.TranslateOutcome.Failure).status
        )

        // 3. Malformed / HTML error page
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome = HttpOutcome.Success(200, "<html>Unavailable</html>")
        }
        val malformed = LyricsTranslationEngine.translateActiveLyrics(active, "hi")
        assertTrue(malformed is LyricsTranslationEngine.TranslateOutcome.Failure)
        assertEquals(
            LyricsTranslationStatus.UNAVAILABLE,
            (malformed as LyricsTranslationEngine.TranslateOutcome.Failure).status
        )
    }

    @Test
    fun musicViewModel_translationChangesTranslateActiveLyricsOnly_withZeroLyricsProviderCalls() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        }
        val requestedUrls = CopyOnWriteArrayList<String>()

        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                requestedUrls.add(url)
                return when {
                    url.contains("lrclib.net") -> {
                        val lrcJson = """
                            {
                              "id": 42,
                              "trackName": "Starlight",
                              "artistName": "Muse",
                              "duration": 240,
                              "syncedLyrics": "[00:01.00]Hold you in my arms\n[00:05.50]I just wanted to hold you"
                            }
                        """.trimIndent()
                        HttpOutcome.Success(200, lrcJson)
                    }
                    url.startsWith("https://translate.googleapis.com/translate_a/single") -> {
                        val translated = if (url.contains("tl=hi")) {
                            "तुम्हें अपनी बाहों में थाम लूं\nमैं बस तुम्हें थामना चाहता था"
                        } else {
                            "Tenerte en mis brazos\nSolo quería abrazarte"
                        }
                        HttpOutcome.Success(200, buildGtxResponse(translated))
                    }
                    else -> HttpOutcome.HttpError(404, "Not found")
                }
            }
        }

        val vm = MusicViewModel(app)
        try {
            // Configure LRCLIB + ORIGINAL first so initial fetch loads active lyrics cleanly
            vm.updateLyricsConfig(
                LyricsConfig(
                    selectedSource = LyricsSource.LRCLIB,
                    translationMode = LyricsTranslationMode.ORIGINAL,
                    translationLanguageCode = "en"
                )
            )
            val track = AudioItem(
                uri = Uri.parse("content://media/external/audio/media/991").toString(),
                title = "Starlight",
                artist = "Muse",
                durationMs = 240_000L
            )
            vm.playTrack(track)

            // Wait until LRCLIB active lyrics finish loading
            val loaded = waitUntil(timeoutMs = 5_000L) {
                vm.uiState.value.lyricsStatus == LyricsStatus.LOADED &&
                    vm.uiState.value.lyrics.lines.size == 2
            }
            assertTrue("Expected active LRCLIB lyrics to load", loaded)
            assertEquals(LyricsSource.LRCLIB, vm.uiState.value.activeLyricsSource)

            // Clear all URLs recorded during initial lyrics fetch
            requestedUrls.clear()

            // Switch to DUAL_LINE + Hindi: MUST translate ONLY active lyrics with ZERO lyrics provider searches
            vm.updateLyricsConfig(
                LyricsConfig(
                    selectedSource = LyricsSource.LRCLIB,
                    translationMode = LyricsTranslationMode.DUAL_LINE,
                    translationLanguageCode = "hi"
                )
            )

            val translatedHi = waitUntil(timeoutMs = 5_000L) {
                vm.uiState.value.translationState.status == LyricsTranslationStatus.TRANSLATED &&
                    vm.uiState.value.lyrics.hasTranslationForLanguage("hi")
            }
            assertTrue("Expected Hindi translation to complete", translatedHi)

            assertEquals(1, requestedUrls.size)
            assertTrue(requestedUrls.all { it.startsWith("https://translate.googleapis.com/translate_a/single") })
            assertTrue("Must never query lrclib or other lyrics providers during translation", requestedUrls.none { it.contains("lrclib") })
            assertEquals(LyricsSource.LRCLIB, vm.uiState.value.activeLyricsSource)
            assertEquals("Hold you in my arms", vm.uiState.value.lyrics.lines[0].text)
            assertEquals(1_000L, vm.uiState.value.lyrics.lines[0].timestampMs)
            assertEquals("तुम्हें अपनी बाहों में थाम लूं", vm.uiState.value.lyrics.lines[0].resolveTranslation("hi"))
            assertEquals(5_500L, vm.uiState.value.lyrics.lines[1].timestampMs)
            assertEquals("मैं बस तुम्हें थामना चाहता था", vm.uiState.value.lyrics.lines[1].resolveTranslation("hi"))

            // Switch to REPLACE_ORIGINAL for same language (Hindi): 0 new network calls!
            vm.updateLyricsConfig(
                LyricsConfig(
                    selectedSource = LyricsSource.LRCLIB,
                    translationMode = LyricsTranslationMode.REPLACE_ORIGINAL,
                    translationLanguageCode = "hi"
                )
            )
            assertEquals(1, requestedUrls.size)
            assertEquals(LyricsTranslationStatus.TRANSLATED, vm.uiState.value.translationState.status)

            // Switch to Spanish: translates ONLY active lyrics into Spanish, still 0 lyrics provider calls
            vm.updateLyricsConfig(
                LyricsConfig(
                    selectedSource = LyricsSource.LRCLIB,
                    translationMode = LyricsTranslationMode.DUAL_LINE,
                    translationLanguageCode = "es"
                )
            )
            val translatedEs = waitUntil(timeoutMs = 5_000L) {
                vm.uiState.value.translationState.status == LyricsTranslationStatus.TRANSLATED &&
                    vm.uiState.value.lyrics.hasTranslationForLanguage("es")
            }
            assertTrue("Expected Spanish translation to complete", translatedEs)
            assertEquals(2, requestedUrls.size)
            assertTrue(requestedUrls.all { it.startsWith("https://translate.googleapis.com/translate_a/single") })
            assertEquals("Tenerte en mis brazos", vm.uiState.value.lyrics.lines[0].resolveTranslation("es"))
            // Hindi translation remains preserved alongside original text and timestamps
            assertEquals("तुम्हें अपनी बाहों में थाम लूं", vm.uiState.value.lyrics.lines[0].resolveTranslation("hi"))
            assertEquals("Hold you in my arms", vm.uiState.value.lyrics.lines[0].text)
            assertEquals(1_000L, vm.uiState.value.lyrics.lines[0].timestampMs)
        } finally {
            vm.stopAndDismiss()
        }
    }

    @Test
    fun fullscreenLyricsScreen_threeDisplayModesRenderAndSyncWithOriginalTimestamps() {
        val lyrics = ParsedLyrics(
            lines = listOf(
                LyricLine(
                    timestampMs = 1_000L,
                    text = "Hold on to the golden light across the endless midnight ocean",
                    translationsByLang = mapOf("hi" to "अनंत आधी रात के महासागर के पार सुनहरी रोशनी को थामे रहो")
                ),
                LyricLine(
                    timestampMs = 5_000L,
                    text = "We rise together",
                    translationsByLang = mapOf("hi" to "हम एक साथ उठते हैं")
                ),
                LyricLine(
                    timestampMs = 9_000L,
                    text = "Instrumental outro"
                )
            ),
            isSynchronized = true,
            sourceLabel = "LRCLIB",
            source = LyricsSource.LRCLIB,
            availableTranslationLanguages = listOf("hi")
        )

        var config by mutableStateOf(
            LyricsConfig(
                translationMode = LyricsTranslationMode.ORIGINAL,
                translationLanguageCode = "hi"
            )
        )
        var seekedTimestamp: Long? = null

        composeRule.setContent {
            VishPlayerTheme {
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = 1_200L,
                    lyricsConfig = config,
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = { seekedTimestamp = it },
                    onDismiss = {},
                    onUpdateLyricsConfig = { config = it },
                    translationState = LyricsTranslationState(
                        status = LyricsTranslationStatus.TRANSLATED,
                        targetLanguageCode = "hi",
                        providerName = "Google Translate"
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // 1. ORIGINAL mode: original lines visible, translation lines absent
        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_translation_0", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("lyrics_translation_unavailable_banner").assertDoesNotExist()

        // 2. DUAL_LINE mode: original line first, Hindi translation underneath, tap-to-seek uses original timestamp
        config = config.copy(translationMode = LyricsTranslationMode.DUAL_LINE)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Hold on to the golden light", substring = true)
        composeRule.onNodeWithTag("lyrics_line_translation_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("सुनहरी रोशनी", substring = true)
        composeRule.onNodeWithTag("lyrics_line_1").performClick()
        composeRule.waitForIdle()
        assertEquals(5_000L, seekedTimestamp)

        // 3. REPLACE_ORIGINAL mode: visually shows translated text only while retaining internal timestamps for seek
        seekedTimestamp = null
        config = config.copy(translationMode = LyricsTranslationMode.REPLACE_ORIGINAL)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("lyrics_line_translation_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("सुनहरी रोशनी", substring = true)
        composeRule.onNodeWithTag("lyrics_line_translation_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("हम एक साथ उठते हैं", substring = true)
        // Untranslated line 2 cleanly falls back to original text
        composeRule.onNodeWithTag("lyrics_line_original_2", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Instrumental outro", substring = true)

        // Tapping translated line 1 still seeks to original timestamp 5_000ms
        composeRule.onNodeWithTag("lyrics_line_1").performClick()
        composeRule.waitForIdle()
        assertEquals(5_000L, seekedTimestamp)
    }

    @Test
    fun fullscreenLyricsScreen_showsTranslatingAndHonestRetryStates_andHindiSearchInLanguageSheet() {
        val lyrics = ParsedLyrics(
            lines = listOf(
                LyricLine(timestampMs = 1_000L, text = "Underneath the neon rain"),
                LyricLine(timestampMs = 4_000L, text = "Every heartbeat calls your name")
            ),
            isSynchronized = true,
            sourceLabel = "LRCLIB",
            source = LyricsSource.LRCLIB
        )

        var config by mutableStateOf(
            LyricsConfig(
                translationMode = LyricsTranslationMode.DUAL_LINE,
                translationLanguageCode = "es"
            )
        )
        var translationState by mutableStateOf(
            LyricsTranslationState(
                status = LyricsTranslationStatus.TRANSLATING,
                targetLanguageCode = "es",
                providerName = "Google Translate"
            )
        )
        var retryClicks = 0

        composeRule.setContent {
            VishPlayerTheme {
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = 1_200L,
                    lyricsConfig = config,
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = {},
                    onDismiss = {},
                    onUpdateLyricsConfig = { config = it },
                    translationState = translationState,
                    onRetryTranslation = { retryClicks++ }
                )
            }
        }
        composeRule.waitForIdle()

        // While translating: non-blocking loading banner is shown AND original lyrics remain readable
        composeRule.onNodeWithTag("lyrics_translation_loading_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertIsDisplayed()

        // On rate-limit failure: honest banner + retry action shown; original lyrics remain intact
        translationState = LyricsTranslationState(
            status = LyricsTranslationStatus.RATE_LIMITED,
            targetLanguageCode = "es",
            providerName = "Google Translate",
            errorMessage = "Google Translate rate limit reached (HTTP 429). Tap to retry shortly."
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lyrics_translation_loading_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("lyrics_translation_unavailable_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_translation_retry_button", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_original_0", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("lyrics_translation_unavailable_banner").performClick()
        composeRule.waitForIdle()
        assertEquals(1, retryClicks)

        // Open Lyrics Settings -> Language Selector -> search "Hindi" -> select hi
        composeRule.onNodeWithTag("lyrics_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_language_selector_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_language_search_input").performTextInput("Hindi")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_language_option_hi").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("hi", config.translationLanguageCode)
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            if (condition()) return true
            Thread.sleep(25L)
        }
        ShadowLooper.idleMainLooper()
        return condition()
    }
}
