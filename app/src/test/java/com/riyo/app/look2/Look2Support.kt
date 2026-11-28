package com.riyo.app.look2

import com.riyo.app.look1.Look1Source
import java.io.File

/*
 * Look 2 tests (Look 2 plan R5 section 4; the owner's Look 2 approval line, LOOK2_APPROVAL_LINE_PASTED.txt, sha256
 * 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463). Shared source helpers. Every negative control runs the same
 * checker the real assertion uses, on a planted wrong input, and asserts that the checker reports it.
 */
internal object Look2Source {
    val app: File get() = Look1Source.app
    val main: File get() = Look1Source.main
    val test: File get() = File(app, "src/test/java/com/riyo/app")
    fun src(p: String) = Look1Source.src(p)
    fun sha256(s: String) = Look1Source.sha256(s)
    fun sha256(f: File) = Look1Source.sha256(f)
    fun resource(name: String): File = listOf(File(app, "src/test/resources/look2/$name"), File("src/test/resources/look2/$name")).first { it.isFile }

    /** Comments stripped, strings kept (as ReleaseHardeningScanTest reads code). */
    fun code(t: String): String {
        val sb = StringBuilder(); var i = 0; var q = false
        while (i < t.length) {
            if (!q && t.startsWith("//", i)) { while (i < t.length && t[i] != '\n') i++; continue }
            if (!q && t.startsWith("/*", i)) { val e = t.indexOf("*/", i + 2); i = if (e < 0) t.length else e + 2; continue }
            if (t[i] == '"' && (i == 0 || t[i - 1] != '\\')) q = !q
            sb.append(t[i]); i++
        }
        return sb.toString()
    }

    fun ktFiles(): List<File> = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    fun rel(f: File) = f.relativeTo(main).invariantSeparatorsPath
}

/** The bar label's width as the test's own TextMeasurer gives it: Manrope 12 sp, 700 when selected and 500 otherwise, one line. */
internal object Look2Text {
    fun labelWidthPx(word: String, bold: Boolean, density: Float, fontScale: Float = 1f): Int {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val measurer = androidx.compose.ui.text.TextMeasurer(androidx.compose.ui.text.font.createFontFamilyResolver(ctx),
            androidx.compose.ui.unit.Density(density, fontScale), androidx.compose.ui.unit.LayoutDirection.Ltr)
        val style = com.riyo.app.ui.theme.RiyoType.navLabel.copy(
            fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium)
        return measurer.measure(word, style, maxLines = 1, softWrap = false).size.width
    }
}

/** One `icon("name", "path", circle(…), …)` declaration: its Kotlin name, its icon name and its exact argument text. */
internal data class Look2IconDecl(val member: String, val name: String, val args: String)

internal object Look2Icons {
    private val decl = Regex("""val (\w+) = icon\(\s*"([^"]+)",(.*?)\)\n""", RegexOption.DOT_MATCHES_ALL)

    /** Every `val X = icon(` declaration in a Lucide object's text, in order; the argument text is normalised for line breaks only. */
    fun parse(text: String): List<Look2IconDecl> = decl.findAll(text.replace("\r\n", "\n")).map { m ->
        Look2IconDecl(m.groupValues[1], m.groupValues[2], m.groupValues[3].lines().joinToString(" ") { it.trim() }.trim().removeSuffix(","))
    }.toList()

    /** Differences between two declaration lists, by member name; empty when they are equal character for character. */
    fun diff(expected: List<Look2IconDecl>, actual: List<Look2IconDecl>): List<String> {
        val out = mutableListOf<String>()
        val e = expected.associateBy { it.member }; val a = actual.associateBy { it.member }
        (e.keys - a.keys).forEach { out += "missing $it" }
        (a.keys - e.keys).forEach { out += "extra $it" }
        e.keys.intersect(a.keys).forEach { k -> if (e.getValue(k) != a.getValue(k)) out += "changed $k" }
        return out
    }
}
