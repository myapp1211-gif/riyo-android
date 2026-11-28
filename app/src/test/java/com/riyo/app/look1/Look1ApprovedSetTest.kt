package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.riyo.app.ui.theme.Look1DarkRiyoColors
import com.riyo.app.ui.theme.Look1Earth
import com.riyo.app.ui.theme.Look1LightRiyoColors
import com.riyo.app.ui.theme.Look1Pair
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N12 (plan R3): the approved Look 1 values themselves (the owner's f.1 line; LOOK1_COLOUR_SHEET_DRAFT_R4_2026-11-28.md,
 * sha256 1a52901a5d463484e9b1e80dd26b723fd8d39d7265bb810dac435826c69ca13c, a.2 rows 1 to 46 and a.4.1). The literal table
 * below is cross-checked against the sheet by the plan's verify_look1.py before the build's test run.
 */
internal object Look1Literals {
    class Row(val n: Int, val field: String, val light: Long, val dark: Long)
    class Tone(val name: String, val light: Long, val dark: Long)
    private fun row(n: Int, field: String, light: Long, dark: Long) = Row(n, field, light, dark)
    private fun tone(name: String, light: Long, dark: Long) = Tone(name, light, dark)

    val rows = listOf(
        row(1, "background", 0xFFFCF1E5, 0xFF1B1310),
        row(2, "backgroundSecondary", 0xFFF6E9DC, 0xFF211814),
        row(3, "surface", 0xFFFFF9F2, 0xFF271C16),
        row(4, "surfaceElevated", 0xFFFFFCF8, 0xFF2E221B),
        row(5, "surfaceMuted", 0xFFF2E6D9, 0xFF342B26),
        row(6, "sandContainer", 0xFFFBE6D0, 0xFF3A2A1F),
        row(7, "aquaContainer", 0xFFF1E2D5, 0xFF5C3626),
        row(8, "divider", 0xFFF0E0D0, 0xFF3A2A20),
        row(9, "outline", 0xFF9A7A63, 0xFF8E735F),
        row(10, "textPrimary", 0xFF2E1A10, 0xFFF3E7DC),
        row(11, "textSecondary", 0xFF6E5547, 0xFFC4AE9C),
        row(12, "textMuted", 0xFF76604F, 0xFFAE937F),
        row(13, "teal", 0xFF8A4418, 0xFFE3A574),
        row(14, "deepTeal", 0xFF5A1A0C, 0xFFF4C9A6),
        row(15, "aqua", 0xFFB96F55, 0xFFC27150),
        row(16, "primary", 0xFF9A5238, 0xFFE3A574),
        row(17, "onPrimary", 0xFFFFFFFF, 0xFF1B1310),
        row(18, "textOnPrimary", 0xFFFFFFFF, 0xFF1B1310),
        row(19, "terracotta", 0xFFA9603F, 0xFFE0A286),
        row(20, "olive", 0xFF7A6C64, 0xFFC3B2A4),
        row(21, "sand", 0xFFF2DBC0, 0xFFE3C9A8),
        row(22, "cream", 0xFFFDF6EB, 0xFFF3E7DC),
        row(23, "coral", 0xFFC25A44, 0xFFE58C78),
        row(24, "brown", 0xFF6B5742, 0xFFC7AE92),
        row(25, "mist", 0xFFDBE2DB, 0xFF8FA09A),
        row(26, "sun", 0xFFB27326, 0xFFF2A860),
        // Rows 27 and 28 restated in the Look 2 build (plan R5 P-36): the four values the owner's Look 2 approval line names
        // (LOOK2_APPROVAL_LINE_PASTED.txt, sha256 8d37eb6d80e8f7761aaf03aefdf5f816d386c4b814db79c02c7ae4988146e463), cross-checked
        // against sheet R10 section 4.1 by verify_look2.py; every other row stays the f.1 value, at the same exact strength.
        row(27, "navSelected", 0xFF9A5238, 0xFFE0A286),
        row(28, "navUnselected", 0xFF7A6C64, 0xFFC3B2A4),
        row(29, "attention", 0xFF9A4E30, 0xFFE3A07F),
        row(30, "important", 0xFF5A1A0C, 0xFFF4C9A6),
        row(31, "safety", 0xFFB82A25, 0xFFFF8A80),
        row(32, "error", 0xFFB82A25, 0xFFFF8A80),
        row(33, "warning", 0xFF825A22, 0xFFE7B872),
        row(34, "success", 0xFF656B07, 0xFFADA96B),
        row(35, "chart", 0xFFB96F55, 0xFFC27150),
        row(36, "chartSoft", 0xFFFBE6D0, 0xFF3A2A1F),
        row(37, "chartTrack", 0xFFE8E4DF, 0xFF4A3C33),
        row(38, "command", 0xFF0F2B2C, 0xFF081213),
        row(39, "commandEnd", 0xFF17403F, 0xFF10201F),
        row(40, "onCommand", 0xFFF3EBDD, 0xFFF3EBDD),
        row(41, "onCommandMuted", 0xFFB7C8C3, 0xFFA9B8B4),
        row(42, "tertiaryContainer", 0xFFFBE6D0, 0xFF3A2A1F),
        row(43, "onTertiaryContainer", 0xFF2E1A10, 0xFFF3E7DC),
        row(44, "errorContainer", 0xFFF3DDD2, 0xFF45281F),
        row(45, "onErrorContainer", 0xFF6E2A1A, 0xFFF0B39C),
        row(46, "scrim", 0x66493F3A, 0x99000000),
    )

