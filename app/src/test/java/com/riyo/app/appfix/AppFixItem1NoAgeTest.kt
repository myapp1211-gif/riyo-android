package com.riyo.app.appfix

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** App fixes 25 Nov, item 1 (R-10 a, OD-09 a): no age anywhere on the People screens or in the People domain. */
class AppFixItem1NoAgeTest {
    private val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    @Test fun noAgeWordingOnPeopleScreens() {
        val files = listOf("ui/people", "domain/people").flatMap { d -> main.resolve(d).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
        assertTrue(files.isNotEmpty())
        files.forEach { f ->
            val t = f.readText()
            assertTrue("${f.name} calls ageOn", !Regex("\\bageOn\\b").containsMatchIn(t))
            listOf("\"turns ", " turns \$", "years old").forEach { bad -> assertTrue("${f.name} contains '$bad'", !t.contains(bad)) }
        }
    }
}
