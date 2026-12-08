package io.github.kvmy666.gboardplus

/**
 * The editor-facing surface the trackpad steers. Pure Kotlin (no android.* types) so the
 * gesture logic in [TrackpadController] can be unit-tested against a fake editor.
 *
 * Every read here mirrors the corresponding [android.view.inputmethod.InputConnection]
 * call one-to-one. Normalisation (absolute offsets, partial windows, known length) lives
 * in [CaretMath] so a single snapshot can be used for a whole gesture.
 */
interface EditorPort {

    /**
     * True when the field was opened with TYPE_TEXT_FLAG_MULTI_LINE (read once on
     * onStartInput). A single-line field must never receive a vertical DPAD.
     */
    val isMultiLine: Boolean

    /** getExtractedText(token=0, flags=0); null when the editor refuses. */
    fun extractedText(): ExtractedRaw?

    /**
     * getSurroundingText(before, after, flags=0); null when the editor refuses.
     * The trackpad reads a window for its snapshot and a bare (0,0) probe for the
     * legacy caret read.
     */
    fun surroundingText(before: Int, after: Int): SurroundingRaw?

    /** getTextBeforeCursor(n, 0); null = the editor cannot answer, "" = document start. */
    fun textBeforeCursor(n: Int): String?

    /** getTextAfterCursor(n, 0); null = the editor cannot answer, "" = document end. */
    fun textAfterCursor(n: Int): String?

    /**
     * finishComposingText() then setSelection(anchor, active).
     * Naming offsets produces no key event, so nothing can fall through to focus search.
     * Returns false when the editor refuses.
     */
    fun setSelection(anchor: Int, active: Int): Boolean

    /**
     * Deliver one DPAD. [shift] holds SHIFT for the duration so the editor extends the
     * selection instead of moving the caret. Delivery is asynchronous in a real editor.
     */
    fun sendDpad(keyCode: Int, shift: Boolean): Boolean

    /** getSelectedText(0); null when nothing is selected or the editor refuses. */
    fun selectedText(): String?

    /** Raw ExtractedText fields. Selections are RELATIVE to [text] (window-relative). */
    data class ExtractedRaw(
        val text: String?,
        val startOffset: Int,
        val selectionStart: Int,
        val selectionEnd: Int,
        val partial: Boolean,
    )

    /** Raw SurroundingText fields. Selections are relative to [text]; [offset] is absolute. */
    data class SurroundingRaw(
        val text: String?,
        val offset: Int,
        val selectionStart: Int,
        val selectionEnd: Int,
    )
}
