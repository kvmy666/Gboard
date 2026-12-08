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
}
