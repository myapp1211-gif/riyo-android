package com.riyo.app.appfix

import com.riyo.app.domain.people.MomentView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** App fixes 25 Nov, item 3 (OD-10 a as settled by Master): no durations ("12 years tomorrow") on any surface. */
class AppFixItem3NoDurationsTest {
    private val main = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    @Test fun noDurationWordingOnAnySurface() {
        assertFalse("MomentView carries no duration", MomentView::class.java.declaredFields.any { it.name == "years" })
        val files = listOf("ui/people", "domain/people").flatMap { d -> main.resolve(d).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() } +
            main.resolve("ui/screens").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.isNotEmpty())
        files.forEach { f ->
            val t = f.readText()
            listOf("yearsOn", ".years?", ".years)", "v.years", "\"years\"", "== 1) \"year\"", " years tomorrow", " years today").forEach { bad ->
                assertFalse("${f.name} contains '$bad'", t.contains(bad))
            }
        }
    }
}
