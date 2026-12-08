package io.github.kvmy666.gboardplus

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.inputmethodservice.InputMethodService
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Writes the PM evidence images. It is skipped unless R1_ICON_IMAGES names an output
 * directory, so the normal suite stays hermetic. Rendering is Robolectric NATIVE at 3x.
 *
 * The per-AVD strips draw the static vector with the transform the AVD declares,
 * interpolated at 0/25/50/75/100 %, because a paused Robolectric clock cannot scrub a
 * platform AnimatedVectorDrawable deterministically. That is the animation's own data,
 * not a hand-drawn mock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlyphScreenshotWriter {

    private lateinit var hook: GboardPlusHook
    private lateinit var ims: InputMethodService
    private lateinit var activity: Activity
    private lateinit var root: FrameLayout
    private lateinit var anchor: TextView

    private val lightBg = Color.rgb(0xFD, 0xFB, 0xFF)
    private val darkBg = Color.rgb(0x1C, 0x1B, 0x1F)
    private val lightIcon = 0xFF49454F.toInt()
    private val darkIcon = 0xFFE6E1E5.toInt()

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        hook = GboardPlusHook()
        ims = Robolectric.buildService(InputMethodService::class.java).create().get()
        setField("moduleRes", ctx.resources)
        setField("cachedUseIcons", true)
        // Turn the cursor buttons ON so the toolbar evidence shows both arrows.
        setField("cachedBtnCursor", true)
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = FrameLayout(activity)
        activity.setContentView(root)
        anchor = TextView(activity).apply { text = "anchor" }
        root.addView(anchor, FrameLayout.LayoutParams(400, 80))
    }

    private fun outDir(): File? = System.getenv("R1_ICON_IMAGES")?.let { File(it) }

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

    private fun density(): Float = activity.resources.displayMetrics.density

    private fun render(v: View, widthPx: Int, heightPx: Int, bg: Int): Bitmap {
        v.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        v.layout(0, 0, widthPx, heightPx)
        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(bg)
        v.draw(c)
        return bmp
    }

    private fun save(bmp: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("${file.absolutePath} was not written", file.length() > 0)
    }

    private fun toolbar(): View {
        val v = invoke("buildToolbar", activity, ims, anchor) as View
        return v
    }

    private fun selectionBar(): View {
        invoke("showSelectionMenu", activity, ims, anchor)
        shadowOf(Looper.getMainLooper()).idle()
        return (getField("selectionMenu") as PopupWindow).contentView!!
    }

    private fun vault(): View {
        val dbFile = activity.getDatabasePath("clipboard.db")
        dbFile.delete()
        File(dbFile.parentFile, "clipboard.db-journal").delete()
        val db = ClipboardDatabase(activity)
        db.insert("Pinned idea")
        db.insert("Favorite quote")
        db.insert("Plain clip")
        val entries = db.getAll()
        db.togglePin(entries.first { it.text == "Pinned idea" }.id)
        db.toggleFavorite(entries.first { it.text == "Favorite quote" }.id)
        setField("clipboardDb", db)
        GlyphProbe.lastVaultContent = null
        invoke("showClipboardPopup", activity, ims, anchor)
        val ex = getField("dbExecutor") as java.util.concurrent.ExecutorService
        repeat(3) {
            ex.submit {}.get(10, TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val v = GlyphProbe.lastVaultContent
        db.close()
        return v!!
    }

    private fun entryOptions(): View {
        val dbFile = activity.getDatabasePath("clipboard.db")
        dbFile.delete()
        val db = ClipboardDatabase(activity)
        db.insert("A clip")
        val entry = db.getAll().first()
        setField("clipboardDb", db)
        GlyphProbe.lastEntryOptionsContent = null
        invoke("showEntryOptions", activity, density(), entry, db, anchor, {})
        shadowOf(Looper.getMainLooper()).idle()
        val v = GlyphProbe.lastEntryOptionsContent
        db.close()
        return v!!
    }

    private fun withMode(night: Boolean, body: () -> Unit) {
        RuntimeEnvironment.setQualifiers(if (night) "night-xxhdpi" else "notnight-xxhdpi")
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        root = FrameLayout(activity)
        activity.setContentView(root)
        anchor = TextView(activity).apply { text = "anchor" }
        root.addView(anchor, FrameLayout.LayoutParams(400, 80))
        setField("moduleRes", activity.resources)
        body()
    }

    @Test
    fun writesTheEvidenceImages() {
        val dir = outDir() ?: run { Assume.assumeTrue(false); return }
        dir.mkdirs()
        val dp = density()

        for (night in listOf(false, true)) {
            withMode(night) {
                val suffix = if (night) "dark" else "light"
                val bg = if (night) darkBg else lightBg
                // Sized generously for the cursor-on toolbar so neither arrow is clipped.
                save(render(toolbar(), (11 * 48 * dp).toInt(), (54 * dp).toInt(), bg), File(dir, "toolbar_$suffix.png"))
                save(render(selectionBar(), (360 * dp).toInt(), (96 * dp).toInt(), bg), File(dir, "selection_$suffix.png"))
                save(render(vault(), (360 * dp).toInt(), (420 * dp).toInt(), bg), File(dir, "vault_$suffix.png"))
                save(render(entryOptions(), (176 * dp).toInt(), (170 * dp).toInt(), bg), File(dir, "entry_options_$suffix.png"))
                writeSettingsSheet(dir, suffix, night, dp)
            }
        }
        writeAvdStrips(dir, dp)

        val files = dir.listFiles { f -> f.name.endsWith(".png") } ?: emptyArray()
        assertTrue("expected toolbar/selection/vault/settings light+dark images", files.size >= 10)
        assertTrue("expected one strip per AVD", files.count { it.name.endsWith("_strip.png") } >= 30)
    }

    private fun writeSettingsSheet(dir: File, suffix: String, night: Boolean, dp: Float) {
        val settings = GlyphTable.sites.filter { it.site.startsWith("settings.") }
        val cols = 5
        val cellW = (150 * dp).toInt()
        val cellH = (120 * dp).toInt()
        val rows = (settings.size + cols - 1) / cols
        val bmp = Bitmap.createBitmap(cols * cellW, rows * cellH + (20 * dp).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(if (night) darkBg else lightBg)
        val tint = if (night) darkIcon else lightIcon
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            textSize = 12 * dp
            textAlign = Paint.Align.CENTER
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (night) Color.LTGRAY else Color.DKGRAY
            textSize = 10 * dp
            textAlign = Paint.Align.CENTER
        }
        settings.forEachIndexed { i, g ->
            val col = i % cols
            val row = i / cols
            val cx = col * cellW + cellW / 2f
            val top = row * cellH + (8 * dp).toInt()
            val id = activity.resources.getIdentifier(g.drawable, "drawable", GLYPH_PKG)
            val d = activity.resources.getDrawable(id, null)
            val side = (56 * dp).toInt()
            d.setBounds(0, 0, side, side)
            d.setTint(tint)
            c.save()
            c.translate(cx - side / 2f, top.toFloat())
            d.draw(c)
            c.restore()
            c.drawText(g.site.removePrefix("settings."), cx, top + side + 18 * dp, label)
            c.drawText(g.drawable, cx, top + side + 32 * dp, namePaint)
        }
        save(bmp, File(dir, "settings_icons_$suffix.png"))
    }

    // ── AVD strips ──────────────────────────────────────────────────────────

    private class Anim(val start: Long, val end: Long, val prop: String, val from: Float, val to: Float)

    private fun androidAttr(e: Element, name: String): String {
        val ns = e.getAttributeNS("http://schemas.android.com/apk/res/android", name)
        return if (ns.isNotEmpty()) ns else e.getAttribute("android:$name")
    }

    private fun collect(el: Element, start: Long, out: MutableList<Anim>): Long {
        // Only a sequentially ordered <set> advances the clock between children; a
        // parallel set (the default) starts them all together.
        val sequential = androidAttr(el, "ordering") == "sequentially"
        var cursor = start
        var end = start
        val children = el.childNodes
        for (i in 0 until children.length) {
            val c = children.item(i) as? Element ?: continue
            when (c.tagName) {
                "objectAnimator", "animator" -> {
                    val dur = androidAttr(c, "duration").toLongOrNull() ?: 0L
                    out.add(Anim(cursor, cursor + dur, androidAttr(c, "propertyName"),
                        androidAttr(c, "valueFrom").toFloatOrNull() ?: 0f,
                        androidAttr(c, "valueTo").toFloatOrNull() ?: 0f))
                    end = maxOf(end, cursor + dur)
                    if (sequential) cursor += dur
                }
                else -> {
                    val e = collect(c, cursor, out)
                    end = maxOf(end, e)
                    if (sequential) cursor = e
                }
            }
        }
        return end
    }

    private fun valueAt(anims: List<Anim>, prop: String, ms: Long): Float {
        val list = anims.filter { it.prop == prop }
        if (list.isEmpty()) return 0f
        val a = list.firstOrNull { ms >= it.start && ms < it.end }
            ?: list.lastOrNull { ms >= it.end }
            ?: list.first()
        val t = ((ms - a.start).toFloat() / (a.end - a.start).coerceAtLeast(1)).coerceIn(0f, 1f)
        val eased = t * t * (3 - 2 * t)
        return a.from + (a.to - a.from) * eased
    }

    private fun writeAvdStrips(dir: File, dp: Float) {
        val resDir = File("src/main/res/drawable").let {
            if (it.isDirectory) it else File("app/src/main/res/drawable")
        }
        val avds = resDir.listFiles { f -> f.name.startsWith("avd_") && f.name.endsWith(".xml") } ?: return
        val iconSide = (72 * dp).toInt()
        val frameW = (96 * dp).toInt()
        val frameH = (116 * dp).toInt()
        val fractions = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

        for (f in avds.sortedBy { it.name }) {
            val rootEl = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement
            val staticName = androidAttr(rootEl, "drawable").substringAfterLast('/')
            val staticId = activity.resources.getIdentifier(staticName, "drawable", GLYPH_PKG)
            val static = activity.resources.getDrawable(staticId, null)

            val base = Bitmap.createBitmap(iconSide, iconSide, Bitmap.Config.ARGB_8888)
            val bc = Canvas(base)
            static.setBounds(0, 0, iconSide, iconSide)
            static.setTint(darkIcon)
            static.draw(bc)

            val anims = ArrayList<Anim>()
            val total = collect(rootEl, 0L, anims).coerceAtLeast(1L)

            val strip = Bitmap.createBitmap(frameW * fractions.size, frameH, Bitmap.Config.ARGB_8888)
            val sc = Canvas(strip)
            sc.drawColor(darkBg)
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = darkIcon; textSize = 12 * dp; textAlign = Paint.Align.CENTER
            }
            fractions.forEachIndexed { i, frac ->
                val ms = (total * frac).toLong()
                val m = Matrix()
                val sx = valueAt(anims, "scaleX", ms).let { if (anims.any { a -> a.prop == "scaleX" }) it else 1f }
                val sy = valueAt(anims, "scaleY", ms).let { if (anims.any { a -> a.prop == "scaleY" }) it else 1f }
                val tx = valueAt(anims, "translationX", ms)
                val ty = valueAt(anims, "translationY", ms)
                val rot = valueAt(anims, "rotation", ms)
                m.postScale(sx.coerceAtLeast(0.01f), sy.coerceAtLeast(0.01f), iconSide / 2f, iconSide / 2f)
                m.postRotate(rot, iconSide / 2f, iconSide / 2f)
                m.postTranslate(tx * dp, ty * dp)
                sc.save()
                sc.translate((i * frameW + (frameW - iconSide) / 2f), 8 * dp)
                sc.drawBitmap(base, m, Paint(Paint.ANTI_ALIAS_FLAG))
                sc.restore()
                sc.drawText("${(frac * 100).toInt()}%", i * frameW + frameW / 2f, frameH - 6 * dp, label)
            }
            save(strip, File(dir, "${f.name.removeSuffix(".xml")}_strip.png"))
        }
    }
}
