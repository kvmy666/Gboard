package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Characterization tests for the trackpad port. These describe the behaviour shipped at
 * 1615e28 and must keep passing after the boundary fixes (same haptics, same movement).
 */
class TrackpadCharacterizationTest {

    private class Harness(
        text: String,
        caret: Int,
        multiLine: Boolean = false,
        mode: FakeEditor.Mode = FakeEditor.Mode.EXTRACTED,
    ) {
        val editor = FakeEditor(text, caret, caret, isMultiLine = multiLine, mode = mode)
        val haptics = FakeHaptics()
        var clock = 1_000L
        val controller = TrackpadController(
            editor, haptics,
            now = { clock },
        )
        var x = 0f
        var y = 0f

        fun down() { controller.onDown(x, y) }
        fun move(dx: Float, dy: Float) {
            x += dx; y += dy
            clock += 100L
            controller.onMove(x, y)
        }
        fun pumpAndAck() {
            editor.pump()
            controller.onSelectionAck()
        }
    }

    @Test
    fun ltrSingleLineHorizontalStepsByGraphemeWithoutKeys() {
        val h = Harness("abcdef", caret = 2)
        h.down()
        h.move(TrackpadController.STEP_X * 2, 0f)
        assertEquals(4, h.editor.carets)
        assertEquals(0, h.editor.dpadSent)
        assertEquals(0, h.editor.escapes)
        assertFalse(h.controller.escaped)
    }

    @Test
    fun ltrMultiLineVerticalMovesOneLineDown() {
        val h = Harness("aaa\nbbb", caret = 1, multiLine = true)
        h.down()
        h.move(0f, TrackpadController.STEP_Y)
        h.pumpAndAck()
        assertEquals(5, h.editor.carets)
        assertEquals(0, h.editor.escapes)
    }

    @Test
    fun hapticSequenceForBaseLtrSingleLineIsStable() {
        val h = Harness("abcdefghij", caret = 5)
        h.down()
        h.move(TrackpadController.STEP_X * 2, 0f)   // two graphemes right
        h.move(0f, TrackpadController.STEP_Y)       // single-line: one vertical step
        h.pumpAndAck()
        h.move(TrackpadController.STEP_X, 0f)       // already at the end -> boundary
        h.pumpAndAck()
        h.controller.onUp()
        // One grab, one tick per applied move, boundary at the right edge. The fix must
        // keep exactly this many haptic calls on this path.
        assertEquals(listOf("grab", "tick", "tick", "boundary"), h.haptics.events)
    }

    @Test
    fun selectModeDragExtendsSelectionFromGrabOffset() {
        val h = Harness("hello world", caret = 2)
        h.controller.selectMode = true
        h.down()
        assertEquals(2, h.controller.persistedAnchor)
        h.move(TrackpadController.STEP_X * 3, 0f)
        assertEquals(2, h.editor.selectionLow)
        assertEquals(5, h.editor.selectionHigh)
        assertTrue(h.editor.selectedText() == "llo")
        assertEquals(0, h.editor.escapes)
    }
}
