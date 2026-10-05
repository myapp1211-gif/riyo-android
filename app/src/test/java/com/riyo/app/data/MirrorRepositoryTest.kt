package com.riyo.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyo.app.data.local.CoverageIntervalEntity
import com.riyo.app.data.local.CoverageTransitionEntity
import com.riyo.app.data.local.EvidenceItemEntity
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.EvidenceRepository
import com.riyo.app.data.repository.MirrorRepository
import com.riyo.app.domain.mirror.MirrorLexicon
import com.riyo.app.domain.mirror.MirrorTemplate
import com.riyo.app.domain.mirror.MirrorWeek
import com.riyo.app.evidence.Consent
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.CoverageState
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.EvidenceProducers
import com.riyo.app.evidence.EvidenceRecord
import com.riyo.app.evidence.EvidenceSchema
import com.riyo.app.evidence.RetentionClass
import com.riyo.app.service.EraseEverything
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** 2C-1 technical exit criteria on a real Room database with the 2A layer (Freeze §26). Synthetic evidence only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MirrorRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), RiyoDatabase::class.java)
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val ist = ZoneId.of("Asia/Kolkata")
    private val w1 = MirrorWeek(LocalDate.of(2026, 9, 28), ist)
    private val w2 = MirrorWeek(LocalDate.of(2026, 10, 5), ist)
    private val afterW2 = w2.end + 7 * 3_600_000L
    private var db = newDb()
    private fun newDb() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RiyoDatabase::class.java).allowMainThreadQueries().build()
        .also { EvidenceTriggers.install(it.openHelper.writableDatabase) }
    private fun layer(d: RiyoDatabase = db) = EvidenceRepository(d, retentionDays = { 30 }, dioPermitted = { true }, fioPermitted = { true }, zone = { ist })
    private fun mirror(d: RiyoDatabase = db) = MirrorRepository(d, layer(d), zone = { ist })
    @After fun close() = db.close()

    private fun EvidenceRecord.row() = EvidenceItemEntity(id, 1, schemaVersion, EvidenceSchema.RULE_VERSION, domain.name, type.name, subjectRef, start, end,
        offsetMinutes, observedAt, confidence.name, provenance.name, sourceKind?.name, basisRefs.joinToString(";"), consentScope, sensitivity.name,
        retention.name, expiresAt, summary.toSortedMap().entries.joinToString(";") { "${it.key}=${it.value}" }, EvidenceSchema.fingerprint(this), "ACTIVE", null, null, observedAt)

    /** A fully observed week whose notifications make C1 fire: Tuesday 6 an hour, Saturday 2, other days 3. */
    private suspend fun seed(d: RiyoDatabase, w: MirrorWeek, perHour: (Int) -> Int = { day -> when (day) { 1 -> 6; 5 -> 2; else -> 3 } }) {
        val ev = d.evidence()
        if (ev.transitions(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS).isEmpty())
            ev.insertTransition(CoverageTransitionEntity(domain = "DIO", source = CoverageRules.SOURCE_NOTIFICATIONS, at = w1.start - 86_400_000L,
                permitted = true, reason = "phase2_start", retention = RetentionClass.NOTIFICATION_CONTENT.name, expiresAt = null))
        listOf(Domain.DIO to CoverageRules.SOURCE_NOTIFICATIONS, Domain.FIO to CoverageRules.SOURCE_USAGE).forEach { (dom, src) ->
            ev.insertCoverage(listOf(CoverageIntervalEntity(domain = dom.name, source = src, start = w.start, end = w.end, state = CoverageState.COVERED.name,
                reason = "t", retention = RetentionClass.USAGE_SESSIONS.name, expiresAt = null, ruleVersion = 1, computedAt = w.start)))
        }
        val facts = w.days.flatMapIndexed { i, day -> w.hours(day).flatMap { h -> (1..perHour(i)).map { EvidenceProducers.NotificationFact("com.synthetic", h.start + it * 1000L, false) } } }
        EvidenceProducers.notificationSummaries(facts, ist, 30, w.end).forEach { ev.insertItem(it.row()) }
    }
    private suspend fun opened(m: MirrorRepository = mirror(), monday: LocalDate? = null, now: Long = afterW2) =
        (m.open(monday, now) as MirrorRepository.Opened.Week).view
    private fun count(t: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $t").use { it.moveToFirst(); it.getInt(0) }

    @Test fun firstWeekPending_beforeAnyCompleteWeek() = runBlocking {
        assertEquals("no observation at all", MirrorRepository.Opened.FirstWeekPending, mirror().open(now = afterW2))
        seed(db, w1)
        assertEquals("week 1 not yet settled", MirrorRepository.Opened.FirstWeekPending, mirror().open(now = w1.end + 3_600_000L))
        assertTrue(mirror().open(now = w1.end + 7 * 3_600_000L) is MirrorRepository.Opened.Week)
    }

    @Test fun generation_isLinkedToEvidence_pinned_andIdempotent() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1)
        val v = opened(monday = w1.monday)
        val c1 = v.statements.single { it.template == "C1" }
        assertEquals("Riyo saw the most notifications per hour on Tuesday (6.0 an hour) and the fewest on Saturday (2.0 an hour).", c1.text)
        assertNotNull(c1.linkId); assertTrue(layer().linkLive(c1.linkId!!))
        assertEquals(1, db.mirror().week(w1.monday.toString())!!.paramsVersion)
        assertEquals("every statement maps to stored evidence", c1.evidenceIds.split(';').toSet(), c1.evidenceIds.split(';').filter { db.evidence().latest(it) != null }.toSet())
        val again = opened(monday = w1.monday); val third = opened(mirror(), w1.monday)                // re-open + a fresh instance (restart)
        assertEquals(v.statements, again.statements); assertEquals(v.statements, third.statements)
        assertEquals("replay adds nothing", v.statements.size, count("mirror_statements"))
        v.statements.forEach { assertTrue(MirrorLexicon.violations(it.text).isEmpty()) }
    }

    @Test fun deterministic_acrossIndependentDatabases() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1)
        val a = opened(monday = w1.monday).statements.map { it.id to it.text }
        val other = newDb(); try {
            layer(other).ensureConsent(afterW2); seed(other, w1)
            assertEquals(a, opened(mirror(other), w1.monday).statements.map { it.id to it.text })
        } finally { other.close() }
    }

    @Test fun expiredEvidence_removesTheStatement_andTheWeekSaysSo() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1)
        val c1 = opened(monday = w1.monday).statements.single { it.template == "C1" }
        db.evidence().deleteItem(c1.evidenceIds.split(';').first())                // retention removed a record it rests on
        layer().runRetention(afterW2)
        val v = opened(monday = w1.monday)
        assertTrue(v.statements.none { it.template == "C1" })
        assertTrue("M2b line", v.evidenceExpired)
        assertNull(db.mirror().statement(c1.id))
    }

    @Test fun revocation_removesStatements_andNothingRegeneratesWithoutConsent() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1)
        assertTrue(opened(monday = w1.monday).statements.isNotEmpty())
        layer().revoke(Consent.COLLECT_DIO, afterW2)
        assertTrue(opened(monday = w1.monday).statements.isEmpty())
        seed(db, w2)
        assertTrue("a new week cannot use revoked evidence", opened(monday = w2.monday).statements.none { MirrorTemplate.valueOf(it.template).domain == Domain.DIO })
    }

    @Test fun everyStatement_staysInsideItsOwnDomain_noBridge() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1)
        opened(monday = w1.monday).statements.forEach { s ->
            val domains = s.evidenceIds.split(';').map { db.evidence().latest(it)!!.domain }.toSet()
            assertEquals(setOf(MirrorTemplate.valueOf(s.template).domain.name), domains)
        }
    }

    @Test fun notTrue_hides_persists_switchesOffAfterTwoWeeks_andCanBeReEnabled() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1); seed(db, w2)
        val s1 = opened(monday = w1.monday).statements.single { it.template == "C1" }
        mirror().notTrue(s1.id, afterW2)
        assertTrue("hidden after restart (new instance)", opened(mirror(), w1.monday).statements.none { it.id == s1.id })
        assertTrue(mirror().observeSwitchedOff().first().isEmpty())
        val s2 = opened(monday = w2.monday).statements.single { it.template == "C1" }
        mirror().notTrue(s2.id, afterW2)
        assertEquals(listOf(MirrorTemplate.C1), mirror().observeSwitchedOff().first())
        val w3 = MirrorWeek(LocalDate.of(2026, 10, 12), ist); seed(db, w3)
        val after3 = w3.end + 7 * 3_600_000L
        assertTrue("switched off for new weeks", opened(monday = w3.monday, now = after3).statements.none { it.template == "C1" })
        mirror().reEnable(MirrorTemplate.C1)
        assertTrue(mirror().observeSwitchedOff().first().isEmpty())
        val w4 = MirrorWeek(LocalDate.of(2026, 10, 19), ist); seed(db, w4)
        assertTrue("back after re-enable", opened(monday = w4.monday, now = w4.end + 7 * 3_600_000L).statements.any { it.template == "C1" })
    }

    @Test fun note_isKeptAndShownBack_blankClearsIt() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1)
        mirror().setNote(w1.monday, "  Synthetic note  ")
        assertEquals("Synthetic note", opened(monday = w1.monday).note)
        mirror().setNote(w1.monday, "   "); assertNull(opened(monday = w1.monday).note)
    }

    @Test fun navigation_previousAndNext_withinAvailableWeeks() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1); seed(db, w2)
        val latest = opened()
        assertEquals(w2.monday, latest.week.monday); assertEquals(w1.monday, latest.previous); assertNull(latest.next)
        assertNull("nothing before the first complete week", opened(monday = w1.monday).previous)
    }

    @Test fun eraseEverything_removesAllMirrorData() = runBlocking {
        layer().ensureConsent(afterW2); seed(db, w1)
        val s = opened(monday = w1.monday).statements.first()
        mirror().notTrue(s.id, afterW2); mirror().setNote(w1.monday, "Synthetic")
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "erase.preferences_pb") }
        assertTrue(EraseEverything(context, db, SettingsRepository(context, store), relay = null, deleteDatabaseFiles = { emptyList() }).run().ok)
        listOf("mirror_weeks", "mirror_statements", "mirror_not_true", "mirror_template_off", "mirror_notes").forEach { assertEquals(it, 0, count(it)) }
    }

    @Test fun migration19to20_addsOnlyEmptyMirrorTables() {
        helper.createDatabase("mirror-mig.db", 19).close()
        helper.runMigrationsAndValidate("mirror-mig.db", 20, true, RiyoDatabase.MIGRATION_19_20).use { d ->
            listOf("mirror_weeks", "mirror_statements", "mirror_not_true", "mirror_template_off", "mirror_notes").forEach { t ->
                d.query("SELECT COUNT(*) FROM $t").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
            }
        }
    }

    /** Freeze §22 / B7 / §29: nothing reads notes or Moment text; nothing on Home knows the Mirror; nothing pushes. */
    @Test fun staticChecks_notesNeverRead_noHomeIndicator_noPush() {
        val root = listOf(File("src/main/java/com/riyo/app"), File("app/src/main/java/com/riyo/app")).first { it.isDirectory }
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        /** Code only: comment lines and trailing // comments are not code paths. */
        fun File.code() = readLines().filterNot { it.trimStart().let { l -> l.startsWith("*") || l.startsWith("/*") || l.startsWith("//") } }
            .joinToString("\n") { it.substringBefore(" // ") }
        fun rel(f: File) = f.relativeTo(root).invariantSeparatorsPath
        val noteReaders = files.filter { Regex("""\bnote\(|MirrorNoteEntity|mirror_notes|\.note\b""").containsMatchIn(it.code()) }.map(::rel)
            .filter { it.contains("mirror", ignoreCase = true) || it.contains("Mirror") }
        assertTrue(noteReaders.all { it in setOf("data/local/MirrorEntities.kt", "data/repository/MirrorRepository.kt", "ui/mirror/MirrorScreen.kt", "ui/MirrorViewModel.kt") })
        val engine = files.filter { rel(it).startsWith("domain/mirror/") }
        engine.forEach { f -> assertFalse("${rel(f)} reads user text", Regex("""\.notes\b|\.title\b|\.labels\b|\bnote\b""").containsMatchIn(f.code())) }
        val home = files.filter { rel(it).startsWith("ui/screens/Home") || rel(it).startsWith("domain/engine/Home") || rel(it).contains("Relay") || rel(it).contains("Widget") }
        home.forEach { f -> assertFalse("${rel(f)} mentions the Mirror", Regex("""mirror|MirrorRepository|Your week""", RegexOption.IGNORE_CASE).containsMatchIn(f.code())) }
        files.filter { rel(it).contains("mirror", ignoreCase = true) }.forEach { f ->
            assertFalse("${rel(f)} posts notifications", Regex("""NotificationManager|NotificationCompat|AlarmManager|WorkManager""").containsMatchIn(f.code()))
        }
        // Lexicon lint (M6) over every text the Mirror screen and its Learned entry can show.
        val shown = listOf("ui/mirror/MirrorScreen.kt", "ui/screens/LearnedScreen.kt").map { root.resolve(it).code() }
            .flatMap { Regex("\"([^\"\\\\]|\\\\.)*\"").findAll(it).map { m -> m.value } }
        assertTrue(shown.size > 10)
        shown.forEach { s -> assertTrue("$s → ${MirrorLexicon.violations(s)}", MirrorLexicon.violations(s).isEmpty()) }
    }
}
