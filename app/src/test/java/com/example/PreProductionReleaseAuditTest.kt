package com.example

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.ThemeMode
import com.example.ui.library.LibraryViewModel
import com.example.ui.settings.BuyMeACoffeeScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.UPI_ACCOUNT_HOLDER_NAME
import com.example.ui.settings.UPI_SUPPORT_ID
import com.example.ui.settings.buildUpiPaymentUri
import com.example.ui.settings.launchUpiPaymentIntent
import com.example.ui.theme.VishPlayerTheme
import com.example.update.GitHubUpdateEngine
import com.example.update.ProductionIdentity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Pre-production optimization and release audit verification tests:
 * - Coalesced slider persistence with immediate UI state responsiveness
 * - Settings active-development notice banner across Light, Dark, AMOLED, and Glass modes
 * - Buy Me a Coffee preservation + Indian UPI support (QR, account details, copy, UPI intent)
 * - Release package ID and version compatibility invariants
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PreProductionReleaseAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun continuousSliderUpdates_reflectImmediatelyAndCoalesceDataStoreWrites() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LibraryViewModel(app)
        val repo = PreferencesRepository(app)
        val writesBefore = vm.sliderPersistExecutionCountForTest.get()

        // Simulate rapid 30-frame continuous slider drag on Accent Color Intensity
        var lastValue = 0f
        for (i in 1..30) {
            lastValue = 0.50f + (i / 30f) * 0.45f
            vm.setAccentColorIntensity(lastValue)
            // UI state must update synchronously on every frame (zero rubber-banding / lag)
            assertEquals(lastValue, vm.uiState.value.preferences.accentColorIntensity, 0.002f)
        }

        // Wait past the 55ms coalescing window so the debounced DataStore commit executes
        delay(220L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val writesExecuted = vm.sliderPersistExecutionCountForTest.get() - writesBefore
        assertTrue(
            "Rapid 30-frame drag should coalesce to <= 3 DataStore writes, got $writesExecuted",
            writesExecuted in 1..3
        )
        assertEquals(
            lastValue,
            repo.preferencesFlow.first().accentColorIntensity,
            0.002f
        )
    }

    @Test
    fun settingsDevelopmentNoticeBanner_rendersExactCopyAcrossThemesAndModes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val expectedText =
            "VISH PLAYER is currently under active development. You may encounter occasional bugs or unexpected behavior. Thank you for your understanding."

        val vm = LibraryViewModel(app)
        vm.setReducedMotion(true)
        val activeTheme = androidx.compose.runtime.mutableStateOf(ThemeMode.LIGHT)
        val activeAppearance = androidx.compose.runtime.mutableStateOf(GlobalAppearanceMode.MATERIAL_3)

        composeRule.setContent {
            val mode = activeTheme.value
            VishPlayerTheme(
                darkTheme = mode != ThemeMode.LIGHT,
                amoledBlack = mode == ThemeMode.AMOLED_BLACK,
                globalAppearanceMode = activeAppearance.value,
                dynamicColor = false
            ) {
                SettingsScreen(
                    viewModel = vm,
                    onBack = {},
                    onOpenCategory = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }

        val modes = listOf(
            ThemeMode.LIGHT to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.DARK to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.AMOLED_BLACK to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.DARK to GlobalAppearanceMode.GLASS
        )

        modes.forEach { (themeMode, appearanceMode) ->
            composeRule.runOnUiThread {
                activeTheme.value = themeMode
                activeAppearance.value = appearanceMode
                vm.setThemeMode(themeMode)
                vm.setGlobalAppearanceMode(appearanceMode)
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_development_notice_banner")
                .assertIsDisplayed()
            composeRule.onNodeWithTag("settings_development_notice_text")
                .assertTextContains(expectedText)
            // Verify Settings category cards remain unobstructed directly below
            composeRule.onNodeWithTag("settings_card_appearance")
                .assertIsDisplayed()
        }
    }

    @Test
    fun buyMeACoffeeScreen_preservesOriginalLinkAndDisplaysSeparatedUpiSection() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                BuyMeACoffeeScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()

        // Existing Buy Me a Coffee section remains intact
        composeRule.onNodeWithTag("coffee_support_button").assertIsDisplayed()
        composeRule.onNodeWithText("https://buymeacoffee.com/Thegoatvishy").assertIsDisplayed()

        // Scroll to the separated Indian UPI section
        composeRule.onNodeWithTag("buy_me_a_coffee_screen")
            .performScrollToNode(hasTestTag("upi_support_section"))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("upi_support_section").assertIsDisplayed()
        composeRule.onNodeWithTag("upi_qr_image").assertIsDisplayed()
        composeRule.onNodeWithTag("upi_account_holder_name")
            .assertIsDisplayed()
            .assertTextContains(UPI_ACCOUNT_HOLDER_NAME)
        composeRule.onNodeWithTag("upi_id_text")
            .assertIsDisplayed()
            .assertTextContains(UPI_SUPPORT_ID)

        // Tap Copy UPI ID and verify clipboard + inline feedback
        composeRule.onNodeWithTag("upi_copy_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals(UPI_SUPPORT_ID, copied)
        composeRule.onNodeWithTag("upi_copy_button").assertTextContains("UPI ID copied")

        // Tap Pay using UPI when no UPI app is installed in Robolectric -> graceful fallback notice, no crash
        composeRule.onNodeWithTag("upi_pay_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("upi_no_app_notice")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun upiPaymentIntent_usesStandardUriAndLaunchesChooserWhenUpiAppExists() {
        val uriString = buildUpiPaymentUri()
        val parsed = Uri.parse(uriString)
        assertEquals("upi", parsed.scheme)
        assertEquals("pay", parsed.host)
        assertEquals(UPI_SUPPORT_ID, parsed.getQueryParameter("pa"))
        assertEquals(UPI_ACCOUNT_HOLDER_NAME, parsed.getQueryParameter("pn"))
        assertEquals("INR", parsed.getQueryParameter("cu"))

        val app = ApplicationProvider.getApplicationContext<Application>()
        // Without a UPI handler registered, returns false cleanly
        assertFalse(launchUpiPaymentIntent(app, uriString))

        // Register a mock UPI handler in Robolectric PackageManager and verify chooser launches
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString))
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.phonepe.app"
                name = "com.phonepe.app.UpiPayActivity"
            }
            filter = IntentFilter(Intent.ACTION_VIEW).apply {
                addDataScheme("upi")
            }
        }
        shadowPm.addResolveInfoForIntent(intent, resolveInfo)

        assertTrue(launchUpiPaymentIntent(app, uriString))
        val started = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull("Expected Intent.ACTION_CHOOSER to be started", started)
        assertEquals(Intent.ACTION_CHOOSER, started.action)
    }

    @Test
    fun releaseIdentityAndBundledUpiQrDrawable_areIntact() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals("com.vishy.player", BuildConfig.APPLICATION_ID)
        assertEquals("com.vishy.player", app.packageName)
        assertTrue(
            "versionCode must remain >= ${ProductionIdentity.BASELINE_VERSION_CODE} for migrated release, got ${BuildConfig.VERSION_CODE}",
            BuildConfig.VERSION_CODE.toLong() >= ProductionIdentity.BASELINE_VERSION_CODE
        )
        assertTrue(
            "versionName must follow major.minor.patch semantic versioning, got '${BuildConfig.VERSION_NAME}'",
            Regex("""^\d+\.\d+\.\d+$""").matches(BuildConfig.VERSION_NAME)
        )
        val currentVersion = GitHubUpdateEngine.parseSemanticVersion(BuildConfig.VERSION_NAME)
        val baselineVersion = GitHubUpdateEngine.parseSemanticVersion(ProductionIdentity.BASELINE_VERSION_NAME)
        assertNotNull("Current versionName must parse as semantic version", currentVersion)
        assertNotNull("Baseline versionName must parse as semantic version", baselineVersion)
        assertTrue(
            "versionName '${BuildConfig.VERSION_NAME}' must not be lower than baseline '${ProductionIdentity.BASELINE_VERSION_NAME}'",
            currentVersion!! >= baselineVersion!!
        )
        assertNotNull(
            "Bundled UPI QR drawable must be present",
            ContextCompat.getDrawable(app, R.drawable.upi_qr_support)
        )
    }
}
