package com.riyo.app.look1

import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.people.MomentTone
import com.riyo.app.ui.components.spaceAccent
import com.riyo.app.ui.lio.LioGreen
import com.riyo.app.ui.people.momentAccent
import com.riyo.app.ui.theme.DarkRiyoColors
import com.riyo.app.ui.theme.LightRiyoColors
import com.riyo.app.ui.theme.LocalRiyoColors
import com.riyo.app.ui.theme.LocalRiyoLook
import com.riyo.app.ui.theme.LocalRiyoTokens
import com.riyo.app.ui.theme.RiyoColors
import com.riyo.app.ui.theme.RiyoExtraColors
import com.riyo.app.ui.theme.RiyoLook
import com.riyo.app.ui.theme.RiyoPalette
import com.riyo.app.ui.theme.RiyoTheme
import com.riyo.app.ui.theme.tint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N1 (plan R3; sheet e.1): the frozen set never moves. Literals written from 180a4dcd (generated from its Tokens.kt, identical
 * to the sheet's a.2 "Today" column; the plan's verify_today.py gives 0 mismatches there).
 */
internal object Look1Frozen {
    class F(val field: String, val light: Long, val dark: Long)
    private fun f(field: String, light: Long, dark: Long) = F(field, light, dark)
    val fields = listOf(
        f("background", 0xFFF9F3E9, 0xFF0E1B1C),
        f("backgroundSecondary", 0xFFF4EDE2, 0xFF122324),
        f("surface", 0xFFFCF8F2, 0xFF16292A),
        f("surfaceElevated", 0xFFFFFBF5, 0xFF1C3233),
        f("surfaceMuted", 0xFFEDE6DB, 0xFF223A3B),
        f("sandContainer", 0xFFFAE8D5, 0xFF3A3024),
        f("aquaContainer", 0xFFD9F0EC, 0xFF1E4446),
        f("divider", 0xFFEBE2D6, 0xFF263D3E),
        f("outline", 0xFFCFC6B8, 0xFF3E5657),
        f("sand", 0xFFF2DBC0, 0xFFE3C9A8),
        f("cream", 0xFFFDF6EB, 0xFFF3EBDD),
        f("aqua", 0xFF74D0CC, 0xFF74D0CC),
        f("teal", 0xFF2E9A98, 0xFF52B5B1),
        f("deepTeal", 0xFF185C5E, 0xFF9FDCD6),
        f("olive", 0xFF80956B, 0xFFA5B88F),
        f("terracotta", 0xFFCC7956, 0xFFD9906E),
        f("coral", 0xFFD86A55, 0xFFE58C78),
        f("brown", 0xFF6B5742, 0xFFC7AE92),
        f("mist", 0xFFDBE2DB, 0xFF8FA09A),
        f("sun", 0xFFF5A451, 0xFFF2A860),
        f("primary", 0xFF1F7F7D, 0xFF74D0CC),
        f("onPrimary", 0xFFFFFFFF, 0xFF0E1B1C),
        f("navSelected", 0xFF116F74, 0xFF74D0CC),
        f("navUnselected", 0xFF8E877D, 0xFF8A9A96),
        f("textPrimary", 0xFF1B2628, 0xFFF3EBDD),
        f("textSecondary", 0xFF535E5F, 0xFFBFC8C3),
        f("textMuted", 0xFF677070, 0xFF94A09C),
        f("textOnPrimary", 0xFFFFFFFF, 0xFF0E1B1C),
        f("attention", 0xFFA85A3A, 0xFFE3A07F),
        f("important", 0xFF185C5E, 0xFF74D0CC),
        f("safety", 0xFFB4533A, 0xFFF08F78),
        f("success", 0xFF5E7A48, 0xFFA5C38D),
        f("warning", 0xFF9A6B2E, 0xFFE7B872),
        f("error", 0xFFB4533A, 0xFFF08F78),
        f("chart", 0xFF2E9A98, 0xFF52B5B1),
        f("chartSoft", 0xFF74D0CC, 0xFF2E6F6E),
        f("chartTrack", 0xFFEFE6D9, 0xFF1E3435),
        f("command", 0xFF0F2B2C, 0xFF081213),
        f("commandEnd", 0xFF17403F, 0xFF10201F),
        f("onCommand", 0xFFF3EBDD, 0xFFF3EBDD),
        f("onCommandMuted", 0xFFB7C8C3, 0xFFA9B8B4),
    )
    val palette = mapOf(
        "Sand" to 0xFFF2DBC0,
        "Cream" to 0xFFFDF6EB,
        "Aqua" to 0xFF74D0CC,
        "Teal" to 0xFF2E9A98,
        "TealDeep" to 0xFF1F7F7D,
        "DeepTeal" to 0xFF185C5E,
        "NavTeal" to 0xFF116F74,
        "Olive" to 0xFF80956B,
        "Terracotta" to 0xFFCC7956,
        "Coral" to 0xFFD86A55,
        "Brown" to 0xFF6B5742,
        "Mist" to 0xFFDBE2DB,
        "Sun" to 0xFFF5A451,
        "WarmWhite" to 0xFFFFFBF5,
        "Black" to 0xFF111111,
    )
    /** Every Material role RiyoColors.toMaterial() sets at 180a4dcd (Theme.kt:28-63), light to dark. */
    val scheme = mapOf(
        "primary" to (0xFF1F7F7D to 0xFF74D0CC),
        "onPrimary" to (0xFFFFFFFF to 0xFF0E1B1C),
        "primaryContainer" to (0xFFD9F0EC to 0xFF1E4446),
        "onPrimaryContainer" to (0xFF185C5E to 0xFFF3EBDD),
        "inversePrimary" to (0xFF74D0CC to 0xFF74D0CC),
        "secondary" to (0xFFCC7956 to 0xFFD9906E),
        "onSecondary" to (0xFFFFFFFF to 0xFF0E1B1C),
        "secondaryContainer" to (0xFFFAE8D5 to 0xFF3A3024),
        "onSecondaryContainer" to (0xFF6B5742 to 0xFFF3EBDD),
        "tertiary" to (0xFF80956B to 0xFFA5B88F),
        "onTertiary" to (0xFFFFFFFF to 0xFF0E1B1C),
        "tertiaryContainer" to (0xFFE6EDDC to 0xFF2C3A24),
        "onTertiaryContainer" to (0xFF3C4A2E to 0xFFF3EBDD),
        "background" to (0xFFF9F3E9 to 0xFF0E1B1C),
        "onBackground" to (0xFF1B2628 to 0xFFF3EBDD),
        "surface" to (0xFFF9F3E9 to 0xFF0E1B1C),
        "onSurface" to (0xFF1B2628 to 0xFFF3EBDD),
        "surfaceVariant" to (0xFFEDE6DB to 0xFF223A3B),
        "onSurfaceVariant" to (0xFF535E5F to 0xFFBFC8C3),
        "surfaceBright" to (0xFFFFFBF5 to 0xFF1C3233),
        "surfaceDim" to (0xFFF4EDE2 to 0xFF122324),
        "surfaceContainerLowest" to (0xFFFFFBF5 to 0xFF1C3233),
        "surfaceContainerLow" to (0xFFFCF8F2 to 0xFF16292A),
        "surfaceContainer" to (0xFFFCF8F2 to 0xFF16292A),
        "surfaceContainerHigh" to (0xFFEDE6DB to 0xFF223A3B),
        "surfaceContainerHighest" to (0xFFEDE6DB to 0xFF223A3B),
        "inverseSurface" to (0xFF1B2628 to 0xFFF3EBDD),
        "inverseOnSurface" to (0xFFFDF6EB to 0xFF0E1B1C),
        "outline" to (0xFFCFC6B8 to 0xFF3E5657),
        "outlineVariant" to (0xFFEBE2D6 to 0xFF263D3E),
        "error" to (0xFFB4533A to 0xFFF08F78),
        "onError" to (0xFFFFFFFF to 0xFF0E1B1C),
        "errorContainer" to (0xFFF8E1D8 to 0xFF4A2A22),
        "onErrorContainer" to (0xFF6E2A1A to 0xFFF3EBDD),
        "scrim" to (0x66101A1BL to 0x66101A1BL),
        "surfaceTint" to (0x00000000L to 0x00000000L),
    )
    /** Tokens.kt's RiyoPalette, LightRiyoColors and DarkRiyoColors blocks (Look1Source.frozenTokenBlocks), recorded on the base 180a4dcd. */
    const val TOKENS_FROZEN_BLOCKS_SHA256 = Look1Recorded.TOKENS_FROZEN_BLOCKS_SHA256
    fun c(v: Long) = Color(v.toInt())
}

