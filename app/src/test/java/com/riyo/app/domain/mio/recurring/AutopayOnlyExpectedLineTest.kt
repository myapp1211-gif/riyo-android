package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.fact
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.evidence.Provenance
import com.riyo.app.evidence.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Mio MB-2 T-22 (plan R5 section 3; E-15, M-A21; builder conditions R5-L1 and R5-L5, and the plan's R4-L3 scope control; R5-L3 is
 * pinned in RouteBViewsTest): signed A22-21's expected line for an
 * AutoPay-only record with an UNKNOWN interval, under the build's defaults Q-12 (1) (a) with the alert part (n), Q-12 (2) (a),
 * Q-12 (3) (b) (`RecurringWorkspaceState.kt`'s A22-16 (e) line is byte-unchanged) and Q-12 (4) (the Detail shows W-21 and no
 * expected line, spec l.483). Q-12 (1) (a) needs the owner's signature of the draft M3-A1 before any install. If the owner answers
 * Q-12 otherwise, (i) to (ix) are restated to the answer before the build line (plan T-22, last paragraph).
 */
class AutopayOnlyExpectedLineTest {
    /** S-06: kept from an AutoPay alert (confirmAutopay): AutoPay-only, UNKNOWN interval, ACTIVE, no payments. */
    private val s06 = RecurringRecord(
        id = "s06", displayName = "Insurer", merchantKey = "insurer", inSubscriptions = false, autopayStatus = AutopayStatus.ACTIVE,
        autopayConfirmedDay = d(2026, 11, 10), lastAutopayNoticeDay = d(2026, 11, 9), typicalAmountMinor = 49_900L,
        interval = RecurringInterval.UNKNOWN, intervalProvenance = null, lifecycle = RecurringLifecycle.ACTIVE, lifecycleDay = d(2026, 11, 10),
        askedForCycleDay = null, provenance = Provenance.CONFIRMED, sourceKind = SourceKind.USER_CONFIRMED, createdDay = d(2026, 11, 10),
        updatedDay = d(2026, 11, 10), payments = emptyList(),
    )
    private fun n(key: String, posted: LocalDate, due: LocalDate?) = AutopayNotice(key, key.replaceFirstChar { it.uppercase() }, posted, due)
    private val noticeA = n("insurer", d(2026, 11, 9), d(2026, 11, 12))
    private val noticeB = n("insurer", d(2026, 11, 24), d(2026, 11, 27))
    private val noticeC = n("other", d(2026, 11, 24), d(2026, 11, 30))
    private val abc = listOf(noticeA, noticeB, noticeC)

    private fun row(r: RecurringRecord, today: LocalDate, notices: List<AutopayNotice>, windowStart: LocalDate?) =
        RecurringViews.autopay(listOf(r), 0, today, notices, ShowAmounts.DEFAULT, windowStart).rows.single().expectedLine
    private fun detail(r: RecurringRecord, today: LocalDate, notices: List<AutopayNotice>, windowStart: LocalDate?, coverage: DayCoverage? = null) =
        RecurringViews.detail(r, 1, 1, today, coverage, CFG, notices, emptyList(), ShowAmounts.DEFAULT, windowStart, fromAutopay = true)
    private fun allText(st: DetailState) = listOfNotNull(st.expectedLine, st.cycleLine, st.intervalLine, st.noticeLine, st.lastPaymentLine)

