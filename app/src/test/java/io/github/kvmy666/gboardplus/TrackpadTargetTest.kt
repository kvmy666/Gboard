package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Target behaviour from the R1 brief. These fail against the verbatim port (commit
 * 579eb44) for the intended reasons and pass after the boundary fixes.
 */
class TrackpadTargetTest {

    private class Harness(
        val editor: FakeEditor,
        selectMode: Boolean = false,
    ) {
        val haptics = FakeHaptics()
        var clock = 1_000L
        val controller = TrackpadController(editor, haptics, now = { clock })
        var x = 0f
        var y = 0f
        init { controller.selectMode = selectMode }

        fun down() { controller.onDown(x, y) }
        fun move(dx: Float, dy: Float) {
            x += dx; y += dy; clock += 100L
            controller.onMove(x, y)
        }
        fun pumpAndAck() { editor.pump(); controller.onSelectionAck() }
    }

    private fun editor(
        text: String,
        caret: Int,
        multiLine: Boolean,
        mode: FakeEditor.Mode = FakeEditor.Mode.EXTRACTED,
        windowStart: Int = 0,
        windowEnd: Int = text.length,
    ) = FakeEditor(
        fullText = text,
        selectionStart = caret,
        selectionEnd = caret,
        isMultiLine = multiLine,
        mode = mode,
        windowStart = windowStart,
        windowEnd = windowEnd,
    )

    // ── Critical 1: window offsets are absolute ─────────────────────────

    @Test
    fun windowOffsetsAreAbsoluteInBothDirections() {
        val body = buildString {
            while (length < 5000) append("abcdefghij klmnopqrst\n")
        }.substring(0, 5000)
        // Right from an absolute caret inside a window that starts at 1000.
        run {
            val e = editor(body, 1500, multiLine = true, windowStart = 1000, windowEnd = 5000)
            val h = Harness(e)
            h.down()
            h.move(TrackpadController.STEP_X * 10, 0f)
            h.pumpAndAck()
            assertEquals(1510, e.carets)
        }
        // Left from the same window.
        run {
            val e = editor(body, 1500, multiLine = true, windowStart = 1000, windowEnd = 5000)
            val h = Harness(e)
            h.down()
            h.move(-TrackpadController.STEP_X * 10, 0f)
            h.pumpAndAck()
            assertEquals(1490, e.carets)
        }
    }

    // ── Critical 2: up/down cannot leave the field ──────────────────────

    @Test
    fun oneVerticalKeyInFlightAtMost() {
        val body = buildString {
            repeat(200) { append("line $it text\n") }
        }
        val e = editor(body, 5, multiLine = true)
        val h = Harness(e)
        h.down()
        // A fast flick: many MOVE events, the editor applies keys only every other event.
        repeat(40) { i ->
            h.move(0f, TrackpadController.STEP_Y)
            if (i % 2 == 1) h.pumpAndAck()
        }
        h.pumpAndAck()
        assertTrue(
            "at most one vertical key may be in flight, saw ${e.maxVerticalPending}",
            e.maxVerticalPending <= 1,
        )
    }

    @Test
    fun singleLineVerticalNeverSendsDpad() {
        val e = editor("hello world", 3, multiLine = false)
        val h = Harness(e)
        h.down()
        h.move(0f, TrackpadController.STEP_Y)      // DOWN -> end
        h.pumpAndAck()
        assertEquals(0, e.dpadSent)
        assertEquals(11, e.carets)

        val h2 = Harness(editor("hello world", 8, multiLine = false))
        h2.down()
        h2.move(0f, -TrackpadController.STEP_Y)    // UP -> start
        h2.pumpAndAck()
        assertEquals(0, h2.editor.dpadSent)
        assertEquals(0, h2.editor.carets)
    }

    // ── High 4: no blind DPADs when the caret is unreadable ─────────────

    @Test
    fun unreadableEditorGetsNoHorizontalKeys() {
        val e = editor("hello", 0, multiLine = false, mode = FakeEditor.Mode.UNREADABLE)
        val h = Harness(e)
        h.down()
        h.move(-TrackpadController.STEP_X * 3, 0f)
        h.pumpAndAck()
        assertEquals(0, e.dpadSent)
        assertEquals(0, e.escapes)
    }

    // ── High 5: a horizontal move clears the vertical boundary park ─────

