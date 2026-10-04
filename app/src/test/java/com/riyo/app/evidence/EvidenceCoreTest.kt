package com.riyo.app.evidence

import com.riyo.app.evidence.EvidenceProducers.HOUR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Phase 2A pure rules (docs/PHASE2A_PLAN.md §13–14; Freeze §9, §10, §13). */
class EvidenceCoreTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 10, 5, h, m, 0, 0, ist).toInstant().toEpochMilli()
    private val now = at(23, 59)

    // ------------------------------------------------------------------ coverage

    @Test fun precedence_isTheFrozenOrder_andCoveredOnlyWhenNothingElse() {
        assertEquals(CoverageState.NOT_PERMITTED, CoverageState.reported(listOf(CoverageState.COVERED, CoverageState.NOT_OBSERVED, CoverageState.NOT_PERMITTED)))
        assertEquals(CoverageState.SOURCE_UNAVAILABLE, CoverageState.reported(listOf(CoverageState.NOT_OBSERVED, CoverageState.SOURCE_UNAVAILABLE, CoverageState.UNKNOWN)))
        assertEquals(CoverageState.NOT_OBSERVED, CoverageState.reported(listOf(CoverageState.DELAYED, CoverageState.NOT_OBSERVED)))
        assertEquals(CoverageState.DELAYED, CoverageState.reported(listOf(CoverageState.DELAYED, CoverageState.UNKNOWN, CoverageState.COVERED)))
        assertEquals(CoverageState.COVERED, CoverageState.reported(listOf(CoverageState.COVERED)))
        assertEquals("no record at all is UNKNOWN", CoverageState.UNKNOWN, CoverageState.reported(emptyList()))
    }

    @Test fun anyPartWithoutARecord_makesTheWholeSpanUnknown_neverCovered() {
        val c = listOf(CoverageInterval(Domain.FIO, "usage_stats", at(9), at(10), CoverageState.COVERED, "x", RetentionClass.USAGE_SESSIONS))
        assertEquals(CoverageState.COVERED, CoverageRules.stateOver(c, at(9), at(10)))
        assertEquals(CoverageState.UNKNOWN, CoverageRules.stateOver(c, at(9), at(11)))
        assertEquals(CoverageState.UNKNOWN, CoverageRules.stateOver(c, at(12), at(13)))
    }

    @Test fun dio_blindPeriodsAreNotObserved_pausedIsNotPermitted_beforeTheFirstRecordIsUnknown() {
        val cov = CoverageRules.dio(
            firstAliveAt = at(8),
            blind = listOf(CoverageRules.Gap(at(10), at(11), "UNEXPLAINED")),
            transitions = listOf(CoverageRules.Transition(at(8), true, "phase2_start"), CoverageRules.Transition(at(14), false, "not_permitted"), CoverageRules.Transition(at(15), true, "permitted")),
            now = at(16),
        )
        assertEquals(CoverageState.COVERED, CoverageRules.stateOver(cov, at(8), at(10)))
        assertEquals(CoverageState.NOT_OBSERVED, CoverageRules.stateOver(cov, at(10), at(11)))
        assertEquals(CoverageState.NOT_PERMITTED, CoverageRules.stateOver(cov, at(14), at(15)))
        assertEquals(CoverageState.COVERED, CoverageRules.stateOver(cov, at(15), at(16)))
        assertEquals("before Riyo's first record", CoverageState.UNKNOWN, CoverageRules.stateOver(cov, at(7), at(8)))
        // A paused span overlapping a blind period reports NOT_PERMITTED (precedence), and pieces never overlap.
        val sorted = cov.sortedBy { it.start }
        sorted.zipWithNext().forEach { (a, b) -> assertTrue(a.end <= b.start) }
    }

    @Test fun fio_onlyMeasuredTimeIsCovered_andRevokedAccessIsNotPermitted() {
        val cov = CoverageRules.fio(measured = listOf(at(6)..at(12)), failures = emptyList(),
            transitions = listOf(CoverageRules.Transition(at(9), false, "not_permitted"), CoverageRules.Transition(at(10), true, "permitted")), now = at(13))
        assertEquals(CoverageState.COVERED, CoverageRules.stateOver(cov, at(6), at(9)))
        assertEquals(CoverageState.NOT_PERMITTED, CoverageRules.stateOver(cov, at(9), at(10)))
        assertEquals("after the last measurement: no record", CoverageState.UNKNOWN, CoverageRules.stateOver(cov, at(12), at(13)))
    }

    // ------------------------------------------------------------------ windows

    @Test fun windowsAreLocalHours_withTheirOffset() {
        // IST is UTC+5:30: a local hour starts at :30 UTC, so UTC-hour windows would straddle local hours (P6, P13).
        val w = EvidenceProducers.windowOf(at(18, 45), ist)
        assertEquals(at(18), w.start); assertEquals(at(19), w.end); assertEquals(330, w.offsetMinutes)
        assertEquals(3, EvidenceProducers.windowsBetween(at(9, 10), at(11, 5), ist).size)
    }

    // ------------------------------------------------------------------ producers

    @Test fun notificationSummary_countsReceivedSurfacedKeptQuiet_heldQuietlyStillReceived() {
        val facts = listOf(
            EvidenceProducers.NotificationFact("com.whatsapp", at(9, 5), keptQuiet = false),
            EvidenceProducers.NotificationFact("com.whatsapp", at(9, 40), keptQuiet = true),
            EvidenceProducers.NotificationFact("com.whatsapp", at(10, 1), keptQuiet = true),
            EvidenceProducers.NotificationFact("in.swiggy.android", at(9, 50), keptQuiet = true),
        )
        val r = EvidenceProducers.notificationSummaries(facts, ist, retentionDays = 7, now = now)
        val wa9 = r.single { it.subjectRef == "pkg:com.whatsapp" && it.start == at(9) }
        assertEquals(mapOf("received" to 2L, "surfaced" to 1L, "keptQuiet" to 1L), wa9.summary)
        assertEquals(3, r.size)
        assertEquals("expires with the window's earliest notification (owner D5)", at(9) + 7 * EvidenceProducers.DAY, wa9.expiresAt)
        r.forEach { assertNull(EvidenceSchema.violation(it)); assertEquals(Provenance.OBSERVED, it.provenance) }
    }

    @Test fun attentionWindow_countsOnlyInFullyCoveredHours_withTheCoverageState() {
        val usage = EvidenceProducers.UsageFacts(appSessions = listOf(at(9, 10)..at(9, 40)), screenOn = listOf(at(9, 5)..at(9, 45)),
            unlocks = listOf(at(9, 5), at(9, 30), at(10, 20)))
        val cov = listOf(CoverageInterval(Domain.FIO, "usage_stats", at(9), at(10), CoverageState.COVERED, "m", RetentionClass.USAGE_SESSIONS),
            CoverageInterval(Domain.FIO, "usage_stats", at(10), at(11), CoverageState.NOT_PERMITTED, "off", RetentionClass.USAGE_SESSIONS))
        val w = EvidenceProducers.attentionWindows(usage, cov, ist, now)
        val nine = w.single { it.start == at(9) }
        assertEquals(30 * 60_000L, nine.summary["foregroundMs"]); assertEquals(2L, nine.summary["checks"]); assertEquals(1L, nine.summary["sessions"])
        val ten = w.single { it.start == at(10) }
        assertEquals("no counts where not covered (never a low hour)", setOf("coverage"), ten.summary.keys)
        assertEquals(CoverageState.NOT_PERMITTED.ordinal.toLong(), ten.summary["coverage"])
        assertTrue("one row per window, never per check (owner D6)", w.size == 2)
    }

    @Test fun quietPeriod_onlyInsideCoveredTime_atLeast30Minutes_neverAtTheRunningEdge() {
        val usage = EvidenceProducers.UsageFacts(appSessions = emptyList(), screenOn = listOf(at(9)..at(9, 10), at(10, 30)..at(10, 35)), unlocks = emptyList())
        val cov = listOf(CoverageInterval(Domain.FIO, "usage_stats", at(9), at(12), CoverageState.COVERED, "m", RetentionClass.USAGE_SESSIONS),
            CoverageInterval(Domain.FIO, "usage_stats", at(12), at(14), CoverageState.NOT_OBSERVED, "gap", RetentionClass.USAGE_SESSIONS))
        val q = EvidenceProducers.quietPeriods(usage, cov, ist, now)
        assertEquals(listOf(at(9, 10) to at(10, 30), at(10, 35) to at(12)), q.map { it.start to it.end })
        assertTrue("an unobserved gap is never quiet", q.none { it.start >= at(12) })
        assertTrue(q.all { it.summary.keys == setOf("durationMs") })
        val short = EvidenceProducers.quietPeriods(EvidenceProducers.UsageFacts(emptyList(), listOf(at(9)..at(9, 1), at(9, 25)..at(9, 26)), emptyList()),
            listOf(CoverageInterval(Domain.FIO, "usage_stats", at(9), at(9, 30), CoverageState.COVERED, "m", RetentionClass.USAGE_SESSIONS)), ist, now)
        assertTrue("under 30 minutes is not reported (P9)", short.isEmpty())
        val running = EvidenceProducers.quietPeriods(EvidenceProducers.UsageFacts(emptyList(), listOf(at(9)..at(9, 1)), emptyList()),
            listOf(CoverageInterval(Domain.FIO, "usage_stats", at(9), at(23), CoverageState.COVERED, "m", RetentionClass.USAGE_SESSIONS)), ist, now = at(11))
        assertTrue("coverage still running: the stretch is not closed yet", running.isEmpty())
    }

    @Test fun lifeMoment_userCreatedOrConfirmed_neverLocationDerived_carriesNoContent() {
        val m = EvidenceProducers.lifeMoments(listOf(
            EvidenceProducers.MomentFact(1, at(19), at(20), manual = true, fromLocationSignal = false),
            EvidenceProducers.MomentFact(2, at(13), at(14), manual = false, fromLocationSignal = false),
            EvidenceProducers.MomentFact(3, at(15), at(16), manual = false, fromLocationSignal = true),
        ), ist, now)
        assertEquals(listOf("lio_memory:2", "lio_memory:1"), m.map { it.subjectRef })
        assertEquals(SourceKind.USER_CREATED, m.single { it.subjectRef == "lio_memory:1" }.sourceKind)
        assertEquals(SourceKind.USER_CONFIRMED, m.single { it.subjectRef == "lio_memory:2" }.sourceKind)
        m.forEach { assertEquals(Provenance.CONFIRMED, it.provenance); assertTrue(it.summary.isEmpty()); assertNull(it.expiresAt); assertNull(EvidenceSchema.violation(it)) }
    }

    // ------------------------------------------------------------------ schema and ids

    @Test fun schemaRejects_placeStay_mio_unlistedKeys_andProvenanceMismatch() {
        val ok = EvidenceProducers.notificationSummaries(listOf(EvidenceProducers.NotificationFact("p", at(9), false)), ist, 7, now).single()
        assertNull(EvidenceSchema.violation(ok))
        assertNotNull(EvidenceSchema.violation(ok.copy(type = EvidenceType.PLACE_STAY, domain = Domain.LIO)))
        assertNotNull(EvidenceSchema.violation(ok.copy(domain = Domain.MIO)))
        assertNotNull("a text-like key is outside the allowlist", EvidenceSchema.violation(ok.copy(summary = ok.summary + ("title" to 1L))))
        assertNotNull(EvidenceSchema.violation(ok.copy(provenance = Provenance.CONFIRMED)))
        assertNotNull(EvidenceSchema.violation(ok.copy(expiresAt = null)))
        assertFalse(EvidenceType.PLACE_STAY.emittable)
    }

    @Test fun ids_areDeterministic_andOpaque() {
        val a = EvidenceSchema.id(EvidenceType.NOTIFICATION_SUMMARY, "pkg:com.whatsapp", 1, 2)
        assertEquals(a, EvidenceSchema.id(EvidenceType.NOTIFICATION_SUMMARY, "pkg:com.whatsapp", 1, 2))
        assertTrue(a != EvidenceSchema.id(EvidenceType.NOTIFICATION_SUMMARY, "pkg:com.whatsapp", 1, 3))
        assertFalse("the subject cannot be read back from the id", a.contains("whatsapp"))
        assertEquals(EvidenceSchema.linkId(LinkType.DERIVED_FROM, "s", listOf("b", "a")), EvidenceSchema.linkId(LinkType.DERIVED_FROM, "s", listOf("a", "b")))
    }

    @Test fun consent_locationIsNeverGrantable_bridgesAreOffAndUnreadable() {
        assertFalse(Consent.mayGrant(Consent.COLLECT_LOCATION))
        val reg = Consent.defaults(0).associateBy { it.scope }
        assertFalse(Consent.readable(Consent.COLLECT_LOCATION, reg))
        assertFalse(Consent.readable(Consent.bridge(Domain.DIO, "TIO", "mirror"), reg))
        assertTrue(Consent.readable(Consent.COLLECT_DIO, reg) && Consent.readable(Consent.COLLECT_LIO, reg))
        val revoked = reg + (Consent.COLLECT_FIO to reg.getValue(Consent.COLLECT_FIO).copy(granted = false))
        assertFalse(Consent.readable(Consent.COLLECT_FIO, revoked))
    }
}
