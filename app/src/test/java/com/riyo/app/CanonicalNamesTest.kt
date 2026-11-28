package com.riyo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Contract v1.6: Dio · Fio · Lio · Mio · Rio · Tio are the only names users see; Mio and Rio are locked and read nothing. */
class CanonicalNamesTest {
    private val root = listOf(File("src/main"), File("app/src/main")).first { it.exists() }
    private fun sources() = root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.toList()

    @Test fun noUserFacingSpioSrioTrio() {
        val literal = Regex("\"[^\"\\n]*\\b(Spio|Srio|Trio)\\b[^\"\\n]*\"")
        val hits = sources().flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (literal.containsMatchIn(l)) "${f.name}:${i + 1}" else null } }
        assertTrue("old names in user-facing text: $hits", hits.isEmpty())
    }

    @Test fun bottomBarIsTheSevenCanonicalPeers_homeInTheMiddle() {
        val app = sources().first { it.name == "RiyoApp.kt" }.readText()
        val bar = app.substringAfter("private val topLevel = listOf(").substringBefore("\n)")
        val labels = Regex("RiyoNavItem\\([^,]+, \"([^\"]+)\"").findAll(bar).map { it.groupValues[1] }.toList()
        // Restated in the Look 2 build (Look 2 plan R5 P-01; the owner's Look 2 approval line, sha256 8d37eb6d80e8f776...: visible
        // DIO … TIO and Home, OC-09 (a); spoken Dio … Tio, OC-10 (a)): the visible labels exactly, and the spoken names exactly.
        assertEquals(listOf("DIO", "FIO", "LIO", "Home", "MIO", "RIO", "TIO"), labels)
        val spoken = Regex("spoken = \"([^\"]+)\"").findAll(bar).map { it.groupValues[1] }.toList()
        assertEquals(listOf("Dio", "Fio", "Lio", "Home", "Mio", "Rio", "Tio"), spoken)
    }

    @Test fun lockedWorldsReadNoDataAndShowNoNumbersOrMoney() {
        val src = sources().first { it.name == "LockedWorldScreen.kt" }.readText()
        listOf("Repository", "viewModel", "ViewModel", "container", "Dao", "collectAsState", "₹", "Rs.", "INR", "balance")
            .forEach { assertFalse("LockedWorldScreen must not touch $it", src.contains(it)) }
        val shown = Regex("\"([^\"]*)\"").findAll(src).map { it.groupValues[1] }.filterNot { it == "mio" || it == "rio" }.toList()
        assertTrue(shown.joinToString(), shown.none { s -> s.any(Char::isDigit) })
        assertTrue(src.contains("UNDER CONSTRUCTION"))
    }
}
