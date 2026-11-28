package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.Msg
import com.riyo.app.domain.mio.ShowAmounts
import com.riyo.app.domain.mio.recurring.RecurringTestKit.CFG
import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import com.riyo.app.domain.mio.recurring.RecurringTestKit.event
import com.riyo.app.domain.mio.recurring.RecurringTestKit.fact
import com.riyo.app.domain.mio.recurring.RecurringTestKit.monthly23
import com.riyo.app.domain.mio.recurring.RecurringTestKit.record
import com.riyo.app.domain.mio.recurring.RecurringTestKit.zone
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A22 ST-45..54 (AutoPay), ST-88..90 (situations, Core signal), and the pure Register / Detail / AutoPay state models (P5, P6, P8). */
class RecurringAutopayAndWorkspaceTest {
    private val covered = CycleStatuses.ALWAYS_COVERED

    private fun autopayRow(text: String, minutesAgo: Long = 60 * 24 * 3): RiyoNotification =
        Msg.run(Msg.app("com.google.android.apps.messaging", "Messages", "AX-HDFCBK", text, minutesAgo))

    // ---------------------------------------------------------------- AutoPay: evidence versus unknown

    @Test fun anAutopayAlertIsOnlyASuggestionTheOwnerConfirms() {
        val row = autopayRow("Your AutoPay: Rs 649 will be debited to STREAMFLIX on 23 Nov")
        assertEquals(EventType.AUTOPAY, row.event?.type)
        val notices = AutopayEvidence.notices(listOf(row), zone)
        assertEquals(listOf("streamflix"), notices.map { it.merchantKey })
        val s = RecurringSuggestions.compute(emptyList(), notices, emptyList(), { false }, CFG, zone)
        assertEquals(1, s.autopay.size); assertTrue(s.subscriptions.isEmpty())
        assertEquals("AutoPay may be enabled for STREAMFLIX.", RecurringStrings.autopayMayBeEnabled("STREAMFLIX"))
        // Nothing becomes a status until the owner says so.
        val r = record("a", "STREAMFLIX", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        assertEquals(AutopayStatus.UNKNOWN, r.autopayStatus)
        assertNotNull(AutopayEvidence.hintFor(r, notices))
        assertEquals(AutopayStatus.ACTIVE, AutopayEvidence.setByOwner(r, AutopayStatus.ACTIVE, d(2026, 10, 24)).autopayStatus)
        assertNull("a confirmed status asks no hint", AutopayEvidence.hintFor(AutopayEvidence.setByOwner(r, AutopayStatus.ACTIVE, d(2026, 10, 24)), notices))
    }

    @Test fun autopayIsNeverInferredFromTwelveRegularPayments() {
        val days = (0 until 12).map { d(2025, 11, 23).plusMonths(it.toLong()) }.toTypedArray()
        val r = record("twelve", "Streamflix", *days)
        assertEquals(AutopayStatus.UNKNOWN, r.autopayStatus)
        assertEquals("AutoPay: Unknown", RecurringStrings.autopayStatus(r.autopayStatus, r.autopayConfirmedDay))
        // Recurrence feeds the suggestion engine, which never touches the AutoPay status.
        assertTrue(RecurringSuggestions.compute(com.riyo.app.domain.mio.recurring.RecurringTestKit.series("Other", *days.take(3).toTypedArray()), emptyList(), emptyList(), { false }, CFG, zone).autopay.isEmpty())
    }

    /**
     * Restated at equal strength under the owner's standing build delegation (Master's pin P-12 of the MB-2 plan) (plan R5 section 4; N-2, the owner's Route B Q8 "remove 2, name 2"): the cancellation-wording detector is removed,
     * so the notice carries no wording flag; it still sets no status and is still only a suggestion. Under Q-12 (1) (a) (E-15) the
     * notice also holds the announced due day, a LocalDate and never words. Was: assertTrue(n.single().turnedOffWording) and
     * autopay.count { it.turnedOffWording } == 1.
     */
    @Test fun aCancelledWordingNoticeNeverSetsAStatusAndIsOnlyASuggestion() {
        val row = autopayRow("Your AutoPay mandate of Rs 649 to STREAMFLIX has been cancelled")
        val n = AutopayEvidence.notices(listOf(row), zone)
        assertEquals(1, n.size)
        val r = record("a", "STREAMFLIX", d(2026, 8, 23), d(2026, 9, 23), d(2026, 10, 23))
        assertEquals(AutopayStatus.UNKNOWN, AutopayEvidence.noteNotice(r, n.single(), d(2026, 10, 24)).autopayStatus)
        assertEquals(1, RecurringSuggestions.compute(emptyList(), n, emptyList(), { false }, CFG, zone).autopay.size)
        assertEquals(setOf("merchantKey", "name", "day", "announcedDay"), AutopayNotice::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet())
        assertEquals(LocalDate::class.java, AutopayNotice::class.java.getDeclaredField("announcedDay").type)
    }

    @Test fun aRecordWhoseAlertsAlwaysSayMandateNeverGainsPaymentsButStaysValidAndTheOwnerAddsThemByHand() {
        // The parser types "mandate" wording AUTOPAY, and an AUTOPAY row is a notice, never a payment fact: a limit that is documented.
        val row = autopayRow("Mandate: Rs 649 will be debited to STREAMFLIX on 23 Nov")
        assertEquals(EventType.AUTOPAY, row.event?.type)
        var r = record("m", "STREAMFLIX", d(2026, 10, 23), interval = RecurringInterval.UNKNOWN, intervalProvenance = null)
        val noticed = AutopayEvidence.noteNotice(r, AutopayEvidence.notices(listOf(row), zone).single(), d(2026, 10, 24))
        assertEquals(r.payments, noticed.payments)
        assertNotNull(noticed.lastAutopayNoticeDay)
        r = RecordUpdates.addByHand(noticed, d(2026, 11, 23), 64_900L, d(2026, 11, 24), CFG)
        assertEquals(2, r.payments.size); assertEquals(EntrySource.HAND_ADDED, r.payments.last().entrySource)
        assertEquals(1, r.observedPayments.size)
    }

    @Test fun autopayStatusWordsAreFactsAndNeverAccuse() {
        assertEquals("AutoPay: Active (you confirmed 23 Nov)", RecurringStrings.autopayStatus(AutopayStatus.ACTIVE, d(2026, 11, 23)))
        assertEquals("AutoPay: Turned off (you said 23 Nov)", RecurringStrings.autopayStatus(AutopayStatus.INACTIVE, d(2026, 11, 23)))
        assertEquals("You have an active AutoPay for Streamflix.", RecurringStrings.autopayActive("Streamflix"))
        val r = AutopayEvidence.setByOwner(monthly23(), AutopayStatus.ACTIVE, d(2026, 10, 24)).copy(lastAutopayNoticeDay = d(2026, 10, 22))
        assertEquals(d(2026, 10, 22), AutopayEvidence.silentSince(r))                 // "no AutoPay alert seen since", a fact, not a status change
        assertEquals(AutopayStatus.ACTIVE, r.autopayStatus)
    }

    // ---------------------------------------------------------------- situations and the Core signal

    @Test fun situationKindsAreExactlyThreeAndEachNeedsItsEvidence() {
        assertEquals(3, RecurringSituationKind.entries.size)
        val r = monthly23()
        assertTrue("no evidence, no situation", RecurringSituations.compute(listOf(r), d(2026, 11, 1), covered, CFG).isEmpty())
        val notObserved = RecurringSituations.compute(listOf(r), d(2026, 11, 29), covered, CFG).single()
        assertEquals(RecurringSituationKind.SUBSCRIPTION_PAYMENT_NOT_OBSERVED, notObserved.kind)
        assertEquals(d(2026, 11, 23), notObserved.day)
        // Pending, cancelled and unwatched cycles never raise it.
        assertTrue(RecurringSituations.compute(listOf(r), d(2026, 11, 26), covered, CFG).isEmpty())
    }

    @Test fun anUpcomingAutopayIsInformationalAndOnlyForOneTheOwnerConfirmed() {
        val unconfirmed = monthly23()
        val active = AutopayEvidence.setByOwner(unconfirmed, AutopayStatus.ACTIVE, d(2026, 10, 24))
        assertTrue(RecurringSituations.compute(listOf(unconfirmed), d(2026, 11, 20), covered, CFG).isEmpty())
        assertEquals(RecurringSituationKind.AUTOPAY_PAYMENT_EXPECTED, RecurringSituations.compute(listOf(active), d(2026, 11, 20), covered, CFG).single().kind)
        assertTrue("outside the lead days nothing is said", RecurringSituations.compute(listOf(active), d(2026, 11, 1), covered, CFG).isEmpty())
    }

    @Test fun theCoreSignalIsOnlyATypeWithNoMerchantNoAmountNoProducerAndNoSwitch() {
        val fields = MioAttentionSignal::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet()
        assertEquals(setOf("kind", "ref", "day"), fields)
        // No producer, no publisher, no switch: nothing in the package builds one or names a way to turn it on (addendum 9, ST-90).
        val src = java.io.File("src/main/java/com/riyo/app/domain/mio/recurring").absoluteFile.let { if (it.isDirectory) it else java.io.File("app/src/main/java/com/riyo/app/domain/mio/recurring").absoluteFile }
        val code = src.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f -> f.readLines().filter { l -> !l.trimStart().startsWith("*") && !l.trimStart().startsWith("//") && !l.trimStart().startsWith("/*") } }.toList()
        assertTrue(code.none { it.contains("MioAttentionSignal(") && !it.contains("class MioAttentionSignal") })
        assertTrue(code.none { Regex("""\bENABLED\b|\b(?i:outbound|publish|deliver)\b""").containsMatchIn(it) })
    }

