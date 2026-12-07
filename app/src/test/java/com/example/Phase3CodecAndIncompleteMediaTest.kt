package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderCapabilities
import com.example.data.model.VideoDecoderMode
import com.example.player.AudioSyncDelayProcessor
import com.example.player.DeviceDecoderInspector
import com.example.player.IncompleteMediaInspector
import com.example.player.VishLoadErrorHandlingPolicy
import com.example.player.VishRenderersFactory
import com.example.player.VishSeekableDataSource
import com.example.ui.player.AudioTracksBottomSheet
import com.example.ui.theme.VishPlayerTheme
import com.example.util.FormatUtils
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3CodecAndIncompleteMediaTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `friendlyCodecName maps requested video and audio codecs cleanly`() {
        assertEquals("H.264 / AVC", FormatUtils.friendlyCodecName("video/avc"))
        assertEquals("H.265 / HEVC", FormatUtils.friendlyCodecName("video/hevc"))
        assertEquals("VP8", FormatUtils.friendlyCodecName("video/x-vnd.on2.vp8"))
        assertEquals("VP9", FormatUtils.friendlyCodecName("video/x-vnd.on2.vp9"))
        assertEquals("AV1", FormatUtils.friendlyCodecName("video/av01"))
        assertEquals("MPEG-4", FormatUtils.friendlyCodecName("video/mp4v-es"))
        assertEquals("Dolby Vision", FormatUtils.friendlyCodecName("video/dolby-vision"))
        assertEquals("VC-1", FormatUtils.friendlyCodecName("video/vc1"))

        assertEquals("AAC", FormatUtils.friendlyCodecName("audio/mp4a-latm;codecs=mp4a.40.2"))
        assertEquals("MP3", FormatUtils.friendlyCodecName("audio/mpeg"))
        assertEquals("FLAC", FormatUtils.friendlyCodecName("audio/flac"))
        assertEquals("Opus", FormatUtils.friendlyCodecName("audio/opus"))
        assertEquals("Vorbis", FormatUtils.friendlyCodecName("audio/vorbis"))
        assertEquals("AC-3", FormatUtils.friendlyCodecName("audio/ac3"))
        assertEquals("E-AC-3", FormatUtils.friendlyCodecName("audio/eac3"))
        assertEquals("E-AC-3", FormatUtils.friendlyCodecName("audio/eac3-joc"))
        assertEquals("DTS", FormatUtils.friendlyCodecName("audio/vnd.dts.hd"))
        assertEquals("TrueHD", FormatUtils.friendlyCodecName("audio/true-hd"))
        assertEquals("AC-4", FormatUtils.friendlyCodecName("audio/ac4"))
        assertEquals("PCM / WAV", FormatUtils.friendlyCodecName("audio/raw"))
        assertEquals("Unknown", FormatUtils.friendlyCodecName(null))
    }

    @Test
    fun `decoder fallback cascade is loop-free and respects device capabilities`() {
        val fullCaps = DecoderCapabilities(
            videoHwAvailable = true,
            videoHwPlusAvailable = true,
            videoSwAvailable = true,
            audioHwAvailable = true,
            audioSwAvailable = true,
            videoHwDecoderCount = 2,
            videoSwDecoderCount = 2,
            audioHwDecoderCount = 1,
            audioSwDecoderCount = 2,
            supportedVideoCodecs = listOf("H.264 / AVC", "H.265 / HEVC", "VP9"),
            supportedAudioCodecs = listOf("AAC", "MP3", "Opus")
        )

        // HW+ -> HW -> SW -> null (when HW+ and HW both attempted)
        val step1 = DeviceDecoderInspector.nextVideoFallbackMode(
            currentMode = VideoDecoderMode.HW_PLUS,
            capabilities = fullCaps,
            attemptedModes = setOf(VideoDecoderMode.HW_PLUS)
        )
        assertEquals(VideoDecoderMode.HW, step1)

        val step2 = DeviceDecoderInspector.nextVideoFallbackMode(
            currentMode = VideoDecoderMode.HW,
            capabilities = fullCaps,
            attemptedModes = setOf(VideoDecoderMode.HW_PLUS, VideoDecoderMode.HW)
        )
        assertEquals(VideoDecoderMode.SW, step2)

        val step3 = DeviceDecoderInspector.nextVideoFallbackMode(
            currentMode = VideoDecoderMode.SW,
            capabilities = fullCaps,
            attemptedModes = setOf(VideoDecoderMode.HW_PLUS, VideoDecoderMode.HW, VideoDecoderMode.SW)
        )
        assertNull(step3)

        // When HW is absent, HW+ skips straight to SW
        val swOnlyCaps = fullCaps.copy(videoHwAvailable = false, videoHwPlusAvailable = false)
        assertEquals(
            VideoDecoderMode.SW,
            DeviceDecoderInspector.nextVideoFallbackMode(
                currentMode = VideoDecoderMode.HW_PLUS,
                capabilities = swOnlyCaps,
                attemptedModes = setOf(VideoDecoderMode.HW_PLUS)
            )
        )

        // Audio cascade HW -> SW -> null
        assertEquals(
            AudioDecoderMode.SW,
            DeviceDecoderInspector.nextAudioFallbackMode(
                currentMode = AudioDecoderMode.HW,
                capabilities = fullCaps,
                attemptedModes = setOf(AudioDecoderMode.HW)
            )
        )
        assertNull(
            DeviceDecoderInspector.nextAudioFallbackMode(
                currentMode = AudioDecoderMode.SW,
                capabilities = fullCaps,
                attemptedModes = setOf(AudioDecoderMode.HW, AudioDecoderMode.SW)
            )
        )
    }

    @Test
    fun `device decoder inspector and renderers factory initialize safely across all modes`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val caps = DeviceDecoderInspector.inspect()
        assertTrue(caps.audioSwAvailable)
        // Raw PCM always reports true without invoking missing codec crashes
        assertTrue(DeviceDecoderInspector.hasDecoderForMime("audio/raw"))

        val processor = AudioSyncDelayProcessor().apply { delayMs = 100L }
        VideoDecoderMode.entries.forEach { vMode ->
            AudioDecoderMode.entries.forEach { aMode ->
                val factory = VishRenderersFactory(
                    context = app,
                    videoDecoderMode = vMode,
                    audioDecoderMode = aMode,
                    audioSyncProcessor = processor,
                    onDecoderFallback = { _, _ -> }
                )
                assertNotNull(factory)
            }
        }
    }

    @Test
    fun `load error policy fails fast on parser, missing file, and out-of-range seek errors`() {
        val localPolicy = VishLoadErrorHandlingPolicy(isOnline = false)
        val onlinePolicy = VishLoadErrorHandlingPolicy(isOnline = true)
        val dummyLoadInfo = androidx.media3.exoplayer.source.LoadEventInfo(
            0L,
            DataSpec(Uri.parse("file:///tmp/partial.mkv")),
            0L
        )
        val dummyMediaInfo = androidx.media3.exoplayer.source.MediaLoadData(C.DATA_TYPE_MEDIA)

        fun errorInfo(ex: IOException, count: Int) = LoadErrorHandlingPolicy.LoadErrorInfo(
            dummyLoadInfo,
            dummyMediaInfo,
            ex,
            count
        )

        // Non-recoverable container/missing-file/tail-seek errors never retry endlessly
        assertEquals(
            C.TIME_UNSET,
            localPolicy.getRetryDelayMsFor(
                errorInfo(ParserException.createForMalformedContainer("Missing moov atom", null), 1)
            )
        )
        assertEquals(
            C.TIME_UNSET,
            localPolicy.getRetryDelayMsFor(errorInfo(FileNotFoundException("gone"), 1))
        )
        assertEquals(
            C.TIME_UNSET,
            localPolicy.getRetryDelayMsFor(
                errorInfo(DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE), 1)
            )
        )

        // Generic local I/O retries at most once (150ms), then terminates cleanly
        assertEquals(150L, localPolicy.getRetryDelayMsFor(errorInfo(IOException("transient"), 1)))
        assertEquals(C.TIME_UNSET, localPolicy.getRetryDelayMsFor(errorInfo(IOException("transient"), 2)))
        assertEquals(1, localPolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))

        // Online streams keep standard multi-retry policy
        assertTrue(onlinePolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA) >= 3)
    }

    @Test
    fun `seekable content data source handles truncated files with stale declared size gracefully`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val partialBytes = ByteArray(256) { ((it * 13) and 0xFF).toByte() }
        val tempPartFile = File(app.cacheDir, "phase3_truncated.mp4.part").apply {
            writeBytes(partialBytes)
        }
        try {
            val authority = "com.example.test.phase3.truncated"
            val staleReportedSize = 1024L
            val provider = object : ContentProvider() {
                override fun onCreate(): Boolean = true
                override fun query(
                    uri: Uri,
                    projection: Array<out String>?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                    sortOrder: String?
                ): Cursor {
                    return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
                        addRow(arrayOf<Any>(tempPartFile.name, staleReportedSize))
                    }
                }
                override fun getType(uri: Uri): String = "video/mp4"
                override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
                override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
                override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
                    val pfd = ParcelFileDescriptor.open(tempPartFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    return AssetFileDescriptor(pfd, 0L, staleReportedSize)
                }
            }
            provider.attachInfo(app, ProviderInfo().apply { this.authority = authority })
            ShadowContentResolver.registerProviderInternal(authority, provider)

            val contentUri = Uri.parse("content://$authority/partial")
            val ds = VishSeekableDataSource(app, DefaultDataSource.Factory(app).createDataSource())

            // Even if declared size says 1024 bytes, reading past the actual 256 bytes returns RESULT_END_OF_INPUT cleanly
            val openedLen = ds.open(DataSpec(contentUri, 0L, C.LENGTH_UNSET.toLong()))
            assertEquals(staleReportedSize, openedLen)

            val collected = ByteArray(256)
            var offset = 0
            while (offset < collected.size) {
                val n = ds.read(collected, offset, collected.size - offset)
                assertTrue(n > 0)
                offset += n
            }
            assertArrayEquals(partialBytes, collected)

            // Next read hits physical EOF -> RESULT_END_OF_INPUT (no EOFException crash!)
            val eofRead = ds.read(ByteArray(64), 0, 64)
            assertEquals(C.RESULT_END_OF_INPUT, eofRead)
            ds.close()

            // Seeking beyond stale declared length raises ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE so ViewModel can recover
            var outOfRangeCode: Int? = null
            try {
                ds.open(DataSpec(contentUri, 2048L, C.LENGTH_UNSET.toLong()))
            } catch (e: DataSourceException) {
                outOfRangeCode = e.reason
            } finally {
                ds.close()
            }
            assertEquals(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, outOfRangeCode)
        } finally {
            tempPartFile.delete()
        }
    }

    @Test
    fun `incomplete media inspector is non-destructive and reports missing header honestly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val originalGarbage = ByteArray(128) { (it xor 0x5A).toByte() }
        val corruptFile = File(app.cacheDir, "corrupt_partial.mkv.part").apply {
            writeBytes(originalGarbage)
        }
        try {
            val uri = Uri.fromFile(corruptFile)
            val report = IncompleteMediaInspector.inspectLocalMedia(app, uri)
            assertFalse(report.hasValidHeader)
            assertEquals(0L, report.durationMs)
            assertNotNull(report.issueHint)
            // Original partial file must remain untouched byte-for-byte
            assertArrayEquals(originalGarbage, corruptFile.readBytes())
        } finally {
            corruptFile.delete()
        }
    }

    @Test
    fun `audio tracks dialog marks unsupported embedded audio tracks clearly and blocks selection`() {
        var selectedTrackId: String? = null
        val tracks = listOf(
            AudioTrackInfo(
                groupIndex = 0,
                trackIndex = 0,
                id = "0:0",
                label = "English",
                language = "English",
                codec = "AAC",
                channels = "Stereo 2.0",
                sampleRateHz = 48000,
                bitrateBps = 192000,
                isSelected = true,
                isSupported = true
            ),
            AudioTrackInfo(
                groupIndex = 0,
                trackIndex = 1,
                id = "0:1",
                label = "Director Track",
                language = "English",
                codec = "DTS",
                channels = "5.1 Surround",
                sampleRateHz = 48000,
                bitrateBps = 768000,
                isSelected = false,
                isSupported = false
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true) {
                AudioTracksBottomSheet(
                    tracks = tracks,
                    isAudioDisabled = false,
                    externalAudioName = null,
                    audioSyncOffsetMs = 0L,
                    onSelectTrack = { selectedTrackId = it.id },
                    onDisableAudio = {},
                    onAddExternalAudio = {},
                    onClearExternalAudio = {},
                    onAdjustSyncOffset = {},
                    onResetSyncOffset = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("audio_track_item_0").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_track_item_1").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_track_item_1").assertIsNotEnabled()
        composeRule.onNodeWithText("DTS").assertIsDisplayed()
        composeRule.onNodeWithText("Unsupported").assertIsDisplayed()

        // Supported track invokes callback cleanly
        composeRule.onNodeWithTag("audio_track_item_0").performClick()
        assertEquals("0:0", selectedTrackId)
    }
}
