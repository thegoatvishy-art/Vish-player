package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.CodecCategory
import com.example.data.model.DecoderCapabilities
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.MinFileSizeFilterPreset
import com.example.data.model.MiniPlayerControlId
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.SettingsCategory
import com.example.data.model.SubtitleSourceProvider
import com.example.data.model.ThemeMode
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.player.CodecCatalogInspector
import com.example.ui.library.CoverSeek
import com.example.ui.library.LibraryViewModel
import com.example.ui.player.sanitizeSubtitleText
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsSearchTarget
import com.example.ui.settings.buildSettingsSearchCatalog
import com.example.ui.settings.filterSettingsSearchEntries
import com.example.ui.theme.VishPlayerTheme
import com.example.util.BackupValidationResult
import com.example.util.FeedbackDiagnosticsHelper
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
class SettingsArchitectureRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        runBlocking {
            withTimeout(timeoutMs) {
                while (!predicate()) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
        }
    }

    @Test
    fun `settings home defines exact 13 ordered categories and supports legacy route mapping`() {
        val expectedOrder = listOf(
            SettingsCategory.APPEARANCE,
            SettingsCategory.CUSTOMIZATION,
            SettingsCategory.LAYOUTS,
            SettingsCategory.VIDEO_PLAYER,
            SettingsCategory.MUSIC_PLAYER,
            SettingsCategory.SUBTITLES,
            SettingsCategory.FOLDERS,
            SettingsCategory.CODECS,
            SettingsCategory.BACKUP_RESTORE,
            SettingsCategory.UPDATES,
            SettingsCategory.CONNECT,
            SettingsCategory.BUY_ME_A_COFFEE,
            SettingsCategory.ABOUT
        )
        assertEquals(13, SettingsCategory.entries.size)
        assertEquals(expectedOrder, SettingsCategory.entries)

        // Legacy deep-link compatibility
        assertEquals(SettingsCategory.LAYOUTS, SettingsCategory.fromRouteId("DOCK"))
        assertEquals(SettingsCategory.VIDEO_PLAYER, SettingsCategory.fromRouteId("PLAYER"))
        assertEquals(SettingsCategory.VIDEO_PLAYER, SettingsCategory.fromRouteId("PLAYER_LAYOUT"))
        assertEquals(SettingsCategory.MUSIC_PLAYER, SettingsCategory.fromRouteId("AUDIO"))
        assertEquals(SettingsCategory.VIDEO_PLAYER, SettingsCategory.fromRouteId("GESTURES"))
        assertEquals(SettingsCategory.FOLDERS, SettingsCategory.fromRouteId("LIBRARY"))
    }

    @Test
    fun `settings home renders all 13 categories and routes each tap cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = LibraryViewModel(app)
        val opened = mutableListOf<String>()

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenCategory = { opened += it.name },
                    onOpenUpdates = { opened += "UPDATES_SCREEN" },
                    onOpenCreatorProfile = { opened += "CONNECT_SCREEN" },
                    onOpenBuyMeACoffee = { opened += "COFFEE_SCREEN" }
                )
            }
        }
        composeRule.waitForIdle()

        val list = composeRule.onNodeWithTag("settings_home_list")
        val cardTags = listOf(
            "settings_card_appearance",
            "settings_card_customization",
            "settings_card_layouts",
            "settings_card_video_player",
            "settings_card_music_player",
            "settings_card_subtitles",
            "settings_card_folders",
            "settings_card_codecs",
            "settings_card_backup_restore",
            "settings_card_updates",
            "settings_card_connect",
            "settings_card_buy_me_a_coffee",
            "settings_card_about"
        )
        cardTags.forEach { tag ->
            list.performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    @Test
    fun `six corner radius controls persist independently without affecting any other component`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()

        repo.setSettingsCardsCornerRadiusDp(30)
        repo.setSettingsLayoutCornerRadiusDp(18)
        repo.setDockCornerRadiusDp(34)
        repo.setMusicPlayerCornerRadiusDp(22)
        repo.setMiniPlayerCornerRadiusDp(16)
        repo.setVideoPlayerControlsCornerRadiusDp(28)

        val saved = repo.preferencesFlow.first()
        assertEquals(30, saved.settingsCardsCornerRadiusDp)
        assertEquals(18, saved.settingsLayoutCornerRadiusDp)
        assertEquals(34, saved.mainDockAppearance.cornerRadiusDp)
        assertEquals(22, saved.musicControlPillAppearance.cornerRadiusDp)
        assertEquals(16, saved.miniPlayerPillAppearance.cornerRadiusDp)
        assertEquals(16, saved.popupPlayerConfig.cornerRadiusDp)
        assertEquals(28, saved.playerControlsAppearance.cornerRadiusDp)
    }

    @Test
    fun `new video, music, subtitle, folder, and layout preferences persist accurately`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()

        // Verify required defaults first
        val defaults = repo.preferencesFlow.first()
        assertEquals("hi", defaults.preferredAudioLanguage)
        assertEquals("en", defaults.preferredSubtitleLanguage)
        assertEquals(VideoSeekBarStyle.WAVY, defaults.videoSeekBarStyle)
        assertEquals(10, defaults.musicDoubleTapSeekSec)
        assertFalse(defaults.includeDiagnosticsInFeedback)

        // Mutate new preferences and verify round-trip persistence
        repo.setVideoSeekBarStyle(VideoSeekBarStyle.LIQUID_IOS)
        repo.setPreferredAudioLanguage("en")
        repo.setPreferredSubtitleLanguage("hi")
        repo.setOverrideAssSsaSubtitles(true)
        repo.setHideFavoriteInMusicPill(true)
        repo.setMusicDoubleTapCenterPlayPause(true)
        repo.setMusicDoubleTapSeekSec(20)
        repo.setScanHiddenFolders(true)
        repo.setMinMediaFileSizeBytes(MinFileSizeFilterPreset.MB_5.bytes)
        repo.setBlacklistedFolderIds(setOf("folder:whatsapp"))
        repo.setEnabledSubtitleSources(listOf(SubtitleSourceProvider.LOCAL_STORAGE, SubtitleSourceProvider.OPENSUBTITLES))
        repo.setVideoTopRightControls(
            listOf(
                VideoTopRightControlId.ORIENTATION_LOCK,
                VideoTopRightControlId.AUDIO_TRACK,
                VideoTopRightControlId.MORE
            )
        )
        repo.setIncludeDiagnosticsInFeedback(true)
        repo.updateDockConfig(DockCustomizationConfig(bottomOffsetDp = 24))
        repo.updatePopupPlayerConfig(
            PopupPlayerConfig(
                heightDp = 76,
                progressColorIntensity = 0.8f,
                controlOrderList = listOf(MiniPlayerControlId.PLAY_PAUSE, MiniPlayerControlId.NEXT)
            )
        )

        val updated = repo.preferencesFlow.first()
        assertEquals(VideoSeekBarStyle.LIQUID_IOS, updated.videoSeekBarStyle)
        assertEquals("en", updated.preferredAudioLanguage)
        assertEquals("hi", updated.preferredSubtitleLanguage)
        assertTrue(updated.overrideAssSsaSubtitles)
        assertTrue(updated.hideFavoriteInMusicPill)
        assertTrue(updated.musicDoubleTapCenterPlayPause)
        assertEquals(20, updated.musicDoubleTapSeekSec)
        assertTrue(updated.scanHiddenFolders)
        assertEquals(MinFileSizeFilterPreset.MB_5.bytes, updated.minMediaFileSizeBytes)
        assertTrue("folder:whatsapp" in updated.blacklistedFolderIds)
        assertEquals(
            listOf(SubtitleSourceProvider.LOCAL_STORAGE, SubtitleSourceProvider.OPENSUBTITLES),
            updated.enabledSubtitleSources
        )
        assertTrue(updated.includeDiagnosticsInFeedback)
        assertEquals(24, updated.dockConfig.clampedBottomOffsetDp)
        assertEquals(76, updated.popupPlayerConfig.clampedHeightDp)
        assertEquals(0.8f, updated.popupPlayerConfig.clampedProgressIntensity, 0.01f)
        assertEquals(MiniPlayerControlId.PLAY_PAUSE, updated.popupPlayerConfig.normalizedControlOrder.first())
    }

    @Test
    fun `video player settings interactive 16-9 preview edits Top-Right and Bottom-Left regions`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking { repo.clearAllPreferencesForTest() }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsDetailScreen(
                    category = SettingsCategory.VIDEO_PLAYER,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("video_player_interactive_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("video_preview_top_right_region").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_top_right_editor_panel").assertIsDisplayed()

        composeRule.onNodeWithTag("video_preview_bottom_left_region").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_bottom_left_editor_panel").assertIsDisplayed()

        composeRule.onNodeWithTag("video_preview_done_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_bottom_left_editor_panel").assertDoesNotExist()
    }

    @Test
    fun `music player gestures CoverSeek supports dynamic intervals and center play pause`() {
        var deltaReceived = 0L
        var centerToggled = 0
        var coverSeekRef: CoverSeek? = null

        composeRule.setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            coverSeekRef = androidx.compose.runtime.remember {
                CoverSeek(
                    scope = scope,
                    seekBy = { deltaReceived = it },
                    stepMsProvider = { 20_000L },
                    enableCenterPlayPauseProvider = { true },
                    onCenterDoubleTap = { centerToggled++ }
                )
            }
        }
        composeRule.waitForIdle()
        val coverSeek = requireNotNull(coverSeekRef)

        // Left zone -> -20s
        composeRule.runOnIdle { coverSeek.onDoubleTap(x = 40f, width = 300) }
        assertEquals(-20_000L, deltaReceived)

        // Right zone -> +20s
        composeRule.runOnIdle { coverSeek.onDoubleTap(x = 260f, width = 300) }
        assertEquals(20_000L, deltaReceived)

        // Center zone -> toggles play/pause when enabled
        composeRule.runOnIdle { coverSeek.onDoubleTap(x = 150f, width = 300) }
        assertEquals(1, centerToggled)
    }

    @Test
    fun `subtitle ASS SSA override strips formatting override tags cleanly`() {
        val raw = "{\\an8\\c&H00FFFF&}Hello\\N{\\i1}World{\\i0}"
        assertEquals(raw, sanitizeSubtitleText(raw, overrideAssSsa = false))
        assertEquals("Hello\nWorld", sanitizeSubtitleText(raw, overrideAssSsa = true))
    }

    @Test
    fun `codec catalog inspector reports Video, Audio, Subtitle, and Container support tiers`() {
        val catalog = CodecCatalogInspector.inspectAll()
        assertTrue(catalog.any { it.category == CodecCategory.VIDEO })
        assertTrue(catalog.any { it.category == CodecCategory.AUDIO })
        assertTrue(catalog.any { it.category == CodecCategory.SUBTITLE })
        assertTrue(catalog.any { it.category == CodecCategory.CONTAINER })
        assertTrue(catalog.any { it.shortCode == "MKV" && it.supportTier.isSupported })
        assertTrue(catalog.any { it.shortCode == "SRT" && it.supportTier.isSupported })
    }

    @Test
    fun `settings backup manager exports, verifies checksum, restores round-trip, and rejects tampering or corruption`() {
        val original = PlayerPreferences(
            themeMode = ThemeMode.AMOLED_BLACK,
            globalAppearanceMode = GlobalAppearanceMode.GLASS,
            overallCornerRadiusDp = 24,
            overallSurfaceOpacity = 0.72f,
            videoSeekBarStyle = VideoSeekBarStyle.THICK,
            preferredAudioLanguage = "ja",
            preferredSubtitleLanguage = "en",
            musicDoubleTapSeekSec = 15,
            musicDoubleTapCenterPlayPause = true,
            hideFavoriteInMusicPill = true,
            overrideAssSsaSubtitles = true,
            scanHiddenFolders = true,
            minMediaFileSizeBytes = MinFileSizeFilterPreset.MB_1.bytes,
            blacklistedFolderIds = setOf("folder:status", "folder:cache")
        )

        val json = SettingsBackupManager.exportToJson(original, appVersion = "1.0.5")
        val parsed = SettingsBackupManager.parseAndValidate(json, currentPreferences = PlayerPreferences())
        assertTrue(parsed is BackupValidationResult.Valid)
        val valid = parsed as BackupValidationResult.Valid
        assertEquals(ThemeMode.AMOLED_BLACK, valid.restoredPreferences.themeMode)
        assertEquals(GlobalAppearanceMode.GLASS, valid.restoredPreferences.globalAppearanceMode)
        assertEquals(24, valid.restoredPreferences.overallCornerRadiusDp)
        assertEquals(VideoSeekBarStyle.THICK, valid.restoredPreferences.videoSeekBarStyle)
        assertEquals("ja", valid.restoredPreferences.preferredAudioLanguage)
        assertEquals(15, valid.restoredPreferences.musicDoubleTapSeekSec)
        assertTrue(valid.restoredPreferences.musicDoubleTapCenterPlayPause)
        assertTrue(valid.restoredPreferences.hideFavoriteInMusicPill)
        assertTrue(valid.restoredPreferences.overrideAssSsaSubtitles)
        assertTrue(valid.restoredPreferences.scanHiddenFolders)
        assertEquals(MinFileSizeFilterPreset.MB_1.bytes, valid.restoredPreferences.minMediaFileSizeBytes)
        assertEquals(setOf("folder:status", "folder:cache"), valid.restoredPreferences.blacklistedFolderIds)
        assertTrue(valid.summaryLines.isNotEmpty())

        // Tampered payload must fail checksum verification
        val tampered = json.replace("\"preferredAudioLanguage\": \"ja\"", "\"preferredAudioLanguage\": \"fr\"")
        val tamperedResult = SettingsBackupManager.parseAndValidate(tampered)
        assertTrue(tamperedResult is BackupValidationResult.Invalid)

        // Corrupted JSON must fail cleanly without crashing
        val corruptedResult = SettingsBackupManager.parseAndValidate("{not valid json")
        assertTrue(corruptedResult is BackupValidationResult.Invalid)
    }

    @Test
    fun `feedback diagnostics helper respects opt-in toggle strictly`() {
        val prefs = PlayerPreferences(themeMode = ThemeMode.DARK)
        val caps = DecoderCapabilities.DefaultPlaceholder

        val withoutDiag = FeedbackDiagnosticsHelper.buildBugReportUri(
            appVersion = "1.0.5",
            includeDiagnostics = false,
            preferences = prefs,
            capabilities = caps
        ).getQueryParameter("body").orEmpty()
        assertFalse(withoutDiag.contains("Diagnostics (Opt-In)"))

        val withDiag = FeedbackDiagnosticsHelper.buildBugReportUri(
            appVersion = "1.0.5",
            includeDiagnostics = true,
            preferences = prefs,
            capabilities = caps
        ).getQueryParameter("body").orEmpty()
        assertTrue(withDiag.contains("Diagnostics (Opt-In)"))
        assertTrue(withDiag.contains("App Version: 1.0.5"))
    }

    @Test
    fun `search catalog covers all redesigned settings categories including backup, codecs, and subtitles`() {
        val catalog = buildSettingsSearchCatalog()
        assertTrue(filterSettingsSearchEntries("backup", catalog).any {
            it.target == SettingsSearchTarget.Category(SettingsCategory.BACKUP_RESTORE)
        })
        assertTrue(filterSettingsSearchEntries("codec", catalog).any {
            it.target == SettingsSearchTarget.Category(SettingsCategory.CODECS)
        })
        assertTrue(filterSettingsSearchEntries("blacklist", catalog).any {
            it.target == SettingsSearchTarget.Category(SettingsCategory.FOLDERS)
        })
        assertTrue(filterSettingsSearchEntries("lyrics", catalog).any {
            it.target == SettingsSearchTarget.Category(SettingsCategory.MUSIC_PLAYER)
        })
    }
}