    @Test fun i_theNewestAlertAndItsDueDay_onTheRowOnly() {
        val ws = AutopayEvidence.windowStart(d(2026, 11, 25), 30)
        assertEquals(d(2026, 10, 27), ws)
        assertEquals("Announced in an alert on 27 Nov", row(s06, d(2026, 11, 25), abc, ws))
        // Negative controls: the earliest notice (as `:56` selects), the posted-day reading, and another key.
        val own = abc.filter { it.merchantKey == s06.merchantKey }
        assertEquals(d(2026, 11, 12), own.minByOrNull { it.day }!!.announcedDay)
        assertEquals(d(2026, 11, 24), own.maxByOrNull { it.day }!!.day)
        assertNull(AutopayEvidence.announcedExpectedDay(s06, listOf(noticeC), ws))
        // The Detail (spec l.483): W-21 as its interval line and no expected line.
        val det = detail(s06, d(2026, 11, 25), abc, ws)
        assertNull(det.expectedLine)
        assertEquals(RecurringStrings.NOT_ENOUGH_HISTORY, det.intervalLine)
        assertTrue("no W-08 anywhere on the Detail", allText(det).none { it.startsWith("Announced in an alert") })
        assertNotEquals("negative control: a Detail that takes the row's line fails", row(s06, d(2026, 11, 25), abc, ws), det.expectedLine)
    }

    @Test fun ii_noDueDay_givesThePostedDay() {
        assertEquals("Announced in an alert on 24 Nov", row(s06, d(2026, 11, 25), listOf(noticeA, noticeB.copy(announcedDay = null)), AutopayEvidence.windowStart(d(2026, 11, 25), 30)))
    }

    @Test fun iii_theWindow_oneLocalDayFormForBothTests() {
        val today = d(2026, 11, 25); val ws = AutopayEvidence.windowStart(today, 7)
        assertEquals(d(2026, 11, 19), ws)
        assertEquals("Announced in an alert on 27 Nov", row(s06, today, listOf(noticeB), ws))                 // a day to come has not left the window
        val shownBefore = n("insurer", d(2026, 11, 24), d(2026, 11, 18))
        assertNull(row(s06, today, listOf(shownBefore), ws))
        assertNull(row(s06, today, emptyList(), ws))
        val postedBefore = n("insurer", d(2026, 11, 18), d(2026, 11, 20))                                        // a row not yet pruned
        assertNull(row(s06, today, listOf(postedBefore), ws))
        // Negative controls: a rule without the day test, and a rule that tests only the day shown.
        fun onlyPosted(ns: List<AutopayNotice>) = ns.filter { !it.day.isBefore(ws) }.maxByOrNull { it.day }?.let { it.announcedDay ?: it.day }
        fun onlyShown(ns: List<AutopayNotice>) = ns.filter { !(it.announcedDay ?: it.day).isBefore(ws) }.maxByOrNull { it.day }?.let { it.announcedDay ?: it.day }
        assertEquals(d(2026, 11, 18), onlyPosted(listOf(shownBefore)))
        assertEquals(d(2026, 11, 20), onlyShown(listOf(postedBefore)))
    }

    @Test fun iv_whatReplacesW21() {
        val ws = AutopayEvidence.windowStart(d(2026, 11, 25), 30)
        assertNull("no day: no line on the row (never W-21, never lastAutopayNoticeDay)", row(s06, d(2026, 11, 25), emptyList(), ws))
        assertNull("notices not read or failed: no line", row(s06, d(2026, 11, 25), abc, null))
        assertNull(detail(s06, d(2026, 11, 25), emptyList(), ws).expectedLine)
        assertEquals(RecurringStrings.NOT_ENOUGH_HISTORY, detail(s06, d(2026, 11, 25), emptyList(), ws).intervalLine)
        assertNotEquals("negative control: today's `:54` gave W-21 on the row", RecurringStrings.NOT_ENOUGH_HISTORY, row(s06, d(2026, 11, 25), emptyList(), ws))
        // A record in Subscriptions with an UNKNOWN interval still shows W-21 (unchanged control).
        val inSubs = s06.copy(id = "subs", inSubscriptions = true, autopayStatus = AutopayStatus.UNKNOWN, autopayConfirmedDay = null)
        assertEquals(RecurringStrings.NOT_ENOUGH_HISTORY, RecurringViews.register(listOf(inSubs), 0, d(2026, 11, 25), abc, ShowAmounts.DEFAULT, ws).rows.single().expectedLine)
        // A cancelled record shows no line; one the owner marked "Turned off" does (A22-21 sets no AutoPay-status condition).
        assertNull(row(s06.copy(lifecycle = RecurringLifecycle.USER_CONFIRMED_CANCELLED), d(2026, 11, 25), abc, ws))
        assertEquals("Announced in an alert on 27 Nov", row(s06.copy(autopayStatus = AutopayStatus.INACTIVE), d(2026, 11, 25), abc, ws))
    }

