package io.github.kvmy666.gboardplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for the pure search ranker and its highlight ranges.
 *
 * The highlight range contract is the part that matters to the user: a range is applied to
 * the ORIGINAL row text, so it must survive normalization (case, accents and the Arabic
 * combining marks that [ClipboardSearch.normalize] strips). These tests pin that contract.
 */
class ClipboardSearchTest {

    private fun e(
        id: Long,
        text: String,
        ts: Long = id,
        pinned: Boolean = false,
        favorite: Boolean = false
    ) = ClipboardDatabase.Entry(
        id = id,
        text = text,
        timestamp = ts,
        isPinned = pinned,
        isFavorite = favorite
    )

    // ── ranking ─────────────────────────────────────────────────────────

    @Test
    fun `exact beats prefix beats word start beats substring`() {
        val entries = listOf(
            e(1, "xxalphabet"),      // substring, index 2
            e(2, "the alpha"),       // word start, index 4
            e(3, "alphabet"),        // prefix
            e(4, "alpha")            // exact
        )
        val ranked = ClipboardSearch.search(entries, "alpha").map { it.entry.text }
        assertEquals(listOf("alpha", "alphabet", "the alpha", "xxalphabet"), ranked)
    }

    @Test
    fun `pinned then favorite then recency break equal scores`() {
        val entries = listOf(
            e(1, "alpha one", ts = 100),
            e(2, "alpha two", ts = 200, favorite = true),
            e(3, "alpha three", ts = 50, pinned = true)
        )
        val ranked = ClipboardSearch.search(entries, "alpha").map { it.entry.text }
        assertEquals(listOf("alpha three", "alpha two", "alpha one"), ranked)
    }

    @Test
    fun `every token must match and all matches are highlighted`() {
        val entries = listOf(e(1, "the quick brown fox"), e(2, "quick only"))
        val result = ClipboardSearch.search(entries, "quick fox")
        assertEquals(1, result.size)
        val ranges = result.single().matchRanges
        assertEquals(2, ranges.size)
        // "quick" starts at 4, "fox" starts at 16 in the original text.
        assertEquals(4, ranges[0].first)
        assertEquals(16, ranges[1].first)
    }

    @Test
    fun `matching ignores case and accents`() {
        val result = ClipboardSearch.search(listOf(e(1, "Café au lait")), "cafe")
        assertEquals(1, result.size)
        assertEquals(0 until 4, result.single().matchRanges.single())
    }

    @Test
    fun `blank query returns every entry in input order with no ranges`() {
        val entries = listOf(e(1, "b"), e(2, "a"))
        val result = ClipboardSearch.search(entries, "   ")
        assertEquals(listOf("b", "a"), result.map { it.entry.text })
        assertTrue(result.all { it.matchRanges.isEmpty() })
    }

    @Test
    fun `a token that does not occur rejects the entry`() {
        assertTrue(ClipboardSearch.search(listOf(e(1, "hello")), "world").isEmpty())
    }

    // ── normalization + highlight ranges on the original text ───────────

    @Test
    fun `normalize strips Arabic harakat`() {
        assertEquals("مرحبا", ClipboardSearch.normalize("مَرْحَبًا"))
    }

    @Test
    fun `Arabic query without harakat matches diacritized text and covers the whole word`() {
        val original = "مَرْحَبًا"
        val result = ClipboardSearch.search(listOf(e(1, original)), "مرحبا")
        assertEquals(1, result.size)
        assertEquals(
            "the highlight must cover the diacritized original, not the stripped length",
            listOf(0 until original.length),
            result.single().matchRanges
        )
    }

    @Test
    fun `Arabic query with harakat matches plain text`() {
        val original = "مرحبا"
        val result = ClipboardSearch.search(listOf(e(1, original)), "مَرْحَبًا")
        assertEquals(1, result.size)
        assertEquals(listOf(0 until original.length), result.single().matchRanges)
    }

    @Test
    fun `a match after Arabic marks keeps the original index`() {
        // "ص" is at original index 2; the mark between must not shift the range.
        val original = "أَصْدِقَاء"
        val result = ClipboardSearch.search(listOf(e(1, original)), "صدقاء")
        assertEquals(1, result.size)
        val range = result.single().matchRanges.single()
        assertEquals("highlight starts on the original ص", 2, range.first)
        assertEquals("highlight ends at the end of the original", original.length - 1, range.last)
    }

    @Test
    fun `emoji query highlights both surrogate units of the original`() {
        val original = "hello \uD83D\uDE00 world"
        val result = ClipboardSearch.search(listOf(e(1, original)), "\uD83D\uDE00")
        assertEquals(1, result.size)
        val range = result.single().matchRanges.single()
        // "hello " is six UTF-16 units; the emoji occupies 6..7.
        assertEquals(6, range.first)
        assertEquals(7, range.last)
    }

    @Test
    fun `overlapping token ranges are merged`() {
        val result = ClipboardSearch.search(listOf(e(1, "abcabc")), "abc bca")
        assertEquals(1, result.size)
        // "abc" at 0..2 and "bca" at 1..3 touch, so they become one span.
        assertEquals(listOf(0..3), result.single().matchRanges)
    }
}
