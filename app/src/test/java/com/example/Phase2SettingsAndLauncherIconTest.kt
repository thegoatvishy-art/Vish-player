package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppLauncherIcon
import com.example.data.model.SettingsCategory
import com.example.data.model.ThemeMode
import com.example.ui.library.LibraryViewModel
import com.example.ui.settings.BuyMeACoffeeScreen
import com.example.ui.settings.CreatorProfileScreen
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VishPlayerTheme
import com.example.util.LauncherIconManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase2SettingsAndLauncherIconTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app launcher icon enum exposes all eleven distinct options and manifest aliases`() {
        val icons = AppLauncherIcon.entries
        assertEquals(11, icons.size)
        assertEquals("Original Premium", AppLauncherIcon.ORIGINAL_PREMIUM.label)
        assertEquals("Minimal Material", AppLauncherIcon.MINIMAL_MATERIAL.label)
        assertEquals("Soft Gradient", AppLauncherIcon.SOFT_GRADIENT.label)
        assertEquals("Monochrome", AppLauncherIcon.MONOCHROME.label)
        assertEquals("Material Premium 1", AppLauncherIcon.MATERIAL_PREMIUM_1.label)
        assertEquals("Material Premium 2", AppLauncherIcon.MATERIAL_PREMIUM_2.label)
        assertEquals("Liquid Crystal", AppLauncherIcon.LIQUID_CRYSTAL.label)
        assertEquals("Frosted Obsidian", AppLauncherIcon.FROSTED_OBSIDIAN.label)
        assertEquals("Aurora Prism", AppLauncherIcon.AURORA_PRISM.label)
        assertEquals("Glass Premium 1", AppLauncherIcon.GLASS_PREMIUM_1.label)
        assertEquals("Glass Premium 2", AppLauncherIcon.GLASS_PREMIUM_2.label)
        assertEquals(11, icons.map { it.aliasClassName }.distinct().size)
    }

    @Test
    fun `manifest launcher aliases switch cleanly via PackageManager while keeping MainActivity VIEW intent intact`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pm = app.packageManager

        // Default state: only MINIMAL_MATERIAL enabled
        assertEquals(AppLauncherIcon.MINIMAL_MATERIAL, LauncherIconManager.getActiveLauncherIcon(app))
        assertEquals(1, AppLauncherIcon.entries.count { LauncherIconManager.isAliasEnabled(app, it) })

        // Video VIEW intent resolves MainActivity directly
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("file:///storage/emulated/0/Movies/sample.mp4"), "video/mp4")
            setPackage(app.packageName)
        }
        val viewHandlers = queryActivitiesCompat(pm, viewIntent, 0)
        assertTrue(viewHandlers.any { it.activityInfo.name == MainActivity::class.java.name })

        // Switch across every launcher icon and verify exactly 1 enabled alias + valid launcher resolution
        AppLauncherIcon.entries.forEach { targetIcon ->
            val applied = LauncherIconManager.applyLauncherIcon(app, targetIcon)
            assertTrue("Expected $targetIcon alias switch to succeed", applied)
            assertEquals(targetIcon, LauncherIconManager.getActiveLauncherIcon(app))
            assertEquals(
                "Only one launcher alias must remain enabled for $targetIcon",
                1,
                AppLauncherIcon.entries.count { LauncherIconManager.isAliasEnabled(app, it) }
            )

            val launchIntent = LauncherIconManager.getLauncherLaunchIntent(app)
            assertNotNull("Launch intent must remain valid after switching to $targetIcon", launchIntent)
            assertEquals(
                ComponentName(app.packageName, targetIcon.aliasClassName),
                launchIntent?.component
            )
        }
    }

    @Test
    fun `preferences repository persists launcher icon across restarts without resetting other preferences`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(app)

        repo1.setThemeMode(ThemeMode.DARK)
        repo1.setLongPressSpeed(3.0f)
        repo1.setDynamicColor(false)
        repo1.setLauncherIcon(AppLauncherIcon.SOFT_GRADIENT)

        val repo2 = PreferencesRepository(app)
        val reloaded = repo2.preferencesFlow.first()
        assertEquals(AppLauncherIcon.SOFT_GRADIENT, reloaded.launcherIcon)
        assertEquals(ThemeMode.DARK, reloaded.themeMode)
        assertEquals(3.0f, reloaded.longPressSpeed)
        assertEquals(false, reloaded.dynamicColor)
    }

    @Test
    fun `appearance settings displays four app icon cards and switching updates DataStore and active alias`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.setLauncherIcon(AppLauncherIcon.ORIGINAL_PREMIUM)
            LauncherIconManager.applyLauncherIcon(app, AppLauncherIcon.ORIGINAL_PREMIUM)
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                SettingsDetailScreen(
                    category = SettingsCategory.CUSTOMIZATION,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_detail_customization").assertIsDisplayed()
        composeRule.onNodeWithTag("customization_app_icon_header").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("appearance_app_icon_group").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_minimal_material").assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_original_premium").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("app_icon_liquid_crystal").assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_custom_option").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_icon_custom_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_soft_gradient").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_monochrome").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_material_premium_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_material_premium_2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_frosted_obsidian").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_aurora_prism").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_glass_premium_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_icon_glass_premium_2").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("app_icon_monochrome").performScrollTo().performClick()
        composeRule.waitForIdle()

        runBlocking {
            withTimeout(5_000) {
                while (
                    viewModel.uiState.value.preferences.launcherIcon != AppLauncherIcon.MONOCHROME ||
                    LauncherIconManager.getActiveLauncherIcon(app) != AppLauncherIcon.MONOCHROME
                ) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    kotlinx.coroutines.delay(25)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_icon_custom_option").assertIsSelected()
        assertEquals(AppLauncherIcon.MONOCHROME, LauncherIconManager.getActiveLauncherIcon(app))
    }

    @Test
    fun `main settings about and support exposes Buy Me a Coffee, Check for Update, and Connect actions`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = LibraryViewModel(app)
        var updatesOpened = 0
        var connectOpened = 0
        var coffeeOpened = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false, amoledBlack = false) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenCategory = {},
                    onOpenUpdates = { updatesOpened++ },
                    onOpenCreatorProfile = { connectOpened++ },
                    onOpenBuyMeACoffee = { coffeeOpened++ }
                )
            }
        }
        composeRule.waitForIdle()

        val list = composeRule.onNodeWithTag("settings_home_list")

        list.performScrollToNode(hasTestTag("settings_card_buy_me_a_coffee"))
        composeRule.onNodeWithText("Buy Me a Coffee").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_buy_me_a_coffee").performClick()

        list.performScrollToNode(hasTestTag("settings_card_updates"))
        composeRule.onNodeWithText("Updates").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_updates").performClick()

        list.performScrollToNode(hasTestTag("settings_card_connect"))
        composeRule.onNodeWithText("Connect").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_card_connect").performClick()

        assertEquals(1, coffeeOpened)
        assertEquals(1, updatesOpened)
        assertEquals(1, connectOpened)
    }

    @Test
    fun `creator profile renders avatar image, placeholder fallback, and verified social links`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                CreatorProfileScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("creator_avatar_container").assertIsDisplayed()
        composeRule.onNodeWithTag("creator_avatar_image").assertIsDisplayed()
        composeRule.onNodeWithText("VISHY").assertIsDisplayed()
        composeRule.onNodeWithTag("creator_profile_screen")
            .performScrollToNode(hasTestTag("creator_instagram_button"))
        composeRule.onNodeWithText("https://www.instagram.com/vishuuuu_6873").assertIsDisplayed()
        composeRule.onNodeWithTag("creator_profile_screen")
            .performScrollToNode(hasTestTag("creator_github_button"))
        composeRule.onNodeWithText("https://github.com/thegoatvishy-art").assertIsDisplayed()
    }

    @Test
    fun `creator profile shows clean neutral placeholder when avatar is null and coffee handles empty url`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                CreatorProfileScreen(onBack = {}, avatarResId = null)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("creator_avatar_placeholder").assertIsDisplayed()
    }

    @Test
    fun `buy me a coffee screen displays unavailable fallback when URL is unconfigured`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false, amoledBlack = false) {
                BuyMeACoffeeScreen(onBack = {}, donationUrl = "   ")
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("coffee_unavailable_card").assertIsDisplayed()
        composeRule.onNodeWithTag("coffee_support_button").assertDoesNotExist()
    }

    @Suppress("DEPRECATION")
    private fun queryActivitiesCompat(
        pm: PackageManager,
        intent: Intent,
        flags: Int
    ) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
    } else {
        pm.queryIntentActivities(intent, flags)
    }
}
