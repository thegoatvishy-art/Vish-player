package com.example

import com.example.data.model.AudioItem
import com.example.data.model.LyricLine
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.LyricsSyncType
import com.example.data.model.ParsedLyrics
import com.example.player.DefaultLyricsHttpTransport
import com.example.player.HttpOutcome
import com.example.player.LyricsEngine
import com.example.player.LyricsHttpClient
import com.example.player.LyricsHttpTransport
import com.example.player.LyricsQueryBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LyricsEngineRobolectricTest {

    private val sampleTrack = AudioItem(
        uri = "content://audio/test_blinding",
        title = "Blinding Lights",
        artist = "The Weeknd",
        album = "After Hours",
        durationMs = 200_000L
    )

    private val sampleWordTtml = """
        <tt xmlns="http://www.w3.org/ns/ttml">
          <body><div>
            <p begin="00:13.000" end="00:16.000">
              <span begin="13.000" end="13.400">I've</span>
              <span begin="13.500" end="14.000">been</span>
              <span begin="14.100" end="14.700">tryna</span>
              <span begin="14.800" end="15.400">call</span>
            </p>
            <p begin="00:16.500" end="00:19.000">
              <span begin="16.500" end="17.000">I've</span>
              <span begin="17.100" end="17.600">been</span>
              <span begin="17.700" end="18.200">on</span>
              <span begin="18.300" end="18.800">my</span>
              <span begin="18.900" end="19.000">own</span>
            </p>
          </div></body>
        </tt>
    """.trimIndent()

    private val sampleSyncedLrc = """
        [00:13.00]I've been tryna call
        [00:16.50]I've been on my own for long enough
        [00:21.00]Maybe you can show me how to love
    """.trimIndent()

    @After
    fun tearDown() {
        LyricsHttpClient.transport = DefaultLyricsHttpTransport
    }

    @Test
    fun `auto mode fetches all available sources concurrently without stopping at first result and picks best word synced match`() = runBlocking {
        val requestedUrls = ConcurrentHashMap.newKeySet<String>()
        val phases = mutableListOf<LyricsStatus>()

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
                    // Fast line-synced response from LRCLIB (10ms)
                    url.startsWith("https://lrclib.net/api/get") -> {
                        delay(10)
                        HttpOutcome.Success(
                            200,
                            """{"trackName":"Blinding Lights","artistName":"The Weeknd","albumName":"After Hours","duration":200,"syncedLyrics":"[00:13.00]I've been tryna call\n[00:16.50]I've been on my own for long enough"}"""
                        )
                    }
                    // Slower word-synced TTML response from BetterLyrics (80ms) — Auto MUST wait and prefer this!
                    url.startsWith("https://lyrics-api.boidu.dev/getLyrics") && !url.contains("source=qq") -> {
                        delay(80)
                        val b64 = Base64.getEncoder().encodeToString(sampleWordTtml.toByteArray(Charsets.UTF_8))
                        HttpOutcome.Success(
                            200,
                            """{"title":"Blinding Lights","artist":"The Weeknd","duration":200,"ttml":"$b64"}"""
                        )
                    }
                    // Wrong song from lrc.red — MUST be rejected by scorer!
                    url.startsWith("https://lrc.red/search.json") -> {
                        HttpOutcome.Success(
                            200,
                            """[{"title":"Totally Unrelated Track","artist":"Someone Else","duration":310,"isrc":"WRONG001"}]"""
                        )
                    }
                    // Rate-limited SimpMusic (HTTP 429) — MUST NOT crash or block other sources
                    url.startsWith("https://api-lyrics.simpmusic.org") -> {
                        HttpOutcome.HttpError(429, """{"error":"Too Many Requests"}""")
                    }
                    // Network error on Megalobiz — MUST NOT block other sources
                    url.startsWith("https://www.megalobiz.com") -> {
                        HttpOutcome.NetworkFailure("Connection reset")
                    }
                    else -> HttpOutcome.HttpError(404, "")
                }
            }
        }

        val query = LyricsQueryBuilder.build(sampleTrack)
        val result = LyricsEngine.fetchLyrics(
            track = sampleTrack,
            query = query,
            localCandidate = null,
            config = LyricsConfig(selectedSource = LyricsSource.AUTO, preferWordSynced = true),
            isNetworkAvailable = true,
            onPhaseChanged = { phase, _ -> synchronized(phases) { phases.add(phase) } }
        )

        // All 12 unkeyed providers queried concurrently (Musixmatch & Genius are API_KEY_REQUIRED)
        assertEquals(12, result.queriedCount)
        assertTrue(requestedUrls.any { it.contains("lrclib.net") })
        assertTrue(requestedUrls.any { it.contains("lyrics-api.boidu.dev") })
        assertTrue(requestedUrls.any { it.contains("lrc.red") })
        assertTrue(requestedUrls.any { it.contains("simpmusic.org") })
        assertTrue(requestedUrls.any { it.contains("kugou.com") })
        assertTrue(requestedUrls.any { it.contains("megalobiz.com") })

        // Winner is word-synced BetterLyrics even though LRCLIB finished first
        assertEquals(LyricsStatus.LOADED, result.status)
        assertEquals(LyricsSource.BETTER_LYRICS, result.activeSource)
        assertEquals(LyricsSyncType.WORD_SYNCED, result.lyrics?.syncType)
        assertTrue(result.lyrics?.hasWordTiming == true)

        // Outcomes map retains ALL providers' results for in-player Source Selection
        assertEquals(LyricsStatus.LOADED, result.providerOutcomes[LyricsSource.LRCLIB]?.status)
        assertEquals(LyricsSyncType.LINE_SYNCED, result.providerOutcomes[LyricsSource.LRCLIB]?.lyrics?.syncType)
        assertEquals(LyricsStatus.LOADED, result.providerOutcomes[LyricsSource.BETTER_LYRICS]?.status)
        assertEquals(LyricsStatus.PROVIDER_UNAVAILABLE, result.providerOutcomes[LyricsSource.SIMP_MUSIC]?.status)
        assertEquals(LyricsStatus.NETWORK_ERROR, result.providerOutcomes[LyricsSource.MEGALOBIZ]?.status)
        assertEquals(LyricsStatus.NO_LYRICS_FOUND, result.providerOutcomes[LyricsSource.IRC_RED_BEST]?.status)
        assertEquals(LyricsStatus.API_KEY_REQUIRED, result.providerOutcomes[LyricsSource.MUSIXMATCH]?.status)
        assertEquals(LyricsStatus.API_KEY_REQUIRED, result.providerOutcomes[LyricsSource.GENIUS]?.status)

        // Verified phase progression
        assertTrue(phases.contains(LyricsStatus.SEARCHING))
        assertTrue(phases.contains(LyricsStatus.FETCHING_SOURCES))
        assertTrue(phases.contains(LyricsStatus.COMPARING_RESULTS))
    }

    @Test
    fun `auto mode prefers line synced over unsynced and deduplicates identical lyrics`() = runBlocking {
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                return when {
                    url.startsWith("https://lrclib.net/api/get") -> {
                        HttpOutcome.Success(
                            200,
                            """{"trackName":"Blinding Lights","artistName":"The Weeknd","albumName":"After Hours","duration":200,"syncedLyrics":"[00:13.00]I've been tryna call\n[00:16.50]I've been on my own for long enough"}"""
                        )
                    }
                    url.startsWith("https://api-lyrics.simpmusic.org") -> {
                        // Same synced lines as LRCLIB (duplicate candidate) + singular field name test
                        HttpOutcome.Success(
                            200,
                            """{"data":[{"songTitle":"Blinding Lights","artistName":"The Weeknd","durationSeconds":200,"syncedLyric":"[00:13.00]I've been tryna call\n[00:16.50]I've been on my own for long enough"}]}"""
                        )
                    }
                    url.startsWith("https://lyrics-api.boidu.dev/getLyrics") && !url.contains("source=qq") -> {
                        // Unsynced plain lyrics only
                        HttpOutcome.Success(
                            200,
                            """{"title":"Blinding Lights","artist":"The Weeknd","lyrics":"I've been tryna call\nI've been on my own for long enough"}"""
                        )
                    }
                    else -> HttpOutcome.HttpError(404, "")
                }
            }
        }

        val result = LyricsEngine.fetchLyrics(
            track = sampleTrack,
            query = LyricsQueryBuilder.build(sampleTrack),
            localCandidate = null,
            config = LyricsConfig(selectedSource = LyricsSource.AUTO, preferWordSynced = true)
        )

        assertEquals(LyricsStatus.LOADED, result.status)
        assertEquals(LyricsSyncType.LINE_SYNCED, result.lyrics?.syncType)
        // LRCLIB wins deduplicated tie over SimpMusic due to higher reliability score
        assertEquals(LyricsSource.LRCLIB, result.activeSource)
        assertEquals(LyricsStatus.LOADED, result.providerOutcomes[LyricsSource.SIMP_MUSIC]?.status)
    }

    @Test
    fun `manual mode queries ONLY selected source without silent fallback and supports retry recovery`() = runBlocking {
        val requestedUrls = ConcurrentHashMap.newKeySet<String>()
        val failLrclib = AtomicBoolean(true)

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
                    url.startsWith("https://lrclib.net/") -> {
                        if (failLrclib.get()) HttpOutcome.NetworkFailure("Temporary timeout", isTimeout = true)
                        else HttpOutcome.Success(
                            200,
                            """{"trackName":"Blinding Lights","artistName":"The Weeknd","duration":200,"syncedLyrics":"[00:13.00]I've been tryna call\n[00:16.50]I've been on my own"}"""
                        )
                    }
                    // BetterLyrics would succeed if called — manual LRCLIB MUST NOT call it!
                    url.startsWith("https://lyrics-api.boidu.dev/") -> {
                        HttpOutcome.Success(200, sampleWordTtml)
                    }
                    else -> HttpOutcome.HttpError(404, "")
                }
            }
        }

        val query = LyricsQueryBuilder.build(sampleTrack)
        val firstAttempt = LyricsEngine.fetchLyrics(
            track = sampleTrack,
            query = query,
            localCandidate = null,
            config = LyricsConfig(selectedSource = LyricsSource.LRCLIB)
        )

        assertEquals(LyricsStatus.NETWORK_ERROR, firstAttempt.status)
        assertNull(firstAttempt.lyrics)
        assertEquals(LyricsSource.LRCLIB, firstAttempt.activeSource)
        assertEquals(1, firstAttempt.queriedCount)
        assertTrue(requestedUrls.all { it.contains("lrclib.net") })

        // Retry after recovery succeeds cleanly
        failLrclib.set(false)
        requestedUrls.clear()
        val retryAttempt = LyricsEngine.fetchLyrics(
            track = sampleTrack,
            query = query,
            localCandidate = null,
            config = LyricsConfig(selectedSource = LyricsSource.LRCLIB)
        )
        assertEquals(LyricsStatus.LOADED, retryAttempt.status)
        assertEquals(LyricsSource.LRCLIB, retryAttempt.activeSource)
        assertEquals("LRCLIB", retryAttempt.lyrics?.sourceLabel)
        assertTrue(requestedUrls.all { it.contains("lrclib.net") })
    }

    @Test
    fun `offline mode returns NETWORK_ERROR with zero HTTP calls or uses valid local fallback in Auto`() = runBlocking {
        val callCount = AtomicInteger(0)
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                callCount.incrementAndGet()
                return HttpOutcome.Success(200, "")
            }
        }

        val query = LyricsQueryBuilder.build(sampleTrack)
        val offlineAuto = LyricsEngine.fetchLyrics(
            track = sampleTrack,
            query = query,
            localCandidate = null,
            config = LyricsConfig(selectedSource = LyricsSource.AUTO),
            isNetworkAvailable = false
        )
        assertEquals(LyricsStatus.NETWORK_ERROR, offlineAuto.status)
        assertEquals(0, callCount.get())

        val offlineManual = LyricsEngine.fetchLyrics(
            track = sampleTrack,
            query = query,
            localCandidate = null,
            config = LyricsConfig(selectedSource = LyricsSource.LRCLIB),
            isNetworkAvailable = false
        )
        assertEquals(LyricsStatus.NETWORK_ERROR, offlineManual.status)
        assertEquals(0, callCount.get())

        val local = ParsedLyrics(
            lines = listOf(
                LyricLine(13_000L, "I've been tryna call"),
                LyricLine(16_500L, "I've been on my own")
            ),
            isSynchronized = true,
            sourceLabel = "Local .lrc"
        )
        val offlineWithLocal = LyricsEngine.fetchLyrics(
            track = sampleTrack,
            query = query,
            localCandidate = local,
            config = LyricsConfig(selectedSource = LyricsSource.AUTO),
            isNetworkAvailable = false
        )
        assertEquals(LyricsStatus.LOADED, offlineWithLocal.status)
        assertEquals("Local .lrc", offlineWithLocal.lyrics?.sourceLabel)
        assertEquals(0, callCount.get())
    }

    @Test
    fun `switching songs cancels in-flight concurrent fetch cleanly`() = runBlocking {
        val started = AtomicInteger(0)
        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                started.incrementAndGet()
                delay(5_000L)
                return HttpOutcome.HttpError(404, "")
            }
        }

        val job = async {
            LyricsEngine.fetchLyrics(
                track = sampleTrack,
                query = LyricsQueryBuilder.build(sampleTrack),
                localCandidate = null,
                config = LyricsConfig(selectedSource = LyricsSource.AUTO)
            )
        }
        delay(60L)
        assertTrue("Expected concurrent requests to be active", started.get() >= 4)
        job.cancel()
        var cancelled = false
        try {
            job.await()
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun `all 12 unkeyed providers parse authentic protocol responses accurately`() = runBlocking {
        val b64Ttml = Base64.getEncoder().encodeToString(sampleWordTtml.toByteArray(Charsets.UTF_8))
        val b64Lrc = Base64.getEncoder().encodeToString(sampleSyncedLrc.toByteArray(Charsets.UTF_8))

        LyricsHttpClient.transport = object : LyricsHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                body: String?,
                headers: Map<String, String>,
                connectTimeoutMs: Int,
                readTimeoutMs: Int
            ): HttpOutcome {
                return when {
                    url.startsWith("https://lrc.red/search.json") -> HttpOutcome.Success(
                        200,
                        """{"results":[{"title":"Blinding Lights","artists":["The Weeknd"],"album":"After Hours","duration":200000,"isrc":"USUG11904206"}]}"""
                    )
                    url == "https://lrc.red/s/USUG11904206.ttml" -> HttpOutcome.Success(200, sampleWordTtml)

                    url.startsWith("https://lyricsplus.binimum.org/v2/lyrics/get") -> HttpOutcome.Success(
                        200,
                        """{"metadata":{"title":"Blinding Lights","artist":"The Weeknd","duration":200000},"lyrics":[{"time":13000,"syllabus":[{"time":13000,"text":"I've "},{"time":13500,"text":"been "},{"time":14100,"text":"tryna "},{"time":14800,"text":"call"}]}]}"""
                    )
                    url.startsWith("https://lyricsplus.prjktla.my.id") -> HttpOutcome.NetworkFailure("Mirror down")
                    url.startsWith("https://lyricsplus.atomix.one/v2/lyrics/get") -> HttpOutcome.Success(
                        200,
                        """{"metadata":{"title":"Blinding Lights","artist":"The Weeknd","duration":200000},"lyrics":[{"time":13000,"syllabus":[{"time":13000,"text":"I've "},{"time":13500,"text":"been "},{"time":14100,"text":"tryna "},{"time":14800,"text":"call"}]}]}"""
                    )
                    url.startsWith("https://lyrics-api.boidu.dev/getLyrics") && !url.contains("source=qq") -> HttpOutcome.Success(
                        200,
                        """{"title":"Blinding Lights","artist":"The Weeknd","ttml":"$b64Ttml"}"""
                    )
                    url.startsWith("https://lyrics-api.boidu.dev/qq/getLyrics") -> HttpOutcome.Success(
                        200,
                        sampleWordTtml
                    )
                    url.startsWith("https://api-lyrics.simpmusic.org/v1/search") -> HttpOutcome.Success(
                        200,
                        """{"data":[{"songTitle":"Blinding Lights","artistName":"The Weeknd","durationSeconds":200,"syncedLyric":"[00:13.00]I've been tryna call\n[00:16.50]I've been on my own"}]}"""
                    )
                    url.startsWith("https://www.youtube.com/youtubei/v1/search") -> HttpOutcome.Success(
                        200,
                        """{"contents":{"videoId":"4NRXx6U8ABQ"}}"""
                    )
                    url.startsWith("https://www.youtube.com/watch?v=4NRXx6U8ABQ") -> HttpOutcome.Success(
                        200,
                        """<html><script>var ytInitialPlayerResponse = {"videoDetails":{"title":"The Weeknd - Blinding Lights","author":"The Weeknd","lengthSeconds":"200"},"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[{"baseUrl":"https://www.youtube.com/api/timedtext?v=4NRXx6U8ABQ","languageCode":"en","kind":""}]}}};</script></html>"""
                    )
                    url.startsWith("https://www.youtube.com/api/timedtext") -> HttpOutcome.Success(
                        200,
                        """{"events":[{"tStartMs":13000,"segs":[{"utf8":"I've ","tOffsetMs":0},{"utf8":"been ","tOffsetMs":400},{"utf8":"tryna call","tOffsetMs":900}]},{"tStartMs":16500,"segs":[{"utf8":"I've been on my own","tOffsetMs":0}]}]}"""
                    )
                    url.startsWith("https://music.youtube.com/youtubei/v1/search") -> HttpOutcome.Success(
                        200,
                        """{"musicResponsiveListItemRenderer":{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Blinding Lights"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"The Weeknd"}]}}}],"playlistItemData":{"videoId":"fHI8X4OXluQ"}}}"""
                    )
                    url.startsWith("https://music.youtube.com/youtubei/v1/next") -> HttpOutcome.Success(
                        200,
                        """{"tabs":[{"tabRenderer":{"endpoint":{"browseEndpoint":{"browseId":"MPLYt12345"}}}}]}"""
                    )
                    url.startsWith("https://music.youtube.com/youtubei/v1/browse") -> HttpOutcome.Success(
                        200,
                        """{"lyrics":[{"startTimeMs":"13000","lyricLine":"I've been tryna call"},{"startTimeMs":"16500","lyricLine":"I've been on my own"}]}"""
                    )
                    url.startsWith("https://www.megalobiz.com/search/all") -> HttpOutcome.Success(
                        200,
                        """<html><a href="/lrc/maker/The-Weeknd-Blinding-Lights.12345">The Weeknd - Blinding Lights</a></html>"""
                    )
                    url.startsWith("https://www.megalobiz.com/lrc/maker/") -> HttpOutcome.Success(
                        200,
                        """<div id="lrc_12345_details">[00:13.00]I've been tryna call<br/>[00:16.50]I've been on my own</div>"""
                    )
                    url.startsWith("https://lyrics.kugou.com/search") -> HttpOutcome.Success(
                        200,
                        """{"candidates":[{"id":"991","accesskey":"ABC","song":"Blinding Lights","singer":"The Weeknd","duration":200000}]}"""
                    )
                    url.contains("lyrics.kugou.com/download") && url.contains("fmt=krc") -> HttpOutcome.HttpError(404, "")
                    url.contains("lyrics.kugou.com/download") && url.contains("fmt=lrc") -> HttpOutcome.Success(
                        200,
                        """{"content":"$b64Lrc"}"""
                    )
                    url.startsWith("https://lrclib.net/api/get") -> HttpOutcome.Success(
                        200,
                        """{"trackName":"Blinding Lights","artistName":"The Weeknd","albumName":"After Hours","duration":200,"syncedLyrics":"[00:13.00]I've been tryna call\n[00:16.50]I've been on my own"}"""
                    )
                    else -> HttpOutcome.HttpError(404, "")
                }
            }
        }

        val query = LyricsQueryBuilder.build(sampleTrack)
        val unkeyedSources = listOf(
            LyricsSource.IRC_RED_BEST,
            LyricsSource.IRC_RED_CURRENT,
            LyricsSource.BINI_LYRICS,
            LyricsSource.BETTER_LYRICS,
            LyricsSource.BETTER_LYRICS_PORTATO,
            LyricsSource.LYRICS_PLUS,
            LyricsSource.SIMP_MUSIC,
            LyricsSource.YOUTUBE_CAPTIONS,
            LyricsSource.YOUTUBE_MUSIC,
            LyricsSource.MEGALOBIZ,
            LyricsSource.KUGOU,
            LyricsSource.LRCLIB
        )

        for (src in unkeyedSources) {
            val res = LyricsEngine.fetchLyrics(
                track = sampleTrack,
                query = query,
                localCandidate = null,
                config = LyricsConfig(selectedSource = src, preferWordSynced = true)
            )
            assertEquals("Expected LOADED for ${src.displayName}", LyricsStatus.LOADED, res.status)
            assertNotNull("Expected non-null lyrics for ${src.displayName}", res.lyrics)
            assertTrue("Expected lines for ${src.displayName}", res.lyrics!!.lines.isNotEmpty())
            assertEquals("Expected source tag for ${src.displayName}", src, res.activeSource)
            assertTrue("Expected synced lyrics for ${src.displayName}", res.lyrics!!.isSynchronized)
        }
    }
}
