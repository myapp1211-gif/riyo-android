package com.riyo.app.appfix

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * App fixes 25 Nov, item 10 (OD-07 a, Q-10 include, Q-10a a; wording P-10a, P-10b, P-10c approved by name): no counts on the
 * Rio screens; the only count is in the Privacy Center delete confirmation.
 */
class AppFixItem10CountsTest {
    private val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    @Test fun rioScreensShowNoCounts() {
        main.resolve("ui/people").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val t = f.readText()
            listOf("count =", ".size} moments").forEach { bad -> assertFalse("${f.name} contains '$bad'", t.contains(bad)) }
        }
        assertTrue(main.resolve("ui/people/PeopleScreen.kt").readText().contains("\"The year ahead. Next: "))
    }

    @Test fun privacyCenterConfirmationCarriesTheCount_theButtonDoesNot() {
        val t = main.resolve("ui/screens/PrivacyCenterScreen.kt").readText()
        assertTrue(t.contains("Text(\"Clear people and moments\")"))
        assertFalse(t.contains("Clear people and moments ("))
        assertTrue(t.contains("\"This deletes \${peopleCounts.first} people and \${peopleCounts.second} moments from this phone. Your contacts themselves are not touched.\""))
    }
}
