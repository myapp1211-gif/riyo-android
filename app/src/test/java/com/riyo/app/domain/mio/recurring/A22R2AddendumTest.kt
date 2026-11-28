package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.Msg
import com.riyo.app.domain.mio.FinancialCandidates
import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.fact
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.domain.mio.recurring.RecurringTestKit.record
import com.riyo.app.domain.model.EventType
import com.riyo.app.evidence.CoverageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * The A22 R2 / addendum test cases the matrix lacked (ST-111 to ST-146 that are pure). The ST-120 to ST-123 cases (the 12-month removal
 * offer) are DROPPED: the owner's R3 replaced the offer with "Remove / Keep as cancelled" (tested in RecurringLifecycleTest).
 */
class A22R2AddendumTest {
    private val covered = CycleStatuses.ALWAYS_COVERED

    // ---- C1: coverage fails closed (ST-111, ST-112)

    @Test fun st111_noCoverageSourceAtAllNeverGivesPaymentNotObserved() {
        val r = monthly23()
        assertEquals(CycleStatus.NOT_WATCHED, CycleStatuses.of(r, d(2026, 11, 30), null, CFG))
        assertTrue(RecurringSituations.compute(listOf(r), d(2026, 11, 30), null, CFG).isEmpty())
        assertTrue(OwnerQuestions.open(listOf(r), d(2026, 11, 30), null, CFG).isEmpty())
    }

