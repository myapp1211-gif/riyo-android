package com.riyo.app.domain.mio

import com.riyo.app.domain.mio.recurring.AutopayNotice
import com.riyo.app.domain.mio.recurring.AutopaySuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate

/**
 * Mio MB-2 T-12 (plan R5 section 3; E-10): the owner's N-2 answer (Route B Q8) "remove 2, name 2". Removed: the unused
 * cancellation-wording detector and the unused last-four grouping. Named: the content-hidden skip and the biller test, cited in a
 * KDoc above resolveRows. Dio-unchanged control: the two shared functions' code is byte-identical to the base (recorded below).
 */
class N2WordReadsTest {
    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile
    private val mio = File(root, "com/riyo/app/domain/mio")
    private fun text(f: File) = f.readText().replace("\r", "")
    private fun code(f: File) = text(f).lines().filter { l -> val t = l.trimStart(); !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") }
    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun fields(c: Class<*>) = c.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet()

    @Test fun theCancellationWordingDetectorIsGone_andTheNoticeAndSuggestionCarryNoWords() {
        val src = code(File(mio, "recurring/AutopayEvidence.kt")).joinToString("\n")
        listOf("TURNED_OFF", "turnedOffWording", "revoked", "deactivated", "terminated", "paused").forEach { assertFalse(it, src.contains(it)) }
        assertTrue("no file of domain/mio names the removed field", mio.walkTopDown().filter { it.isFile && it.extension == "kt" }.none { f -> code(f).any { it.contains("turnedOffWording") } })
        // Under Q-12 (1) (a): exactly these four, and the fourth is a day, never words.
        assertEquals(setOf("merchantKey", "name", "day", "announcedDay"), fields(AutopayNotice::class.java))
        assertEquals(LocalDate::class.java, AutopayNotice::class.java.getDeclaredField("announcedDay").type)
        assertEquals(setOf("merchantKey", "name", "day"), fields(AutopaySuggestion::class.java))
    }

    @Test fun theLastFourGroupingIsGone() {
        val hits = mio.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f -> code(f).filter { it.contains("MioAccounts") || it.contains("MioAccountActivity") }.map { "${f.name}: $it" } }.toList()
        assertTrue("still present: $hits", hits.isEmpty())
        assertTrue(runCatching { Class.forName("com.riyo.app.domain.mio.MioAccounts") }.isFailure)
        // BalanceState stays (it is not part of the grouping).
        assertEquals(BalanceState.Unavailable, BalanceState.Unavailable)
    }

    @Test fun theTwoNamedReadsAreStillThere_andTheKdocAboveResolveRowsNamesThem() {
        val gate = text(File(mio, "MioEvidenceGate.kt"))
        assertTrue(gate.contains("if (s.contentHidden || s.isOtp || s.isPromotional) return null"))
        assertTrue(text(File(mio, "MoneySource.kt")).contains("FinancialSemantics.isStrong(e.title, e.text) && (BILLER_SENDER.containsMatchIn(header) || businessStyle(header))"))
        val kdoc = gate.substringBefore("    fun resolveRows(").substringAfterLast("/**")
        listOf("N-2", "remove 2, name 2", "content-hidden placeholder", "unknown app is a biller", "DL-A").forEach { assertTrue(it, kdoc.contains(it)) }
    }

    /** Dio-unchanged control: no code line of FinancialCandidates.from or of MoneySource.kt changes (both serve Dio). Recorded at 180a4dcd. */
    @Test fun dioUnchanged_theSharedFunctionsAreByteIdenticalToTheBase() {
        val lines = text(File(mio, "MioEvidenceGate.kt")).lines()
        val i = lines.indexOfFirst { it.startsWith("    fun from(n: RiyoNotification") }
        val j = (i until lines.size).first { lines[it] == "    }" }
        assertEquals(44, j - i + 1)
        assertEquals("07659df710cdbe0deb3777077c5c6fd6d25489ebae0776b7824424b38231e5b9", sha256(lines.subList(i, j + 1).joinToString("\n")))
        assertEquals("cfd35efa632f0d0f345dce884e16ecc9754e6ea3dd709c9b893df9f124d4796d", sha256(text(File(mio, "MoneySource.kt"))))
    }
}