    // ---------------------------------------------------------------- the pure Register, Detail and AutoPay models

    @Test fun theRegisterHidesNamesAndAmountsByDefaultAndGroupsActiveFirst() {
        val active = monthly23("a", "Streamflix")
        val cancelled = (OwnerAnswers.apply(monthly23("c", "Musicbox"), OwnerAnswer.CANCELLED, d(2026, 11, 29)) as AnswerResult.Applied).record
        val unsure = (OwnerAnswers.apply(monthly23("u", "Primeshop"), OwnerAnswer.NOT_SURE, d(2026, 11, 29)) as AnswerResult.Applied).record
        val hidden = RecurringViews.register(listOf(cancelled, unsure, active), 2, d(2026, 11, 1), emptyList(), ShowAmounts.DEFAULT)
        assertEquals(listOf("a", "u", "c"), hidden.rows.map { it.recordId })
        assertEquals(listOf("Subscription 1 of 3", "Subscription 2 of 3", "Subscription 3 of 3"), hidden.rows.map { it.name })
        assertTrue(hidden.rows.all { it.amount == ShowAmounts.MASK })
        assertEquals(listOf("Active", "Not sure", "Cancelled"), hidden.rows.map { it.statusWord })
        assertEquals("monthly", hidden.rows.first().interval)                       // words stay visible
        assertEquals("Expected around 23 Nov", hidden.rows.first().expectedLine)
        val shown = RecurringViews.register(listOf(active), 0, d(2026, 11, 1), emptyList(), ShowAmounts.DEFAULT.reveal())
        assertEquals("Streamflix", shown.rows.single().name); assertEquals("₹499", shown.rows.single().amount)
        assertTrue(RegisterState::class.java.declaredFields.none { it.name.contains("total", true) || it.name.contains("cost", true) })
    }