    @Test fun v_theStatusFromTheDay_neverNotObserved() {
        val ws = AutopayEvidence.windowStart(d(2026, 11, 25), 30)
        val dDay = d(2026, 11, 27)
        assertEquals(dDay, RecurringViews.announcedDayFor(s06, abc, ws))
        fun st(day: LocalDate, cov: DayCoverage? = null, r: RecurringRecord = s06) = CycleStatuses.of(r, day, cov, CFG, announcedDay = dDay)
        assertEquals(CycleStatus.UPCOMING, st(d(2026, 11, 25)))
        assertEquals(CycleStatus.PAYMENT_PENDING, st(d(2026, 11, 27)))
        assertEquals(CycleStatus.PAYMENT_PENDING, st(d(2026, 12, 2)))
        assertEquals(CycleStatus.NOT_WATCHED, st(d(2026, 12, 3)))
        // With coverage (never on Route B), NOTICE_SEEN: the covered-branch wording point of E-15 (5) is for the owner (Q-12 (2)).
        assertEquals(CycleStatus.NOTICE_SEEN, st(d(2026, 12, 3), CycleStatuses.ALWAYS_COVERED))
        var day = d(2026, 11, 20)
        while (!day.isAfter(d(2026, 12, 31))) {
            assertNotEquals("$day", CycleStatus.PAYMENT_NOT_OBSERVED, st(day, CycleStatuses.ALWAYS_COVERED))
            assertTrue("$day", OwnerQuestions.open(listOf(s06), day, CycleStatuses.ALWAYS_COVERED, CFG).isEmpty())
            assertTrue("$day", RecurringSituations.compute(listOf(s06), day, CycleStatuses.ALWAYS_COVERED, CFG).isEmpty())
            day = day.plusDays(1)
        }
        // The Detail: no cycle line and no "Expected around" while UPCOMING or PAYMENT_PENDING; W-22 once D + grace has passed.
        for (dd in listOf(d(2026, 11, 25), d(2026, 11, 27), d(2026, 12, 2))) {
            val det = detail(s06, dd, abc, AutopayEvidence.windowStart(dd, 30))
            assertNull("$dd", det.cycleLine); assertTrue("$dd", allText(det).none { it.contains("Expected around") })
        }
        val dec3 = detail(s06, d(2026, 12, 3), abc, AutopayEvidence.windowStart(d(2026, 12, 3), 30))
        assertEquals(RecurringStrings.NOT_WATCHING, dec3.cycleLine); assertNull(dec3.expectedLine)
        // A hand-added payment on 28 Nov: MATCHED from 28 Nov, and W-22 goes.
        val withHand = RecordUpdates.addByHand(s06, d(2026, 11, 28), 49_900L, d(2026, 11, 28), CFG)
        assertEquals(CycleStatus.MATCHED, st(d(2026, 11, 28), r = withHand))
        assertNull(detail(withHand, d(2026, 12, 3), abc, AutopayEvidence.windowStart(d(2026, 12, 3), 30)).cycleLine)
        // Once B's posted day is before windowStart: no day, NOT_APPLICABLE and no line.
        assertNull(RecurringViews.announcedDayFor(s06, abc, d(2026, 11, 25)))
        assertEquals(CycleStatus.NOT_APPLICABLE, CycleStatuses.of(s06, d(2026, 12, 3), null, CFG, announcedDay = RecurringViews.announcedDayFor(s06, abc, d(2026, 11, 25))))
        // Negative control: today's `CycleStatus.kt:37` (NOT_APPLICABLE whatever D) gave no W-22 on 3 Dec.
        assertEquals(CycleStatus.NOT_APPLICABLE, CycleStatuses.of(s06, d(2026, 12, 3), null, CFG))
    }

