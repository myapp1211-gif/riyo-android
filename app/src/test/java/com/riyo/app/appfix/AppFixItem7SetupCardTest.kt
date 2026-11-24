package com.riyo.app.appfix

import com.riyo.app.ui.screens.SETUP_FILE_NOTE
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * App fixes 25 Nov, item 7 (Q-7 7a and 7b): the setup card says the file is not encrypted and that people and chat rules
 * are not included; the inventory comment names the setup file. The note's wording is PROPOSED (not approved).
 */
class AppFixItem7SetupCardTest {
    private val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    @Test fun setupCardSaysTheFileIsNotEncrypted() {
        assertTrue(SETUP_FILE_NOTE.contains("not encrypted"))
        assertTrue(SETUP_FILE_NOTE.contains("not included"))
        assertFalse("no claim that the file holds people or chat names", SETUP_FILE_NOTE.contains("includes the names"))
        val settings = main.resolve("ui/screens/SettingsScreen.kt").readText()
        assertTrue("the card shows the note", settings.contains("SETUP_FILE_NOTE"))
        assertTrue("the note is marked PROPOSED", settings.lines().any { it.contains("const val SETUP_FILE_NOTE") && it.contains("PROPOSED wording, owner approval pending") })
        val inventory = main.resolve("data/local/DataInventory.kt").readText().substringBefore("object DataInventory")
        assertTrue("the inventory comment names the setup file", inventory.contains("riyo-setup.json"))
    }
}
