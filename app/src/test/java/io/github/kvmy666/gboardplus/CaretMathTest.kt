package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaretMathTest {

    private fun snap(
        text: String,
        start: Int = 0,
        selStart: Int = 0,
        selEnd: Int = 0,
        full: Boolean = true,
    ) = EditorSnapshot(
        text = text,
        windowStart = start,
        selectionStart = start + selStart,
        selectionEnd = start + selEnd,
        absoluteLength = if (full && start == 0) text.length else null,
        isPartial = !(full && start == 0),
    )

    // ── snapshot normalisation ──────────────────────────────────────────

    @Test
    fun extractedWindowOffsetsAreAbsolute() {
        val editor = FakeEditor("x".repeat(5000), 1005, 1005, windowStart = 1000, windowEnd = 5000)
        val s = CaretMath.readSnapshot(editor)
        assertEquals(1005, s.active)
        assertEquals(1000, s.windowStart)
        assertNull(s.absoluteLength)      // partial window => length unknown
        assertTrue(s.isPartial)
    }

    @Test
    fun fullExtractedTextKnowsAbsoluteLength() {
        val editor = FakeEditor("hello", 2, 2)
        val s = CaretMath.readSnapshot(editor)
        assertEquals(2, s.active)
        assertEquals(5, s.absoluteLength)
        assertFalse(s.isPartial)
    }

    @Test
    fun surroundingOnlySnapshotIsAbsoluteAndPartial() {
        val editor = FakeEditor("x".repeat(5000), 2500, 2500, mode = FakeEditor.Mode.SURROUNDING_ONLY)
        val s = CaretMath.readSnapshot(editor)
        assertEquals(2500, s.active)
        assertNull(s.absoluteLength)
        assertTrue(s.isPartial)
        assertEquals(2500, s.windowStart + (s.active - s.windowStart))
    }

    @Test
    fun unreadableSnapshotHasNoSelection() {
        val editor = FakeEditor("hello", 2, 2, mode = FakeEditor.Mode.UNREADABLE)
        val s = CaretMath.readSnapshot(editor)
        assertFalse(s.hasSelection)
        assertNull(s.text)
    }

    // ── grapheme stepping ───────────────────────────────────────────────

    @Test
    fun stepsWholeEmojiZwjAndFlags() {
        val text = "a👨‍👩‍👧‍👦b🇸🇦c"
        val s = snap(text)
        // 'a' -> family emoji is one grapheme, not seven.
        assertEquals(1, CaretMath.stepGraphemes(s, 0, 1))
        assertEquals(text.indexOf('b'), CaretMath.stepGraphemes(s, 1, 1))
        // From after 'b', the flag (two regional indicators) is one cluster.
        assertEquals(text.indexOf('c'), CaretMath.stepGraphemes(s, text.indexOf('b') + 1, 1))
    }

    @Test
    fun stepsArabicLetterWithHarakatAsOne() {
        // A base letter plus its combining marks is a single grapheme cluster.
        val text = "م\u064E"
        val s = snap(text)
        assertEquals(text.length, CaretMath.stepGraphemes(s, 0, 1))
    }

    @Test
    fun windowStepNeverJumpsBackwards() {
        val editor = FakeEditor("x".repeat(5000), 1005, 1005, windowStart = 1000, windowEnd = 5000)
        val s = CaretMath.readSnapshot(editor)
        assertEquals(1006, CaretMath.stepGraphemes(s, 1005, 1))
        assertEquals(1000, CaretMath.stepGraphemes(s, 1000, -1))
    }

    // ── paragraph direction ─────────────────────────────────────────────

    @Test
    fun rtlParagraphWinsOverLeadingLatinWindow() {
        // Paragraph starts with Arabic; the caret sits after an embedded Latin word.
        val text = "مرحبا hello عالم"
        val s = snap(text)
        assertTrue(CaretMath.paragraphIsRtl(s, text.indexOf("hello")))
    }

    @Test
    fun ltrParagraphIgnoresTrailingArabic() {
        val text = "hello مرحبا"
        val s = snap(text)
        assertFalse(CaretMath.paragraphIsRtl(s, text.indexOf("مرحبا") + 1))
    }

    @Test
    fun directionIsPerParagraphNotPerDocument() {
        val text = "hello\nمرحبا"
        val s = snap(text)
        assertFalse(CaretMath.paragraphIsRtl(s, 2))
        assertTrue(CaretMath.paragraphIsRtl(s, text.length - 1))
    }

    // ── word boundaries ─────────────────────────────────────────────────

    @Test
    fun lastWordTreatsNewlineAsWhitespace() {
        val text = "a b\ncd"
        assertEquals(4 until 6, CaretMath.lastWordRange(text, text.length))
    }

    @Test
    fun lastWordSkipsTrailingSpaces() {
        val text = "hello world   "
        assertEquals(6 until 11, CaretMath.lastWordRange(text, text.length))
    }

    @Test
    fun lastWordAtStartReturnsNull() {
        assertNull(CaretMath.lastWordRange("   ", 3))
        assertNull(CaretMath.lastWordRange("hello", 0))
    }

    @Test
    fun wordMovementSkipsWhitespaceThenWord() {
        val text = "one two\nthree"
        assertEquals(3, CaretMath.nextWordEnd(text, 0))
        assertEquals(7, CaretMath.nextWordEnd(text, 3))
        assertEquals(8, CaretMath.previousWordStart(text, text.length))
        assertEquals(8, CaretMath.previousWordStart(text, 10))
    }
}