    /** R4-L3, the scope control (was mislabelled R5-L3; the 129 re-check's L-2): a record in Subscriptions with an UNKNOWN interval never takes A22-21's day. */
    @Test fun v_scopeControl_aSubscriptionsRecordWithAnUnknownIntervalStaysNotApplicable() {
        val inSubs = s06.copy(id = "subs", inSubscriptions = true)
        var day = d(2026, 11, 20)
        while (!day.isAfter(d(2026, 12, 31))) {
            val ws = AutopayEvidence.windowStart(day, 30)
            assertEquals("$day", CycleStatus.NOT_APPLICABLE, CycleStatuses.of(inSubs, day, null, CFG, announcedDay = d(2026, 11, 27)))
            assertNull("$day", RecurringViews.detail(inSubs, 1, 1, day, null, CFG, abc, emptyList(), ShowAmounts.DEFAULT, ws).cycleLine)
            day = day.plusDays(1)
        }
        // Negative control: the same record taken as AutoPay-only does take the day.
        assertEquals(CycleStatus.NOT_WATCHED, CycleStatuses.of(inSubs.copy(inSubscriptions = false), d(2026, 12, 3), null, CFG, announcedDay = d(2026, 11, 27)))
    }

    @Test fun vi_withQ2a_theRecordShowsTheDayButTakesNoPaymentFromAlerts() {
        assertEquals(PaymentMatch.None, PaymentToRecord.match(fact("Insurer", d(2026, 11, 26)), listOf(s06), CFG))
        assertEquals(PaymentMatch.None, PaymentToRecord.match(fact("Insurer", d(2026, 11, 28)), listOf(s06), CFG))
        assertEquals(RecurringStrings.NOT_WATCHING, detail(s06, d(2026, 12, 3), abc, AutopayEvidence.windowStart(d(2026, 12, 3), 30)).cycleLine)
    }

    /** (vii) Q-12 (3) (b): the A22-16 (e) line of a record with a known interval stays as today (earliest notice from e - 7). */
    @Test fun vii_theA22_16eLineStaysAsToday_onEverySurface() {
        val notices = listOf(n("streamflix", d(2026, 11, 16), null), n("streamflix", d(2026, 11, 22), d(2026, 11, 23)))
        val day = d(2026, 11, 22)
        val want = "Announced in an alert on 16 Nov"
        assertEquals(want, RecurringViews.register(listOf(monthly23()), 0, day, notices, ShowAmounts.DEFAULT).rows.single().expectedLine)
        assertEquals(want, RecurringViews.detail(monthly23(), 1, 1, day, null, CFG, notices, emptyList(), ShowAmounts.DEFAULT).expectedLine)
        val active = AutopayEvidence.setByOwner(monthly23(), AutopayStatus.ACTIVE, d(2026, 10, 24))
        assertEquals(want, RecurringViews.autopay(listOf(active), 0, day, notices, ShowAmounts.DEFAULT, AutopayEvidence.windowStart(day, 30)).rows.single().expectedLine)
        // Negative controls: a newest-notice rule and a due-day rule.
        assertEquals(d(2026, 11, 22), notices.maxByOrNull { it.day }!!.day)
        assertEquals(d(2026, 11, 23), notices.maxByOrNull { it.day }!!.announcedDay)
        // The existing one-notice case (RecurringAutopayAndWorkspaceTest, anAnnouncedDueDayReplacesThePrediction) still reads 22 Nov.
        assertEquals("Announced in an alert on 22 Nov", RecurringViews.register(listOf(monthly23()), 0, d(2026, 11, 1), listOf(n("streamflix", d(2026, 11, 22), null)), ShowAmounts.DEFAULT).rows.single().expectedLine)
    }

