package com.riyo.app.evidence

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.BlindPeriodEntity
import com.riyo.app.data.local.EvidenceOutboxEntity
import com.riyo.app.data.local.EvidenceTriggers
import com.riyo.app.data.local.LedgerEventEntity
import com.riyo.app.data.local.LioMemoryEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.UsageDayEntity
import com.riyo.app.data.local.UsageSessionEntity
import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.data.repository.EvidenceRepository
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.service.EraseEverything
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

/**
 * Phase 2A on a real Room database with the outbox triggers (docs/PHASE2A_PLAN.md; Freeze §26 2A exit, §28). Synthetic data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EvidenceRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val HOUR = 3_600_000L
    private val DAY = 24 * HOUR
    private var now = System.currentTimeMillis()
    private var retention = 7
    private var dioOn = true
    private var fioOn = true

    private fun open(name: String? = null): RiyoDatabase = (if (name == null) Room.inMemoryDatabaseBuilder(context, RiyoDatabase::class.java)
        else Room.databaseBuilder(context, RiyoDatabase::class.java, File(tmp.root, name).path)).allowMainThreadQueries().build()
        .also { EvidenceTriggers.install(it.openHelper.writableDatabase) }

    private var db = open()
    @After fun close() = db.close()

    private fun layer(d: RiyoDatabase = db) = EvidenceRepository(d, retentionDays = { retention }, dioPermitted = { dioOn }, fioPermitted = { fioOn }, zone = { zone })
    private fun notifications(d: RiyoDatabase = db) = NotificationRepository(d, settings = { RiyoSettings(processingEnabled = true) })
    private fun raw(key: String, minutesAgo: Long, title: String = "Asha", text: String = "Rs 4,500 sent to Asha Verma, call 9876543210") =
        RawNotification(key, "com.whatsapp", "WhatsApp", title, text, sender = "Asha Verma", postedAt = now - minutesAgo * 60_000L)

    private suspend fun allText(d: RiyoDatabase = db): String {
        val c = d.openHelper.readableDatabase
        val out = StringBuilder()
        for (t in listOf("evidence_items", "coverage_intervals", "coverage_transitions", "evidence_links", "evidence_outbox", "consent_registry"))
            c.query("SELECT * FROM $t").use { cur -> while (cur.moveToNext()) for (i in 0 until cur.columnCount) out.append(runCatching { cur.getString(i) }.getOrNull()).append('|') }
        return out.toString()
    }

    // ------------------------------------------------------------------ outbox + triggers

    @Test fun aSourceWrite_queuesItsWorkInTheSameTransaction_andProcessingEmptiesTheQueue() = runBlocking {
        notifications().ingest(raw("k1", 90))
        assertEquals("the trigger queued the unit with the fact", 1, db.evidence().pending())
        val l = layer()
        l.processDue(now)
        assertEquals("finished work is deleted at once (owner D3)", 0, db.evidence().pending())
        val s = l.readActive(EvidenceType.NOTIFICATION_SUMMARY, 0, Long.MAX_VALUE).single()
        assertEquals("received=1;surfaced=1;keptQuiet=0".split(';').toSet(), s.summary.split(';').toSet().let { it })
    }

    /** Device finding (0.38.0): work for the current hour was deleted before its window finished, so it never published. */
    @Test fun currentHourWork_staysQueuedUntilItsWindowEnds_thenPublishes() = runBlocking {
        notifications().ingest(raw("k1", 0))
        val l = layer()
        l.processDue(now)
        val window = EvidenceProducers.windowOf(now, zone)
        assertEquals("nothing published for an unfinished window", 0, l.readActive(EvidenceType.NOTIFICATION_SUMMARY, window.start, window.end).size)
        assertEquals("but the work is kept, not dropped", 1, db.evidence().pending())
        assertEquals("deferral is not a failure", 0, db.evidence().due(Long.MAX_VALUE, 10).single().attempts)
        l.processDue(window.end + 1)
        assertEquals(1, l.readActive(EvidenceType.NOTIFICATION_SUMMARY, window.start, window.end).size)
        l.processDue(window.end + HOUR + 1)                                     // the unit's UTC hour may also touch the next local window
        assertEquals(0, db.evidence().pending())
        val incremental = db.evidence().active().map { "${it.id}|${it.fingerprint}" }.sorted()
        l.rebuild(window.end + 1)
        assertEquals("incremental == rebuild once the window is finished", incremental, db.evidence().active().filter { it.type == EvidenceType.NOTIFICATION_SUMMARY.name }.map { "${it.id}|${it.fingerprint}" }.sorted())
    }

    /** Found by the gate (time-of-day dependent): a new fact must wake a unit that only waits for its window to end. */
    @Test fun aNewWrite_wakesAUnitWaitingForItsWindow_butNeverOneBackingOff() = runBlocking {
        val repo = notifications()
        repo.ingest(raw("k1", 30))
        val key = "dio:notif:${(now - 30 * 60_000L) / HOUR}"
        db.evidence().deferUntil(key, now + HOUR)                                // waiting for an unfinished window
        assertTrue(db.evidence().due(now, 10).isEmpty())
        repo.ingest(raw("k2", 30))                                               // a new fact for the same unit
        assertEquals("woken", listOf(key), db.evidence().due(now, 10).map { it.workKey })
        db.evidence().retryLater(key, now + HOUR, "SyntheticFailure")            // now it is backing off after a failure
        repo.ingest(raw("k3", 30))
        assertTrue("a failing unit keeps its backoff", db.evidence().due(now, 10).isEmpty())
        assertEquals(1, db.evidence().pending())
    }

    @Test fun aSecondWriteToAQueuedUnit_neverFailsThePhase1Write() = runBlocking {
        // A fixed clock, not the real one: k1 (90 min ago) and k2 (89 min ago) must fall in the same UTC hour, because the
        // outbox unit of a notification is its UTC hour. With the real clock, a run in UTC minute 29 (IST minute 59) put them
        // in two units, so 3 were pending, not 2. At 22:45 IST (17:15 UTC), k1 is 15:45 UTC and k2 15:46 UTC: one UTC hour.
        now = LocalDate.of(2026, 11, 25).atTime(22, 45).atZone(zone).toInstant().toEpochMilli()
        val repo = notifications()
        repo.ingest(raw("k1", 90)); repo.ingest(raw("k2", 89))                   // same hour unit, still queued
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "", start = now - HOUR, end = now - HOUR, kind = "UNLOCK")))
        db.usage().insertSessions(listOf(UsageSessionEntity(packageName = "", start = now - HOUR + 1, end = now - HOUR + 1, kind = "UNLOCK")))
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM notifications").use { it.moveToFirst(); assertEquals(2, it.getInt(0)) }
        assertEquals(2, db.evidence().pending())
    }

    @Test fun aNotificationWithTextNameAndAmount_yieldsEvidenceWithNoneOfThem() = runBlocking {
        notifications().ingest(raw("k1", 90))
        layer().run { reconcile(now); processDue(now) }
        val text = allText()
        listOf("Asha", "Verma", "4,500", "Rs ").forEach { assertFalse("'$it' leaked into the layer", text.contains(it)) }
        // A number leaks only as a number of its own: digits inside a clock-derived timestamp (1791945000000) or a hex ID
        // are not the amount. Matching them made this test fail whenever the current time happened to contain "4500".
        listOf("4500", "9876543210").forEach { n ->
            assertFalse("'$n' leaked into the layer", Regex("(?<![0-9A-Fa-f])$n(?![0-9A-Fa-f])").containsMatchIn(text))
        }
    }

    @Test fun theNumberCheckStillCatchesARealLeak_andIgnoresTimestamps() {
        fun leaks(n: String, text: String) = Regex("(?<![0-9A-Fa-f])$n(?![0-9A-Fa-f])").containsMatchIn(text)
        assertTrue(leaks("4500", "amount=4500;")); assertTrue(leaks("4500", "Rs.4500 paid")); assertTrue(leaks("9876543210", "+91 9876543210"))
        assertFalse(leaks("4500", "|1791945000000|")); assertFalse(leaks("4500", "ev:283efb4500da")); assertFalse(leaks("9876543210", "19876543210"))
    }

    @Test fun replayIsIdempotent_andAChangedSourceSupersedes() = runBlocking {
        // A fixed clock, not the real one: k1 (90 min ago) and k2 (89 min ago) must fall in the same local hour, because
        // notification summaries are grouped by local-hour window. With the real clock, a run in minute 29 of a local hour
        // split them and failed (25 Nov 2026, 22:29:46 IST). At 22:45 IST, k1 is 21:15 and k2 21:16: one finished local hour.
        now = LocalDate.of(2026, 11, 25).atTime(22, 45).atZone(zone).toInstant().toEpochMilli()
        val repo = notifications()
        repo.ingest(raw("k1", 90))
        val l = layer()
        l.processDue(now)
        val id = l.readActive(EvidenceType.NOTIFICATION_SUMMARY, 0, Long.MAX_VALUE).single().id
        db.evidence().enqueue(EvidenceOutboxEntity("dio:notif:${(now - 90 * 60_000L) / HOUR}", "DIO_NOTIF", now, nextAttemptAt = 0))
        l.processDue(now); l.reconcile(now)
        assertEquals("replay adds no version", 1, db.evidence().latest(id)!!.version)
        repo.ingest(raw("k2", 89, text = "second"))
        l.processDue(now)
        val latest = db.evidence().latest(id)!!
        assertEquals(2, latest.version); assertEquals("ACTIVE", latest.lifecycle)
        assertEquals(1, l.readActive(EvidenceType.NOTIFICATION_SUMMARY, 0, Long.MAX_VALUE).size)
    }

    @Test fun processDeath_queuedWorkSurvives_andRecoveryGivesTheSameFinalState() = runBlocking {
        db.close()
        db = open("death.db")
        notifications().ingest(raw("k1", 90))
        db.close()                                                               // killed before any processing
        db = open("death.db")
        assertEquals("durable across process death", 1, db.evidence().pending())
        layer().processDue(now)
        val after = layer().readActive(EvidenceType.NOTIFICATION_SUMMARY, 0, Long.MAX_VALUE).map { it.id to it.fingerprint }
        layer().rebuild(now)
        assertEquals("recovery == rebuild", after, layer().readActive(EvidenceType.NOTIFICATION_SUMMARY, 0, Long.MAX_VALUE).map { it.id to it.fingerprint })
    }

    @Test fun failingWork_isRetriedBounded_thenDropped_andPublishesNothingPartial() = runBlocking {
        db.evidence().enqueue(EvidenceOutboxEntity("dio:notif:not-a-number", "DIO_NOTIF", now, nextAttemptAt = 0))
        val l = layer()
        l.processDue(now)
        val w = db.evidence().due(Long.MAX_VALUE, 10).single()
        assertEquals(1, w.attempts); assertEquals("class name only, never data", "NumberFormatException", w.lastError)
        assertEquals(0, db.evidence().active().size)
        repeat(EvidenceRepository.MAX_ATTEMPTS) { l.processDue(Long.MAX_VALUE / 2) }
        assertEquals("bounded: dropped (reconciliation repairs)", 0, db.evidence().pending())
    }

    // ------------------------------------------------------------------ rebuild, drift

    @Test fun rebuild_equalsIncremental() = runBlocking {
        seedEverything()
        val l = layer()
        l.processDue(now)
        val incremental = db.evidence().active().map { "${it.id}|${it.fingerprint}" }.sorted()
        l.rebuild(now)
        assertEquals(incremental, db.evidence().active().map { "${it.id}|${it.fingerprint}" }.sorted())
        assertTrue(incremental.isNotEmpty())
    }

    @Test fun drift_isDetectedAndRepaired() = runBlocking {
        seedEverything()
        val l = layer()
        l.reconcile(now)
        val before = db.evidence().active().map { it.id }.toSet()
        val victim = before.first()
        db.evidence().deleteItem(victim)                                        // drift: a record went missing
        val r = l.reconcile(now)
        assertEquals(1, r.added)
        assertEquals(before, db.evidence().active().map { it.id }.toSet())
    }

    // ------------------------------------------------------------------ deletion, revocation, links

    @Test fun aDeletedMoment_leavesNothing_andItsStatementLinkBecomesUnavailable() = runBlocking {
        val m = db.lio().insertMemory(moment(manual = true))
        val l = layer()
        l.processDue(now)
        val ev = l.readActive(EvidenceType.LIFE_MOMENT, 0, Long.MAX_VALUE).single()
        val link = l.linkDerivedFrom("statement:test", listOf(ev.id), now)!!
        db.lio().deleteMemory(m)
        l.processDue(now)
        assertNull("no dated tombstone left behind", db.evidence().latest(ev.id))
        assertEquals("a statement never outlives its evidence", "UNAVAILABLE", db.evidence().link(link)!!.state)
        assertEquals("explainable in Diagnostics", mapOf("UNAVAILABLE" to 1), l.diagnostics(now).links)
        l.reconcile(now)
        assertNull("deletion survives replay", db.evidence().latest(ev.id))
    }

    @Test fun revocation_purgesTheScope_blocksReads_andSurvivesReplay() = runBlocking {
        seedEverything()
        val l = layer()
        l.reconcile(now)
        assertTrue(l.readActive(EvidenceType.ATTENTION_WINDOW, 0, Long.MAX_VALUE).isNotEmpty())
        l.revoke(Consent.COLLECT_FIO, now)
        assertEquals(0, db.evidence().activeIn(Domain.FIO.name).size)
        db.evidence().enqueue(EvidenceOutboxEntity("fio:usage", "FIO_USAGE", now, nextAttemptAt = 0))
        l.processDue(now)
        assertTrue("revocation survives replay", db.evidence().activeIn(Domain.FIO.name).isEmpty())
        assertTrue(l.readActive(EvidenceType.QUIET_PERIOD, 0, Long.MAX_VALUE).isEmpty())
    }

    @Test fun location_cannotBeGranted_andNoPlaceStayEverExists() = runBlocking {
        db.lio().insertMemory(moment(manual = false, evidence = "time at a place · calendar event"))
        val l = layer()
        l.reconcile(now); l.processDue(now)
        assertFalse(l.grant(Consent.COLLECT_LOCATION, now))
        assertFalse(db.evidence().consents().single { it.scope == Consent.COLLECT_LOCATION }.granted)
        assertEquals(0, db.evidence().countActive(EvidenceType.PLACE_STAY.name))
        assertEquals("a moment confirmed from a place prompt is not indexed", 0, db.evidence().countActive(EvidenceType.LIFE_MOMENT.name))
    }

    // ------------------------------------------------------------------ retention, per-check, Erase

    @Test fun nothingOutlivesItsSource_andTheNewestTransitionIsKept() = runBlocking {
        notifications().ingest(raw("k1", 90))
        val l = layer()
        l.reconcile(now)
        assertEquals(1, db.evidence().countActive(EvidenceType.NOTIFICATION_SUMMARY.name))
        retention = 1
        l.runRetention(now + 2 * DAY)
        assertEquals("notification-derived evidence goes with notification content", 0, db.evidence().countActive(EvidenceType.NOTIFICATION_SUMMARY.name))
        assertEquals(1, db.evidence().transitions(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS).size)
        l.runRetention(now + 400 * DAY)
        assertTrue("the current state survives", db.evidence().transitions(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS).isNotEmpty())
        assertTrue("coverage goes with its source", db.evidence().coverage(Domain.DIO.name).none { it.end < now + 400 * DAY - DAY })
    }

    @Test fun noDurablePerCheckRecords() = runBlocking {
        seedEverything(unlocks = 40)
        layer().reconcile(now)
        val windows = db.evidence().activeIn(Domain.FIO.name).filter { it.type == EvidenceType.ATTENTION_WINDOW.name }
        assertTrue("one row per hour, not per check", windows.size <= 24 * 15)
        assertTrue(windows.any { w -> w.summary.split(';').any { it.startsWith("checks=") && it.removePrefix("checks=").toLong() > 1 } })
        assertTrue(db.evidence().active().none { it.type == "PHONE_CHECK" })
    }

    @Test fun eraseEverything_leavesNoPhase2Rows() = runBlocking {
        seedEverything()
        layer().run { reconcile(now); processDue(now) }
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "prefs.preferences_pb") }
        val report = EraseEverything(context, db, SettingsRepository(context, store), relay = null, deleteDatabaseFiles = { emptyList() }).run()
        assertTrue(report.remaining.joinToString(), report.ok)
        assertEquals("", allText())
    }

    @Test fun unobservedTime_isNeverQuiet() = runBlocking {
        seedEverything()
        layer().reconcile(now - 6 * HOUR)                                       // 2A began observing six hours ago
        db.visibility().insertPeriod(BlindPeriodEntity(start = now - 5 * HOUR, end = now - 3 * HOUR, reason = "UNEXPLAINED"))
        fioOn = false                                                           // Usage access revoked now
        val l = layer()
        l.reconcile(now)
        val quiet = l.readActive(EvidenceType.QUIET_PERIOD, 0, Long.MAX_VALUE)
        val fioCov = db.evidence().coverage(Domain.FIO.name).map { CoverageInterval(Domain.FIO, it.source, it.start, it.end, CoverageState.valueOf(it.state), it.reason, RetentionClass.USAGE_SESSIONS) }
        quiet.forEach { q -> assertEquals(CoverageState.COVERED, CoverageRules.stateOver(fioCov, q.start, q.end)) }
        assertTrue(db.evidence().coverage(Domain.DIO.name).any { it.state == "NOT_OBSERVED" })
    }

    /** Device finding (0.38.1): Usage access off then on left no NOT_PERMITTED record, because nothing sampled the state while off. */
    @Test fun usageAccessOffThenOn_isNotPermittedForExactlyThatStretch_andNeverQuiet() = runBlocking {
        seedEverything()
        val l = layer()
        l.reconcile(now - 3 * HOUR)
        fioOn = false; l.checkPermissions(now - 2 * HOUR)                         // Android reported the switch-off
        fioOn = true; l.checkPermissions(now - HOUR)                              // and the switch-on
        l.checkPermissions(now - HOUR + 60_000L)                                  // no change: nothing new recorded
        assertEquals(3, db.evidence().transitions(Domain.FIO.name, CoverageRules.SOURCE_USAGE).size)
        l.reconcile(now)
        val off = db.evidence().coverage(Domain.FIO.name).filter { it.state == "NOT_PERMITTED" }
        assertEquals(listOf((now - 2 * HOUR) to (now - HOUR)), off.map { it.start to it.end })
        listOf(EvidenceType.ATTENTION_WINDOW, EvidenceType.QUIET_PERIOD).forEach { t ->
            assertTrue("$t inside the stretch", l.readActive(t, now - 2 * HOUR, now - HOUR).none { it.start >= now - 2 * HOUR && it.end <= now - HOUR })
        }
        assertTrue("losing Android access is not a consent revocation", l.readActive(EvidenceType.ATTENTION_WINDOW, 0, now - 3 * HOUR).isNotEmpty())
        assertEquals("explainable: each permission change listed with its time", listOf("phase2_start", "not_permitted", "permitted"), l.diagnostics(now).transitions.getValue(Domain.FIO).map { it.substringAfterLast(' ') })
    }

    // ------------------------------------------------------------------ fixtures

    private fun moment(manual: Boolean, evidence: String = "") = LioMemoryEntity(start = now - 3 * HOUR, end = now - 2 * HOUR, placeKey = null,
        placeLabel = "Home", experienceType = "OTHER", category = null, valueTags = "", rating = null, repeatIntent = null, notes = "dinner with Asha",
        evidenceSummary = evidence, confirmationSource = if (manual) "MANUAL" else "PROMPT_YES", phoneActiveMin = 12, unlocks = 3,
        createdAt = now, updatedAt = now)

    private suspend fun seedEverything(unlocks: Int = 6) {
        notifications().run { ingest(raw("k1", 300)); ingest(raw("k2", 200)); ingest(raw("k3", 100)) }
        db.ledger().insertEvent(LedgerEventEntity(kind = "RIDE", stage = "RIDE_BOOKED", packageName = "com.olacabs", appName = "Ola",
            startedAt = now - 6 * HOUR, updatedAt = now - 5 * HOUR, updates = 2, done = true, memberIds = ""))
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        listOf(today.minusDays(1), today).forEach { d ->
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            db.usage().upsertDay(UsageDayEntity(d.toString(), 0, 0, 0, measuredFrom = start, complete = d != today, updatedAt = now))
        }
        val base = now - 20 * HOUR
        db.usage().insertSessions(
            listOf(UsageSessionEntity(packageName = "com.whatsapp", start = base, end = base + 10 * 60_000L, kind = "APP"),
                UsageSessionEntity(packageName = "", start = base, end = base + 15 * 60_000L, kind = "SCREEN"),
                UsageSessionEntity(packageName = "", start = base + 3 * HOUR, end = base + 3 * HOUR + 5 * 60_000L, kind = "SCREEN")) +
                (0 until unlocks).map { UsageSessionEntity(packageName = "", start = base + it * 60_000L, end = base + it * 60_000L, kind = "UNLOCK") })
        db.lio().insertMemory(moment(manual = true))
    }

    @Suppress("unused") private fun day(d: LocalDate) = d
}
