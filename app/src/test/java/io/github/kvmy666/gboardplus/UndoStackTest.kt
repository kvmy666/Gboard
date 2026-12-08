package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for the extracted undo history: the coalescing rules, the anchor used to
 * restore, both caps, the field-change clear and the "external edit invalidated the
 * anchor" fallback.
 *
 * Pure JVM — [UndoStack] has no Android dependency.
 */
class UndoStackTest {

    @Test
    fun `backspace coalesces by prepending`() {
        val s = UndoStack()
        // Delete 'b' at index 1, then 'a' immediately before it.
        assertNotNull(s.push("b", anchor = 1, coalescable = true, now = 0, sessionId = 1, runOpen = false))
        val out = s.push("a", anchor = 0, coalescable = true, now = 10, sessionId = 1, runOpen = true)

        assertTrue(out!!.coalesced)
        assertTrue(out.prepended)
        assertEquals(1, s.size())
        assertEquals("ab", s.lastOrNull()!!.deletedText)
        assertEquals(0, s.lastOrNull()!!.anchor)
    }

    @Test
    fun `forward delete coalesces by appending`() {
        val s = UndoStack()
        s.push("a", anchor = 0, coalescable = true, now = 0, sessionId = 1, runOpen = false)
        val out = s.push("b", anchor = 0, coalescable = true, now = 10, sessionId = 1, runOpen = true)

        assertTrue(out!!.coalesced)
        assertFalse(out.prepended)
        assertEquals("ab", s.lastOrNull()!!.deletedText)
        assertEquals(1, s.size())
    }

    @Test
    fun `a non-contiguous delete starts a new record`() {
        val s = UndoStack()
        s.push("x", anchor = 5, coalescable = true, now = 0, sessionId = 1, runOpen = false)
        val out = s.push("y", anchor = 0, coalescable = true, now = 10, sessionId = 1, runOpen = true)

        assertFalse(out!!.coalesced)
        assertEquals(2, s.size())
        assertEquals(0, s.lastOrNull()!!.anchor)
    }

    @Test
    fun `a pause longer than the run window starts a new record`() {
        val s = UndoStack()
        s.push("b", anchor = 1, coalescable = true, now = 0, sessionId = 1, runOpen = false)
        val out = s.push("a", anchor = 0, coalescable = true, now = 1_001, sessionId = 1, runOpen = true)

        assertFalse(out!!.coalesced)
        assertEquals(2, s.size())
    }

    @Test
    fun `a non-coalescable delete is always its own record`() {
        val s = UndoStack()
        s.push("a", anchor = 0, coalescable = false, now = 0, sessionId = 1, runOpen = false)
        val out = s.push("b", anchor = 0, coalescable = false, now = 10, sessionId = 1, runOpen = true)

        assertFalse(out!!.coalesced)
        assertEquals(2, s.size())
        assertFalse("a non-coalescable record closes the run", out.runOpen)
    }

    @Test
    fun `a new field session never coalesces with the old one`() {
        val s = UndoStack()
        s.push("b", anchor = 1, coalescable = true, now = 0, sessionId = 1, runOpen = false)
        val out = s.push("a", anchor = 0, coalescable = true, now = 10, sessionId = 2, runOpen = true)

        assertFalse(out!!.coalesced)
        assertEquals(2, s.size())
        assertEquals(2, s.lastOrNull()!!.sessionId)
    }

    @Test
    fun `depth cap keeps the newest records`() {
        val s = UndoStack()
        for (i in 0 until 25) {
            s.push("x$i", anchor = i, coalescable = false, now = i.toLong(), sessionId = 1, runOpen = false)
        }
        assertEquals(20, s.size())
        assertEquals(24, s.lastOrNull()!!.anchor)
    }

    @Test
    fun `character cap trims the oldest records first`() {
        val s = UndoStack()
        for (i in 0 until 6) {
            val text = "r$i".padEnd(5_000, 'x')   // 6 * 5000 > 20000
            s.push(text, anchor = i, coalescable = false, now = i.toLong(), sessionId = 1, runOpen = false)
        }
        assertEquals(4, s.size())
        assertTrue("the newest record must survive", s.lastOrNull()!!.deletedText.startsWith("r5"))
    }

    @Test
    fun `an empty removal is ignored`() {
        val s = UndoStack()
        assertNull(s.push("", anchor = 0, coalescable = true, now = 0, sessionId = 1, runOpen = false))
        assertEquals(0, s.size())
        assertFalse(s.isNotEmpty())
    }

    @Test
    fun `clear drops every record on a field change`() {
        val s = UndoStack()
        s.push("a", anchor = 0, coalescable = false, now = 0, sessionId = 1, runOpen = false)
        s.push("b", anchor = 1, coalescable = false, now = 1, sessionId = 1, runOpen = false)

        s.clear()

        assertEquals(0, s.size())
        assertNull(s.lastOrNull())
        assertFalse(s.isNotEmpty())
    }

    // ── undo (pop) and the anchor ───────────────────────────────────────

    @Test
    fun `pop removes the newest record`() {
        val s = UndoStack()
        s.push("a", anchor = 0, coalescable = false, now = 0, sessionId = 1, runOpen = false)
        s.push("b", anchor = 1, coalescable = false, now = 1, sessionId = 1, runOpen = false)

        assertEquals("b", s.pop(10)!!.text)
        assertEquals(1, s.size())
        assertEquals("a", s.lastOrNull()!!.deletedText)
    }

    @Test
    fun `a known-length boundary keeps the anchor`() {
        val s = UndoStack()
        s.push("x", anchor = 5, coalescable = false, now = 0, sessionId = 1, runOpen = false)
        assertEquals(5, s.pop(5)!!.anchor)

        s.push("x", anchor = 5, coalescable = false, now = 1, sessionId = 1, runOpen = false)
        assertNull("an anchor past the current length is invalid", s.pop(4)!!.anchor)
    }

    @Test
    fun `an unknown length keeps the anchor even if it looks large`() {
        val s = UndoStack()
        s.push("x", anchor = 10_000, coalescable = false, now = 0, sessionId = 1, runOpen = false)
        assertEquals(10_000, s.pop(-1)!!.anchor)
    }

    @Test
    fun `an external edit that shortens the field falls back to the cursor`() {
        val s = UndoStack()
        s.push("deleted", anchor = 10, coalescable = false, now = 0, sessionId = 1, runOpen = false)

        val restore = s.pop(3)!!   // the field is now shorter than the anchor
        assertEquals("deleted", restore.text)
        assertNull("caller must insert at the live cursor", restore.anchor)
    }

    @Test
    fun `pop on an empty stack returns null`() {
        assertNull(UndoStack().pop(0))
    }
}
