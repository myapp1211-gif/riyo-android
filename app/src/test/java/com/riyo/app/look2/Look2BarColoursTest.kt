package com.riyo.app.look2

import androidx.compose.ui.graphics.Color
import com.riyo.app.ui.theme.RiyoBarColors
import com.riyo.app.ui.theme.RiyoBarPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L2-T2, source and palette parts (Look 2 plan R5 section 4; sheet R10 tests 7 and 10). The palette equals the literal table
 * of N-1 (sheet R10 section 4.1 as the owner's Look 2 approval line names it, sha256
 * 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463), field by field, light and dark. OC-02 is (a), so there is
 * no frozen palette: the same accents show on every tab. No colour literal in RiyoBarColors.kt, and none in the bar block of
 * RiyoComponents.kt except today's wave line, matched by its exact text (OC-13 (a)). The per-tab pixel part is
 * Look2BarColoursUiTest.
 */
class Look2BarColoursTest {
    internal object Table {
        // Restated in the 131 build (Master's ruling 1 of 3 Dec on the L2-T3 stop-and-ask; the owner's dialog answer of 3 Dec 13:44
        // "Darken just enough"): the light selected, unselected, underline and disc are the values of Look2LightBarApproved
        // (approved by name on 3 Dec; MP-L2-7), #975138, #6E625B and #B76D54 (before: #9A5238, #7A6C64, #B96F55, sheet R10
        // section 4.1). Same exact field-by-field strength; every other field, and the whole dark table, is unchanged.
        val light = RiyoBarColors(
            selected = Color(0xFF975138), unselected = Color(0xFF6E625B), homeLabel = Color(0xFF6E5547), underline = Color(0xFFB76D54),
            disc = Color(0xFFB76D54), house = Color(0xFFFFFFFF), pressedPill = Color(0xFFF1E2D5), pressedDisc = Color(0xFFA9603F),
            pressedHouse = Color(0xFFFFFFFF))
        val dark = RiyoBarColors(
            selected = Color(0xFFE0A286), unselected = Color(0xFFC3B2A4), homeLabel = Color(0xFFF3E7DC), underline = Color(0xFFB96F55),
            disc = Color(0xFFB96F55), house = Color(0xFFFFFFFF), pressedPill = Color(0xFF342B26), pressedDisc = Color(0xFFE0A286),
            pressedHouse = Color(0xFF1B1310))
    }

    /** Field-by-field differences between a palette and the written table. */
    private fun mismatches(got: RiyoBarColors, want: RiyoBarColors): List<String> {
        val f = listOf<Pair<String, (RiyoBarColors) -> Color>>("selected" to { it.selected }, "unselected" to { it.unselected },
            "homeLabel" to { it.homeLabel }, "underline" to { it.underline }, "disc" to { it.disc }, "house" to { it.house },
            "pressedPill" to { it.pressedPill }, "pressedDisc" to { it.pressedDisc }, "pressedHouse" to { it.pressedHouse })
        assertEquals("every field is in the check", RiyoBarColors::class.java.declaredFields.count { !java.lang.reflect.Modifier.isStatic(it.modifiers) }, f.size)
        return f.filter { (_, g) -> g(got) != g(want) }.map { it.first }
    }

    @Test fun thePalette_isTheWrittenTable_lightAndDark() {
        assertEquals(emptyList<String>(), mismatches(RiyoBarPalette.look2(false), Table.light))
        assertEquals(emptyList<String>(), mismatches(RiyoBarPalette.look2(true), Table.dark))
    }

    @Test fun ocTwoIsA_noFrozenPaletteIsWritten() {
        val src = Look2Source.code(Look2Source.src("ui/theme/RiyoBarColors.kt"))
        assertFalse("OC-02 (a): RiyoBarPalette.frozen is not written", src.contains("fun frozen("))
        assertFalse("the bar reads no frozen-set value", Regex("""(?<!Look1)(Light|Dark)RiyoColors\.""").containsMatchIn(src))
    }

    private val wave = "val wave = if (c.isDark) Color(0xFF2A4658) else Color(0xFFBFD8F2)"

    /** The bar block's colour literals other than the one exempt wave line; also counts the wave line. */
    internal fun barLiterals(components: String): Pair<List<String>, Int> {
        val block = components.substring(components.indexOf("class RiyoNavItem"), components.indexOf("fun RiyoIconButton"))
        val lines = block.lines().filter { it.contains("Color(0x") }
        return lines.filter { it.trim() != wave } to lines.count { it.trim() == wave }
    }

