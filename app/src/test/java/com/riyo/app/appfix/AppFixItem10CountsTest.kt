package com.riyo.app.appfix

import com.riyo.app.ui.screens.clearPeopleConfirmText
import org.junit.Assert.assertEquals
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
        assertTrue(t.contains("text = { Text(clearPeopleConfirmText(peopleCounts.first, peopleCounts.second)) }"))
    }

    // P-10c singular (owner-approved by name 25 Nov): a count of one reads "1 person" / "1 moment"; any other number,
    // 0 included, keeps "people" / "moments". Nothing else in the sentence changes.
    @Test fun confirmationSentence_singularOnlyWhenTheCountIsOne() {
        val counts = listOf(0, 1, 2, 5)
        for (n in counts) for (m in counts) {
            val people = if (n == 1) "1 person" else "$n people"
            val moments = if (m == 1) "1 moment" else "$m moments"
            assertEquals(
                "This deletes $people and $moments from this phone. Your contacts themselves are not touched.",
                clearPeopleConfirmText(n, m),
            )
        }
        assertEquals("This deletes 1 person and 1 moment from this phone. Your contacts themselves are not touched.", clearPeopleConfirmText(1, 1))
        assertEquals("This deletes 2 people and 5 moments from this phone. Your contacts themselves are not touched.", clearPeopleConfirmText(2, 5))
        assertEquals("This deletes 0 people and 0 moments from this phone. Your contacts themselves are not touched.", clearPeopleConfirmText(0, 0))
        assertEquals("This deletes 1 person and 0 moments from this phone. Your contacts themselves are not touched.", clearPeopleConfirmText(1, 0))
        assertEquals("This deletes 5 people and 1 moment from this phone. Your contacts themselves are not touched.", clearPeopleConfirmText(5, 1))
    }
}