class Look1FrozenSetTest {
    private fun field(set: RiyoColors, name: String): Color =
        Color(RiyoColors::class.java.getDeclaredField(name).apply { isAccessible = true }.getLong(set).toULong())

    @Test fun lightAndDarkRiyoColors_everyField_asAt180a4dcd() {
        val names = RiyoColors::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.name != "isDark" }.map { it.name }.toSet()
        assertEquals(41, Look1Frozen.fields.size)
        assertEquals(names, Look1Frozen.fields.map { it.field }.toSet())
        Look1Frozen.fields.forEach { f ->
            assertEquals("${f.field} light", Look1Frozen.c(f.light), field(LightRiyoColors, f.field))
            assertEquals("${f.field} dark", Look1Frozen.c(f.dark), field(DarkRiyoColors, f.field))
        }
        assertTrue(!LightRiyoColors.isDark && DarkRiyoColors.isDark)
    }

    @Test fun riyoPalette_all15() {
        val got = mapOf("Sand" to RiyoPalette.Sand, "Cream" to RiyoPalette.Cream, "Aqua" to RiyoPalette.Aqua, "Teal" to RiyoPalette.Teal,
            "TealDeep" to RiyoPalette.TealDeep, "DeepTeal" to RiyoPalette.DeepTeal, "NavTeal" to RiyoPalette.NavTeal, "Olive" to RiyoPalette.Olive,
            "Terracotta" to RiyoPalette.Terracotta, "Coral" to RiyoPalette.Coral, "Brown" to RiyoPalette.Brown, "Mist" to RiyoPalette.Mist,
            "Sun" to RiyoPalette.Sun, "WarmWhite" to RiyoPalette.WarmWhite, "Black" to RiyoPalette.Black)
        assertEquals(15, Look1Frozen.palette.size)
        assertEquals(Look1Frozen.palette.keys, got.keys)
        Look1Frozen.palette.forEach { (k, v) -> assertEquals(k, Look1Frozen.c(v), got.getValue(k)) }
    }

    @Test fun spaceTints_accents_momentLights_andLioGreen_asToday() {
        val tints = mapOf(Category.FINANCE to 0xFFF5A451, Category.WORK to 0xFF2E9A98, Category.PERSONAL to 0xFFD86A55, Category.SOCIAL to 0xFF80956B,
            Category.SHOPPING to 0xFFCC7956, Category.ENTERTAINMENT to 0xFF185C5E, Category.TRAVEL_DELIVERY to 0xFF74D0CC, Category.CALENDAR to 0xFFD86A55,
            Category.NEWS to 0xFF6B5742, Category.OTHER to 0xFFDBE2DB)
        assertEquals(Category.entries.toSet(), tints.keys)
        tints.forEach { (k, v) -> assertEquals("$k", Look1Frozen.c(v), k.tint()) }
        val accents = mapOf("blue" to 0xFF74D0CC, "green" to 0xFF80956B, "purple" to 0xFF185C5E, "orange" to 0xFFF5A451, "pink" to 0xFFD86A55,
            "red" to 0xFFCC7956, "gray" to 0xFF6B5742, "an-unknown-key" to 0xFF2E9A98)
        accents.forEach { (k, v) -> assertEquals(k, Look1Frozen.c(v), spaceAccent(k)) }
        val moments = mapOf(MomentTone.CELEBRATE to 0xFFF5A451, MomentTone.MARK to 0xFFFF9DB5, MomentTone.REMEMBER to 0xFFC9D6F2, MomentTone.PLAN to 0xFF74D0CC)
        assertEquals(MomentTone.entries.toSet(), moments.keys)
        moments.forEach { (k, v) -> assertEquals("$k", Look1Frozen.c(v), momentAccent(k)) }
        assertEquals(Color(0xFF6FBF8F), LioGreen)
    }

    @Test fun theLookAwareFunctions_underToday_areExactlyTheFrozenOnes() {
        listOf(false, true).forEach { d ->
            Category.entries.forEach { assertEquals("$it $d", it.tint(), it.tint(RiyoLook.TODAY, d)) }
            listOf("blue", "green", "purple", "orange", "pink", "red", "gray", "teal", "", "an-unknown-key").forEach { assertEquals("$it $d", spaceAccent(it), spaceAccent(it, RiyoLook.TODAY, d)) }
            MomentTone.entries.forEach { assertEquals("$it $d", momentAccent(it), momentAccent(it, RiyoLook.TODAY, d)) }
        }
    }

    @Test fun sourceChecks_noiseStaysWritten_andTheFrozenTokenBlocksAreByteForByte180a4dcd() {
        assertTrue(Look1Source.src("ui/theme/Theme.kt").contains("noise = if (dark) tokens.outline else Color(0xFFD5CCBF)"))
        assertEquals(Look1Frozen.TOKENS_FROZEN_BLOCKS_SHA256, Look1Source.sha256(Look1Source.frozenTokenBlocks()))
    }
}

