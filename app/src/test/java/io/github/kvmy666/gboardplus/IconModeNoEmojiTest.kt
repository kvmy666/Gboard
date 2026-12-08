package io.github.kvmy666.gboardplus

import android.content.Context
import android.graphics.drawable.Animatable
import android.inputmethodservice.InputMethodService
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Builds the real toolbar, floating selection bar and clipboard-history popup in both
 * glyph modes and counts emoji code points in every text view they contain.
 *
 * Icon mode must render zero emoji on any module surface; the same build in emoji mode
 * must still find at least one (the positive control that proves the detector works).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconModeNoEmojiTest {

    private lateinit var ctx: Context
    private lateinit var hook: GboardPlusHook
    private lateinit var ims: InputMethodService

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        hook = GboardPlusHook()
        ims = Robolectric.buildService(InputMethodService::class.java).create().get()
        // The hook normally resolves these from the module APK; in-module Robolectric
        // resources are the same merged resource table.
        setField("moduleRes", ctx.resources)
        setField("cachedUseIcons", true)
    }

    private fun setField(name: String, value: Any?) {
        val f = GboardPlusHook::class.java.getDeclaredField(name)
        f.isAccessible = true
        f.set(hook, value)
    }

    private fun getField(name: String): Any? {
        val f = GboardPlusHook::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(hook)
    }

    private fun invoke(name: String, vararg args: Any?): Any? {
        val m = GboardPlusHook::class.java.declaredMethods.first { it.name == name && it.parameterCount == args.size }
        m.isAccessible = true
        return m.invoke(hook, *args)
    }

    private fun surfaces(): List<View> {
        val anchor = TextView(ctx).apply { text = "anchor" }
        val out = ArrayList<View>()
        out.add(invoke("buildToolbar", ctx, ims, anchor) as View)

        invoke("showSelectionMenu", ctx, ims, anchor)
        (getField("selectionMenu") as? PopupWindow)?.contentView?.let { out.add(it) }

        val db = ClipboardDatabase(ctx)
        setField("clipboardDb", db)
        GlyphProbe.lastVaultContent = null
        invoke("showClipboardPopup", ctx, ims, anchor)
        GlyphProbe.lastVaultContent?.let { out.add(it) }
        db.close()
        return out
    }

    private fun collectText(v: View, into: MutableList<String>) {
        if (v is TextView) v.text?.toString()?.let { into.add(it) }
        if (v is ViewGroup) for (i in 0 until v.childCount) collectText(v.getChildAt(i), into)
    }

    private fun isEmoji(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF || cp in 0x1F1E6..0x1F1FF ||
            cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF ||
            cp in 0x2190..0x21FF || cp == 0xFE0F ||
            cp in 0x1F3FB..0x1F3FF

    private fun emojiCount(views: List<View>): Int {
        val texts = ArrayList<String>()
        views.forEach { collectText(it, texts) }
        return texts.sumOf { s ->
            s.codePoints().filter { isEmoji(it) }.count().toInt()
        }
    }

    @Test
    fun iconModeRendersNoEmojiOnToolbarSelectionBarOrVault() {
        val views = surfaces()
        assertEquals("surfaces built: ${views.size}", 3, views.size)
        assertNotNull("vault content view was not built", GlyphProbe.lastVaultContent)
        val count = emojiCount(views)
        val offending = ArrayList<String>()
        views.forEach { collectText(it, offending) }
        assertEquals("emoji code points still rendered in icon mode: ${offending.filter { s -> s.codePoints().anyMatch { isEmoji(it) } }}",
            0, count)
    }

    @Test
    fun emojiModeStillRendersEmojiPositiveControl() {
        setField("cachedUseIcons", false)
        val views = surfaces()
        assertTrue("positive control: emoji mode found no emoji at all", emojiCount(views) >= 1)
    }

    private fun textViews(v: View, into: MutableList<View>) {
        if (v is TextView) into.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) textViews(v.getChildAt(i), into)
    }

    private fun glyphIcons(v: View, into: MutableList<GlyphIconView>) {
        if (v is GlyphIconView) into.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) glyphIcons(v.getChildAt(i), into)
    }

    /**
     * Every toolbar icon button must carry a one-shot AVD that is really [Animatable], and
     * a real touch-down must not throw. A bad AVD property makes `start()` (or the load)
     * blow up here instead of on the user's keyboard.
     */
    @Test
    fun toolbarIconButtonsHaveAnimatableOneShotAndSurviveTouchDown() {
        // Every button flag on (cursor too) so all nine toolbar glyphs are present.
        setField("cachedBtnClipboard", true)
        setField("cachedBtnPaste", true)
        setField("cachedBtnSelectAll", true)
        setField("cachedBtnCursor", true)
        setField("cachedBtnShortcut", true)
        setField("cachedBtnTrackpad", true)
        setField("cachedBtnSelectMode", true)
        setField("cachedUndoButton", true)

        val anchor = TextView(ctx).apply { text = "anchor" }
        val toolbar = invoke("buildToolbar", ctx, ims, anchor) as View

        val icons = ArrayList<GlyphIconView>()
        glyphIcons(toolbar, icons)
        assertEquals("toolbar glyph count must match GlyphTable.toolbar", 9, icons.size)

        for (btn in icons) {
            val oneShot = btn.oneShot
            assertNotNull("GlyphIconView has a null oneShot", oneShot)
            assertTrue(
                "oneShot ${oneShot!!.javaClass.name} is not an Animatable",
                oneShot is Animatable
            )
            val ev = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 1f, 1f, 0)
            try {
                btn.dispatchTouchEvent(ev)
            } finally {
                ev.recycle()
            }
        }
    }

    /** The owner asked for icons with no written labels underneath them. */
    @Test
    fun iconModeToolbarHasNoTextLabels() {
        val anchor = TextView(ctx).apply { text = "anchor" }
        val toolbar = invoke("buildToolbar", ctx, ims, anchor) as View
        val found = ArrayList<View>()
        textViews(toolbar, found)
        val labels = found.map { (it as TextView).text?.toString() }
        assertTrue("toolbar renders text labels in icon mode: $labels", found.isEmpty())
    }
}
