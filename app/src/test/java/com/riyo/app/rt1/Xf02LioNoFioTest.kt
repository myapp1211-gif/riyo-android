package com.riyo.app.rt1

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.InMemoryPreferencesStore
import com.riyo.app.data.RepoFixture
import com.riyo.app.data.local.LioMemoryEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.BehaviourRepository
import com.riyo.app.data.repository.LioRepository
import com.riyo.app.domain.lio.CandidateEngine
import com.riyo.app.domain.lio.ConfirmationSource
import com.riyo.app.domain.lio.ExperienceType
import com.riyo.app.domain.lio.LioHistory
import com.riyo.app.domain.lio.LioPrefs
import com.riyo.app.domain.lio.PaymentSignal
import com.riyo.app.domain.lio.ScreenSpan
import com.riyo.app.domain.lio.SignalType
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * XF-02: Lio stops reading Fio (owner's direction A a, B a, C yes; XF-Q1 yes).
 *
 * HOW TO READ: every `..._failsAtBase` test fails at the base acf4b9d8 (Lio still read Fio's screen and unlock periods,
 * made quiet-stretch evidence and stored two phone numbers on a Moment) and passes after XF-02. `control_...` tests pass at
 * both. All of them compile at the base: they use only names that exist there.
 *
 * Fio's own rows are seeded as on a phone with Behaviour measurement on; at the base they made a 2h 25m quiet stretch
 * (18:40 to 21:05) around a 19:40 payment, with 3 active minutes and 2 unlocks inside it.
 * Synthetic merchant and bank names only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Xf02LioNoFioTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.now(zone).minusDays(1)
    private fun at(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), InMemoryPreferencesStore())
    private val lio = LioRepository(f.db, settings, { f.all() }, { _, _ -> emptyList() })

    private suspend fun payAtTwentyToEight() = f.repo.ingest(RawNotification("pay1940", "com.synthetic.bank", "Synthetic Bank", "Transaction alert",
        "Rs.350.00 paid to LANTERN COFFEE HOUSE via UPI. Ref 000000000000", postedAt = at(19, 40)))

    private suspend fun fioRows() {
        val screen = BehaviourRepository.KIND_SCREEN
        val unlock = BehaviourRepository.KIND_UNLOCK
        f.db.usage().insertSessions(listOf(
            UsageSessionEntity(packageName = "", start = at(18, 20), end = at(18, 40), kind = screen),
            UsageSessionEntity(packageName = "", start = at(19, 38), end = at(19, 41), kind = screen),
            UsageSessionEntity(packageName = "", start = at(20, 10), end = at(20, 10), kind = unlock),
            UsageSessionEntity(packageName = "", start = at(20, 40), end = at(20, 40), kind = unlock),
            UsageSessionEntity(packageName = "", start = at(21, 5), end = at(21, 30), kind = screen),
        ))
    }

    /** Lio on, the payment, Fio's rows, one scan: exactly one open question. */
    private suspend fun oneOpenCandidate() = run {
        settings.setLio(enabled = true)
        payAtTwentyToEight()
        fioRows()
        assertEquals("precondition: one candidate was found", 1, lio.scan(now = at(23, 0)))
        lio.observeOpen().first().single()
    }

    // ------------------------------------------------------------------ the two phone numbers on a new Moment (XF-Q1)

    @Test fun aNewMomentStoresNullPhoneNumbers_notZero_failsAtBase() = runBlocking {
        val c = oneOpenCandidate()
        val id = lio.confirm(c.id, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES, now = at(23, 5))!!
        val row = f.db.lio().memory(id)!!
        assertNull("phoneActiveMin is stored as null (missing), never a number; was ${row.phoneActiveMin}", row.phoneActiveMin)
        assertNull("unlocks is stored as null (missing), never a number; was ${row.unlocks}", row.unlocks)
    }

    // ------------------------------------------------------------------ no quiet-stretch (PHONE_IDLE) evidence

    @Test fun theScanProducesNoQuietStretchEvidence_failsAtBase() = runBlocking {
        val c = oneOpenCandidate()
        assertTrue("no quiet-stretch evidence on the candidate", c.evidence.none { it.type == SignalType.PHONE_IDLE })
        assertFalse("none stored either", f.db.lio().candidate(c.id)!!.evidence.contains(SignalType.PHONE_IDLE.name))
        assertEquals("the window is the payment's own time, not widened by Fio's rows", at(19, 40), c.start)
        assertEquals(at(19, 40), c.end)
    }

    @Test fun theEngineIgnoresScreenPeriodsEvenWithTheStoredSwitchOn_failsAtBase() {
        val spans = listOf(
            ScreenSpan(at(18, 20), at(18, 40)), ScreenSpan(at(19, 38), at(19, 41)),
            ScreenSpan(at(20, 10), at(20, 10), unlock = true), ScreenSpan(at(21, 5), at(21, 30)),
        )
        val c = CandidateEngine.detect(listOf(PaymentSignal(at(19, 40), "LANTERN COFFEE HOUSE", "Synthetic Bank")), spans, emptyList(),
            LioHistory(emptyList(), emptyList()), LioPrefs(enabled = true, phoneIdle = true), at(23, 0), zone, "salt").single()
        assertTrue("no quiet-stretch evidence", c.evidence.none { it.type == SignalType.PHONE_IDLE })
        assertEquals(at(19, 40), c.start); assertEquals(at(19, 40), c.end)
    }

    // ------------------------------------------------------------------ source scans

    private val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }

    /** Lio's own code: its domain, its repository, its view model and its screens. */
    private fun lioCode(): List<File> =
        (root.resolve("domain/lio").listFiles()!!.toList() + root.resolve("ui/lio").listFiles()!!.toList() +
            listOf(root.resolve("data/repository/LioRepository.kt"), root.resolve("ui/LioViewModel.kt")))
            .filter { it.isFile && it.extension == "kt" }

    @Test fun lioCodeReadsNoUsageRowsOrSpans_failsAtBase() {
        val fioReads = listOf(
            Regex("""\.usage\(\)"""),                 // Fio's usage tables
            Regex("""\bKIND_(SCREEN|UNLOCK)\b"""),     // its screen and unlock rows
            Regex("""\bsessionsBetween\b"""),
            Regex("""\bUsageSession"""),
            Regex("""\bidleAround\b"""),               // the quiet-stretch reader
            Regex("""srio:usage"""),                   // the quiet-stretch evidence's source
            Regex("""\bPresence\b"""),                 // the phone numbers worked out for a Moment
            Regex("""phone was active for about"""),   // and their sentence
        )
        val files = lioCode()
        assertTrue("precondition: Lio's files were found", files.any { it.name == "LioEngine.kt" } && files.any { it.name == "LioRepository.kt" })
        val offenders = files.flatMap { f -> val t = f.readText(); fioReads.filter { it.containsMatchIn(t) }.map { "${f.name} (${it.pattern})" } }
        assertEquals(emptyList<String>(), offenders)
    }

    @Test fun theQuietStretchesRowIsGoneFromTheLioScreen_failsAtBase() {
        assertFalse("the row", root.resolve("ui/lio/LioScreen.kt").readText().contains("Quiet stretches on your phone"))
        assertFalse("and the view model's switch for it", Regex("""\bidle\b|\blioIdle\b""").containsMatchIn(root.resolve("ui/LioViewModel.kt").readText()))
    }

    /** Owner's A a: the stored key stays until the registry owner acts. */
    @Test fun control_theStoredQuietStretchKeyStays_passesAtBase() {
        assertTrue(root.resolve("data/prefs/SettingsRepository.kt").readText().contains("booleanPreferencesKey(\"lio_idle\")"))
        assertTrue(root.resolve("data/local/DataInventory.kt").readText().contains("\"lio_idle\""))
    }

    // ------------------------------------------------------------------ owner's B a: past Moments keep their numbers

    @Test fun control_numbersOnPastMomentsAreLeftAsTheyAre_passesAtBase() = runBlocking {
        val past = f.db.lio().insertMemory(LioMemoryEntity(start = at(9, 0), end = at(10, 0), placeKey = "k", placeLabel = "Synthetic Place",
            experienceType = ExperienceType.OTHER.name, category = null, valueTags = "", rating = null, repeatIntent = null, notes = null,
            evidenceSummary = "a payment notification", confirmationSource = ConfirmationSource.PROMPT_YES.name, phoneActiveMin = 12, unlocks = 3,
            createdAt = at(10, 0), updatedAt = at(10, 0)))
        val c = oneOpenCandidate()
        lio.confirm(c.id, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES, now = at(23, 5))!!
        val row = f.db.lio().memory(past)!!
        assertEquals(12, row.phoneActiveMin); assertEquals(3, row.unlocks)
    }
}