    @Test fun noColourLiteral_inTheBarColours_orTheBarBlock_exceptTodaysWave() {
        assertFalse(Look2Source.src("ui/theme/RiyoBarColors.kt").contains("Color(0x"))
        val (others, waves) = barLiterals(Look2Source.src("ui/design/RiyoComponents.kt"))
        assertEquals("only the wave line", emptyList<String>(), others)
        assertEquals("the wave line appears exactly once, unchanged (OC-13 (a))", 1, waves)
        // Every other bar colour comes from the palette or the tab's own background and divider.
        val block = Look2Source.src("ui/design/RiyoComponents.kt").let { it.substring(it.indexOf("private fun RiyoBarRow("), it.indexOf("fun RiyoIconButton")) }
        assertTrue(block.contains("colors.selected") && block.contains("colors.unselected") && block.contains("colors.homeLabel") && block.contains("colors.underline"))
        assertTrue(block.contains("colors.disc") && block.contains("colors.house") && block.contains("colors.pressedPill") && block.contains("colors.pressedDisc") && block.contains("colors.pressedHouse"))
    }

    /**
     * MP-L2-7 (Master's named pin, fix round 2, 4 Dec 2026), restating theDarkenedLightValues_areMarkedUnapproved at equal strength.
     * The owner approved the three darkened light values by name on 3 Dec 2026 (dialog record
     * OWNER_DIALOG_ANSWERS_LOOK2_THRIVE_Q1_Q4_1203.md, sha256 3a4a515b3072f27fb3aba1bbaa3adac72f40ab8be045fa5a8b217f01aeb86a09), so
     * the code marker is gone. The same checks on the same block: the same three values, exactly; the KDoc says APPROVED by name
     * and cites that record by its full hash, and no longer says UNAPPROVED; the bar says APPROVED and reads the three values only
     * through the token object, exactly four times; the old marker name is nowhere in the main code.
     */
    @Test fun theDarkenedLightValues_areApprovedByName_MPL27() {
        val record = "3a4a515b3072f27fb3aba1bbaa3adac72f40ab8be045fa5a8b217f01aeb86a09"
        val tokens = Look2Source.src("ui/theme/Tokens.kt")
        val block = tokens.substring(tokens.lastIndexOf("/**", tokens.indexOf("object Look2LightBarApproved")), tokens.indexOf("/** A Look 1 value with its light and dark form. */"))
        assertTrue("the KDoc says APPROVED by name and cites the record", block.contains("APPROVED by name") && block.contains("approved") &&
            block.contains("#975138, #6E625B and #B76D54 by name") && block.contains("OWNER_DIALOG_ANSWERS_LOOK2_THRIVE_Q1_Q4_1203.md") && block.contains(record))
        assertFalse("the KDoc no longer says UNAPPROVED", block.contains("UNAPPROVED"))
        listOf("val selected = Color(0xFF975138)", "val unselected = Color(0xFF6E625B)", "val mark = Color(0xFFB76D54)").forEach { assertTrue(it, block.contains(it)) }
        val bar = Look2Source.src("ui/theme/RiyoBarColors.kt")
        assertTrue(bar.contains("APPROVED by name") && !bar.contains("UNAPPROVED"))
        assertTrue(bar.contains("selected = Look2LightBarApproved.selected") && bar.contains("unselected = Look2LightBarApproved.unselected"))
        assertTrue(bar.contains("underline = Look2LightBarApproved.mark") && bar.contains("disc = Look2LightBarApproved.mark"))
        assertEquals("only the light bar reads them", 4, Regex("""Look2LightBarApproved\.""").findAll(Look2Source.code(bar)).count())
        assertEquals("the old marker is nowhere in the main code", emptyList<String>(),
            Look2Source.ktFiles().filter { it.readText().contains("Look2LightBarUnapproved") }.map { Look2Source.rel(it) })
    }

    // ------------------------------------------------------------------ negative controls

    @Test fun control_aDoctoredPaletteWithSelectedA9603F_failsTheTable() {
        assertEquals(listOf("selected"), mismatches(RiyoBarPalette.look2(false).copy(selected = Color(0xFFA9603F)), Table.light))
    }

    @Test fun control_aSecondPlantedLiteralInTheBarBlock_failsTheScan() {
        val c = Look2Source.src("ui/design/RiyoComponents.kt")
        val doctored = c.replace("private fun RiyoBarRow(", "private val planted = Color(0xFF9A5238)\nprivate fun RiyoBarRow(")
        assertEquals(1, barLiterals(doctored).first.size)
    }

    @Test fun control_aChangedWaveLine_failsTheExemption() {
        val c = Look2Source.src("ui/design/RiyoComponents.kt")
        val doctored = c.replace(wave, "val wave = if (c.isDark) Color(0xFF2A4659) else Color(0xFFBFD8F2)")
        val (others, waves) = barLiterals(doctored)
        assertEquals(0, waves); assertEquals(1, others.size)
    }
}
