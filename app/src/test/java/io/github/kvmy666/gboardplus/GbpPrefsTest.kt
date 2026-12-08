package io.github.kvmy666.gboardplus

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * First-run defaults, written by the app and read back by the same app.
 *
 * The hook reads only the published blob, so a default that is written with one type and
 * read with another is invisible until the toolbar does not match the switch. These tests
 * pin both the value and the stored type for every key [GbpPrefs.ensureDefaults] owns.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GbpPrefsTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        GbpPrefs.prefs(ctx).edit().clear().commit()
    }

    private fun prefs() = GbpPrefs.prefs(ctx)

    private val expectedBooleans = linkedMapOf(
        "keyboard_enhancer_enabled" to true,
        "toolbar_use_icons" to false,
        "btn_clipboard_enabled" to true,
        "btn_paste_enabled" to true,
        "btn_selectall_enabled" to true,
        "btn_cursor_enabled" to false,
        "btn_shortcut_enabled" to true,
        "btn_trackpad_enabled" to true,
        "btn_selectmode_enabled" to true,
        "trackpad_haptics_enabled" to true,
        "trackpad_root_injection_enabled" to false,
        "clip_full_text_enabled" to true,
        "clip_images_enabled" to false,
        "shot_capture_enabled" to false,
        "shot_to_clipboard_enabled" to false,
        "undo_enabled" to true,
        "undo_button_enabled" to true,
        "shake_undo_enabled" to true
    )

    private val expectedStrings = linkedMapOf(
        "toolbar_height_multiplier" to "1.0",
        "toolbar_button_multiplier" to "1.0",
        "shortcut_text_1" to "",
        "shortcut_text_2" to "",
        "clipboard_max_entries" to "500",
        "trackpad_sensitivity" to "1.0",
        "clip_img_max_entries" to "50",
        "clip_img_max_mb" to "100",
        "shake_sensitivity" to "1.0",
        "vibration_strength" to "100"
    )

    @Test
    fun `first run writes every documented default`() {
        GbpPrefs.ensureDefaults(ctx)
        val p = prefs()

        for ((key, value) in expectedBooleans) {
            assertEquals("boolean default for $key", value, p.getBoolean(key, !value))
        }
        for ((key, value) in expectedStrings) {
            assertEquals("string default for $key", value, p.getString(key, null))
        }
        assertEquals(
            "no default may be missing",
            expectedBooleans.size + expectedStrings.size,
            p.all.size
        )
    }

    @Test
    fun `every default reads back with the type it was written`() {
        GbpPrefs.ensureDefaults(ctx)
        val all = prefs().all

        for (key in expectedBooleans.keys) assertTrue("$key must be a Boolean", all[key] is Boolean)
        for (key in expectedStrings.keys) assertTrue("$key must be a String", all[key] is String)

        // Spot-check the values the hook treats specially.
        assertEquals("1.0", prefs().getString("toolbar_height_multiplier", null))
        assertEquals("500", prefs().getString("clipboard_max_entries", null))
        assertEquals("100", prefs().getString("vibration_strength", null))
        assertTrue(prefs().getBoolean("undo_button_enabled", false))
        assertFalse(prefs().getBoolean("clip_images_enabled", true))
    }

    @Test
    fun `ensureDefaults never overwrites a user choice`() {
        GbpPrefs.ensureDefaults(ctx)
        prefs().edit()
            .putBoolean("undo_button_enabled", false)
            .putString("toolbar_height_multiplier", "1.4")
            .commit()

        GbpPrefs.ensureDefaults(ctx)

        assertFalse("a user choice must survive a second run", prefs().getBoolean("undo_button_enabled", true))
        assertEquals("1.4", prefs().getString("toolbar_height_multiplier", null))
    }

    @Test
    fun `a cleared store is repopulated on the next run`() {
        GbpPrefs.ensureDefaults(ctx)
        prefs().edit().clear().commit()
        assertTrue(prefs().all.isEmpty())

        GbpPrefs.ensureDefaults(ctx)

        assertEquals(expectedBooleans.size + expectedStrings.size, prefs().all.size)
        assertTrue(prefs().getBoolean("keyboard_enhancer_enabled", false))
    }
}