    @Test
    fun horizontalMoveClearsBlockedVertical() {
        val e = editor("abc\ndef", 0, multiLine = true)
        val h = Harness(e)
        h.down()
        h.move(0f, -TrackpadController.STEP_Y)     // UP at top -> blocked
        h.pumpAndAck()
        h.move(TrackpadController.STEP_X, 0f)      // move right -> caret 1
        h.pumpAndAck()
        h.move(0f, -TrackpadController.STEP_Y)     // UP must now reach offset 0
        h.pumpAndAck()
        assertEquals(0, e.carets)
    }

    // ── Critical 3: paragraph direction, not a 120-char window ─────────

    @Test
    fun rtlParagraphDirectionBeatsLatinWindow() {
        // The paragraph starts with Arabic; the caret sits at the end of a long Latin run.
        val text = "مرحبا " + "abc".repeat(80)
        val e = editor(text, text.length, multiLine = false)
        val h = Harness(e)
        h.down()
        // Visual drag right in an RTL paragraph walks the logical caret down.
        h.move(TrackpadController.STEP_X * 3, 0f)
        h.pumpAndAck()
        assertEquals(text.length - 3, e.carets)
    }

    // ── Critical 1 / High 9: one snapshot per grab ──────────────────────

    @Test
    fun downAtGrabUsesAtMostTwoReads() {
        // Full ExtractedText: exactly one read seeds the gesture.
        val full = editor("hello world", 5, multiLine = false)
        Harness(full).down()
        assertEquals("DOWN-at-grab IPC count (full)", 1, full.reads)

        // Surrounding-only editor: ExtractedText + one SurroundingText = two reads.
        val surrounding = editor(
            "hello world", 5, multiLine = false, mode = FakeEditor.Mode.SURROUNDING_ONLY,
        )
        Harness(surrounding).down()
        assertTrue(
            "DOWN-at-grab IPC count (surrounding) was ${surrounding.reads}",
            surrounding.reads <= 2,
        )
    }

    // ── the frozen matrix ──────────────────────────────────────────────

    @Test
    fun matrixFocusEscapesAreZero() {
        var totalEscapes = 0
        val rows = mutableListOf<String>()
        for (multi in listOf(false, true)) {
            for (dir in listOf("ltr", "rtl", "mixed")) {
                for (mode in listOf("full", "window", "endtruncated", "surrounding", "unreadable")) {
                    for (case in listOf("pastStart", "pastEnd", "upTop", "downBottom", "flick", "select")) {
                        val escapes = runScenario(multi, dir, mode, case)
                        totalEscapes += escapes
                        if (escapes > 0) {
                            rows += "multi=$multi dir=$dir mode=$mode case=$case escapes=$escapes"
                        }
                    }
                }
            }
        }
        assertEquals(
            "focus escapes across the matrix must be 0; offenders:\n" + rows.joinToString("\n"),
            0,
            totalEscapes,
        )
    }

    private fun runScenario(multi: Boolean, dir: String, mode: String, case: String): Int {
        val full = buildText(dir, multi)
        val window = mode == "window"
        val modeEnum = when (mode) {
            "surrounding" -> FakeEditor.Mode.SURROUNDING_ONLY
            "unreadable" -> FakeEditor.Mode.UNREADABLE
            else -> FakeEditor.Mode.EXTRACTED
        }
        val ws = if (window) 1000 else 0
        // endtruncated = startOffset 0 with a truncated tail (the "text too long" result).
        val we = when (mode) {
            "window" -> minOf(full.length, 5000)
            "endtruncated" -> minOf(full.length, 1000)
            else -> full.length
        }
        val lo = ws
        val hi = we
        val mid = ((lo + hi) / 2).coerceIn(lo, hi)
        // Normalise to a grapheme boundary is unnecessary here: these are ASCII/line texts.
        val caret = when (case) {
            "pastStart", "upTop" -> lo
            "pastEnd", "downBottom" -> hi
            else -> mid
        }
        val e = editor(full, caret, multi, modeEnum, ws, we)
        val h = Harness(e, selectMode = case == "select")
        h.down()
        when (case) {
            "pastStart" -> repeat(3) { h.move(-TrackpadController.STEP_X, 0f); h.pumpAndAck() }
            "pastEnd" -> repeat(3) { h.move(TrackpadController.STEP_X, 0f); h.pumpAndAck() }
            "upTop" -> repeat(3) { h.move(0f, -TrackpadController.STEP_Y); h.pumpAndAck() }
            "downBottom" -> repeat(3) { h.move(0f, TrackpadController.STEP_Y); h.pumpAndAck() }
            "select" -> repeat(3) { h.move(TrackpadController.STEP_X, 0f); h.pumpAndAck() }
            "flick" -> repeat(40) { i ->
                if (multi) h.move(0f, TrackpadController.STEP_Y)
                else h.move(TrackpadController.STEP_X, 0f)
                if (i % 2 == 1) h.pumpAndAck()
            }
        }
        h.pumpAndAck()
        return e.escapes
    }

