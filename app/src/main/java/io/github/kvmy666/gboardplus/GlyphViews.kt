package io.github.kvmy666.gboardplus

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import de.robv.android.xposed.XposedBridge

/** The package the drawables below live in (this module's own resource table). */
internal const val GLYPH_PKG = "io.github.kvmy666.gboardplus"

/**
 * An ImageView that plays its one-shot animated icon when the finger goes down, then
 * behaves exactly like an ImageView. S3's click/drag listeners stay untouched because no
 * listener is added here — the animation rides the existing touch stream.
 */
class GlyphIconView(ctx: Context) : ImageView(ctx) {
    var oneShot: Drawable? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            (oneShot as? Animatable)?.let { if (!it.isRunning) it.start() }
        }
        return super.dispatchTouchEvent(event)
    }
}

/** Shared loading/rendering for module glyphs; static here, animated in the toolbar. */
object GlyphViews {

    /** One line per distinct failure signature; never logs user text. */
    private val loggedFailures = java.util.Collections.synchronizedSet(HashSet<String>())

    fun logFailure(context: String, t: Throwable) {
        val key = "$context|${t.javaClass.name}|${t.message}"
        if (loggedFailures.add(key)) {
            XposedBridge.log("GboardPlus [GBP] $context failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    fun load(res: Resources?, name: String, tint: Int): Drawable? {
        val r = res ?: return null
        return try {
            val id = r.getIdentifier(name, "drawable", GLYPH_PKG)
            if (id == 0) null else r.getDrawable(id, null)?.apply {
                setTint(tint)
                setTintMode(PorterDuff.Mode.SRC_IN)
            }
        } catch (t: Throwable) {
            logFailure("glyph load $name", t)
            null
        }
    }

    /**
     * An icon when [name] is non-null and resolves; otherwise the emoji TextView.
     * Emoji mode passes name=null, so its look is byte-for-byte the old one.
     */
    fun iconView(
        ctx: Context,
        res: Resources?,
        name: String?,
        emoji: String,
        tint: Int,
        sizePx: Int,
        animate: Boolean = false
    ): View {
        if (name != null) {
            val d = load(res, name, tint)
            if (d != null) {
                val v = if (animate) GlyphIconView(ctx) else ImageView(ctx)
                if (v is GlyphIconView) v.oneShot = load(res, "avd_$name", tint)
                v.setImageDrawable(d)
                v.scaleType = ImageView.ScaleType.CENTER_INSIDE
                v.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                return v
            }
        }
        return TextView(ctx).apply {
            text = emoji
            textSize = 18f
            gravity = Gravity.CENTER
            setBackgroundColor(Color.TRANSPARENT)
        }
    }

    /**
     * Horizontal "icon + label" chip. In emoji mode the label keeps the emoji prefix so
     * the surface looks as it does today; [Chip.setLabel] keeps that prefix when the
     * text changes (sort mode, delete counts).
     */
    class Chip(
        val root: LinearLayout,
        val label: TextView,
        private val emojiPrefix: String?,
        private val useEmoji: Boolean
    ) {
        fun setLabel(text: String) {
            label.text = if (useEmoji) "$emojiPrefix  $text" else text
        }
    }

    fun chip(
        ctx: Context,
        res: Resources?,
        name: String?,
        emoji: String,
        text: String,
        tint: Int,
        iconPx: Int,
        textSp: Float
    ): Chip {
        val dp = ctx.resources.displayMetrics.density
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val label = TextView(ctx).apply {
            setTextColor(tint)
            textSize = textSp
        }
        if (name != null) {
            root.addView(
                iconView(ctx, res, name, emoji, tint, iconPx),
                LinearLayout.LayoutParams(iconPx, iconPx).apply { marginEnd = (5f * dp).toInt() }
            )
            label.text = text
        } else {
            label.text = "$emoji  $text"
        }
        root.addView(label, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return Chip(root, label, if (name == null) emoji else null, name == null)
    }
}
