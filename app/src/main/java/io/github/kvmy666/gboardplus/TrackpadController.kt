package io.github.kvmy666.gboardplus

import java.text.BreakIterator

/** Haptic callbacks the controller fires; the hook maps these to the module's vibrator. */
interface TrackpadHaptics {
    /** Heavy "pop" on grab. */
    fun grab()
    /** Subtle tick per successful step (already throttled by the controller). */
    fun tick()
    /** Firm bump when the caret hits a boundary. */
    fun boundary()
}

/**
 * The two-dimensional trackpad gesture, extracted verbatim from buildToolbar so it can be
 * unit-tested over an [EditorPort]. One instance per toolbar build; the selection anchor
 * is carried in [persistedAnchor] across gestures (the hook keeps it in `selAnchor`).
 *
 * This first version deliberately reproduces the shipped behaviour, including its known
 * boundary bugs, so the target tests can be shown red before the fixes land.
 */
class TrackpadController(
    private val port: EditorPort,
    private val haptics: TrackpadHaptics,
    private val now: () -> Long = { System.nanoTime() / 1_000_000L },
    private val log: (String) -> Unit = {},
) {
    companion object {
        const val STEP_X = 16f
        const val STEP_Y = 22f
        const val VERT_TIMEOUT_MS = 150L
        private const val TICK_MIN_GAP_MS = 14L
    }

    var selectMode: Boolean = false
    var sensitivity: Float = 1f
    /** The fixed selection end kept between gestures; -1 = none. */
    var persistedAnchor: Int = -1
    /** Invoked on release when select mode produced a non-empty selection. */
    var onRequestSelectionMenu: (() -> Unit)? = null

    var escaped: Boolean = false
        private set
    var steps: Int = 0
        private set

    private var active = false
    private var lastX = 0f
    private var lastY = 0f
    private var accX = 0f
    private var accY = 0f
    private var predIndex = -1
    private var anchor = -1
    private var textLen = -1
    private var rtl = false
    private var canTrack = false
    private var needsResync = false
    private var gestureText: CharSequence? = null
    private var graphemes: BreakIterator? = null
    private val blocked = HashSet<Int>()
    private var inputRestart = false
    private var lastTickMs = 0L

    // ── gesture lifecycle ───────────────────────────────────────────────

    fun onDown(rawX: Float, rawY: Float) {
        active = true
        accX = 0f; accY = 0f; steps = 0
        lastX = rawX; lastY = rawY
        blocked.clear(); escaped = false; needsResync = false; inputRestart = false
        // Select mode seeds two offsets, not one. A selection already on screen whose
        // anchor we recognise is CONTINUED; anything else re-anchors here.
        val sel = if (selectMode) readSelection() else null
        if (sel != null) {
            when {
                sel[0] == sel[1] -> { anchor = sel[0]; predIndex = sel[0] }
                persistedAnchor == sel[1] -> { anchor = sel[1]; predIndex = sel[0] }
                else -> { anchor = sel[0]; predIndex = sel[1] }
            }
            persistedAnchor = anchor
        } else {
            anchor = -1
            predIndex = readCaret()
            if (!selectMode) persistedAnchor = -1
        }
        rtl = isRtlContext()
        gestureText = readText()
        textLen = gestureText?.length ?: readLen()
        graphemes = gestureText?.let { t ->
            try { BreakIterator.getCharacterInstance().apply { setText(t.toString()) } }
            catch (_: Throwable) { null }
        }
        canTrack = predIndex >= 0
        haptics.grab()
        log("trackpad DOWN caret=$predIndex anchor=$anchor sel=$selectMode len=$textLen rtl=$rtl track=$canTrack")
    }

    fun onMove(rawX: Float, rawY: Float) {
        if (!active || escaped) return
        accX += rawX - lastX
        accY += rawY - lastY
        lastX = rawX; lastY = rawY
        val sens = sensitivity.coerceIn(0.25f, 6f)
        val stepX = STEP_X / sens
        val stepY = STEP_Y / sens

        if (fieldLost()) return

        // Horizontal drains fully — setSelection is one call regardless of distance.
        var hSteps = 0
        while (accX >= stepX)  { hSteps++; accX -= stepX }
        while (accX <= -stepX) { hSteps--; accX += stepX }
        if (hSteps != 0) {
            val exact = ensureCaret()
            val ok = if (exact) applyHoriz(hSteps) else {
                val key = if (hSteps > 0) KeyCodes.DPAD_RIGHT else KeyCodes.DPAD_LEFT
                var any = false
                repeat(kotlin.math.abs(hSteps)) { if (emitHorizKey(key)) any = true }
                any
            }
            if (!ok) accX = 0f
        }

        // Vertical takes ONE step per event and caps the leftover.
        if (accY >= stepY) {
            if (emitVert(KeyCodes.DPAD_DOWN)) accY = (accY - stepY).coerceAtMost(stepY)
            else accY = 0f
        } else if (accY <= -stepY) {
            if (emitVert(KeyCodes.DPAD_UP)) accY = (accY + stepY).coerceAtLeast(-stepY)
            else accY = 0f
        }
    }

    fun onUp() {
        active = false
        if (selectMode && anchor >= 0) persistedAnchor = anchor
        val finalCaret = readCaret()
        log("trackpad UP steps=$steps pred=$predIndex anchor=$anchor actual=$finalCaret escaped=$escaped")
        if (selectMode && !escaped && steps > 0) {
            val sel = try { port.selectedText() } catch (_: Throwable) { null }
            if (!sel.isNullOrEmpty()) {
                log("select mode: opening action bar len=${sel.length}")
                onRequestSelectionMenu?.invoke()
            }
        }
    }

    /** onStartInput: a new field must never inherit the previous field's anchor. */
    fun onFieldChanged() {
        active = false
        anchor = -1
        predIndex = -1
        persistedAnchor = -1
        canTrack = false
        needsResync = false
        escaped = false
        inputRestart = false
        gestureText = null
        graphemes = null
        textLen = -1
    }

    /** onUpdateSelection: a vertical key the app has now applied. */
    fun onSelectionAck() {
        // Verbatim behaviour had no ack; the fix uses it to release the in-flight key.
    }

    /** onStartInputView with inputType == 0. */
    fun onInputRestartedNonEditable() {
        inputRestart = true
    }

    // ── haptics ─────────────────────────────────────────────────────────

    private fun tick() {
        val t = now()
        if (t - lastTickMs < TICK_MIN_GAP_MS) return
        lastTickMs = t
        haptics.tick()
    }

    // ── reads (verbatim shipped behaviour) ──────────────────────────────

    // Both ends of the current selection, or null. Extracted offsets are used RELATIVE,
    // exactly as shipped; surrounding offsets are absolute.
    private fun readSelection(): IntArray? {
        try {
            val ext = port.extractedText()
            if (ext != null && ext.selectionStart >= 0 && ext.selectionEnd >= 0)
                return intArrayOf(
                    minOf(ext.selectionStart, ext.selectionEnd),
                    maxOf(ext.selectionStart, ext.selectionEnd),
                )
        } catch (_: Throwable) {}
        try {
            val st = port.surroundingText(0, 0)
            if (st != null && st.selectionStart >= 0 && st.selectionEnd >= 0)
                return intArrayOf(
                    st.offset + minOf(st.selectionStart, st.selectionEnd),
                    st.offset + maxOf(st.selectionStart, st.selectionEnd),
                )
        } catch (_: Throwable) {}
        return null
    }

    private fun readCaret(): Int {
        try {
            val ext = port.extractedText()
            if (ext != null && ext.selectionStart >= 0) return ext.selectionStart
        } catch (_: Throwable) {}
        try {
            val st = port.surroundingText(0, 0)
            if (st != null && st.selectionStart >= 0) return st.offset + st.selectionStart
        } catch (_: Throwable) {}
        return -1
    }

    private fun readText(): CharSequence? = try { port.extractedText()?.text } catch (_: Throwable) { null }

    private fun readLen(): Int = try { port.extractedText()?.text?.length ?: -1 } catch (_: Throwable) { -1 }

    private fun isRtlContext(): Boolean {
        val sample = (port.textBeforeCursor(60)?.toString() ?: "") +
                     (port.textAfterCursor(60)?.toString() ?: "")
        for (ch in sample) {
            when (Character.getDirectionality(ch)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            }
        }
        return false
    }

    // ── movement helpers (verbatim) ─────────────────────────────────────

    private fun stepOffset(from: Int, delta: Int): Int {
        val limit = if (textLen >= 0) textLen else Int.MAX_VALUE
        val bi = graphemes
        val len = gestureText?.length
        if (bi == null || len == null) return (from + delta).coerceIn(0, limit)
        return try {
            var idx = from.coerceIn(0, len)
            var n = kotlin.math.abs(delta)
            while (n > 0) {
                val next = if (delta > 0) bi.following(idx) else bi.preceding(idx)
                if (next == BreakIterator.DONE) break
                idx = next; n--
            }
            idx.coerceIn(0, limit)
        } catch (_: Throwable) { (from + delta).coerceIn(0, limit) }
    }

    private fun ensureCaret(): Boolean {
        if (canTrack) return true
        val c = readCaret()
        if (c < 0) return false
        predIndex = c; canTrack = true
        if (textLen < 0) textLen = readLen()
        return true
    }

    private fun fieldLost(): Boolean {
        if (escaped) return true
        if (!inputRestart) return false
        inputRestart = false
        if (readCaret() >= 0) return false
        escaped = true
        haptics.boundary()
        log("trackpad ESCAPED (input restarted with no text field) steps=$steps")
        return true
    }

    private fun resyncActive(): Boolean {
        if (selectMode && anchor >= 0) {
            val s = readSelection() ?: return false
            when {
                s[0] == s[1] -> {
                    predIndex = s[0]
                    if (predIndex != anchor) {
                        port.setSelection(anchor, predIndex)
                        log("trackpad V-repair anchor=$anchor active=$predIndex")
                    }
                }
                s[0] == anchor -> predIndex = s[1]
                s[1] == anchor -> predIndex = s[0]
                else -> { anchor = s[0]; persistedAnchor = anchor; predIndex = s[1] }
            }
            return true
        }
        val c = readCaret()
        if (c < 0) return false
        predIndex = c
        return true
    }

    private fun applyHoriz(visualSteps: Int): Boolean {
        if (visualSteps == 0) return false
        if (!canTrack) return false
        if (needsResync) {
            if (!resyncActive()) { canTrack = false; return false }
            needsResync = false
        }
        val delta = if (rtl) -visualSteps else visualSteps
        val target = stepOffset(predIndex, delta)
        if (target == predIndex) {
            haptics.boundary()
            log("trackpad H-edge pred=$predIndex len=$textLen")
            return false
        }
        val moved = if (selectMode && anchor >= 0)
            port.setSelection(anchor, target)
        else
            port.setSelection(target, target)
        if (!moved) { canTrack = false; return false }
        steps += kotlin.math.abs(target - predIndex)
        predIndex = target
        tick()
        log("trackpad H-set pred=$predIndex anchor=$anchor")
        return true
    }

    private fun emitHorizKey(keyCode: Int): Boolean {
        if (keyCode in blocked) return false
        if (canTrack) {
            val atLeftEdge = predIndex <= 0
            val atRightEdge = textLen >= 0 && predIndex >= textLen
            val escapes = when (keyCode) {
                KeyCodes.DPAD_RIGHT -> if (rtl) atLeftEdge else atRightEdge
                KeyCodes.DPAD_LEFT -> if (rtl) atRightEdge else atLeftEdge
                else -> false
            }
            if (escapes) {
                blocked.add(keyCode)
                haptics.boundary()
                log("trackpad PRE-boundary key=$keyCode pred=$predIndex len=$textLen")
                return false
            }
        }
        port.sendDpad(keyCode, selectMode)
        steps++
        if (canTrack) {
            predIndex += when (keyCode) {
                KeyCodes.DPAD_RIGHT -> if (rtl) -1 else 1
                else -> if (rtl) 1 else -1
            }
            if (predIndex < 0) predIndex = 0
            if (textLen >= 0 && predIndex > textLen) predIndex = textLen
        }
        blocked.remove(if (keyCode == KeyCodes.DPAD_RIGHT) KeyCodes.DPAD_LEFT else KeyCodes.DPAD_RIGHT)
        tick()
        return true
    }

    private fun emitVert(keyCode: Int): Boolean {
        if (keyCode in blocked) return false
        if (!resyncActive()) {
            canTrack = false; escaped = true
            haptics.boundary()
            log("trackpad ESCAPED key=$keyCode (caret unreadable)")
            return false
        }
        val nowPos = predIndex
        canTrack = true; needsResync = false
        val escapes = when (keyCode) {
            KeyCodes.DPAD_UP -> nowPos <= 0
            KeyCodes.DPAD_DOWN -> textLen >= 0 && nowPos >= textLen
            else -> false
        }
        if (escapes) {
            blocked.add(keyCode)
            haptics.boundary()
            log("trackpad V-boundary key=$keyCode pred=$nowPos len=$textLen")
            return false
        }
        port.sendDpad(keyCode, selectMode && anchor >= 0)
        steps++
        tick()
        needsResync = true
        blocked.remove(KeyCodes.DPAD_LEFT)
        blocked.remove(KeyCodes.DPAD_RIGHT)
        log("trackpad V-step key=$keyCode from=$nowPos")
        return true
    }
}

/** Key codes as plain Ints so the pure controller does not depend on android.view.KeyEvent. */
object KeyCodes {
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
}
