package io.github.kvmy666.gboardplus

import java.text.BreakIterator

/**
 * In-memory editor that models Android's documented InputConnection/Selection behaviour:
 *  - Selection.moveUp on the first line → offset 0; moveDown on the last line → end.
 *  - DPAD moves one grapheme cluster; a DPAD that cannot move is UNHANDLED (focus escape).
 *  - Key delivery is asynchronous: nothing changes until [pump] is called.
 *  - ExtractedText can be a window (startOffset > 0), or absent (surrounding only /
 *    unreadable), like WebView/Chrome/long documents.
 */
class FakeEditor(
    var fullText: String,
    var selectionStart: Int,
    var selectionEnd: Int,
    override var isMultiLine: Boolean = true,
    var mode: Mode = Mode.EXTRACTED,
    var windowStart: Int = 0,
    var windowEnd: Int = fullText.length,
    // Model an editor that reports a selection but no text in ExtractedText.
    var textNull: Boolean = false,
) : EditorPort {

    enum class Mode { EXTRACTED, SURROUNDING_ONLY, UNREADABLE }

    private data class Pending(val code: Int, val shift: Boolean)
    private val pending = ArrayDeque<Pending>()

    /** Number of DPADs delivered that the editor could not consume (focus escape). */
    var escapes = 0
        private set
    var dpadSent = 0
        private set
    var verticalSent = 0
        private set
    var maxVerticalPending = 0
        private set
    private var verticalPending = 0

    /** Read-IPC counter, used to prove one snapshot per grab. */
    var reads = 0
        private set

    val carets: Int get() = selectionEnd
    val selectionLow: Int get() = minOf(selectionStart, selectionEnd)
    val selectionHigh: Int get() = maxOf(selectionStart, selectionEnd)

    fun caretTo(offset: Int) {
        val c = offset.coerceIn(0, fullText.length)
        selectionStart = c
        selectionEnd = c
    }

    fun setWindow(start: Int, end: Int) {
        windowStart = start
        windowEnd = end
    }

    fun resetCounters() {
        escapes = 0
        dpadSent = 0
        verticalSent = 0
        maxVerticalPending = 0
        verticalPending = 0
        reads = 0
        pending.clear()
    }

    /** Apply every queued key, in order, as the editor would after the IME returns. */
    fun pump() {
        while (pending.isNotEmpty()) {
            val p = pending.removeFirst()
            if (isVertical(p.code)) verticalPending--
            applyKey(p.code, p.shift)
        }
    }

    fun pendingCount(): Int = pending.size

    // ── EditorPort ──────────────────────────────────────────────────────

    override fun extractedText(): EditorPort.ExtractedRaw? {
        reads++
        if (mode == Mode.UNREADABLE || mode == Mode.SURROUNDING_ONLY) return null
        val ws = windowStart.coerceIn(0, fullText.length)
        val we = windowEnd.coerceIn(ws, fullText.length)
        val text = fullText.substring(ws, we)
        // Platform partial offsets: non-negative when that end of the document is cut.
        val partialStart = if (ws > 0) 0 else -1
        val partialEnd = if (we < fullText.length) we - ws else -1
        return EditorPort.ExtractedRaw(
            text = if (textNull) null else text,
            startOffset = ws,
            selectionStart = selectionEnd - ws,
            selectionEnd = selectionEnd - ws,
            partialStartOffset = partialStart,
            partialEndOffset = partialEnd,
        )
    }

    override fun surroundingText(before: Int, after: Int): EditorPort.SurroundingRaw? {
        reads++
        if (mode == Mode.UNREADABLE) return null
        val caret = selectionEnd.coerceIn(0, fullText.length)
        val ws = (caret - before).coerceAtLeast(0)
        val we = (caret + after).coerceAtMost(fullText.length)
        val text = fullText.substring(ws, we)
        return EditorPort.SurroundingRaw(
            text = text,
            offset = ws,
            selectionStart = caret - ws,
            selectionEnd = caret - ws,
        )
    }

    override fun textBeforeCursor(n: Int): String? {
        reads++
        if (mode == Mode.UNREADABLE) return null
        val caret = selectionEnd.coerceIn(0, fullText.length)
        val start = (caret - n).coerceAtLeast(0)
        return fullText.substring(start, caret)
    }

    override fun textAfterCursor(n: Int): String? {
        reads++
        if (mode == Mode.UNREADABLE) return null
        val caret = selectionEnd.coerceIn(0, fullText.length)
        val end = (caret + n).coerceAtMost(fullText.length)
        return fullText.substring(caret, end)
    }

    override fun setSelection(anchor: Int, active: Int): Boolean {
        val a = anchor.coerceIn(0, fullText.length)
        val b = active.coerceIn(0, fullText.length)
        selectionStart = a
        selectionEnd = b
        return true
    }

    override fun sendDpad(keyCode: Int, shift: Boolean): Boolean {
        dpadSent++
        if (isVertical(keyCode)) {
            verticalSent++
            verticalPending++
            if (verticalPending > maxVerticalPending) maxVerticalPending = verticalPending
        }
        pending.add(Pending(keyCode, shift))
        return true
    }

    override fun selectedText(): String? {
        val lo = selectionLow
        val hi = selectionHigh
        return if (hi > lo) fullText.substring(lo, hi) else null
    }

    // ── key application (documented Selection behaviour) ────────────────

    private fun applyKey(code: Int, shift: Boolean) {
        when (code) {
            KeyCodes.DPAD_UP, KeyCodes.DPAD_DOWN -> applyVertical(code, shift)
            KeyCodes.DPAD_LEFT -> applyHorizontal(-1, shift)
            KeyCodes.DPAD_RIGHT -> applyHorizontal(+1, shift)
        }
    }

    private fun applyVertical(code: Int, shift: Boolean) {
        val caret = selectionEnd.coerceIn(0, fullText.length)
        if (code == KeyCodes.DPAD_UP && caret == 0) { escapes++; return }
        if (code == KeyCodes.DPAD_DOWN && caret == fullText.length) { escapes++; return }
        val target = verticalTarget(caret, if (code == KeyCodes.DPAD_UP) -1 else +1)
        if (shift) selectionEnd = target else caretTo(target)
    }

    private fun verticalTarget(caret: Int, dir: Int): Int {
        val lineStart = lineStart(caret)
        val lineEnd = lineEnd(caret)
        if (dir < 0) {
            if (lineStart == 0) return 0
            val prevStart = lineStart(lineStart - 1)
            val prevEnd = lineStart - 1
            return (prevStart + (caret - lineStart)).coerceAtMost(prevEnd)
        }
        if (lineEnd >= fullText.length) return fullText.length
        val nextStart = lineEnd + 1
        val nextEnd = lineEnd(nextStart)
        return (nextStart + (caret - lineStart)).coerceAtMost(nextEnd)
    }

    private fun applyHorizontal(delta: Int, shift: Boolean) {
        val caret = selectionEnd.coerceIn(0, fullText.length)
        if (delta < 0 && caret == 0) { escapes++; return }
        if (delta > 0 && caret == fullText.length) { escapes++; return }
        val bi = BreakIterator.getCharacterInstance()
        bi.setText(fullText)
        val next = if (delta > 0) bi.following(caret) else bi.preceding(caret)
        if (next == BreakIterator.DONE) { escapes++; return }
        if (shift) selectionEnd = next else caretTo(next)
    }

    private fun lineStart(off: Int): Int = fullText.lastIndexOf('\n', off - 1) + 1

    private fun lineEnd(off: Int): Int {
        val i = fullText.indexOf('\n', off)
        return if (i < 0) fullText.length else i
    }

    private fun isVertical(code: Int) = code == KeyCodes.DPAD_UP || code == KeyCodes.DPAD_DOWN
}

/** Records haptic callbacks in order. */
class FakeHaptics : TrackpadHaptics {
    val events = mutableListOf<String>()
    override fun grab() { events += "grab" }
    override fun tick() { events += "tick" }
    override fun boundary() { events += "boundary" }
    fun reset() { events.clear() }
}
