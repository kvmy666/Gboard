package io.github.kvmy666.gboardplus

import androidx.annotation.DrawableRes
import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The settings screen draws every row glyph through Compose
 * [AnimatedImageVector.animatedVectorResource]. Parsing an AVD with a property name Compose
 * does not know throws `IllegalStateException: Unknown propertyName: ...` and takes the
 * settings app down the instant icon mode turns on. Each `avd_*` resource gets its own test
 * that paints the start and end frames; a translation AVD fails red on the old tree while a
 * rotation/scale AVD (e.g. [R.drawable.avd_ic_toolbar]) passes, the positive control.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsIconsAvdTest {

    @get:Rule
    val rule = createComposeRule()

    @OptIn(ExperimentalAnimationGraphicsApi::class)
    private fun renderAvd(@DrawableRes id: Int) {
        rule.setContent {
            val image = AnimatedImageVector.animatedVectorResource(id)
            Row {
                Image(
                    painter = rememberAnimatedVectorPainter(image, atEnd = false),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp).testTag("avd_start")
                )
                Image(
                    painter = rememberAnimatedVectorPainter(image, atEnd = true),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp).testTag("avd_end")
                )
            }
        }
        rule.mainClock.advanceTimeBy(600L)
        rule.waitForIdle()
        rule.onNodeWithTag("avd_start").assertExists()
        rule.onNodeWithTag("avd_end").assertExists()
    }

    @Test fun avd_ic_button_sizeRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_button_size)
    @Test fun avd_ic_clipboardRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_clipboard)
    @Test fun avd_ic_copyRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_copy)
    @Test fun avd_ic_cursorRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_cursor)
    @Test fun avd_ic_full_textRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_full_text)
    @Test fun avd_ic_heightRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_height)
    @Test fun avd_ic_iconsRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_icons)
    @Test fun avd_ic_imagesRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_images)
    @Test fun avd_ic_lucide_arrow_leftRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_arrow_left)
    @Test fun avd_ic_lucide_arrow_rightRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_arrow_right)
    @Test fun avd_ic_lucide_arrow_up_downRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_arrow_up_down)
    @Test fun avd_ic_lucide_chevrons_downRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_chevrons_down)
    @Test fun avd_ic_lucide_ellipsis_verticalRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_ellipsis_vertical)
    @Test fun avd_ic_lucide_grip_verticalRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_grip_vertical)
    @Test fun avd_ic_lucide_heartRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_heart)
    @Test fun avd_ic_lucide_heart_offRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_heart_off)
    @Test fun avd_ic_lucide_listRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_list)
    @Test fun avd_ic_lucide_pinRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_pin)
    @Test fun avd_ic_lucide_pin_offRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_pin_off)
    @Test fun avd_ic_lucide_scissorsRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_scissors)
    @Test fun avd_ic_lucide_searchRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_search)
    @Test fun avd_ic_lucide_square_dashedRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_square_dashed)
    @Test fun avd_ic_lucide_trash_2RendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_trash_2)
    @Test fun avd_ic_lucide_xRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_lucide_x)
    @Test fun avd_ic_pasteRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_paste)
    @Test fun avd_ic_screenshotsRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_screenshots)
    @Test fun avd_ic_select_allRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_select_all)
    @Test fun avd_ic_select_modeRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_select_mode)
    @Test fun avd_ic_sensitivityRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_sensitivity)
    @Test fun avd_ic_shakeRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_shake)
    @Test fun avd_ic_shortcutRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_shortcut)
    @Test fun avd_ic_speedRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_speed)
    @Test fun avd_ic_toolbarRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_toolbar)
    @Test fun avd_ic_trackpadRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_trackpad)
    @Test fun avd_ic_undoRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_undo)
    @Test fun avd_ic_undo_2RendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_undo_2)
    @Test fun avd_ic_undo_buttonRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_undo_button)
    @Test fun avd_ic_vibrationRendersStartAndEndFrames() = renderAvd(R.drawable.avd_ic_vibration)

    /**
     * Reflection guard: every `avd_*` drawable in R must have an explicit test above, so a
     * future animation cannot be added without a render test.
     */
    @Test
    fun everyAvdResourceHasItsOwnRenderTest() {
        val tested = setOf(
            R.drawable.avd_ic_button_size,
            R.drawable.avd_ic_clipboard,
            R.drawable.avd_ic_copy,
            R.drawable.avd_ic_cursor,
            R.drawable.avd_ic_full_text,
            R.drawable.avd_ic_height,
            R.drawable.avd_ic_icons,
            R.drawable.avd_ic_images,
            R.drawable.avd_ic_lucide_arrow_left,
            R.drawable.avd_ic_lucide_arrow_right,
            R.drawable.avd_ic_lucide_arrow_up_down,
            R.drawable.avd_ic_lucide_chevrons_down,
            R.drawable.avd_ic_lucide_ellipsis_vertical,
            R.drawable.avd_ic_lucide_grip_vertical,
            R.drawable.avd_ic_lucide_heart,
            R.drawable.avd_ic_lucide_heart_off,
            R.drawable.avd_ic_lucide_list,
            R.drawable.avd_ic_lucide_pin,
            R.drawable.avd_ic_lucide_pin_off,
            R.drawable.avd_ic_lucide_scissors,
            R.drawable.avd_ic_lucide_search,
            R.drawable.avd_ic_lucide_square_dashed,
            R.drawable.avd_ic_lucide_trash_2,
            R.drawable.avd_ic_lucide_x,
            R.drawable.avd_ic_paste,
            R.drawable.avd_ic_screenshots,
            R.drawable.avd_ic_select_all,
            R.drawable.avd_ic_select_mode,
            R.drawable.avd_ic_sensitivity,
            R.drawable.avd_ic_shake,
            R.drawable.avd_ic_shortcut,
            R.drawable.avd_ic_speed,
            R.drawable.avd_ic_toolbar,
            R.drawable.avd_ic_trackpad,
            R.drawable.avd_ic_undo,
            R.drawable.avd_ic_undo_2,
            R.drawable.avd_ic_undo_button,
            R.drawable.avd_ic_vibration
        )
        val all = R.drawable::class.java.fields
            .filter { it.name.startsWith("avd_") && it.type == Int::class.javaPrimitiveType }
            .map { it.getInt(null) }
            .toSet()
        assertEquals("every avd_* resource must have a render test", all, tested)
        assertEquals("expected 38 avd_ resources", 38, all.size)
    }
}
