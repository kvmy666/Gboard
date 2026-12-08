package io.github.kvmy666.gboardplus

import android.app.Activity
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Focus escape on a REAL EditText with a neighbouring Button.
 *
 * Robolectric does not run ViewRootImpl's focus search, so [EditPort.deliver] applies the
 * same documented fallback it uses: when the editor returns false for a navigation key,
 * ask focusSearch for the next view and request focus on it. The positive control proves
 * that this reproduces the shipped failure (an unhandled DPAD at the last line).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TrackpadRobolectricTest {

    private lateinit var activity: Activity
    private lateinit var root: LinearLayout
    private lateinit var edit: EditText
    private lateinit var neighbour: Button

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        edit = EditText(activity)
        neighbour = Button(activity).apply { text = "Send" }
        root.addView(edit, LinearLayout.LayoutParams(600, 400))
        root.addView(neighbour, LinearLayout.LayoutParams(300, 120))
        activity.setContentView(root)
        root.measure(
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 600, 800)
        assertTrue(edit.requestFocus())
    }

    /** Delivers a DPAD the way BaseInputConnection would, then applies ViewRootImpl's
     *  documented navigation fallback when the editor does not handle it. */
    private inner class EditPort(override val isMultiLine: Boolean) : EditorPort {
        var escapes = 0
        var dpadSent = 0

        override fun extractedText(): EditorPort.ExtractedRaw? {
            // The EditText is the real editor; its editable text and selection are the
            // ground truth this test needs for movement and focus behaviour.
            return EditorPort.ExtractedRaw(
                text = edit.text.toString(),
                startOffset = 0,
                selectionStart = edit.selectionStart,
                selectionEnd = edit.selectionEnd,
                partial = false,
            )
        }

        override fun surroundingText(before: Int, after: Int): EditorPort.SurroundingRaw? {
            val caret = edit.selectionEnd
            val ws = (caret - before).coerceAtLeast(0)
            val we = (caret + after).coerceAtMost(edit.text.length)
            return EditorPort.SurroundingRaw(
                edit.text.subSequence(ws, we).toString(), ws, caret - ws, caret - ws,
            )
        }

        override fun textBeforeCursor(n: Int): String? {
            val caret = edit.selectionEnd
            return edit.text.subSequence((caret - n).coerceAtLeast(0), caret).toString()
        }

        override fun textAfterCursor(n: Int): String? {
            val caret = edit.selectionEnd
            return edit.text.subSequence(caret, (caret + n).coerceAtMost(edit.text.length)).toString()
        }

        override fun setSelection(anchor: Int, active: Int): Boolean = try {
            edit.setSelection(anchor, active)
            true
        } catch (_: Throwable) { false }

        override fun sendDpad(keyCode: Int, shift: Boolean): Boolean {
            dpadSent++
            return deliver(keyCode)
        }

        override fun selectedText(): String? {
            val lo = minOf(edit.selectionStart, edit.selectionEnd)
            val hi = maxOf(edit.selectionStart, edit.selectionEnd)
            return if (hi > lo) edit.text.subSequence(lo, hi).toString() else null
        }

        private fun deliver(keyCode: Int): Boolean {
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
            val handled = edit.onKeyDown(keyCode, down)
            if (!handled) {
                val direction = when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
                    KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
                    KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
                    KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
                    else -> 0
                }
                if (direction != 0) {
                    val next = edit.focusSearch(direction)
                    if (next != null && next !== edit) {
                        next.requestFocus()
                        escapes++
                    }
                }
            }
            return handled
        }
    }

    private fun layout() {
        root.measure(
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 600, 800)
    }

    @Test
    fun positiveControl_unhandledDpadDownAtLastLineEscapesFocus() {
        edit.setText("hello\nworld")
        edit.setSelection(edit.text.length)
        layout()
        val port = EditPort(isMultiLine = true)
        port.sendDpad(KeyCodes.DPAD_DOWN, false)
        assertEquals(1, port.escapes)
        assertTrue("focus should have moved to the neighbour", neighbour.isFocused)
    }

    @Test
    fun controllerMultiLineAtBottom_sendsNoDpadAndKeepsFocus() {
        edit.setText("hello\nworld")
        edit.setSelection(edit.text.length)
        layout()
        val port = EditPort(isMultiLine = true)
        val controller = TrackpadController(port, FakeHaptics())
        var x = 0f; var y = 0f
        controller.onDown(x, y)
        x += 0f; y += TrackpadController.STEP_Y
        controller.onMove(x, y)
        assertEquals(0, port.dpadSent)
        assertEquals(0, port.escapes)
        assertFalse(neighbour.isFocused)
    }

    @Test
    fun controllerSingleLineDown_namesEndInsteadOfDpad() {
        edit.setText("hello")
        edit.setSelection(2)
        layout()
        val port = EditPort(isMultiLine = false)
        val controller = TrackpadController(port, FakeHaptics())
        controller.onDown(0f, 0f)
        controller.onMove(0f, TrackpadController.STEP_Y)
        assertEquals(0, port.dpadSent)
        assertEquals(0, port.escapes)
        assertEquals(5, edit.selectionEnd)
        assertFalse(neighbour.isFocused)
    }

    @Test
    fun controllerSingleLineUp_namesStartInsteadOfDpad() {
        edit.setText("hello")
        edit.setSelection(3)
        layout()
        val port = EditPort(isMultiLine = false)
        val controller = TrackpadController(port, FakeHaptics())
        controller.onDown(0f, 0f)
        controller.onMove(0f, -TrackpadController.STEP_Y)
        assertEquals(0, port.dpadSent)
        assertEquals(0, port.escapes)
        assertEquals(0, edit.selectionEnd)
        assertFalse(neighbour.isFocused)
    }

    @Test
    fun controllerMultiLineFromFirstLine_movesOneLineDown() {
        edit.setText("aa\nbb")
        edit.setSelection(1)
        layout()
        val port = EditPort(isMultiLine = true)
        val controller = TrackpadController(port, FakeHaptics())
        controller.onDown(0f, 0f)
        controller.onMove(0f, TrackpadController.STEP_Y)
        assertEquals(1, port.dpadSent)
        assertEquals(0, port.escapes)
        // Down moved off the first line; exact column is Layout's business.
        assertTrue(edit.selectionEnd > 1)
        assertFalse(neighbour.isFocused)
    }
}
