package com.riyo.app.ui

import android.graphics.Bitmap
import com.riyo.app.ui.design.DayPart
import com.riyo.app.ui.design.RiyoGlyphs
import com.riyo.app.ui.design.ValleyState
import com.riyo.app.ui.design.renderValley
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Gate 8: the approved Home Valley (docs/design/home-valley) and the meaning-based signs. The scene follows only the
 * local clock through Home's existing DayPart; nothing about the user is read.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeValleyTest {
    private val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    @Test fun theClockIsHomesExistingDayPart_unchanged_andMapsToTheThreeScenes() {
        // Home's existing boundaries (RiyoSky.DayPart), not new ones.
        assertEquals(DayPart.NIGHT, DayPart.of(4.99f)); assertEquals(DayPart.DAWN, DayPart.of(5f)); assertEquals(DayPart.DAWN, DayPart.of(7.99f))
        assertEquals(DayPart.DAY, DayPart.of(8f)); assertEquals(DayPart.DAY, DayPart.of(17.49f)); assertEquals(DayPart.DUSK, DayPart.of(17.5f))
        assertEquals(DayPart.DUSK, DayPart.of(19.99f)); assertEquals(DayPart.NIGHT, DayPart.of(20f))
        // Owner decision: dawn = sunrise, day + dusk = afternoon, night = night.
        assertEquals(ValleyState.NIGHT, ValleyState.of(4.5f)); assertEquals(ValleyState.SUNRISE, ValleyState.of(5f)); assertEquals(ValleyState.SUNRISE, ValleyState.of(7.9f))
        assertEquals(ValleyState.AFTERNOON, ValleyState.of(8f)); assertEquals(ValleyState.AFTERNOON, ValleyState.of(18.5f)); assertEquals(ValleyState.NIGHT, ValleyState.of(20f))
        assertEquals(ValleyState.NIGHT, ValleyState.of(23.9f))
    }

    @Test fun sleepOnShowsOnlyAtNight_andOnlyWhenTheUsersSleepModeIsOn() {
        assertTrue(ValleyState.showsSleepOn(23f, sleepModeOn = true))
        assertFalse("never inferred from the hour", ValleyState.showsSleepOn(23f, sleepModeOn = false))
        assertFalse("never by day", ValleyState.showsSleepOn(14f, sleepModeOn = true))
        assertFalse(ValleyState.showsSleepOn(6f, sleepModeOn = true))
        val home = main.resolve("ui/screens/HomeScreen.kt").readText()
        assertTrue("from the user's own mode", home.contains("sleepOn = ui.mode == com.riyo.app.domain.model.AttentionMode.SLEEP"))
    }

    @Test fun theThreeScenesRender_deterministically_andLookLikeTheirTimeOfDay() {
        fun luminance(b: Bitmap): Double {
            var sum = 0.0; var n = 0
            for (y in 0 until b.height step 4) for (x in 0 until b.width step 4) {
                val p = b.getPixel(x, y); sum += 0.2126 * ((p shr 16) and 255) + 0.7152 * ((p shr 8) and 255) + 0.0722 * (p and 255); n++
            }
            return sum / n
        }
        val w = 540; val h = (540 / 1.75f).toInt()        // half size: enough to judge, light on memory
        val out = File("build/valley").apply { mkdirs() }
        val lum = ValleyState.entries.associateWith { s ->
            val a = renderValley(s, w, h); val b = renderValley(s, w, h)
            assertTrue("$s is the same valley every time", a.sameAs(b))
            runCatching { out.resolve("valley-${s.name.lowercase()}.png").outputStream().use { a.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            luminance(a).also { a.recycle(); b.recycle() }
        }
        assertTrue("night is darker than afternoon", lum.getValue(ValleyState.NIGHT) < lum.getValue(ValleyState.AFTERNOON) - 40)
        assertTrue("night is darker than sunrise", lum.getValue(ValleyState.NIGHT) < lum.getValue(ValleyState.SUNRISE) - 40)
    }

    @Test fun theWorldSignsAreTheApprovedOnes() {
        val approved = mapOf(
            RiyoGlyphs.Home to "M5.5 21V11.5a6.5 6.5 0 0 1 13 0V21",
            RiyoGlyphs.Spaces to "M12 2.8c4.6 3 6.9 6.6 6.9 10.1",                   // Dio, one leaf
            RiyoGlyphs.Srio to "M7.4 13.5a4.6 4.6 0 0 1 9.2 0",                      // Fio, the still reflection
            RiyoGlyphs.Lio to "M3.8 12.5c0 4.4 3.7 7.7 8.2 7.7s8.2-3.3 8.2-7.7",     // cupped hands
            RiyoGlyphs.Mio to "M12 5.6v2.8",                                         // a coin into still water
            RiyoGlyphs.Tree to "M12 12.1V16M3.5 16h17",                              // Tio, roots answer branches
        )
        approved.forEach { (g, d) -> assertTrue("${g.name} draws the approved sign", g.layers.any { it.d == d || it.d.startsWith(d) }) }
        val nav = main.resolve("ui/RiyoApp.kt").readText()
        // Restated in the Look 2 build (Look 2 plan R5 P-02): on the bar the owner's Look 2 approval line (sha256 8d37eb6d80e8f776...,
        // OC-11 (a)) replaces the Gate 8 world signs and, separately, Rio's Gate 8 icon with the preview's Lucide wallet and users.
        // The signs above stay on Home's Valley, Dio, Fio, Tio and the Centre.
        assertTrue(nav.contains("RiyoNavItem(Routes.MIO, \"MIO\", com.riyo.app.ui.design.RiyoLucide.Wallet, spoken = \"Mio\")"))
        assertTrue("Rio's bar icon is the Lucide users (the owner's Look 2 line)", nav.contains("RiyoNavItem(Routes.RIO, \"RIO\", com.riyo.app.ui.design.RiyoLucide.Users, spoken = \"Rio\")"))
    }

    @Test fun theValleyReadsNothingAboutTheUser_andChangesNoData() {
        val valley = main.resolve("ui/design/ValleyScene.kt").readText()
        listOf("com.riyo.app.domain", "com.riyo.app.data", "Repository", "settings", "AttentionMode").forEach { assertFalse("the Valley reads $it", valley.contains(it)) }
        val schemas = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }.resolve("com.riyo.app.data.local.RiyoDatabase")
        // Gate 8 added no migration (it shipped on v27). P3-G1 (RIO Relationship Suggestions) later added v28; capture S4
        // (the content-free capture_class_days table) added v29.
        // Version-agnostic (was: the newest schema is 29): Gate 8 added no migration; later versions belong to later branches in MERGE ORDER
        // (A22 added the Mio tables). The newest exported schema is the database version, and 29 (capture S4) is still there.
        val versions = schemas.listFiles()!!.mapNotNull { it.nameWithoutExtension.toIntOrNull() }
        assertEquals("the newest exported schema is the database version", com.riyo.app.data.local.RIYO_DB_VERSION, versions.max())
        assertTrue("v28 is P3-G1 and v29 is capture S4, both exported", versions.containsAll(listOf(28, 29)))
    }
}
