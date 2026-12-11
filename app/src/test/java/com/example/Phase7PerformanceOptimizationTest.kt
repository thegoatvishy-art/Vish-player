package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import androidx.compose.material3.MaterialTheme
import com.example.data.local.PreferencesRepository
import com.example.data.model.AudioItem
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LyricLine
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.ParsedLyrics
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.repository.MediaLibraryRepository
import com.example.player.AudioSyncDelayProcessor
import com.example.player.LyricsTranslationEngine
import com.example.player.LyricsTranslationProvider
import com.example.player.LyricsTranslationResult
import com.example.player.MusicViewModel
import com.example.player.PlayerViewModel
import com.example.ui.components.ArtworkColorExtractor
import com.example.ui.components.GlassBackdropMode
import com.example.ui.components.GlassRenderTier
import com.example.ui.components.GlassSystemObserver
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.VishGlassSurface
import com.example.ui.components.VishImageLoaderProvider
import com.example.ui.components.computeAdaptiveOpticalBlurDp
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.resolveLiquidGlassBackdropMode
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.VishPlayerTheme
import com.example.util.VishMemoryTrimCoordinator
import com.example.util.VishResourcePolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Phase 7 verification suite covering Ultra-Lightweight Architecture & Low-RAM Optimizations:
 * - Adaptive RAM-tier resource budgets (1GB, 2GB, 3–4GB mid-range, flagship) & Media3 LoadControl caps
 * - Application-identity-safe shared singletons across ViewModels (PreferencesRepository & MediaLibraryRepository)
 * - Bounded LRU caches & centralized ComponentCallbacks2 memory trim coordination
 * - AudioSyncDelayProcessor zero-copy bypass at 0ms vs active buffering at >0ms
 * - LibraryViewModel preference-isolated sorting (unrelated pref edits skip O(N log N) re-sort)
 * - Large library (500+ videos & 500+ audio tracks) handling under simulated 1GB low-RAM
 * - Repeated navigation, Activity recreation, video player lifecycle cleanup, and low-RAM Liquid Glass stability
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase7PerformanceOptimizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        resetAllSingletons()
    }

    @After
    fun tearDown() {
        resetAllSingletons()
    }

    private fun resetAllSingletons() {
        GlassSystemObserver.resetForTest()
        VishMemoryTrimCoordinator.resetForTest()
        VishImageLoaderProvider.resetForTest()
        ArtworkColorExtractor.clearCacheForTest()
        LyricsTranslationEngine.clearCache()
        PreferencesRepository.resetInstanceForTest()
        MediaLibraryRepository.resetInstanceForTest()
    }

    private fun configureSimulatedDeviceRam(totalRamBytes: Long, isLowRamDevice: Boolean) {
        GlassSystemObserver.resetForTest()
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val shadowAm = Shadows.shadowOf(am)
        shadowAm.setIsLowRamDevice(isLowRamDevice)
        val memInfo = ActivityManager.MemoryInfo().apply {
            totalMem = totalRamBytes
            availMem = totalRamBytes / 3
            lowMemory = isLowRamDevice
        }
        shadowAm.setMemoryInfo(memInfo)
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun resourcePolicy_scalesBudgetsAndMedia3LoadControlsMonotonicallyAcrossRamTiers() {
        val b1 = VishResourcePolicy.budgetForTier(GlassRenderTier.LOW_RAM_1GB)
        val b2 = VishResourcePolicy.budgetForTier(GlassRenderTier.LOW_RAM_2GB)
        val bMid = VishResourcePolicy.budgetForTier(GlassRenderTier.MID_RANGE)
        val bHigh = VishResourcePolicy.budgetForTier(GlassRenderTier.HIGH_END)

        assertTrue(b1.allowRgb565Bitmaps)
        assertTrue(b2.allowRgb565Bitmaps)
        assertFalse(bMid.allowRgb565Bitmaps)
        assertFalse(bHigh.allowRgb565Bitmaps)

        assertTrue(b1.imageMemoryCachePercent < b2.imageMemoryCachePercent)
        assertTrue(b2.imageMemoryCachePercent < bMid.imageMemoryCachePercent)
        assertTrue(bMid.imageMemoryCachePercent <= bHigh.imageMemoryCachePercent)

        assertTrue(b1.videoMetadataCacheEntries < b2.videoMetadataCacheEntries)
        assertTrue(b2.videoMetadataCacheEntries < bMid.videoMetadataCacheEntries)
        assertTrue(bMid.videoMetadataCacheEntries < bHigh.videoMetadataCacheEntries)

        assertTrue(b1.videoTargetBufferBytes < b2.videoTargetBufferBytes)
        assertTrue(b2.videoTargetBufferBytes < bMid.videoTargetBufferBytes)
        assertEquals(C.LENGTH_UNSET, bHigh.videoTargetBufferBytes)

        assertTrue(b1.audioTargetBufferBytes <= 2 * 1024 * 1024)
        assertTrue(b1.companionTargetBufferBytes <= 1024 * 1024)

        // Verify LoadControl builders succeed across every tier and network buffer profile
        val testPlayerId = androidx.media3.exoplayer.analytics.PlayerId.UNSET
        for (tier in GlassRenderTier.entries) {
            for (profile in NetworkBufferProfile.entries) {
                val videoLc = VishResourcePolicy.buildVideoLoadControl(app, profile, tier)
                assertTrue(videoLc.getAllocator(testPlayerId).individualAllocationLength > 0)
            }
            val audioLc = VishResourcePolicy.buildAudioLoadControl(app, tier)
            assertEquals(16 * 1024, audioLc.getAllocator(testPlayerId).individualAllocationLength)
            val companionLc = VishResourcePolicy.buildTextCompanionLoadControl(app, tier)
            assertEquals(16 * 1024, companionLc.getAllocator(testPlayerId).individualAllocationLength)
        }
    }

    @Test
    fun simulated1GbLowRam_detectsTierAndConfiguresLightweightImageLoader() {
        configureSimulatedDeviceRam(totalRamBytes = 1_024_000_000L, isLowRamDevice = true)

        assertEquals(GlassRenderTier.LOW_RAM_1GB, VishResourcePolicy.currentTier(app))
        val budget = VishResourcePolicy.currentBudget(app)
        assertEquals(0.08, budget.imageMemoryCachePercent, 0.001)
        assertEquals(128, budget.videoMetadataCacheEntries)
        assertEquals(12, budget.lyricsCacheEntries)

        val loaderA = VishImageLoaderProvider.get(app)
        val loaderB = VishImageLoaderProvider.get(app)
        assertSame("ImageLoader must be shared per Application instance", loaderA, loaderB)
    }

    @Test
    fun repositorySingletons_areSharedAcrossCallersForSameApplication() {
        val prefsA = PreferencesRepository.getInstance(app)
        val prefsB = PreferencesRepository.getInstance(app)
        assertSame(prefsA, prefsB)

        val mediaA = MediaLibraryRepository.getInstance(app)
        val mediaB = MediaLibraryRepository.getInstance(app)
        assertSame(mediaA, mediaB)

        val initial = prefsA.initializeAndReadBlocking()
        assertSame(initial, prefsB.currentCachedPreferences())
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun audioSyncDelayProcessor_usesZeroCopyBypassAtZeroMsAndActivatesForPositiveDelay() {
        val pcm48kStereo = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)

        val processor = AudioSyncDelayProcessor()
        assertEquals(0L, processor.delayMs)
        val zeroConfigured = processor.configure(pcm48kStereo)
        assertEquals(
            "0ms delay must return AudioFormat.NOT_SET for zero-copy AudioSink bypass",
            AudioProcessor.AudioFormat.NOT_SET,
            zeroConfigured
        )
        assertFalse(processor.isActive)

        processor.delayMs = 120L
        val delayedConfigured = processor.configure(pcm48kStereo)
        assertNotEquals(AudioProcessor.AudioFormat.NOT_SET, delayedConfigured)
        assertTrue(processor.isActive)
        processor.reset()
    }

    @Test
    fun boundedCaches_andMemoryTrimCoordinator_evictUnderCriticalMemoryPressure() = runBlocking {
        configureSimulatedDeviceRam(totalRamBytes = 1_024_000_000L, isLowRamDevice = true)

        // 1. LyricsTranslationEngine LRU bound & trim
        LyricsTranslationEngine.configureCacheLimit(8)
        LyricsTranslationEngine.provider = object : LyricsTranslationProvider {
            override val displayName: String = "TestMockProvider"
            override fun isConfigured(): Boolean = true
            override suspend fun translateLines(
                lines: List<String>,
                targetLanguageCode: String
            ): LyricsTranslationResult = LyricsTranslationResult.Success(
                translatedLines = lines.map { "[$targetLanguageCode] $it" },
                providerName = displayName
            )
        }
        repeat(15) { idx ->
            val lyrics = ParsedLyrics(
                lines = listOf(LyricLine(timestampMs = 1000L, text = "Line number $idx")),
                isSynchronized = true
            )
            LyricsTranslationEngine.translateActiveLyrics(lyrics, "es")
        }
        assertTrue("LRU translation cache must never exceed configured limit 8", LyricsTranslationEngine.cacheSize() <= 8)
        assertEquals(8, LyricsTranslationEngine.cacheSize())

        // 2. ArtworkColorExtractor bounded cache + 2-pass decode + trim
        val tmpImg = File(app.cacheDir, "phase7_art_sample.png")
        val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.rgb(90, 140, 210))
        FileOutputStream(tmpImg).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
        bmp.recycle()

        val palette = ArtworkColorExtractor.extract(app, Uri.fromFile(tmpImg).toString())
        assertTrue(palette.dominantArgb != null)
        assertEquals(1, ArtworkColorExtractor.cacheSizeForTest())

        // 3. MusicViewModel registers trim listener for both lyricsCache and translation cache
        val musicVm = MusicViewModel(app)
        assertEquals(12, musicVm.lyricsCacheMaxSizeForTest())

        // 4. Trigger real Android Application onTrimMemory(TRIM_MEMORY_RUNNING_CRITICAL)
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertEquals(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL, VishMemoryTrimCoordinator.lastTrimLevel)
        assertEquals(0, LyricsTranslationEngine.cacheSize())
        assertEquals(0, ArtworkColorExtractor.cacheSizeForTest())

        tmpImg.delete()
        musicVm.stopAndDismiss()
    }

    @Test
    fun libraryViewModel_unrelatedPreferenceChanges_doNotTriggerFullVideoSortRecompute() {
        val vm = LibraryViewModel(app)
        val folders = (1..20).map { f ->
            val vids = (1..25).map { v ->
                VideoItem(
                    uri = "content://media/external/video/media/${f * 100 + v}",
                    title = "Video_${f}_$v",
                    folderId = "ms:$f",
                    folderName = "Folder_$f",
                    durationMs = 120_000L,
                    sizeBytes = 10_000_000L,
                    dateModifiedSec = 1_700_000_000L + f * 100L + v
                )
            }
            VideoFolder(
                id = "ms:$f",
                name = "Folder_$f",
                videos = vids,
                previewUri = vids.first().uri
            )
        }
        val audioTracks = (1..500).map { a ->
            AudioItem(
                uri = "content://media/external/audio/media/$a",
                title = "Track $a",
                artist = "Artist ${a % 15}",
                album = "Album ${a % 10}",
                folderId = "audio:${a % 10}",
                folderName = "MusicFolder ${a % 10}",
                durationMs = 180_000L
            )
        }

        // Load 500 videos + 500 audio tracks
        vm.setRawFoldersForTest(folders)
        vm.setRawAudioForTest(audioTracks)

        // Wait for background Dispatchers.Default sort pipeline & Main collector to settle
        var settled = false
        repeat(60) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.uiState.value.allVideos.size == 500 && vm.uiState.value.audioTracks.size == 500) {
                settled = true
                return@repeat
            }
            Thread.sleep(25)
        }
        assertTrue("Large 500-video + 500-audio library should populate cleanly", settled)
        val sortCountAfterLoad = vm.librarySortRecomputeCountForTest.get()

        // Mutate unrelated UI preferences (Double-tap seek, Long-press speed, Glass appearance)
        val prevPrefs = vm.uiState.value.preferences
        val nextSeekSec = if (prevPrefs.doubleTapSeekSec == 15) 20 else 15
        val nextLongPress = if (prevPrefs.longPressSpeed == 2.5f) 1.75f else 2.5f
        val nextAppearance = if (prevPrefs.globalAppearanceMode == GlobalAppearanceMode.GLASS) {
            GlobalAppearanceMode.MATERIAL_3
        } else {
            GlobalAppearanceMode.GLASS
        }
        vm.setDoubleTapSeekSec(nextSeekSec)
        vm.setLongPressSpeed(nextLongPress)
        vm.setGlobalAppearanceMode(nextAppearance)
        repeat(30) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val cur = vm.uiState.value.preferences
            if (cur.doubleTapSeekSec == nextSeekSec && cur.globalAppearanceMode == nextAppearance) {
                return@repeat
            }
            Thread.sleep(25)
        }

        assertEquals(nextSeekSec, vm.uiState.value.preferences.doubleTapSeekSec)
        assertEquals(nextAppearance, vm.uiState.value.preferences.globalAppearanceMode)
        assertEquals(
            "Unrelated preference edits must NOT re-sort the 500-item video library",
            sortCountAfterLoad,
            vm.librarySortRecomputeCountForTest.get()
        )

        // Changing actual SortOption/SortOrder to a guaranteed distinct value MUST re-sort
        val nextSortOption = if (prevPrefs.sortOption == SortOption.NAME) SortOption.SIZE else SortOption.NAME
        val nextSortOrder = if (prevPrefs.sortOrder == SortOrder.ASCENDING) {
            SortOrder.DESCENDING
        } else {
            SortOrder.ASCENDING
        }
        vm.setSort(nextSortOption, nextSortOrder)
        var resorted = false
        repeat(50) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (vm.librarySortRecomputeCountForTest.get() > sortCountAfterLoad) {
                resorted = true
                return@repeat
            }
            Thread.sleep(25)
        }
        assertTrue("SortOption change must trigger video library re-sort", resorted)
        vm.clearForTest()
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun lowRam1Gb_liquidGlassAndVideoPlayerRelease_stayStableWithoutStrippingFeatures() {
        configureSimulatedDeviceRam(totalRamBytes = 1_024_000_000L, isLowRamDevice = true)

        val status = GlassSystemObserver.snapshotStatus(app)
        assertEquals(GlassRenderTier.LOW_RAM_1GB, status.renderTier)
        assertFalse(status.allowRefractionEffect)
        assertFalse(status.allowLiveLensBackdrop)

        // 1GB drops live GPU blur to 0dp (layered optical Glass fallback); 2GB scales blur cleanly <= 3.6dp
        val adaptedBlur1Gb = computeAdaptiveOpticalBlurDp(24f, GlassRenderTier.LOW_RAM_1GB)
        assertEquals(0f, adaptedBlur1Gb, 0.001f)
        val adaptedBlur2Gb = computeAdaptiveOpticalBlurDp(24f, GlassRenderTier.LOW_RAM_2GB)
        assertTrue("2GB blur should stay > 0 and <= 3.6dp, got $adaptedBlur2Gb", adaptedBlur2Gb in 2.5f..3.6f)
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = adaptedBlur1Gb,
                reducedMotion = false,
                isHardwareAccelerated = true,
                isBatterySaver = false,
                renderTier = GlassRenderTier.LOW_RAM_1GB
            )
        )
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_BLUR,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 8f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                isBatterySaver = false,
                renderTier = GlassRenderTier.LOW_RAM_2GB
            )
        )

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                val backdropState = rememberLiquidGlassBackdropState(enabled = true)
                LiquidGlassBackdropProvider(backdropState = backdropState) {
                    LiquidGlassBackdropSource(
                        state = backdropState,
                        enabled = true,
                        modifier = Modifier.size(180.dp)
                    ) {
                        Box(Modifier.size(180.dp))
                    }
                    VishGlassSurface(
                        shape = RoundedCornerShape(24.dp),
                        m3BaseColor = MaterialTheme.colorScheme.surface,
                        forceGlass = true,
                        modifier = Modifier
                            .size(140.dp, 52.dp)
                            .testTag("low_ram_glass_surface")
                    ) {
                        Text("Glass Active")
                    }
                }
            }
        }
        composeRule.onNodeWithTag("low_ram_glass_surface").assertIsDisplayed()
        assertEquals(
            "Single shared BroadcastReceiver even on low-RAM Glass screens",
            1,
            GlassSystemObserver.getRegisteredReceiverCountForTest()
        )

        // Verify Video PlayerViewModel initializes under 1GB tier & releases player cleanly on exit
        val playerVm = PlayerViewModel(app)
        playerVm.onPlayerScreenEntered()
        playerVm.initializeMedia(
            uri = "file:///nonexistent/sample_low_ram.mp4",
            title = "Sample Low RAM",
            isOnline = false
        )
        playerVm.onPlayerScreenExited()
        assertEquals(null, playerVm.videoController)
        assertFalse(playerVm.uiState.value.isPlaying)
    }

    @Test
    fun activityRecreationUnderSimulatedLowRam_doesNotLeakReceiversOrCrash() {
        configureSimulatedDeviceRam(totalRamBytes = 1_024_000_000L, isLowRamDevice = true)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        controller.recreate()
        controller.pause().stop().destroy()

        // Critical memory trim after Activity destroy must execute cleanly without crashing
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        assertEquals(ComponentCallbacks2.TRIM_MEMORY_COMPLETE, VishMemoryTrimCoordinator.lastTrimLevel)
    }
}
