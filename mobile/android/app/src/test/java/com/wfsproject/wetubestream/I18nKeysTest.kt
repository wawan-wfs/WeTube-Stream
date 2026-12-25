package com.wfsproject.wetubestream

import com.wfsproject.wetubestream.ui.fx.ExtraStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards against raw keys ("mobile.eq_curve_dance") showing up in the UI: every tr("literal") key must be
 * served by the Rust bundle (MOBILE_I18N_KEYS and a translation in i18n.rs) or by ExtraStrings in en + id.
 */
class I18nKeysTest {
    private val repoRoot: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "crates/wetube-android-ffi/src/service.rs").isFile }

    private val usedKeys: Map<String, String> by lazy {
        val re = Regex("""\btr\(\s*"([a-z0-9_]+\.[a-z0-9_.]+)"\s*\)""")
        val found = linkedMapOf<String, String>()
        File(repoRoot, "mobile/android/app/src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { f -> re.findAll(f.readText()).forEach { found.putIfAbsent(it.groupValues[1], f.name) } }
        found
    }

    private val rustRegistered: Set<String> by lazy {
        val text = File(repoRoot, "crates/wetube-android-ffi/src/service.rs").readText()
        val start = text.indexOf("MOBILE_I18N_KEYS: &[&str] = &[")
        val end = text.indexOf("];", start)
        Regex("\"([a-z0-9_.]+)\"").findAll(text.substring(start, end)).map { it.groupValues[1] }.toSet()
    }

    private val rustTranslated: Set<String> by lazy {
        Regex("""^\s*"([a-z0-9_.]+)" => \[""", RegexOption.MULTILINE)
            .findAll(File(repoRoot, "crates/wetube-core/src/i18n.rs").readText())
            .map { it.groupValues[1] }.toSet()
    }

    @Test
    fun sourcesAreScanned() {
        assertTrue("scan found only ${usedKeys.size} keys", usedKeys.size > 200)
        assertTrue(rustRegistered.size > 200)
    }

    @Test
    fun everyUsedKeyHasATextSource() {
        val en = ExtraStrings.enKeys()
        val id = ExtraStrings.idKeys()
        val missing = usedKeys.filter { (k, _) ->
            val rust = k in rustRegistered && k in rustTranslated
            val extra = k in en && k in id
            !rust && !extra
        }
        assertTrue("keys shown raw in the UI (file): $missing", missing.isEmpty())
    }

    @Test
    fun rustRegisteredKeysAllHaveTranslations() {
        val untranslated = rustRegistered.filter { it !in rustTranslated }
        assertTrue("registered but not in i18n.rs: $untranslated", untranslated.isEmpty())
    }

    @Test
    fun extraStringsHaveSameKeysInBothLanguages() {
        assertEquals(ExtraStrings.enKeys().sorted(), ExtraStrings.idKeys().sorted())
    }

    @Test
    fun equalizerCurveLabelsResolve() {
        val ids = com.wfsproject.wetubestream.player.AudioEqMath.CURVE_PRESETS.map { it.first }.filter { it != "flat" }
        val en = ExtraStrings.enKeys()
        val groups = com.wfsproject.wetubestream.player.AudioEqMath.CURVE_GROUPS.map { it.first }
        val missing = ids.map { com.wfsproject.wetubestream.player.AudioEqMath.curveLabelKey(it) }
            .filter { !(it in rustRegistered && it in rustTranslated) && it !in en } +
            groups.filter { it !in en }
        assertTrue("curve labels without text: $missing", missing.isEmpty())
    }
}
