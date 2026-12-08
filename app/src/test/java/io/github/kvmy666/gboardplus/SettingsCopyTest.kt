package io.github.kvmy666.gboardplus

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Guards the plain-English copy rules for the settings screen (R1 S2).
 *
 * The scan covers three surfaces that carry user-visible text:
 *  - every `strings.xml` under `res/values*` (string and item bodies),
 *  - string literals left in `MainActivity.kt`,
 *  - the manifest label / description text attributes.
 *
 * The base branch fails this test on purpose (em dash, middle dot, "Inject",
 * "hook", "caret", "DPAD", "glyph", "vault", marketing filler). The lane fixes
 * the copy so the same scan is clean. `scannerCatchesBannedSample` is the
 * positive control: a broken scanner cannot pass silently.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsCopyTest {

    private val bannedChars = listOf(
        '\u2014' to "em dash",
        '\u2013' to "en dash",
        '\u00B7' to "middle dot",
    )

    private val bannedPatterns = listOf(
        "inject" to Regex("(?i)\\binject\\b"),
        "hook" to Regex("(?i)\\bhook\\b"),
        "caret" to Regex("(?i)\\bcaret\\b"),
        "DPAD" to Regex("(?i)\\bdpad\\b"),
        "glyph" to Regex("(?i)\\bglyph\\b"),
        "IC" to Regex("\\bIC\\b"),
        "LSPosed scope" to Regex("(?i)LSPosed\\s+scope"),
        "does everything it did" to Regex("(?i)does everything it did"),
        "seamlessly" to Regex("(?i)seamlessly"),
        "effortlessly" to Regex("(?i)effortlessly"),
        "vault" to Regex("(?i)\\bvault\\b"),
        // Escaped forms: \u2014, \u2013, \u00B7 in a resource would slip past a raw-char scan.
        "escaped dash/dot" to Regex("(?i)\\\\u(2014|2013|00b7)"),
    )

    private fun scan(text: String, where: String, out: MutableList<String>) {
        for ((ch, name) in bannedChars) {
            if (text.contains(ch)) out.add("$where: banned $name (U+${"%04X".format(ch.code)})")
        }
        for ((label, re) in bannedPatterns) {
            if (re.containsMatchIn(text)) out.add("$where: banned token '$label' in \"$text\"")
        }
    }

    /** Positive control: the scanner must actually find a known-bad base string. */
    @Test
    fun scannerCatchesBannedSample() {
        val dot = mutableListOf<String>()
        scan("Tap = word \u00B7 long-press = all", "sample", dot)
        assertTrue("scanner must flag the middle dot", dot.isNotEmpty())

        val inject = mutableListOf<String>()
        scan("Inject the button row below Gboard", "sample", inject)
        assertTrue("scanner must flag 'Inject'", inject.isNotEmpty())

        val clean = mutableListOf<String>()
        scan("Tap selects a word. Hold selects all.", "sample", clean)
        assertTrue("scanner must not flag plain copy", clean.isEmpty())
    }

    @Test
    fun noBannedTokensInResourcesOrMainActivity() {
        val violations = mutableListOf<String>()

        val res = resolve("app/src/main/res")
        val stringFiles = res.listFiles { f -> f.isDirectory && f.name.startsWith("values") }
            ?.mapNotNull { d -> File(d, "strings.xml").takeIf { it.exists() } }
            ?: emptyList()
        assertTrue("no strings.xml found under ${res.absolutePath}", stringFiles.isNotEmpty())

        val stringBody = Regex("<string\\b[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
        val itemBody = Regex("<item\\b[^>]*>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
        for (f in stringFiles) {
            val xml = f.readText()
            for (m in stringBody.findAll(xml)) scan(m.groupValues[1], "${f.name}:<string>", violations)
            for (m in itemBody.findAll(xml)) scan(m.groupValues[1], "${f.name}:<item>", violations)
        }

        // Remaining user-visible literals in MainActivity. Lead() is S1's region, but its
        // emoji/bullet glyphs are not banned tokens; scanning the whole file is a superset.
        val activity = resolve("app/src/main/java/io/github/kvmy666/gboardplus/MainActivity.kt")
        for (lit in extractStringLiterals(activity.readText())) {
            scan(lit, "MainActivity.kt literal", violations)
        }

        // Manifest label / description text attributes.
        val manifest = resolve("app/src/main/AndroidManifest.xml").readText()
        Regex("android:(?:label|description)=\"([^\"]*)\"").findAll(manifest).forEach {
            scan(it.groupValues[1], "AndroidManifest label/description", violations)
        }
        Regex("android:name=\"xposeddescription\"\\s+android:value=\"([^\"]*)\"", RegexOption.DOT_MATCHES_ALL)
            .find(manifest)?.let { scan(it.groupValues[1], "AndroidManifest xposeddescription", violations) }

        assertTrue(
            "user-visible copy contains banned tokens:\n" + violations.joinToString("\n"),
            violations.isEmpty()
        )
    }

    private fun resolve(rel: String): File {
        for (cand in listOf(File(rel), File("..", rel), File("../..", rel))) {
            if (cand.exists()) return cand.canonicalFile
        }
        if (rel.startsWith("app/")) {
            val stripped = File(rel.removePrefix("app/"))
            if (stripped.exists()) return stripped.canonicalFile
        }
        throw IllegalStateException("cannot locate $rel from ${File(".").absolutePath}")
    }

    /**
     * Returns the decoded text of every double-quoted Kotlin string literal in [src].
     * String templates (`${...}`) are skipped so only the literal copy is returned;
     * a nested quote inside a template does not end the outer literal.
     */
    private fun extractStringLiterals(src: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < src.length) {
            if (src[i] != '"') { i++; continue }
            // Skip triple-quoted raw strings (none today, but keep the parser honest).
            if (i + 2 < src.length && src[i + 1] == '"' && src[i + 2] == '"') {
                i += 3
                while (i + 2 < src.length && !(src[i] == '"' && src[i + 1] == '"' && src[i + 2] == '"')) i++
                i += 3
                continue
            }
            i++
            val sb = StringBuilder()
            var template = 0
            while (i < src.length) {
                val ch = src[i]
                if (ch == '\\') {
                    if (i + 1 < src.length) sb.append(src[i + 1])
                    i += 2
                    continue
                }
                if (template == 0 && ch == '"') { i++; break }
                if (template == 0 && ch == '$' && i + 1 < src.length && src[i + 1] == '{') {
                    i += 2
                    template = 1
                    continue
                }
                if (template > 0) {
                    when (ch) {
                        '{' -> { template++; i++ }
                        '}' -> { template--; i++ }
                        '"' -> {
                            i++
                            while (i < src.length) {
                                val cc = src[i]
                                if (cc == '\\') { i += 2; continue }
                                if (cc == '"') { i++; break }
                                i++
                            }
                        }
                        else -> i++
                    }
                    continue
                }
                sb.append(ch)
                i++
            }
            out.add(sb.toString())
        }
        return out
    }
}