/** N1, Robolectric part: RiyoTheme with no look, and with look = TODAY, gives today's scheme, levels and tokens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class Look1FrozenThemeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Seen(val scheme: ColorScheme, val levels: RiyoExtraColors, val look: RiyoLook, val tokens: RiyoColors)

    private fun read(dark: Boolean, namedToday: Boolean): Seen {
        var s: Seen? = null
        compose.setContent {
            if (namedToday) RiyoTheme(dark = dark, look = RiyoLook.TODAY) { s = Seen(MaterialTheme.colorScheme, LocalRiyoColors.current, LocalRiyoLook.current, LocalRiyoTokens.current) }
            else RiyoTheme(dark = dark) { s = Seen(MaterialTheme.colorScheme, LocalRiyoColors.current, LocalRiyoLook.current, LocalRiyoTokens.current) }
        }
        compose.waitForIdle()
        return s!!
    }

    private fun check(dark: Boolean, namedToday: Boolean) {
        val seen = read(dark, namedToday)
        val s = seen.scheme
        val got = mapOf(
            "primary" to s.primary,
            "onPrimary" to s.onPrimary,
            "primaryContainer" to s.primaryContainer,
            "onPrimaryContainer" to s.onPrimaryContainer,
            "inversePrimary" to s.inversePrimary,
            "secondary" to s.secondary,
            "onSecondary" to s.onSecondary,
            "secondaryContainer" to s.secondaryContainer,
            "onSecondaryContainer" to s.onSecondaryContainer,
            "tertiary" to s.tertiary,
            "onTertiary" to s.onTertiary,
            "tertiaryContainer" to s.tertiaryContainer,
            "onTertiaryContainer" to s.onTertiaryContainer,
            "background" to s.background,
            "onBackground" to s.onBackground,
            "surface" to s.surface,
            "onSurface" to s.onSurface,
            "surfaceVariant" to s.surfaceVariant,
            "onSurfaceVariant" to s.onSurfaceVariant,
            "surfaceBright" to s.surfaceBright,
            "surfaceDim" to s.surfaceDim,
            "surfaceContainerLowest" to s.surfaceContainerLowest,
            "surfaceContainerLow" to s.surfaceContainerLow,
            "surfaceContainer" to s.surfaceContainer,
            "surfaceContainerHigh" to s.surfaceContainerHigh,
            "surfaceContainerHighest" to s.surfaceContainerHighest,
            "inverseSurface" to s.inverseSurface,
            "inverseOnSurface" to s.inverseOnSurface,
            "outline" to s.outline,
            "outlineVariant" to s.outlineVariant,
            "error" to s.error,
            "onError" to s.onError,
            "errorContainer" to s.errorContainer,
            "onErrorContainer" to s.onErrorContainer,
            "scrim" to s.scrim,
            "surfaceTint" to s.surfaceTint,
        )
        assertEquals(Look1Frozen.scheme.keys, got.keys)
        Look1Frozen.scheme.forEach { (k, v) -> assertEquals("$k dark=$dark", Look1Frozen.c(if (dark) v.second else v.first), got.getValue(k)) }
        val t = if (dark) DarkRiyoColors else LightRiyoColors
        assertEquals(t.safety, seen.levels.critical); assertEquals(t.terracotta, seen.levels.important)
        assertEquals(t.teal, seen.levels.normal); assertEquals(t.mist, seen.levels.low)
        assertEquals(if (dark) Color(0xFF3E5657) else Color(0xFFD5CCBF), seen.levels.noise)
        assertEquals(RiyoLook.TODAY, seen.look)
        assertSame(t, seen.tokens)
    }

    @Test fun noLook_light() = check(false, false)
    @Test fun noLook_dark() = check(true, false)
    @Test fun todayNamed_light() = check(false, true)
    @Test fun todayNamed_dark() = check(true, true)
}
