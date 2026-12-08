package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The glyph table is the contract between the emoji call sites and the vector assets.
 *
 * Every site must name a drawable that really exists in res/drawable, and no two toolbar
 * buttons may share one: the cursor pair used to collapse into [ic_cursor] in icon mode,
 * which is why left and right looked identical.
 */
class GlyphTableTest {

    private fun resDir(): File {
        val direct = File("src/main/res/drawable")
        if (direct.isDirectory) return direct
        return File("app/src/main/res/drawable")
    }

    @Test
    fun everyEmojiSiteMapsToAnExistingDrawable() {
        assertTrue("the glyph table is unexpectedly small", GlyphTable.sites.size >= 40)
        val dir = resDir()
        val missing = GlyphTable.sites
            .map { it.drawable }
            .distinct()
            .filterNot { File(dir, "$it.xml").isFile }
        assertEquals("drawables missing from ${dir.absolutePath}: $missing", emptyList<String>(), missing)
    }

    @Test
    fun noTwoToolbarButtonsShareAnIcon() {
        val shared = GlyphTable.toolbar
            .groupBy { it.drawable }
            .filterValues { it.size > 1 }
            .mapValues { (_, v) -> v.map { it.site } }
        assertTrue("toolbar buttons share a drawable: $shared", shared.isEmpty())
    }

    @Test
    fun everyToolbarEmojiHasASite() {
        val expected = listOf("📋", "✂️", "⬅️", "➡️", "🖍️", "🕹️", "↩️", "⭐", "📥")
        val mapped = GlyphTable.toolbar.map { it.emoji }
        expected.forEach { assertTrue("no toolbar site for $it", it in mapped) }
    }

    private fun pathData(f: File): String {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
        val nodes = doc.getElementsByTagName("path")
        val sb = StringBuilder()
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as Element
            val byNs = e.getAttributeNS("http://schemas.android.com/apk/res/android", "pathData")
            sb.append((if (byNs.isNotEmpty()) byNs else e.getAttribute("android:pathData")).trim())
                .append(';')
        }
        return sb.toString()
    }

    /**
     * The cursor pair used to be one shared drawable, then two chevron files that could be
     * a mirror copy. This pins the exact arrow resources and proves the right arrow really
     * points right: its shaft is "M5 12h14" (left is "M19 12H5"), so a copied mirror fails.
     */
    @Test
    fun cursorArrowsAreDistinctArrowResourcesPointingTheirWay() {
        val leftName = GlyphTable.toolbar.first { it.site == "toolbar.cursor_left" }.drawable
        val rightName = GlyphTable.toolbar.first { it.site == "toolbar.cursor_right" }.drawable
        assertEquals("cursor left must use the Lucide arrow-left glyph", "ic_lucide_arrow_left", leftName)
        assertEquals("cursor right must use the Lucide arrow-right glyph", "ic_lucide_arrow_right", rightName)

        val dir = resDir()
        val leftFile = File(dir, "$leftName.xml")
        val rightFile = File(dir, "$rightName.xml")
        assertTrue("missing ${leftFile.absolutePath}", leftFile.isFile)
        assertTrue("missing ${rightFile.absolutePath}", rightFile.isFile)
        val left = pathData(leftFile)
        val right = pathData(rightFile)
        assertTrue("left arrow has no path data", left.isNotBlank())
        assertTrue("right arrow has no path data", right.isNotBlank())
        assertFalse("cursor arrows share path data (copy or mirror bug): $left", left == right)
        assertTrue("left arrow does not point left: $left", left.contains("M19 12H5"))
        assertTrue("right arrow does not point right: $right", right.contains("M5 12h14"))
    }
}