    val tones = listOf(
        tone("Terracotta", 0xFF7A4629, 0xFFB16E4C),
        tone("Clay", 0xFF845E57, 0xFFDCB2A6),
        tone("Brick", 0xFF6E1F19, 0xFFD1746E),
        tone("Sienna", 0xFFA16846, 0xFFBD864E),
        tone("Ochre", 0xFF9B7E25, 0xFFC29F46),
        tone("Khaki", 0xFF887E6B, 0xFFD2BF94),
        tone("Olive", 0xFF656B07, 0xFFADA96B),
        tone("Umber", 0xFF433430, 0xFF8F7D78),
        tone("Stone", 0xFF575452, 0xFF969490),
    )

    fun c(v: Long) = Color(v.toInt())
    fun tone(name: String): Look1Pair = tones.first { it.name == name }.let { Look1Pair(c(it.light), c(it.dark)) }
}

class Look1ApprovedSetTest {
    /** Every colour field of RiyoColors, read by reflection so no field is skipped (a Compose Color is stored as a long). */
    private val colourFields = RiyoColors::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.name != "isDark" }

    private fun field(set: RiyoColors, name: String): Color =
        Color(RiyoColors::class.java.getDeclaredField(name).apply { isAccessible = true }.getLong(set).toULong())

    @Test fun rows1To41_areEveryRiyoColorsField_lightAndDark_fieldByField() {
        val names = colourFields.map { it.name }.toSet()
        val table = Look1Literals.rows.filter { it.n <= 41 }
        assertEquals("the table has exactly the 41 colour fields", 41, table.size)
        assertEquals("every RiyoColors colour field is in the table, by name", names, table.map { it.field }.toSet())
        assertEquals(41, names.size)
        assertTrue("every colour field is a Color", colourFields.all { it.type == java.lang.Long.TYPE })
        table.forEach { r ->
            assertEquals("row ${r.n} ${r.field} light", Look1Literals.c(r.light), field(Look1LightRiyoColors, r.field))
            assertEquals("row ${r.n} ${r.field} dark", Look1Literals.c(r.dark), field(Look1DarkRiyoColors, r.field))
        }
        assertFalse(Look1LightRiyoColors.isDark); assertTrue(Look1DarkRiyoColors.isDark)
    }

    @Test fun row34_success_isOlive_asQ7() {
        val r = Look1Literals.rows.single { it.n == 34 }
        assertEquals("success", r.field)
        assertEquals(Color(0xFF656B07), Look1LightRiyoColors.success); assertEquals(Color(0xFFADA96B), Look1DarkRiyoColors.success)
        assertEquals(Look1Earth.Olive.light, Look1LightRiyoColors.success); assertEquals(Look1Earth.Olive.dark, Look1DarkRiyoColors.success)
    }

    @Test fun theNineTones_lightAndDark() {
        val built = mapOf("Terracotta" to Look1Earth.Terracotta, "Clay" to Look1Earth.Clay, "Brick" to Look1Earth.Brick,
            "Sienna" to Look1Earth.Sienna, "Ochre" to Look1Earth.Ochre, "Khaki" to Look1Earth.Khaki, "Olive" to Look1Earth.Olive,
            "Umber" to Look1Earth.Umber, "Stone" to Look1Earth.Stone)
        assertEquals(9, Look1Literals.tones.size)
        assertEquals(built.keys, Look1Literals.tones.map { it.name }.toSet())
        Look1Literals.tones.forEach { t ->
            assertEquals("${t.name} light", Look1Literals.c(t.light), built.getValue(t.name).light)
            assertEquals("${t.name} dark", Look1Literals.c(t.dark), built.getValue(t.name).dark)
        }
    }
}

/** N12, Robolectric part: the five Material roles M2's LOOK1 branch writes, rows 42 to 46. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1ApprovedSchemeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun scheme(dark: Boolean): ColorScheme {
        var s: ColorScheme? = null
        compose.setContent { RiyoTheme(dark = dark, look = RiyoLook.LOOK1) { s = MaterialTheme.colorScheme } }
        compose.waitForIdle()
        return s!!
    }

    private fun check(dark: Boolean) {
        val s = scheme(dark)
        val got = mapOf("tertiaryContainer" to s.tertiaryContainer, "onTertiaryContainer" to s.onTertiaryContainer,
            "errorContainer" to s.errorContainer, "onErrorContainer" to s.onErrorContainer, "scrim" to s.scrim)
        Look1Literals.rows.filter { it.n in 42..46 }.forEach { r ->
            assertEquals("row ${r.n} ${r.field} ${if (dark) "dark" else "light"}", Look1Literals.c(if (dark) r.dark else r.light), got.getValue(r.field))
        }
    }

    @Test fun rows42To46_light() = check(false)
    @Test fun rows42To46_dark() = check(true)
}
