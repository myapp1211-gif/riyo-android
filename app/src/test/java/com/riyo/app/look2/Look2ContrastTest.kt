package com.riyo.app.look2

import androidx.compose.ui.graphics.Color
import com.riyo.app.ui.design.DayPart
import com.riyo.app.ui.design.LiveHomePalette
import com.riyo.app.ui.design.SceneStyle
import com.riyo.app.ui.dio.freeze.DioContrast
import com.riyo.app.ui.theme.Look1DarkRiyoColors
import com.riyo.app.ui.theme.Look1LightRiyoColors
import com.riyo.app.ui.theme.RiyoBarPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L2-T3 (Look 2 plan R5 section 4; sheet R10 test 3). Pure JVM, with the WCAG formula Look 1 uses (DioContrast). Every changed pair
 * of the plan (the plan's pairs.py list, 7657f591...), at its mark (text 4.5, icons and marks 3.0); D-26's second text on the six
 * Look 1 grounds; the three dialog pairs of C-28. Over the scene, for every DayPart, both styles and both themes: the bar's text
 * colours at 4.5 and its icons, underline and disc with its house at 3.0. The owner typed OC-02 (a), so the scene pairs are
 * look2's; a failure there is a stop-and-ask for the builder, not a fix.
 */
class Look2ContrastTest {
    private fun c(hex: String) = Color(("FF" + hex.removePrefix("#")).toLong(16).toInt())
    private fun cr(a: Color, b: Color) = DioContrast.ratio(a.copy(alpha = 1f), b.copy(alpha = 1f))

    /** The changed pairs, as pairs.py lists them (OC-02 (b) and LY-17 pairs are not built here, so they are left out). */
    private val pairs = listOf(
        Triple("bar selected L on L1 page", "#9A5238" to "#FCF1E5", 4.5), Triple("bar selected L on frozen", "#9A5238" to "#F9F3E9", 4.5),
        Triple("bar selected D on L1 page", "#E0A286" to "#1B1310", 4.5), Triple("bar selected D on frozen", "#E0A286" to "#0E1B1C", 4.5),
        Triple("bar other L on L1", "#7A6C64" to "#FCF1E5", 4.5), Triple("bar other L on frozen", "#7A6C64" to "#F9F3E9", 4.5),
        Triple("bar other D on L1", "#C3B2A4" to "#1B1310", 4.5), Triple("bar other D on frozen", "#C3B2A4" to "#0E1B1C", 4.5),
        Triple("home label L on L1", "#6E5547" to "#FCF1E5", 4.5), Triple("home label L frozen", "#6E5547" to "#F9F3E9", 4.5),
        Triple("home label D on L1", "#F3E7DC" to "#1B1310", 4.5), Triple("home label D frozen", "#F3E7DC" to "#0E1B1C", 4.5),
        Triple("underline L on L1", "#B96F55" to "#FCF1E5", 3.0), Triple("underline L frozen", "#B96F55" to "#F9F3E9", 3.0),
        Triple("underline D on L1", "#B96F55" to "#1B1310", 3.0), Triple("underline D frozen", "#B96F55" to "#0E1B1C", 3.0),
        Triple("house white on disc", "#FFFFFF" to "#B96F55", 3.0),
        Triple("pressed disc L white", "#FFFFFF" to "#A9603F", 3.0), Triple("pressed disc D house", "#1B1310" to "#E0A286", 3.0),
        Triple("sel icon L on pressed pill", "#9A5238" to "#F1E2D5", 3.0), Triple("other icon L on pressed pill", "#7A6C64" to "#F1E2D5", 3.0),
        Triple("sel icon D on pressed pill", "#E0A286" to "#342B26", 3.0), Triple("other icon D on pressed pill", "#C3B2A4" to "#342B26", 3.0),
        Triple("OC02a accents: sel L on frozen", "#9A5238" to "#F9F3E9", 4.5), Triple("OC02a disc on frozen ground", "#B96F55" to "#F9F3E9", 3.0),
        Triple("OC23 plus L on card", "#B96F55" to "#FFF9F2", 3.0), Triple("OC23 plus D on card", "#C27150" to "#271C16", 3.0),
        Triple("OC25 pill text L", "#9A5238" to "#F1E2D5", 4.5), Triple("OC25 pill text D", "#E3A574" to "#3A2A1F", 4.5),
        Triple("D10 delete text", "#6E2A1A" to "#F3DDD2", 4.5),
        Triple("chevron olive L card", "#7A6C64" to "#FFF9F2", 3.0), Triple("chevron olive D card", "#C3B2A4" to "#271C16", 3.0),
        Triple("chevron Lio L card", "#6E5547" to "#FFF9F2", 3.0), Triple("chevron Lio D card", "#C4AE9C" to "#271C16", 3.0),
        Triple("E09 icon textPrimary L pressed", "#2E1A10" to "#F1E2D5", 3.0), Triple("E09 icon textPrimary D pressed", "#F3E7DC" to "#342B26", 3.0),
        Triple("R03 See all L page", "#9A5238" to "#FCF1E5", 4.5), Triple("R03 See all D page", "#E3A574" to "#1B1310", 4.5),
        // Added in the 131 build (Master's ruling 1, 3 Dec; the owner's dialog answer "Darken just enough"): the darkened light bar
        // values, approved by name on 3 Dec (MP-L2-7; only the word in the labels changed, from "unapproved"), on the same grounds
        // as the values they replace on the bar. The pairs above stay, at the same marks.
        Triple("bar selected L (approved) on L1 page", "#975138" to "#FCF1E5", 4.5), Triple("bar selected L (approved) on frozen", "#975138" to "#F9F3E9", 4.5),
        Triple("bar other L (approved) on L1", "#6E625B" to "#FCF1E5", 4.5), Triple("bar other L (approved) on frozen", "#6E625B" to "#F9F3E9", 4.5),
        Triple("underline L (approved) on L1", "#B76D54" to "#FCF1E5", 3.0), Triple("underline L (approved) frozen", "#B76D54" to "#F9F3E9", 3.0),
        Triple("house white on the disc (approved)", "#FFFFFF" to "#B76D54", 3.0),
        Triple("sel icon L (approved) on pressed pill", "#975138" to "#F1E2D5", 3.0), Triple("other icon L (approved) on pressed pill", "#6E625B" to "#F1E2D5", 3.0),
        // C-28's three dialog pairs (plan R5 section 0.3).
        Triple("dialog error on errorContainer L", "#B82A25" to "#F3DDD2", 4.5), Triple("dialog onErrorContainer D", "#F0B39C" to "#45281F", 4.5),
        Triple("dialog error D on errorContainer", "#FF8A80" to "#45281F", 4.5),
    )

    private fun failures(list: List<Triple<String, Pair<String, String>, Double>>) =
        list.mapNotNull { (n, p, m) -> val r = cr(c(p.first), c(p.second)); if (r < m) "$n ${p.first} on ${p.second} = ${"%.2f".format(r)} < $m" else null }

    @Test fun everyChangedPair_holdsItsMark() {
        pairs.forEach { (n, p, m) -> println("Look2 contrast %-40s %s on %s = %.2f (needs %.1f)".format(n, p.first, p.second, cr(c(p.first), c(p.second)), m)) }
        assertEquals(emptyList<String>(), failures(pairs))
    }

    @Test fun d26_secondText_onTheSixLook1Grounds() {
        fun grounds(k: com.riyo.app.ui.theme.RiyoColors) = listOf(k.background, k.backgroundSecondary, k.surface, k.surfaceElevated, k.surfaceMuted, k.sandContainer)
        val l = Look1LightRiyoColors; val d = Look1DarkRiyoColors
        val text = listOf("textMuted L" to (l.textMuted to grounds(l)), "textSecondary L (Lio)" to (l.textSecondary to grounds(l)),
            "textSecondary D" to (d.textSecondary to grounds(d)), "olive D" to (d.olive to grounds(d)))
        text.forEach { (n, v) -> v.second.forEach { g -> assertTrue("$n on ${g.value}", cr(v.first, g) >= 4.5) } }
        // olive as light text fails on three grounds, which is why it is never light second text (R4-M2).
        assertTrue(listOf(l.backgroundSecondary, l.surfaceMuted, l.sandContainer).all { cr(l.olive, it) < 4.5 })
    }

    /** The scene floor for every day part, style and theme, against the bar colours of the typed OC-02 branch (a). */
    private fun sceneFailures(text: (Boolean) -> List<Color>, marks: (Boolean) -> List<Color>): List<String> {
        val out = mutableListOf<String>()
        for (dark in listOf(false, true)) for (style in SceneStyle.entries) for (part in DayPart.entries) {
            val floor = LiveHomePalette.of(part, dark, style).floor
            text(dark).forEach { t -> val r = cr(t, floor); println("Look2 scene %s %s %s text %08X on floor = %.2f".format(if (dark) "dark" else "light", style, part, t.value.toLong().ushr(32), r)); if (r < 4.5) out += "$dark $style $part text ${"%.2f".format(r)}" }
            marks(dark).forEach { m -> val r = cr(m, floor); if (r < 3.0) out += "$dark $style $part mark ${"%.2f".format(r)}" }
        }
        return out
    }

    @Test fun overTheScene_everyDayPart_theOc02aBarHoldsItsMarks_orTheBuildStopsAndAsks() {
        val bar = { d: Boolean -> RiyoBarPalette.look2(d) }
        val f = sceneFailures(
            text = { d -> listOf(bar(d).selected, bar(d).unselected, bar(d).homeLabel) },
            marks = { d -> listOf(bar(d).selected, bar(d).unselected, bar(d).underline, bar(d).disc) })
        assertEquals("STOP AND ASK the owner if any day part fails (plan R5 section 3.7)", emptyList<String>(), f)
        // The house on the disc is a pair of bar colours, the same on every floor.
        listOf(false, true).forEach { d -> assertTrue(cr(bar(d).house, bar(d).disc) >= 3.0) }
    }

    // ------------------------------------------------------------------ negative controls

    @Test fun control_A9603FAsALightLabel_fails() {
        assertEquals(1, failures(listOf(Triple("planted", "#A9603F" to "#FCF1E5", 4.5))).size)
    }

    @Test fun control_oliveAsLightSecondText_onTheSecondPageTone_fails() {
        assertEquals(1, failures(listOf(Triple("planted", "#7A6C64" to "#F6E9DC", 4.5))).size)
    }

    @Test fun control_aWhiteHouseOnE0A286_fails() {
        assertEquals(1, failures(listOf(Triple("planted", "#FFFFFF" to "#E0A286", 3.0))).size)
    }

    /**
     * Master's ruling 1 (3 Dec): the darkened light values were needed. Before them (#9A5238, #7A6C64 and #B96F55, the values
     * run 21 failed with) the same checker reports the light scene; with them it reports nothing, and each new value's worst
     * light floor is the one recorded beside it in Tokens.kt (Home dusk: 4.52, 4.51 and 3.01).
     */
    @Test fun control_theLightBarBeforeTheRuling_failsTheScene_andTheWorstFloorsAreAsRecorded() {
        val before = sceneFailures(text = { d -> if (d) emptyList() else listOf(c("#9A5238"), c("#7A6C64")) },
            marks = { d -> if (d) emptyList() else listOf(c("#B96F55")) })
        assertTrue(before.joinToString(), before.any { it.contains("text 3.86") } && before.any { it.contains("mark 2.93") } && before.any { it.contains("text 4.41") })
        fun worst(x: Color) = SceneStyle.entries.flatMap { s -> DayPart.entries.map { p -> cr(x, LiveHomePalette.of(p, false, s).floor) } }.min()
        val bar = RiyoBarPalette.look2(false)
        assertEquals(4.52, worst(bar.selected), 0.005); assertEquals(4.51, worst(bar.unselected), 0.006); assertEquals(3.01, worst(bar.underline), 0.006)
        assertEquals(bar.underline, bar.disc)
    }

    @Test fun control_aSceneTextColourBelowItsMark_isReported() {
        // A pale text colour on the light scene floors must be reported by the same checker.
        assertTrue(sceneFailures(text = { listOf(Color.White) }, marks = { emptyList() }).isNotEmpty())
    }
}
