package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every animated-vector in the module must be a short, one-shot animation whose targets
 * exist in the static icon it wraps. A targeting typo fails silently on device (the icon
 * simply never moves), so it is caught here instead.
 */
class AnimatedVectorRulesTest {

    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun resDir(): File {
        val direct = File("src/main/res/drawable")
        if (direct.isDirectory) return direct
        return File("app/src/main/res/drawable")
    }

    private fun avdFiles(): List<File> =
        resDir().listFiles { f -> f.isFile && f.name.startsWith("avd_") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name } ?: emptyList()

    private fun parse(f: File): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement

    /** Works whether or not the parser is namespace-aware (it is not by default). */
    private fun androidAttr(e: Element, name: String): String {
        val byNs = e.getAttributeNS(androidNs, name)
        return if (byNs.isNotEmpty()) byNs else e.getAttribute("android:$name")
    }

    /** Longest path through nested <set> nodes: sequential sets add, parallel sets take the max. */
    private fun durationMs(el: Element): Long {
        var max = 0L
        val children = el.childNodes
        for (i in 0 until children.length) {
            val c = children.item(i)
            if (c !is Element) continue
            when (c.tagName) {
                "objectAnimator", "animator" -> {
                    val start = androidAttr(c, "startOffset").toLongOrNull() ?: 0L
                    val dur = androidAttr(c, "duration").toLongOrNull() ?: 0L
                    if (start + dur > max) max = start + dur
                }
                "set" -> {
                    val inner = durationMs(c)
                    if (androidAttr(c, "ordering") == "sequentially") max += inner
                    else if (inner > max) max = inner
                }
                else -> {
                    // Wrappers: <target> and the <aapt:attr> holding the animation.
                    val inner = durationMs(c)
                    if (inner > max) max = inner
                }
            }
        }
        return max
    }

