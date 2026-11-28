package com.riyo.app.domain.mio.recurring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A22 R1 source scans over the stored stage: Mio never alerts and never acts, no plaintext or network, nothing leaks outside Mio, no
 * sample data, and the records are reachable only from the places that were meant to touch them (ST-47, 52, 79, 85, 89, 103, 104, 106, 110).
 */
class A22BoundaryScanTest {
    private val root: File = File("src/main/java/com/riyo/app").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app").absoluteFile }
    private fun code(f: File) = f.readLines().filter { l -> val t = l.trimStart(); !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") }
    private fun all(): List<File> = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private fun rel(f: File) = f.relativeTo(root).path.replace('\\', '/')

    private val a22Files: List<File> get() =
        all().filter { val p = rel(it); p.startsWith("ui/mio/recurring/") || p.startsWith("domain/mio/recurring/") || p.startsWith("data/repository/MioRecurring") || p.startsWith("data/local/MioRecurring") }

    @Test fun mioNeverAlertsNeverActsAndStoresNothingOutsideItsTables() {
        val banned = listOf("NotificationManager", "NotificationCompat", "AlarmManager", "ReminderAlerts", "RelayPolicy", "RelayPoster", "Intent(", "startActivity", "Uri.parse",
            "http://", "https://", "HttpURLConnection", "OkHttp", "WebView", "SharedPreferences", "openFileOutput", "FileOutputStream", "Log.", "PilotLog", "println(", "Timber")
        val hits = a22Files.flatMap { f -> code(f).filter { l -> banned.any { l.contains(it) } }.map { "${rel(f)}: ${it.trim()}" } }
        assertTrue("A22 code alerts, acts, logs or writes elsewhere: $hits", hits.isEmpty())
    }

    @Test fun theRecordsAreReachedOnlyFromTheFilesMeantToTouchThem() {
        val allowed = setOf(
            "RiyoApplication.kt", "data/repository/Retention.kt", "data/repository/NotificationRepository.kt", "data/local/RiyoDatabase.kt", "data/local/DataInventory.kt",
            "data/local/Daos.kt",
            // Restated at equal strength under the owner's standing build delegation (Master's pin P-04 of the MB-2 plan) (plan R5 section 4; spec S-18 item 8, pack F-10): the Privacy page carries the S-15 and S-16 lines
            // (RecurringStrings). This allow-list line is the only edit to this file: K-012 and every other test stay byte-unchanged.
            "ui/screens/PrivacyCenterScreen.kt",
        )
        val users = all().filter { f ->
            val p = rel(f)
            !(p.startsWith("ui/mio/recurring/") || p.startsWith("domain/mio/recurring/") || p.startsWith("data/repository/MioRecurring") || p.startsWith("data/local/MioRecurring"))
        }.filter { f -> code(f).any { it.contains("mioRecurring") || it.contains("MioRecurringRepository") || it.contains("RecurringStrings") || it.contains("RecurringViews") } }.map { rel(it) }
        assertTrue("A22 records or strings referenced from: ${users.filter { it !in allowed }}", users.all { it in allowed })
        // Nothing the user sees outside Mio can carry a record: Home, Dio, Centre, widget, relay, digest, history, glance builders do not mention them.
        val outside = listOf("ui/screens/HomeScreen.kt", "ui/dio", "domain/engine/Glance.kt", "domain/engine/NotificationCentre.kt", "service/RiyoWidget.kt", "service/RelayPoster.kt", "domain/engine/RelayBundle.kt")
        outside.forEach { p ->
            val f = File(root, p)
            val files = if (f.isDirectory) f.walkTopDown().filter { it.isFile }.toList() else listOf(f).filter { it.exists() }
            files.forEach { assertTrue("$p mentions an A22 record", code(it).none { l -> l.contains("MioRecurring") || l.contains("RecurringRecord") }) }
        }
    }

    @Test fun onlyTheOwnersAnswerAndTheConfirmationOfASuggestionEverWriteAnAutopayStatus() {
        // domain: only OwnerAnswers-free setByOwner and the record builders may name ACTIVE/INACTIVE; the repository passes the owner's choice through.
        val writers = a22Files.filter { rel(it).startsWith("domain/mio/recurring/") || rel(it).startsWith("data/repository/") }
            .filter { f -> code(f).any { Regex("""autopayStatus\s*=\s*AutopayStatus\.(ACTIVE|INACTIVE)""").containsMatchIn(it) } }.map { rel(it) }
        assertEquals("no code writes ACTIVE/INACTIVE as a literal", emptyList<String>(), writers)
    }

    @Test fun noSampleOrSeededRecordExistsInMainCode() {
        val hits = a22Files.flatMap { f -> code(f).filter { Regex("""(?i)netflix|amazon prime|spotify|hotstar|youtube premium""").containsMatchIn(it) }.map { "${rel(f)}: ${it.trim()}" } }
        assertTrue("sample merchants in main: $hits", hits.isEmpty())
        val seeds = all().filter { code(it).any { l -> l.contains("insertRecord(") || l.contains("insertPayment(") } }.map { rel(it) }.filter { it != "data/local/MioRecurringEntities.kt" && it != "data/repository/MioRecurringRepository.kt" }
        assertTrue("records inserted from elsewhere: $seeds", seeds.isEmpty())
    }

    @Test fun theRepositoryHasNoMethodThatDeletesARecordFromRetentionOrFromDeleteHistory() {
        val repo = code(File(root, "data/repository/MioRecurringRepository.kt")).joinToString("\n")
        val deleters = Regex("""suspend fun (\w+)""").findAll(repo).map { it.groupValues[1] }.filter { it.startsWith("remove") || it.startsWith("delete") || it.startsWith("clear") }.toSet()
        assertEquals(setOf("removeRecord", "removeCancelled", "removeAll", "clearDismissals"), deleters)
        // The two shared callers: Retention only sweeps, Delete history does not mention the tables at all.
        assertTrue(code(File(root, "data/repository/Retention.kt")).none { it.contains("removeRecord") || it.contains("removeAll") || it.contains("removeCancelled") })
        val repoNotif = File(root, "data/repository/NotificationRepository.kt").readText()
        val dh = repoNotif.substringAfter("suspend fun deleteAllHistory()").substringBefore("suspend fun forgetBehavior")
        assertTrue("Delete history must not touch the A22 tables", !dh.contains("mioRecurring"))
    }

    /** Mio sweep fix (owner, L2487; MIO_SWEEP_CHECK_2026-11-26 section 6, test 5): A22-29, retention deletes no record and no entry. */
    @Test fun theRetentionSweepDeletesNoRecordAndNoEntry() {
        val deletes = listOf("deleteOrphanPayments", "deletePayment", "deletePaymentsOf", "deleteAllPayments", "deleteRecord", "deleteAllRecords")
        val repo = code(File(root, "data/repository/MioRecurringRepository.kt")).joinToString("\n")
        val head = "suspend fun sweep(existingRowIds: suspend () -> Collection<Long>, today: LocalDate) = db.withTransaction {"
        assertTrue("the sweep is where it was", repo.contains(head))
        val body = repo.substringAfter(head).substringBefore("\n    }")
        assertTrue("sanity: the sweep body was found", body.contains("setEvidenceKey") && body.contains("persistDismissals"))
        deletes.forEach { assertTrue("the sweep calls $it", !body.contains(it)) }
        // Only these are called on the DAO: two counts, the read of every entry, and the key nulling (A22-8); dismissals expire through persistDismissals.
        val daoCalls = Regex("""dao\.(\w+)""").findAll(body).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("keyedPaymentCount", "dismissalCount", "allPayments", "setEvidenceKey"), daoCalls)
        val a22Lines = code(File(root, "data/repository/Retention.kt")).filter { it.contains("recurring") }
        assertTrue("sanity: Retention still calls the sweep", a22Lines.any { it.contains("recurring?.sweep(") })
        a22Lines.forEach { l -> deletes.forEach { assertTrue("Retention.kt: $l", !l.contains(it)) } }
    }
}
