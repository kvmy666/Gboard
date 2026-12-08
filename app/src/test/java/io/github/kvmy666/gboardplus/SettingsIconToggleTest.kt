package io.github.kvmy666.gboardplus

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Drives the real settings screen in icon mode. On the bad AVDs Compose's
 * `animatedVectorResource` throws `IllegalStateException: Unknown propertyName` while a
 * row composes, taking the app down the moment the icons toggle is tapped. The fixed
 * renderer loads the AVD through the framework inside an AndroidView, so it paints
 * without crashing and tags the icon path with "settings_lead_icon".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsIconToggleTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var ctx: Context

    @Before
    fun resetPrefs() {
        ctx = ApplicationProvider.getApplicationContext()
        GbpPrefs.prefs(ctx).edit().clear().commit()
        GbpPrefs.ensureDefaults(ctx)
    }

    private fun scrollToFooter() {
        val footer = if (GbpPrefs.isRootAvailable()) R.string.footer_root else R.string.footer_no_root
        rule.onNodeWithTag("settings_list").performScrollToNode(hasText(ctx.getString(footer)))
        rule.onNodeWithText(ctx.getString(footer)).assertExists()
    }

    @Test
    fun tappingIconsToggleShowsRestartAndComposesEveryRowInIconMode() {
        // Start from the shipped default: emoji mode (toolbar_use_icons = false).
        assertTrue(
            "default must stay emoji mode",
            !GbpPrefs.prefs(ctx).getBoolean("toolbar_use_icons", true)
        )
        val root = GbpPrefs.isRootAvailable()
        rule.setContent { MaterialTheme { SettingsScreen() } }

        rule.onNodeWithTag("settings_list")
            .performScrollToNode(hasText(ctx.getString(R.string.icons_title)))
        rule.onNodeWithTag("toggle_icons").performClick()
        rule.waitForIdle()

        // Positive control: the tap really persisted the pref.
        assertTrue(
            "toolbar_use_icons was not set after tapping the icons toggle",
            GbpPrefs.prefs(ctx).getBoolean("toolbar_use_icons", false)
        )

        rule.onNodeWithText(ctx.getString(R.string.restart_title)).assertIsDisplayed()
        rule.onNodeWithText(ctx.getString(R.string.restart_desc)).assertIsDisplayed()
        val confirm = if (root) R.string.gbp_force_stop else R.string.common_ok
        rule.onNodeWithText(ctx.getString(confirm)).performClick()
        rule.waitForIdle()

        // Every row, including the bottom icon rows, must compose in icon mode.
        scrollToFooter()
        assertTrue(
            "icon mode composed no settings_lead_icon nodes",
            rule.onAllNodesWithTag("settings_lead_icon").fetchSemanticsNodes().isNotEmpty()
        )
    }

    @Test
    fun coldStartInIconModeComposesIconsWithoutRestartDialog() {
        GbpPrefs.prefs(ctx).edit().putBoolean("toolbar_use_icons", true).commit()
        rule.setContent { MaterialTheme { SettingsScreen() } }

        rule.onNodeWithText(ctx.getString(R.string.restart_title)).assertDoesNotExist()

        scrollToFooter()
        assertTrue(
            "cold-start icon mode composed no settings_lead_icon nodes",
            rule.onAllNodesWithTag("settings_lead_icon").fetchSemanticsNodes().isNotEmpty()
        )
    }
}