    @Test fun anAnnouncedDueDayReplacesThePredictionSoOneLineIsShown() {
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-13 of the MB-2 plan) (N-2): the fourth field (the wording flag) is gone. Was: AutopayNotice("streamflix", "Streamflix", d(2026, 11, 22), false).
        val notice = AutopayNotice("streamflix", "Streamflix", d(2026, 11, 22))
        val row = RecurringViews.register(listOf(monthly23()), 0, d(2026, 11, 1), listOf(notice), ShowAmounts.DEFAULT).rows.single()
        assertEquals("Announced in an alert on 22 Nov", row.expectedLine)
    }

    @Test fun theDetailShowsHistoryDisclosuresAndTheQuestionOnlyWhenNotObserved() {
        val r = monthly23()
        val d1 = RecurringViews.detail(r, 1, 1, d(2026, 11, 29), covered, CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT)
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-14 of the MB-2 plan) (W-62, the hidden form of W-18). Was: "Did you cancel your Subscription 1 of 1 subscription?"
        assertTrue(d1.canAnswer); assertEquals("Did you cancel this subscription?", d1.question)
        assertEquals("Streamflix payment hasn't appeared yet.".replace("Streamflix", "Subscription 1 of 1"), d1.cycleLine)
        assertEquals(3, d1.history.size); assertTrue(d1.history.all { it.amount == ShowAmounts.MASK })
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-15 of the MB-2 plan) (W-56 drops the count). Was: "Looks monthly, worked out from 3 payments you've kept"
        assertEquals("Looks monthly, from the payments you've kept", d1.intervalLine)
        assertEquals(RecurringStrings.KEPT_BECAUSE, d1.keptBecause)
        val quiet = RecurringViews.detail(r, 1, 1, d(2026, 11, 10), covered, CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT)
        assertFalse(quiet.canAnswer); assertNull(quiet.question)
        assertEquals("Last payment 23 Oct", quiet.lastPaymentLine)
        // A yearly record discloses its long memory; a hand-added or extra payment is labelled.
        val yearly = record("y", "Domain", d(2024, 3, 9), d(2025, 3, 9), d(2026, 3, 9), interval = RecurringInterval.ANNUAL)
        val dy = RecurringViews.detail(yearly, 1, 1, d(2026, 6, 1), covered, CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT)
        assertTrue(dy.disclosures.contains("Riyo keeps payments back to 9 Mar 2024"))     // D7: the year when it is not this year
        assertTrue(dy.disclosures.contains(RecurringStrings.UNLISTED_MERCHANT_NOTE))
        assertTrue(dy.disclosures.contains("Riyo doesn't know bank holidays, so it waits 5 days before it asks."))
        val labelled = r.copy(payments = r.payments + RecurringPayment(d(2026, 10, 26), 49_900L, PaymentRole.EXTRA, true, EntrySource.HAND_ADDED))
        val h = RecurringViews.detail(labelled, 1, 1, d(2026, 11, 10), covered, CFG, emptyList(), emptyList(), ShowAmounts.DEFAULT).history.first()
        assertTrue(h.extra && h.mayIncludeDuplicate && h.youAddedThis)
    }

    @Test fun theAutopayStateListsConfirmedAutopaysAndStatesWhatRiyoCannotDo() {
        val active = AutopayEvidence.setByOwner(monthly23("a", "Streamflix"), AutopayStatus.ACTIVE, d(2026, 10, 24))
        val plain = monthly23("p", "Musicbox")
        val st = RecurringViews.autopay(listOf(plain, active), 1, d(2026, 11, 1), emptyList(), ShowAmounts.DEFAULT)
        assertEquals(listOf("a"), st.rows.map { it.recordId })                         // a subscription with AutoPay "Unknown" is not on the AutoPay list
        // Restated at equal strength under the owner's standing build delegation (Master's pin P-16 of the MB-2 plan) (Q6-5: "AutoPay n of N" on the AutoPay list, W-93's form of W-15). Was: "...for Subscription 1 of 1."
        assertEquals(listOf("You have an active AutoPay for AutoPay 1 of 1."), st.infoLines)
        assertEquals("Riyo can't change or stop an AutoPay. To stop one, use your bank or the app you pay in.", st.cannotActLine)
        assertEquals(1, st.possibleCount)
    }

    @Test fun anAutopayOnlyRecordIsAllowedAndSubscriptionRowsHideItself() {
        val only = monthly23("o", "Insurer").copy(inSubscriptions = false, autopayStatus = AutopayStatus.ACTIVE, autopayConfirmedDay = d(2026, 10, 24))
        assertTrue(RecurringViews.register(listOf(only), 0, d(2026, 11, 1), emptyList(), ShowAmounts.DEFAULT).rows.isEmpty())
        assertEquals(1, RecurringViews.autopay(listOf(only), 0, d(2026, 11, 1), emptyList(), ShowAmounts.DEFAULT).rows.size)
    }

    @Test fun oneEntityTwoViewsARecordInBothListsIsOneRowInEach() {
        val both = AutopayEvidence.setByOwner(monthly23("b", "Streamflix"), AutopayStatus.ACTIVE, d(2026, 10, 24))
        assertEquals(1, RecurringViews.register(listOf(both), 0, d(2026, 11, 1), emptyList(), ShowAmounts.DEFAULT).rows.size)
        assertEquals(1, RecurringViews.autopay(listOf(both), 0, d(2026, 11, 1), emptyList(), ShowAmounts.DEFAULT).rows.size)
        assertEquals(LocalDate.of(2026, 11, 23), ExpectedPayment.nextExpected(both))
        assertNotNull(event("x", d(2026, 11, 23), "Streamflix"))
        assertEquals(fact("Streamflix", d(2026, 11, 23)).merchantKey, both.merchantKey)
    }
}
