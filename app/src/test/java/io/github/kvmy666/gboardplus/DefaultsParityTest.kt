package io.github.kvmy666.gboardplus

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source-scan guard for the three places an editable preference default lives:
 *
 *  1. the writer — `GbpPrefs.ensureDefaults` (`putBoolean` / `putString`),
 *  2. the settings UI fallback — `MainActivity` (`st.bool` / `st.str` / `st.f` / `st.i`),
 *  3. the hook field initialiser — `private var cached* = ...` in `GboardPlusHook.kt`.
 *
 * A key is checked when the writer declares it and at least one of the other two sources
 * reads it. Values are compared as booleans, numbers or strings according to the writer's
 * stored type, so `"1.0"` / `1.0f` / `1.0f` agree and `100` / `100` / `100` agree, while
 * the image budget's megabytes (`100`) and the hook's bytes (`100 * 1024 * 1024`) agree
 * after the same unit conversion the hook performs.
 *
 * This test is intentionally source-based: the defaults are literals in three languages
 * (Kotlin builders, Compose state, hook fields) and a runtime test cannot see a field that
 * is never reached on a fresh install.
 *
 * Expected state on this branch: RED for `undo_button_enabled` only. The writer and the
 * hook default are `true`; `MainActivity` still falls back to `false`. S2 owns that file.
 */
class DefaultsParityTest {

    private val writerRe = Regex("""\.put(Boolean|String)\(\s*"([a-z0-9_]+)"\s*,\s*([^)]+?)\)""")
    private val mainRe = Regex("""st\.(bool|str|f|i)\(\s*"([a-z0-9_]+)"\s*,\s*([^)]+?)\)""")
    private val hookKeyRe = Regex("""(cached\w+)\s*=\s*cache\["([a-z0-9_]+)"]""")
    private val hookFieldRe = Regex("""(?:@Volatile\s+)?private\s+var\s+(cached\w+)(?:\s*:\s*[^=]+)?\s*=\s*(.+)""")

    private fun locate(relative: String): File {
        val start = System.getProperty("user.dir") ?: "."
        var dir: File? = File(start).absoluteFile
        while (dir != null) {
            for (prefix in listOf("", "app/")) {
                val f = File(dir, prefix + relative)
                if (f.isFile) return f
            }
            dir = dir.parentFile
        }
        throw AssertionError("cannot locate $relative from ${System.getProperty("user.dir")}")
    }

    private fun text(path: String) =
        locate("src/main/java/io/github/kvmy666/gboardplus/$path").readText()

    private fun writer(): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        for (m in writerRe.findAll(text("GbpPrefs.kt"))) {
            val kind = m.groupValues[1]
            val key = m.groupValues[2]
            val raw = m.groupValues[3].trim()
            out[key] = if (kind == "Boolean") raw == "true" else raw.trim('"')
        }
        return out
    }

    private fun mainDefaults(): Map<String, List<Any>> {
        val out = LinkedHashMap<String, MutableList<Any>>()
        for (m in mainRe.findAll(text("MainActivity.kt"))) {
            val kind = m.groupValues[1]
            val key = m.groupValues[2]
            val raw = m.groupValues[3].trim()
            val value: Any = when (kind) {
                "bool" -> raw == "true"
                "f" -> raw.removeSuffix("f").toDouble()
                "i" -> raw.toDouble()
                else -> raw.trim('"')
            }
            out.getOrPut(key) { mutableListOf() }.add(value)
        }
        return out
    }

    private fun hookDefaults(): Map<String, Any> {
        val src = text("GboardPlusHook.kt")
        val keyToField = HashMap<String, String>()
        for (m in hookKeyRe.findAll(src)) keyToField[m.groupValues[2]] = m.groupValues[1]

        val fieldValue = HashMap<String, Any>()
        for (m in hookFieldRe.findAll(src)) {
            val name = m.groupValues[1]
            val raw = m.groupValues[2].substringBefore("//").trim().trimEnd(',')
            fieldValue[name] = when {
                raw == "true" -> true
                raw == "false" -> false
                raw == "ClipboardImagePolicy.DEFAULT_MAX_ENTRIES" -> 50.0
                raw == "ClipboardImagePolicy.DEFAULT_MAX_BYTES" -> 100.0 * 1024 * 1024
                raw.endsWith("f") -> raw.dropLast(1).toDoubleOrNull() ?: raw
                raw.toDoubleOrNull() != null -> raw.toDouble()
                raw.startsWith("\"") -> raw.trim('"')
                else -> raw
            }
        }

        val out = HashMap<String, Any>()
        for ((key, field) in keyToField) fieldValue[field]?.let { out[key] = it }
        return out
    }

    /** The value as the writer stores it decides the comparison mode for that key. */
    private fun compare(
        key: String,
        stored: Any,
        main: Any?,
        hook: Any?,
        problems: MutableList<String>
    ) {
        if (stored is Boolean) {
            if (main != null && main != stored) {
                problems += "$key: writer=$stored, MainActivity=$main"
            }
            if (hook != null && hook != stored) {
                problems += "$key: writer=$stored, Hook=$hook"
            }
            return
        }

        val storedText = stored.toString()
        val storedNumber = storedText.toDoubleOrNull()
        if (storedNumber != null) {
            val mainNumber = when (main) {
                null -> null
                is Double -> main
                is String -> main.toDoubleOrNull()
                else -> null
            }
            if (main != null && mainNumber == null) {
                problems += "$key: writer=$stored (number), MainActivity=$main"
            } else if (mainNumber != null && mainNumber != storedNumber) {
                problems += "$key: writer=$stored, MainActivity=$mainNumber"
            }

            val hookNumber = (hook as? Number)?.toDouble()?.let { d ->
                if (key == "clip_img_max_mb" && d > 1_000_000) d / (1024.0 * 1024.0) else d
            }
            if (hook != null && hookNumber == null) {
                problems += "$key: writer=$stored (number), Hook=$hook"
            } else if (hookNumber != null && hookNumber != storedNumber) {
                problems += "$key: writer=$stored, Hook=$hookNumber"
            }
            return
        }

        if (main != null && main.toString() != storedText) {
            problems += "$key: writer='$storedText', MainActivity='$main'"
        }
        if (hook != null && hook.toString() != storedText) {
            problems += "$key: writer='$storedText', Hook='$hook'"
        }
    }

    @Test
    fun `every pref default agrees across writer, settings and hook`() {
        val writer = writer()
        val main = mainDefaults()
        val hook = hookDefaults()

        // Positive controls: a broken scan must not pass by finding nothing.
        assertTrue("writer defaults parsed: ${writer.keys}", writer.size >= 25)
        assertTrue("settings fallbacks parsed: ${main.keys}", main.size >= 20)
        assertTrue("hook fields parsed: ${hook.keys}", hook.size >= 20)

        val problems = mutableListOf<String>()
        for ((key, stored) in writer) {
            val mainValues = main[key]
            val hookValue = hook[key]
            if (mainValues == null && hookValue == null) continue
            // A key shown more than once must use one default everywhere.
            mainValues?.distinct()?.let { distinct ->
                if (distinct.size > 1) problems += "$key: MainActivity has several defaults $distinct"
            }
            compare(key, stored, mainValues?.firstOrNull(), hookValue, problems)
        }

        assertTrue(
            "pref default disagreements:\n" + problems.joinToString("\n"),
            problems.isEmpty()
        )
    }
}