    private fun buildText(dir: String, multi: Boolean): String {
        val unit = when (dir) {
            "rtl" -> "مرحبا بالعالم"
            "mixed" -> "hello مرحبا world"
            else -> "hello world text"
        }
        if (!multi) return (unit + " ").repeat(400).let { if (it.length >= 5000) it.substring(0, 5000) else it }
        val sb = StringBuilder()
        var line = 0
        while (sb.length < 5000) {
            sb.append(unit).append(' ').append(line).append('\n')
            line++
        }
        // The window case is "startOffset=1000 of 5000": the document is exactly 5000.
        return sb.substring(0, 5000)
    }

    // ── end-truncated window (startOffset 0, partial tail) ──────────────

    @Test
    fun endTruncatedWindowSingleLineDownUsesTrueEnd() {
        val text = "x".repeat(5000)
        val e = editor(text, 999, multiLine = false, windowStart = 0, windowEnd = 1000)
        val h = Harness(e)
        h.down()
        h.move(0f, TrackpadController.STEP_Y)
        h.pumpAndAck()
        // The false window length (1000) must not be trusted as the document end.
        assertEquals(text.length, e.carets)
    }

    @Test
    fun endTruncatedWindowRightDragDoesNotGoBackwards() {
        val text = "x".repeat(5000)
        val e = editor(text, 990, multiLine = false, windowStart = 0, windowEnd = 1000)
        val h = Harness(e)
        h.down()
        repeat(5) { h.move(TrackpadController.STEP_X, 0f); h.pumpAndAck() }
        assertTrue("caret moved backwards: ${e.carets}", e.carets >= 990)
    }

    @Test
    fun textlessSelectionSnapshotDoesNotMoveHorizontally() {
        val e = editor("hello world", 5, multiLine = false)
        e.textNull = true
        val h = Harness(e)
        h.down()
        h.move(TrackpadController.STEP_X * 3, 0f)
        h.pumpAndAck()
        // No text to step over: do not invent a raw offset.
        assertEquals(5, e.carets)
        assertEquals(0, e.dpadSent)
    }

    // ── grapheme fuzz ──────────────────────────────────────────────────

    @Test
    fun graphemeFuzz1000Drags() {
        val tokens = listOf(
            "a", "b", " ", "\n", "👨‍👩‍👧‍👦", "🇸🇦", "🇪🇬", "مَ", "رْ", "حَ", "hello", "عالم",
        )
        val rnd = Random(20261209)
        val text = buildString {
            while (length < 400) append(tokens[rnd.nextInt(tokens.size)])
        }
        // Collect the valid grapheme boundaries once.
        val boundaries = mutableSetOf(0)
        val bi = java.text.BreakIterator.getCharacterInstance()
        bi.setText(text)
        var b = bi.first()
        while (b != java.text.BreakIterator.DONE) { boundaries.add(b); b = bi.next() }
        val starts = boundaries.filter { it < text.length }
        var violations = 0
        var runs = 0
        repeat(1000) {
            val start = starts[rnd.nextInt(starts.size)]
            val e = editor(text, start, multiLine = true)
            val h = Harness(e)
            h.down()
            val steps = rnd.nextInt(1, 6)
            repeat(steps) { h.move(TrackpadController.STEP_X * if (rnd.nextBoolean()) 1 else -1, 0f) }
            h.pumpAndAck()
            runs++
            if (!CaretMath.isGraphemeBoundary(text, e.carets)) violations++
        }
        assertEquals("grapheme violations over $runs drags must be 0", 0, violations)
    }
}
