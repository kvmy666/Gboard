package io.github.kvmy666.gboardplus

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * Guards the plain-English copy rules for the settings screen (R1 S2).
 *
 * The scan covers three surfaces that carry user-visible text:
 *  - every `strings.xml` under `res/values*` (`<string>`, `<string-array>` `<item>` bodies),
 *  - string literals left in `MainActivity.kt` (including `\uXXXX` escapes),
 *  - the manifest label / description text attributes.
 *
 * `scannerCatchesBannedSample` proves the token matcher works.
 * `discoveryPathsFindKnownSamples` proves each extraction path (strings XML,
 * string-arrays, Kotlin literals, manifest) actually discovers a known-bad
 * sample written to a temp file, so a regex/parser regression fails the test.
 * `noBannedTokensInResourcesOrMainActivity` is the real gate.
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
        // Belt-and-braces for a raw-source scan: the literal extractor decodes
        // \u2014/\u2013/\u00B7, but this still catches the escape form directly.
        "escaped dash/dot" to Regex("(?i)\\\\u(2014|2013|00b7)"),
    )

    private data class Found(val where: String, val text: String)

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

    /**
     * Positive control for every discovery path: a parser/regex regression must
     * fail here instead of silently returning zero violations. The fixtures are
     * written to a temp dir, so this does not depend on the repo contents.
     */
    @Test
    fun discoveryPathsFindKnownSamples() {
        val dir = Files.createTempDirectory("gbp-copy-fixture").toFile()
        try {
            // 1) strings.xml: <string>, <string-array> <item>.
            val stringsXml = File(dir, "strings.xml").apply {
                writeText(
                    """
                    <resources>
                        <string name="plain">Inject the toolbar</string>
                        <string-array name="values">
                            <item>left · right</item>
                            <item>caret</item>
                        </string-array>
                    </resources>
                    """.trimIndent()
                )
            }
            val xmlScan = mutableListOf<String>()
            val xmlFound = extractStringResources(stringsXml.readText(), "fixture")
            for (f in xmlFound) scan(f.text, f.where, xmlScan)
            assertTrue("strings XML path missed <string>", xmlScan.any { it.contains("'inject'") })
            assertTrue("string-array path missed the middle dot", xmlScan.any { it.contains("middle dot") })
            assertTrue("string-array path missed <item>", xmlScan.any { it.contains("'caret'") })

            // 2) Kotlin literal extractor, including \uXXXX escapes kept raw by the fixture.
            val kotlinFile = File(dir, "Sample.kt").apply {
                writeText(
                    """
                    val a = "Inject the toolbar"
                    val b = "dash \u2014 here"
                    val c = "dot \u00B7 here"
                    """.trimIndent()
                )
            }
            val ktScan = mutableListOf<String>()
            for (lit in extractStringLiterals(kotlinFile.readText())) scan(lit, "fixture kt", ktScan)
            assertTrue("Kotlin path missed 'Inject'", ktScan.any { it.contains("'inject'") })
            assertTrue("Kotlin path missed decoded \\u2014", ktScan.any { it.contains("em dash") })
            assertTrue("Kotlin path missed decoded \\u00B7", ktScan.any { it.contains("middle dot") })

            // 3) Manifest label / description and the xposeddescription meta-data.
            val manifestFile = File(dir, "AndroidManifest.xml").apply {
                writeText(
                    """
                    <manifest>
                        <application android:label="vault" android:description="a — b" />
                        <meta-data android:name="xposeddescription" android:value="glyph here" />
                    </manifest>
                    """.trimIndent()
                )
            }
            val manScan = mutableListOf<String>()
            for (f in extractManifestTexts(manifestFile.readText(), "fixture manifest")) scan(f.text, f.where, manScan)
            assertTrue("manifest path missed android:label", manScan.any { it.contains("'vault'") })
            assertTrue("manifest path missed the em dash", manScan.any { it.contains("em dash") })
            assertTrue("manifest path missed xposeddescription", manScan.any { it.contains("'glyph'") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun noBannedTokensInResourcesOrMainActivity() {
        val violations = mutableListOf<String>()

        val res = resolve("app/src/main/res")
        val stringFiles = res.listFiles { f -> f.isDirectory && f.name.startsWith("values") }
            ?.mapNotNull { d -> File(d, "strings.xml").takeIf { it.exists() } }
            ?: emptyList()
        assertTrue("no strings.xml found under ${res.absolutePath}", stringFiles.isNotEmpty())

        var resourceCount = 0
        for (f in stringFiles) {
            val found = extractStringResources(f.readText(), f.name)
            resourceCount += found.size
            for (s in found) scan(s.text, s.where, violations)
        }
        assertTrue("scan visited no string resources", resourceCount > 0)

        // Remaining user-visible literals in MainActivity. Lead() is S1's region, but its
        // emoji/bullet glyphs are not banned tokens; scanning the whole file is a superset.
        val activity = resolve("app/src/main/java/io/github/kvmy666/gboardplus/MainActivity.kt")
        val literals = extractStringLiterals(activity.readText())
        assertTrue("scan visited no MainActivity literals", literals.isNotEmpty())
        for (lit in literals) scan(lit, "MainActivity.kt literal", violations)

        val manifest = resolve("app/src/main/AndroidManifest.xml").readText()
        for (f in extractManifestTexts(manifest, "AndroidManifest")) scan(f.text, f.where, violations)

        assertTrue(
            "user-visible copy contains banned tokens:\n" + violations.joinToString("\n"),
            violations.isEmpty()
        )
    }

    /** Every `<string>` body and every `<string-array>` `<item>` body in [xml]. */
    private fun extractStringResources(xml: String, prefix: String): List<Found> {
        val out = ArrayList<Found>()
        val stringRe = Regex("<string(?![\\w-])[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
        val arrayRe = Regex("<string-array(?![\\w-])[^>]*>(.*?)</string-array>", RegexOption.DOT_MATCHES_ALL)
        val itemRe = Regex("<item(?![\\w-])[^>]*>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
        for (m in stringRe.findAll(xml)) out.add(Found("$prefix:<string>", m.groupValues[1]))
        for (a in arrayRe.findAll(xml)) {
            for (m in itemRe.findAll(a.groupValues[1])) out.add(Found("$prefix:<string-array><item>", m.groupValues[1]))
        }
        return out
    }

    /** Manifest text attributes: android:label, android:description and xposeddescription. */
    private fun extractManifestTexts(xml: String, prefix: String): List<Found> {
        val out = ArrayList<Found>()
        for (m in Regex("android:(?:label|description)=\"([^\"]*)\"").findAll(xml)) {
            out.add(Found("$prefix label/description", m.groupValues[1]))
        }
        Regex("android:name=\"xposeddescription\"\\s+android:value=\"([^\"]*)\"", RegexOption.DOT_MATCHES_ALL)
            .find(xml)?.let { out.add(Found("$prefix xposeddescription", it.groupValues[1])) }
        return out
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
     * a nested quote inside a template does not end the outer literal. `\uXXXX`
     * escapes are decoded so an escaped em/en dash or middle dot is still caught.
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
                    // Decode \uXXXX so escaped banned chars cannot hide in a literal.
                    if (i + 5 < src.length && src[i + 1] == 'u') {
                        val code = src.substring(i + 2, i + 6).toIntOrNull(16)
                        if (code != null) {
                            sb.append(code.toChar())
                            i += 6
                            continue
                        }
                    }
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
