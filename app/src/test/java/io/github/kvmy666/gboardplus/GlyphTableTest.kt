package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
}