    /** (viii) R5 R4-L6: no W-09 beside the announced line (A22-16 (e): no second "Expected around" for the same cycle). */
    @Test fun viii_noW09BesideAnAnnouncedLine() {
        val notice = listOf(n("streamflix", d(2026, 11, 22), null))
        val withAlert = RecurringViews.detail(monthly23(), 1, 1, d(2026, 11, 24), null, CFG, notice, emptyList(), ShowAmounts.DEFAULT)
        assertEquals("Announced in an alert on 22 Nov", withAlert.expectedLine)
        assertNull(withAlert.cycleLine)
        val plain = RecurringViews.detail(monthly23(), 1, 1, d(2026, 11, 24), null, CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT)
        assertEquals("Expected around 23 Nov", plain.expectedLine)
        assertEquals("Expected around 23 Nov. Riyo waits 5 days before it asks.", plain.cycleLine)
        assertEquals(RecurringStrings.NOT_WATCHING, RecurringViews.detail(monthly23(), 1, 1, d(2026, 11, 29), null, CFG, notice, emptyList(), ShowAmounts.DEFAULT).cycleLine)
        assertEquals(RecurringStrings.NOT_WATCHING, RecurringViews.detail(monthly23(), 1, 1, d(2026, 11, 29), null, CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT).cycleLine)
        // Negative control: today's `:89` gave W-09 whatever the expected line was.
        assertNotEquals(RecurringStrings.pending(d(2026, 11, 23), 5), withAlert.cycleLine)
    }

    /**
     * (ix) Q-12 (1) alert part (n), the build's default, and its named cost (LP-23; builder condition R5-L5): every AUTOPAY-typed
     * alert counts, so a post-debit or a cancellation alert can supply the day. No wording rule can filter: AutopayNotice holds no
     * alert words (T-12). Under (r) this case is restated before the build line.
     */
    @Test fun ix_whichAutopayAlertCounts_everyOne_andTheNamedCost() {
        val ws = AutopayEvidence.windowStart(d(2026, 11, 29), 30)
        val reminder = noticeB
        val postDebit = n("insurer", d(2026, 11, 26), d(2026, 11, 26))
        val cancellation = n("insurer", d(2026, 11, 28), null)
        assertEquals("Announced in an alert on 26 Nov", row(s06, d(2026, 11, 29), listOf(reminder, postDebit), ws))
        assertEquals("Announced in an alert on 28 Nov", row(s06, d(2026, 11, 29), listOf(reminder, postDebit, cancellation), ws))
        assertEquals(setOf("merchantKey", "name", "day", "announcedDay"), AutopayNotice::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet())
        // Negative control: a filter that skips the post-debit and cancellation alerts gives 27 Nov.
        assertEquals(d(2026, 11, 27), AutopayEvidence.announcedExpectedDay(s06, listOf(reminder), ws))
        // R5-L5: a far-off "valid till" or start day shows with no year, and the status stays UPCOMING.
        val farOff = n("insurer", d(2026, 11, 28), d(2027, 11, 28))
        assertEquals("Announced in an alert on 28 Nov", row(s06, d(2026, 11, 29), listOf(farOff), ws))
        assertEquals(CycleStatus.UPCOMING, CycleStatuses.of(s06, d(2026, 11, 29), null, CFG, announcedDay = AutopayEvidence.announcedExpectedDay(s06, listOf(farOff), ws)))
    }

    /**
     * Builder condition R5-L1: under the default 7-day window, W-22 shows only on D + 6, and only when D falls on or up to 6 days
     * before the posted day P: at most one day in every case. (The alert counts up to P + 6; W-22 needs today on or after D + 6.)
     */
    @Test fun r5L1_underTheDefault7DayWindow_W22ShowsOnAtMostOneDay_D6() {
        for (back in -3..8) {
            val posted = d(2026, 11, 20)
            val due = posted.minusDays(back.toLong())
            val days = (0L..20L).map { posted.plusDays(it) }.filter { today ->
                detail(s06, today, listOf(n("insurer", posted, due)), AutopayEvidence.windowStart(today, 7)).cycleLine == RecurringStrings.NOT_WATCHING
            }
            when (back) {
                in 0..6 -> assertEquals("due $back days before posted", listOf(due.plusDays(6)), days)
                else -> assertTrue("due $back days before posted", days.isEmpty())
            }
        }
    }
}
