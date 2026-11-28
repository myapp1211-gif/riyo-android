package com.riyo.app.domain.mio.recurring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Mio MB-2 T-07 (plan R5 section 3; spec S-18): source scans for the guards the Route B screens carry. G-3 (nothing of a record
 * outside Mio), G-4 (Mio never alerts or logs), G-13 (Delete history and Retention name no A22 table or deleter), G-16 (Show
 * amounts never saved), O-3 (nothing guarded inside a transaction, every main file that opens one) and G-11 (no configuration
 * literal on a screen; the screens format no money and print no shop name). OQ-10 (Mio's inner routes) is checked with the
 * navigation commit.
 */
class RouteBGuardsTest {
    private val main: File = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile.resolve("com/riyo/app")
    private fun kt(f: File) = if (f.isDirectory) f.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() else listOf(f)

    /** Comments removed, string literals kept (as ReleaseHardeningScanTest.stripComments). */
    private fun stripComments(s: String): String {
        val out = StringBuilder(); var i = 0; val n = s.length
        while (i < n) {
            val c = s[i]
            when {
                s.startsWith("\"\"\"", i) -> { val e = s.indexOf("\"\"\"", i + 3).let { if (it < 0) n - 3 else it }; out.append(s, i, e + 3); i = e + 3 }
                c == '"' -> { var j = i + 1; while (j < n && s[j] != '"' && s[j] != '\n') { if (s[j] == '\\') j++; j++ }; out.append(s, i, minOf(j + 1, n)); i = j + 1 }
                s.startsWith("//", i) -> { while (i < n && s[i] != '\n') i++ }
                s.startsWith("/*", i) -> { var depth = 1; i += 2; while (i < n && depth > 0) { if (s.startsWith("/*", i)) { depth++; i += 2 } else if (s.startsWith("*/", i)) { depth--; i += 2 } else i++ } }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }
    private fun code(f: File) = stripComments(f.readText().replace("\r", ""))
    private val literal = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"")

    // ---------------------------------------------------------------- G-3

    private val markers = Regex("""mio_recurring|MioRecurring|RecurringRecord|RecurringStrings|RecurringViews|MioVisit|RecurringViewModel""")

    @Test fun g3_nothingOfARecordReachesHomeRelayLockScreenWidgetTilesTioMirrorEvidenceDioCentreGlanceOrHistory() {
        val places = mapOf(
            "Home" to listOf("ui/HomeFlow.kt", "ui/HomeUiState.kt", "ui/screens/HomeScreen.kt"),
            "Relay" to listOf("service/RelayPoster.kt", "domain/engine/RelayBundle.kt"),
            "the lock screen and notifications" to listOf("service", "ui/lock"),
            "the widget" to listOf("service/Outside.kt"),
            "Quick Settings tiles" to listOf("service/ModeTileService.kt", "service/ContactsOnlyTileService.kt"),
            "Tio" to listOf("domain/life", "ui/life", "ui/TrioViewModel.kt"),
            "the Life Mirror" to listOf("domain/mirror", "ui/mirror", "ui/MirrorViewModel.kt"),
            "the evidence layer" to listOf("evidence"),
            "sharing" to listOf("ui/BirthdayCardUi.kt"),
            "Dio and the Centre" to listOf("ui/dio"),
            "glance and the notification centre" to listOf("domain/engine/Glance.kt", "domain/engine/NotificationCentre.kt", "domain/engine/CentreModel.kt",
                "domain/engine/ShadeSummary.kt", "ui/screens/NotificationCentreScreen.kt"),
            "History" to listOf("ui/screens/HistoryScreen.kt", "domain/engine/History.kt"),
        )
        var files = 0
        places.forEach { (place, paths) ->
            paths.forEach { p ->
                val f = main.resolve(p)
                assertTrue("$place: $p exists", f.exists())                         // never filtered out: a missing path fails
                kt(f).forEach { files++; assertFalse("$place: ${it.name} names an A22 record", markers.containsMatchIn(code(it))) }
            }
        }
        assertTrue("sanity: the scan read the places ($files)", files > 50)
        // Negative control: a line naming a record is caught.
        assertTrue(markers.containsMatchIn("val r: RecurringRecord = x"))
    }

    // ---------------------------------------------------------------- G-4, G-16, G-11

    private val mioUi get() = kt(main.resolve("ui/mio"))
    private val mioDomain get() = kt(main.resolve("domain/mio/recurring"))

    @Test fun g4_mioNeverAlertsSchedulesStartsOrLogs() {
        val banned = listOf("NotificationManager", "NotificationCompat", "AlarmManager", "WorkManager", "JobScheduler", "Handler(", "postDelayed", "Intent(",
            "startActivity", "PendingIntent", "Log.", "PilotLog", "println(")
        val hits = (mioUi + mioDomain).flatMap { f -> banned.filter { code(f).contains(it) }.map { "${f.name}: $it" } }
        assertTrue("Mio alerts, schedules, starts or logs: $hits", hits.isEmpty())
        assertTrue("sanity", mioUi.size >= 6 && mioDomain.size >= 10)
    }

    @Test fun g16_showAmountsIsNeverSaved() {
        val banned = listOf("rememberSaveable", "SavedStateHandle", "DataStore", "SharedPreferences", "Parcelize", "Bundle", "@Entity", "onSaveInstanceState")
        val hits = mioUi.flatMap { f -> banned.filter { code(f).contains(it) }.map { "${f.name}: $it" } }
        assertTrue("saved state in ui/mio: $hits", hits.isEmpty())
    }

    @Test fun g11_noConfigurationLiteralOnAScreen_andTheScreensFormatNoMoneyAndPrintNoShopName() {
        val screens = mioUi.filter { it.name.contains("Screen") || it.name.endsWith("Sheets.kt") || it.name.endsWith("Forms.kt") }
        assertTrue("sanity: the screen files", screens.map { it.name }.containsAll(listOf("RecurringScreens.kt", "MioHomeScreen.kt", "RecurringSheets.kt", "RecurringForms.kt")))
        screens.forEach { f ->
            val c = code(f).replace(literal, "\"\"")
            assertFalse("${f.name}: a configuration number is a literal", Regex("""(?<![\w.])(50|6|5|200|180)(?![\w.])""").containsMatchIn(c))
            listOf("rupees(", "String.format", "Money.format", ".displayName", "merchantKey").forEach { assertFalse("${f.name}: $it", c.contains(it)) }
            assertFalse("${f.name}: a hand-written colour or size", Regex("""Color\(0x|\b\d+\.dp\b""").containsMatchIn(c))
        }
    }

    // ---------------------------------------------------------------- G-13

    @Test fun g13_deleteHistoryAndRetentionNameNoA22TableOrDeleter() {
        val tokens = listOf("mio_recurring", "mioRecurring", "removeRecord", "removeAll", "removeCancelled", "deleteAllRecords", "deleteAllPayments", "deletePaymentsOf", "deleteRecord")
        val repo = code(main.resolve("data/repository/NotificationRepository.kt"))
        val body = repo.substringAfter("suspend fun deleteAllHistory()").substringBefore("suspend fun forgetBehavior")
        assertTrue("sanity: the body was found", body.contains("clearCandidates()") && body.contains("withTransaction"))
        tokens.forEach { assertFalse("Delete history names $it", body.contains(it)) }
        val retention = code(main.resolve("data/repository/Retention.kt"))
        tokens.filter { it.startsWith("remove") || it.startsWith("delete") || it == "mio_recurring" }.forEach { assertFalse("Retention names $it", retention.contains(it)) }
    }

    // ---------------------------------------------------------------- OQ-10 a (with the navigation commit)

    /** No other route or link into Mio (OQ-10 a): main sources only; test sources name the constants by design. */
    @Test fun oq10_onlyUiMioAndRiyoAppNameMiosInnerRoutes_andOnlyUiMioNavigatesToThem() {
        val names = Regex("""\b(MIO_SUBSCRIPTIONS|MIO_AUTOPAY|MIO_RECORD|MIO_ADD|MIO_PAYMENT|MIO_EDIT|mioRecord\(|mioAdd\(|mioPayment\(|mioEdit\()|"mio/""")
        fun rel(f: File) = f.relativeTo(main).path.replace('\\', '/')
        val naming = kt(main).filter { names.containsMatchIn(code(it)) }.map { rel(it) }
        assertTrue("sanity: the constants exist and mioGraph names them", naming.containsAll(listOf("ui/RiyoApp.kt", "ui/mio/recurring/MioHomeScreen.kt")))
        val allowedNaming = setOf("ui/RiyoApp.kt", "ui/RiyoLookRoutes.kt")
        assertEquals("Mio's inner routes named outside ui/mio", emptyList<String>(), naming.filter { !it.startsWith("ui/mio/") && it !in allowedNaming })
        val navigating = kt(main).filter { Regex("""\.(to|external|tab)\(\s*Routes\.(mio\w*\(|MIO_)""").containsMatchIn(code(it)) }.map { rel(it) }
        assertEquals("navigates into Mio's inner pages from outside ui/mio", emptyList<String>(), navigating.filter { !it.startsWith("ui/mio/") && it != "ui/RiyoApp.kt" })
    }

    // ---------------------------------------------------------------- O-3 (E-2)

    private val guarded = listOf("attachObserved", "reconcile", "suggestions", "dismiss", "removeCancelled", "ensureQiKeysTried", "onStored",
        "confirmSuggestion", "confirmAutopay", "createByHand", "addPaymentByHand", "applyOwnerAnswer", "markQuestionShown", "setAutopayStatus", "edit",
        "confirmInterval", "removeRecord", "removeAll")

    /** Every `withTransaction {` block's text (braces matched), in [src]. */
    private fun blocks(src: String): List<String> {
        val out = ArrayList<String>()
        Regex("""withTransaction(<[^>]*>)?\s*\{""").findAll(src).forEach { m ->
            var depth = 0; var i = m.range.last
            val start = i
            while (i < src.length) {
                when (src[i]) { '{' -> depth++; '}' -> { depth--; if (depth == 0) break } }
                i++
            }
            out += src.substring(start, minOf(i + 1, src.length))
        }
        return out
    }

    private fun violations(src: String, bare: Boolean): List<String> = blocks(src.replace(literal, "\"\"")).flatMap { b ->
        guarded.filter { g -> Regex("""(mioRecurring|recurring|mioRecurringIngest)\??\.$g\(""").containsMatchIn(b) || (bare && Regex("""(?<![.\w])$g\(""").containsMatchIn(b)) }
    }

    @Test fun o3_nothingGuardedIsCalledInsideATransaction_inEveryMainFileThatOpensOne() {
        val files = kt(main).filter { code(it).contains("withTransaction") }
        assertTrue("sanity: the files are found by the test itself (${files.size})", files.size >= 10)
        listOf("MioRecurringRepository.kt", "Retention.kt", "NotificationRepository.kt").forEach { n ->
            assertTrue("sanity: blocks in $n", blocks(code(files.single { it.name == n })).isNotEmpty())
        }
        files.forEach { f ->
            val v = violations(code(f), bare = f.name == "MioRecurringRepository.kt")
            assertEquals("${f.name}: guarded calls inside a transaction", emptyList<String>(), v)
        }
        // Negative controls: a fixture with a guarded call inside a block must fail, on a receiver and bare.
        assertEquals(listOf("attachObserved"), violations("suspend fun x() = db.withTransaction { mioRecurring.attachObserved(e, d) }", bare = false))
        assertEquals(listOf("ensureQiKeysTried"), violations("suspend fun y() = db.withTransaction {\n ensureQiKeysTried()\n save(r) }", bare = true))
    }
}
