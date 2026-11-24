package com.riyo.app.appfix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * App fixes 25 Nov, item 6 (Q-6 6b; wording P-6 approved by name): the Settings row that opens the attention profile is
 * named after that screen and sits under "Digital life"; there is no "Moments & people" row and no Settings row for Rio.
 */
class AppFixItem6SettingsRowTest {
    private val src = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        .resolve("ui/screens/SettingsScreen.kt").readText()

    @Test fun settingsRowsNameTheScreenTheyOpen() {
        val rows = src.lines().filter { it.contains("nav.to(Routes.PROFILE)") }
        assertEquals("one row opens the attention profile", 1, rows.size)
        assertTrue(rows.single(), rows.single().contains("\"Your attention profile\", \"What you've told Riyo about people, chats and apps\""))
        assertFalse(src.contains("Moments & people"))
        val digital = src.indexOf("RiyoSectionHeader(\"Digital life\")"); val real = src.indexOf("RiyoSectionHeader(\"Real life\")")
        val row = src.indexOf(rows.single().trim())
        assertTrue("the row sits under Digital life", digital in 0 until row && row < real)
        assertFalse("no Settings row for Rio", src.contains("nav.tab(Routes.RIO)"))
    }
}