    private fun assertNoInfinite(el: Element, file: String) {
        val all = el.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val e = all.item(i) as? Element ?: continue
            val repeat = androidAttr(e, "repeatCount")
            assertTrue("$file has repeatCount=$repeat", repeat != "infinite" && repeat != "-1")
        }
    }

    @Test
    fun animatedVectorsExist() {
        assertTrue("no avd_*.xml files under ${resDir().absolutePath}", avdFiles().isNotEmpty())
    }

    @Test
    fun everyAnimatedVectorIsShortOneShotAndTargetsARealNode() {
        val files = avdFiles()
        assertTrue("no avd_*.xml files", files.isNotEmpty())
        for (f in files) {
            val root = parse(f)
            assertNoInfinite(root, f.name)

            val total = durationMs(root)
            assertTrue("${f.name} total duration ${total}ms > 450ms", total in 1..450)

            val drawableName = androidAttr(root, "drawable")
                .substringAfterLast('/')       // "@drawable/ic_x" -> "ic_x"
            val static = File(resDir(), "$drawableName.xml")
            assertTrue("${f.name} references missing $drawableName", static.isFile)
            val staticRoot = parse(static)
            val names = HashSet<String>()
            val named = staticRoot.getElementsByTagName("*")
            for (i in 0 until named.length) {
                val e = named.item(i) as? Element ?: continue
                val n = androidAttr(e, "name")
                if (n.isNotEmpty()) names.add(n)
            }

            val targets = root.getElementsByTagName("target")
            assertTrue("${f.name} has no targets", targets.length > 0)
            for (i in 0 until targets.length) {
                val name = androidAttr(targets.item(i) as Element, "name")
                assertTrue("${f.name} targets '$name' which $drawableName does not contain",
                    names.contains(name))
            }
        }
    }

    private data class Keyframe(
        val property: String,
        val start: Long,
        val end: Long,
        val from: Float,
        val to: Float
    )

    /**
     * Flattens nested <set> nodes into absolute keyframes. A sequential set advances the
     * clock between children; a parallel set (the default) starts them together.
     */
    private fun collectKeyframes(el: Element, start: Long, out: MutableList<Keyframe>): Long {
        val sequential = androidAttr(el, "ordering") == "sequentially"
        var cursor = start
        var end = start
        val children = el.childNodes
        for (i in 0 until children.length) {
            val c = children.item(i) as? Element ?: continue
            when (c.tagName) {
                "objectAnimator", "animator" -> {
                    val off = androidAttr(c, "startOffset").toLongOrNull() ?: 0L
                    val dur = androidAttr(c, "duration").toLongOrNull() ?: 0L
                    val begin = cursor + off
                    out.add(
                        Keyframe(
                            androidAttr(c, "propertyName"), begin, begin + dur,
                            androidAttr(c, "valueFrom").toFloatOrNull() ?: 0f,
                            androidAttr(c, "valueTo").toFloatOrNull() ?: 0f
                        )
                    )
                    end = maxOf(end, begin + dur)
                    if (sequential) cursor = begin + dur
                }
                else -> {
                    val e = collectKeyframes(c, cursor, out)
                    end = maxOf(end, e)
                    if (sequential) cursor = e
                }
            }
        }
        return end
    }

    /** The value a vector group/path has when no animation is running. */
    private fun staticValue(property: String): Float? = when (property) {
        "scaleX", "scaleY" -> 1f
        "translationX", "translationY", "translateX", "translateY",
        "rotation", "rotationX", "rotationY", "pivotX", "pivotY" -> 0f
        "alpha" -> 1f
        else -> null
    }

    /**
     * Compose's AnimatedImageVector (Animator.Configure) accepts only VectorDrawable property
     * names. The View names `translationX`/`translationY` parse on the platform drawable but
     * crash `animatedVectorResource` with "Unknown propertyName", so the settings screen dies
     * the moment icon mode turns on. Lock every animator property to the accepted set.
     */
    @Test
    fun everyAnimatorPropertyIsAcceptedByComposeAnimatedImageVector() {
        val allowed = setOf(
            "rotation", "pivotX", "pivotY", "scaleX", "scaleY",
            "translateX", "translateY", "fillAlpha", "strokeWidth", "strokeAlpha",
            "trimPathStart", "trimPathEnd", "trimPathOffset",
            "fillColor", "strokeColor", "pathData"
        )
        val files = avdFiles()
        assertTrue("no avd_*.xml files under ${resDir().absolutePath}", files.isNotEmpty())
        for (f in files) {
            val root = parse(f)
            var animators = 0
            val all = root.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val e = all.item(i) as? Element ?: continue
                if (e.tagName == "objectAnimator" || e.tagName == "animator") animators++
                val prop = androidAttr(e, "propertyName")
                if (prop.isNotEmpty()) {
                    assertTrue(
                        "${f.name} uses propertyName '$prop' which Compose AnimatedImageVector does not accept",
                        prop in allowed
                    )
                }
            }
            assertTrue("${f.name} has no animators", animators > 0)
        }
    }

    private fun assertFloatEq(message: String, expected: Float, actual: Float) {
        assertEquals(message, expected.toDouble(), actual.toDouble(), 0.0001)
    }

    /**
     * The two-phase animation must be contiguous (phase 2 starts exactly where phase 1
     * ended) and the last frame must be the static icon again. Both regressions this
     * guards against shipped once: pulse ended at 0.88, and slide/rotate snapped to 0.
     */
    @Test
    fun everyAnimatedPropertyIsContiguousAndEndsOnTheStaticFrame() {
        val files = avdFiles()
        assertTrue("no avd_*.xml files", files.isNotEmpty())
        for (f in files) {
            val keys = ArrayList<Keyframe>()
            collectKeyframes(parse(f), 0L, keys)
            assertTrue("${f.name} has no animators", keys.isNotEmpty())
            for ((property, list) in keys.groupBy { it.property }) {
                val ordered = list.sortedBy { it.start }
                for (i in 1 until ordered.size) {
                    assertFloatEq(
                        "${f.name} $property phase $i starts at ${ordered[i].from} but phase ${i - 1} ended at ${ordered[i - 1].to}",
                        ordered[i - 1].to, ordered[i].from
                    )
                }
                val expected = staticValue(property) ?: continue
                assertFloatEq(
                    "${f.name} $property last frame ${ordered.last().to} != static $expected",
                    expected, ordered.last().to
                )
            }
        }
    }
}