    @Test fun st112_everyOtherFailureOfTheSourceIsAlsoNotWatched_onlyAnExplicitCoveredPassesAndNoCodeDefaultsToCovered() {
        val r = monthly23(); val late = d(2026, 11, 30)
        assertEquals("throws", CycleStatus.NOT_WATCHED, CycleStatuses.of(r, late, DayCoverage { error("source failed") }, CFG))
        assertEquals("a missing day inside the span", CycleStatus.NOT_WATCHED, CycleStatuses.of(r, late, DayCoverage { day -> if (day == d(2026, 11, 26)) CoverageState.UNKNOWN else CoverageState.COVERED }, CFG))
        assertEquals("partial span", CycleStatus.NOT_WATCHED, CycleStatuses.of(r, late, DayCoverage { day -> if (day.dayOfMonth < 27) CoverageState.COVERED else CoverageState.DELAYED }, CFG))
        assertEquals("every day explicitly covered", CycleStatus.PAYMENT_NOT_OBSERVED, CycleStatuses.of(r, late, covered, CFG))
        val root = File("src/main/java/com/riyo/app/domain/mio").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app/domain/mio").absoluteFile }
        val code = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f -> f.readLines().filter { !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") } }.toList()
        assertTrue("no default to COVERED", code.none { Regex("""\?:\s*CoverageState\.COVERED|getOrDefault\([^)]*COVERED""").containsMatchIn(it) })
    }

    // ---- C2: the monthly anchor (ST-113, ST-114)

    @Test fun st113_aThirtyFirstBilledRecordNeverReAnchorsToThe28thAcrossMoreThanSixMonths() {
        val series = listOf(d(2026, 1, 31), d(2026, 2, 28), d(2026, 3, 31), d(2026, 4, 30), d(2026, 5, 31), d(2026, 6, 30), d(2026, 7, 31), d(2026, 8, 31))
        var r = record("t", "Gym", series.first(), series[1], series[2], interval = RecurringInterval.MONTHLY)
        val expectedAfter = mutableListOf<LocalDate?>()
        for (day in series.drop(3)) {
            expectedAfter += ExpectedPayment.nextExpected(r)
            r = RecordUpdates.attach(r, fact("Gym", day), PaymentRole.CYCLE, "k-$day", day, CFG)
        }
        expectedAfter += ExpectedPayment.nextExpected(r)
        assertEquals(listOf(d(2026, 4, 30), d(2026, 5, 31), d(2026, 6, 30), d(2026, 7, 31), d(2026, 8, 31), d(2026, 9, 30)), expectedAfter)
        assertEquals("only the last six are kept", 6, r.payments.size)
        assertEquals(31, ExpectedPayment.anchorDay(r.payments.map { it.day }))
        assertEquals(d(2028, 2, 29), ExpectedPayment.nextExpected(record("l", "Gym", d(2027, 10, 31), d(2027, 11, 30), d(2027, 12, 31), d(2028, 1, 31))))
        val schemas = listOf(File("schemas"), File("app/schemas")).first { it.isDirectory }
        assertFalse("no anchor column in any exported schema", schemas.walkTopDown().any { it.isFile && it.readText().contains("anchorDay") })
    }

    @Test fun st114_theAnchorUsesOnlyCycleEntriesAndCountsUncertainAndHandAdded() {
        val base = record("a", "Gym", d(2026, 9, 5), d(2026, 10, 5))
        val extra = base.copy(payments = base.payments + RecurringPayment(d(2026, 10, 28), 49_900, PaymentRole.EXTRA))
        assertEquals("an EXTRA entry never votes", 5, ExpectedPayment.anchorDay(extra.payments.filter { it.role == PaymentRole.CYCLE }.map { it.day }))
        assertEquals(5, ExpectedPayment.nextExpected(extra)?.dayOfMonth)
        val uncertain = base.copy(payments = base.payments.map { it.copy(uncertain = true) })
        assertEquals(5, ExpectedPayment.nextExpected(uncertain)?.dayOfMonth)
        val hand = RecordUpdates.addByHand(base, d(2026, 8, 5), 49_900, d(2026, 10, 6), CFG)
        assertEquals(5, ExpectedPayment.nextExpected(hand)?.dayOfMonth)
        assertEquals(d(2026, 12, 5), ExpectedPayment.nextExpected(record("o", "Gym", d(2026, 11, 5))))
        assertEquals(30, ExpectedPayment.anchorDay(listOf(d(2026, 9, 30), d(2026, 10, 30), d(2026, 11, 30))))
    }

    // ---- R2-7: one open question per day (ST-124, ST-125, ST-126)

    @Test fun st124_fiveOverdueRecordsSurfaceExactlyOneQuestionEarliestExpectedFirst() {
        val rs = listOf(
            record("e", "Shop E", d(2026, 6, 20), d(2026, 7, 20), d(2026, 8, 20)),
            record("a", "Shop A", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)),
            record("b", "Shop B", d(2026, 8, 24), d(2026, 9, 24), d(2026, 10, 24)),
            record("c", "Shop C", d(2026, 8, 25), d(2026, 9, 25), d(2026, 10, 25)),
            record("d", "Shop D", d(2026, 8, 26), d(2026, 9, 26), d(2026, 10, 26)),
        )
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-26 of the MB-2 plan): the open
        // cycle moves by time (Master's choices Q-1 (c) and Q-11 (a), CHOICE_LOG), so the five questions are open while each
        // record's November cycle is past its grace and still open: 2 Dec (e 20 Nov, a 23, b 24, c 25, d 26). Was: d(2026, 12, 20).
        val day = d(2026, 12, 2)
        val open = OwnerQuestions.open(rs, day, covered, CFG)
        assertEquals(5, open.size)
        assertEquals(listOf("e"), OwnerQuestions.surfacedToday(open, CFG).map { it.recordId })
        assertEquals(d(2026, 11, 20), open.first().cycleDay)
        // And on the old day (20 Dec) every question has been dropped, because the next cycles are open (signed A22-R2-7 (c)).
        assertTrue(OwnerQuestions.open(rs, d(2026, 12, 20), covered, CFG).isEmpty())
        // Ties on the expected day go to the older record.
        val tie = listOf(record("n", "New", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)).copy(createdDay = d(2026, 9, 1)), record("o", "Old", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23)).copy(createdDay = d(2026, 5, 1)))
        assertEquals("o", OwnerQuestions.open(tie, d(2026, 11, 29), covered, CFG).first().recordId)
    }

    @Test fun st125_aCycleIsMarkedAskedOnlyWhenTheQuestionWasShown_andADroppedQuestionIsNeverAskedLate() {
        val r = monthly23()
        val open = OwnerQuestions.open(listOf(r), d(2026, 11, 29), covered, CFG).single()
        assertNull("waiting is not asking", r.askedForCycleDay)
        val shown = r.copy(askedForCycleDay = open.cycleDay)
        assertTrue(OwnerQuestions.open(listOf(shown), d(2026, 11, 30), covered, CFG).isEmpty())
        // A payment attached to the cycle, or the next cycle opening, drops the question.
        val paid = RecordUpdates.attach(r, fact("Streamflix", d(2026, 11, 29)), PaymentRole.CYCLE, "late", d(2026, 11, 29), CFG)
        assertTrue(OwnerQuestions.open(listOf(paid), d(2026, 12, 1), covered, CFG).isEmpty())
    }

    @Test fun st126_noBudgetNumberExistsAndABudgetThatIsUsedUpBlocksTheQuestion() {
        assertNull(CFG.dailyQuestionBudget)
        val open = OwnerQuestions.open(listOf(monthly23()), d(2026, 11, 29), covered, CFG)
        assertEquals(1, OwnerQuestions.surfacedToday(open, CFG).size)                          // only the one-per-day cap applies
        assertEquals(0, OwnerQuestions.surfacedToday(open, CFG, budgetAvailable = { false }).size)
        val src = File("src/main/java/com/riyo/app/domain/mio/recurring").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app/domain/mio/recurring").absoluteFile }
        val literal = src.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f -> f.readLines().filter { !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") } }
            .filter { Regex("""dailyQuestionBudget\s*=\s*\d""").containsMatchIn(it) }.toList()
        assertTrue("a numeric budget literal: $literal", literal.isEmpty())
    }

    // ---- R2-10(b): a hand-added payment may close a cycle and anchor the next day (ST-129)

    @Test fun st129_aHandAddedPaymentClosesTheCycleAnchorsTheNextDayCountsTowardTheCapAndIsConfirmed() {
        val r = monthly23()
        assertEquals(CycleStatus.PAYMENT_NOT_OBSERVED, CycleStatuses.of(r, d(2026, 11, 30), covered, CFG))
        val hand = RecordUpdates.addByHand(r, d(2026, 11, 23), 49_900, d(2026, 11, 30), CFG)
        assertEquals(d(2026, 12, 23), ExpectedPayment.nextExpected(hand))
        assertEquals(CycleStatus.UPCOMING, CycleStatuses.of(hand, d(2026, 11, 30), covered, CFG))
        assertEquals(EntrySource.HAND_ADDED, hand.payments.last().entrySource)
        var many = hand
        repeat(5) { i -> many = RecordUpdates.addByHand(many, d(2026, 12, 23).plusMonths(i.toLong()), 49_900, d(2027, 6, 1), CFG) }
        assertEquals("counts toward the six-entry cap", CFG.paymentsKept, many.payments.size)
    }

    // ---- C3 / ST-116, ST-132, ST-134: copy and configuration

    private val domainStrings: List<String> get() {
        val root = File("src/main/java/com/riyo/app").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app").absoluteFile }
        val literal = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"")
        return listOf("domain/mio", "ui/mio").flatMap { p ->
            File(root, p).walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f -> f.readLines().filter { !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") }.flatMap { l -> literal.findAll(l).map { it.value }.toList() } }.toList()
        }
    }

    @Test fun st116_contentFreeAnonymousAndFreeOfShopNamesAppearOnlyInsideThePhraseTheTotalsTableOnItsOwn() {
        val bad = domainStrings.filter { s -> Regex("""(?i)content-free|free of shop names|anonymous""").containsMatchIn(s) && !s.contains("the totals table on its own", ignoreCase = true) }
        assertTrue("copy outside the allowed phrase: $bad", bad.isEmpty())
        assertTrue(RecurringStrings.LINKAGE_TOTALS_SHORT.contains("matched to this shop"))
    }

    @Test fun st132_oneRecurringConfigurationObjectOnly() {
        val root = File("src/main/java/com/riyo/app").absoluteFile.let { if (it.isDirectory) it else File("app/src/main/java/com/riyo/app").absoluteFile }
        val definitions = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f -> f.readLines().filter { Regex("""^\s*(data )?class \w*Config\b""").containsMatchIn(it) && it.contains("Recurring") } }.toList()
        assertEquals("exactly one recurring configuration type: $definitions", 1, definitions.size)
        assertEquals(RecurringConfig.INITIAL.dailyQuestionCap, 1); assertNull(RecurringConfig.INITIAL.dailyQuestionBudget)
        assertEquals(DismissalStrategy.ROLL_OFF_OLDEST, RecurringConfig.INITIAL.dismissalStrategy)
        // (The A21-20(b) object does not exist yet on this branch: when it does, this type is nested in it unchanged.)
    }

    @Test fun st134_thePrivacySentenceSaysARarelyRepeatingRecordCanReachBackAboutSixYears() {
        assertTrue(RecurringStrings.PRIVACY_PAYMENTS_KEPT.contains("last 6 payments"))
        assertTrue(RecurringStrings.PRIVACY_PAYMENTS_KEPT.contains("about six years"))
        assertFalse("no time limit is implied", RecurringStrings.PRIVACY_PAYMENTS_KEPT.contains("days") || RecurringStrings.PRIVACY_PAYMENTS_KEPT.contains("expire"))
    }

    // ---- C5 / ST-136, Phase 2C note ST-143

    @Test fun st136_unlistedMerchantsMatchByTheNormalisedTextOnlyNeverByFuzzOrByAmountAndTime() {
        val acme = record("m", "ACME STREAM", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        assertEquals(PaymentMatch.None, PaymentToRecord.match(fact("Acme Stream Online Services Co", d(2026, 11, 23)), listOf(acme), CFG))
        // Restated at equal strength in the Mio MB-1 engine build (owner's typed "Mio MB-1 pins" line, 27 Nov 2026): the old shop key,
        // replaced by the signed Q-I key (M5 R6), exactly as drafted in section 4 (P-1) of PHASE0_PLAN_MIO_MB1.md.
        assertTrue("capitals and extra spaces do not matter (the signed Q-I key)", PaymentToRecord.match(fact("  Acme   STREAM ", d(2026, 11, 23)), listOf(acme), CFG) is PaymentMatch.Attach)
        assertEquals("company suffixes must match (signed M5 R6)", PaymentMatch.None, PaymentToRecord.match(fact("Acme Stream Pvt Ltd", d(2026, 11, 23)), listOf(acme), CFG))
        assertEquals("same amount, same day, another shop", PaymentMatch.None, PaymentToRecord.match(fact("Different Shop", d(2026, 11, 23)), listOf(acme), CFG))
        assertEquals("Not matched", com.riyo.app.ui.mio.recurring.RecurringUiStrings.SUBSCRIPTION_NOT_MATCHED)
    }

    @Test fun st143_anAutopayTypedRowNeverReachesTheGateAsAPayment() {
        val row = Msg.run(Msg.app("com.google.android.apps.messaging", "Messages", "AX-HDFCBK", "Your AutoPay: Rs 649 will be debited to STREAMFLIX on 23 Nov"))
        assertEquals(EventType.AUTOPAY, row.event?.type)
        assertNull(FinancialCandidates.from(row))
    }
}
