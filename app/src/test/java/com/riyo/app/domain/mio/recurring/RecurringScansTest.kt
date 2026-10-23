package com.riyo.app.domain.mio.recurring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A22 source scans for stage R0: purity, the one config object, copy, no action on a bank, no delivery to Core. */
class RecurringScansTest {
    private val root: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile
    private val pkg = File(root, "com/riyo/app/domain/mio/recurring")
    private val files get() = pkg.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    private fun code(f: File) = f.readLines().filter { l -> val t = l.trimStart(); !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") }
    private val literal = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"")

    @Test fun thePackageIsPureNoAndroidNoStorageNoLogNoClockNoNetwork() {
        val banned = listOf("import android", "import androidx", "import java.io", "import java.net", "import com.riyo.app.data", "import com.riyo.app.ui")
        val calls = listOf("Log.", "Timber", "println(", "System.currentTimeMillis", "LocalDate.now", "Instant.now", "Clock.system", "SharedPreferences", "@Entity", "@Dao", "execSQL", "openFileOutput")
        val hits = files.flatMap { f -> code(f).filter { l -> banned.any { l.trim().startsWith(it) } || calls.any { l.contains(it) } }.map { "${f.name}: ${it.trim()}" } }
        assertTrue("impure: $hits", hits.isEmpty())
    }

    @Test fun theRecurringNumbersLiveOnlyInTheConfigFile() {
        val hits = files.filter { it.name != "RecurringConfig.kt" }.flatMap { f ->
            code(f).map { it.replace(literal, "") }.filter { l -> Regex("""\b(180|200)\b""").containsMatchIn(l) || Regex("""(?i)grace\w*\s*[=:(]\s*\d""").containsMatchIn(l) || Regex("""\b0\.05\b""").containsMatchIn(l) }.map { "${f.name}: ${it.trim()}" }
        }
        assertTrue("literal outside the config: $hits", hits.isEmpty())
        assertEquals(5, RecurringConfig.INITIAL.graceDays); assertEquals(6, RecurringConfig.INITIAL.paymentsKept)
        assertEquals(50, RecurringConfig.INITIAL.maxRecords); assertEquals(200, RecurringConfig.INITIAL.maxDismissals)
        assertEquals(180, RecurringConfig.INITIAL.dismissalDays); assertEquals(0.05, RecurringConfig.INITIAL.amountChangeRelative, 0.0)
    }

    @Test fun noStringAccusesPromisesOrNamesACause() {
        val banned = listOf("forgot", "forgotten", "wasting", "waste", "too many", "too much", "overpaying", "still paying", "cancel now", "you should", "you could save",
            "save money", "cheaper", "will debit", "will be debited", "will be charged", "will charge", "charged you", "missed", "failed", "mio centre", "price", "increase")
        val strings = files.flatMap { f -> code(f).flatMap { l -> literal.findAll(l).map { it.value.lowercase() }.toList() } }
        val hits = strings.flatMap { s -> banned.filter { s.contains(it) } }
        assertTrue("banned wording: $hits", hits.isEmpty())
        // "due" is banned in a prediction line only.
        assertTrue(!RecurringStrings.expected(java.time.LocalDate.of(2026, 11, 23), false).lowercase().contains("due"))
    }

    @Test fun mioNeverActsOnABankOrAPaymentAppAndNeverAlerts() {
        val banned = listOf("Intent", "startActivity", "Uri.", "http", "NotificationManager", "NotificationCompat", "AlarmManager", "ReminderAlerts",
            "RelayPolicy", "domain.engine.Attention", "domain.behaviour", "com.phonepe", "net.one97", "paisa.user", "cancelSubscription", "pause(", "disableAutopay")
        val hits = files.flatMap { f -> code(f).filter { l -> banned.any { l.contains(it) } }.map { "${f.name}: ${it.trim()}" } }
        assertTrue("acts or alerts: $hits", hits.isEmpty())
        assertTrue(RecurringStrings.CANNOT_ACT.startsWith("Riyo can't change or stop"))
    }

    @Test fun noSumAcrossRecordsAndNoRanking() {
        val hits = files.flatMap { f -> code(f).filter { l -> l.contains("sumOf") || l.contains("monthlyCost") || l.contains("totalCost") || l.contains("sortedByDescending { it.amount") }.map { "${f.name}: ${it.trim()}" } }
        assertTrue("sum or ranking: $hits", hits.isEmpty())
    }

    @Test fun theCoreSignalIsReferencedOnlyInsideMio() {
        val outside = root.walkTopDown().filter { it.isFile && it.extension == "kt" && !it.path.replace('\\', '/').contains("/domain/mio/") }
            .filter { it.readText().let { t -> t.contains("MioAttentionSignal") || t.contains("CoreSignal") } }.map { it.name }.toList()
        assertTrue("Core signal referenced outside Mio: $outside", outside.isEmpty())
    }

    @Test fun noFakeProductionDataNoSeededRecords() {
        val hits = files.flatMap { f -> code(f).filter { l -> Regex("""(?i)netflix|amazon prime|spotify|hotstar""").containsMatchIn(l) }.map { "${f.name}: ${it.trim()}" } }
        assertTrue("sample merchant in main code: $hits", hits.isEmpty())
    }
}
