package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.EventLabel
import com.riyo.app.domain.engine.EventPhrase
import com.riyo.app.domain.engine.History
import com.riyo.app.domain.engine.HistoryFilter
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.ui.components.eventSummary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A20 (message text stored, not displayed): the pure rules. SYNTHETIC sentinels only, never real message content.
 * T-8, T-9, T-11, T-12, T-13, T-23 and the S9/S10 guard of docs/master/A20_TEST_MATRIX (+ A20_SPEC_ADDENDUM C1, C3).
 */
class A20TextNotDisplayedTest {
    private val title = "SENTINEL_TITLE_xyz"
    private val body = "SENTINEL_BODY_xyz"
    private val sender = "SENTINEL_SENDER_xyz"

    @After fun resetHide() { PrivacyPresentationPolicy.hideNames = false }

    private val labels = mapOf(
        EventType.TRAVEL_CHANGE to "Travel plan changed",
        EventType.MEETING_CHANGE to "Meeting changed",
        EventType.APPOINTMENT to "Upcoming event",
        EventType.WORK_REQUEST to "Work request",
    )

    private fun withEvent(type: EventType, counterparty: String? = null, appName: String = "Notes App", s: String? = null) = note(
        space = Category.WORK, title = title, text = body, app = appName, sender = s,
        event = event(type, title = title, counterparty = counterparty),
    )

    // ------------------------------------------------------------------ T-9 / T-13: the label accessor

    @Test fun t9_labelTableForTheFourClipKinds_neverTheStoredClip() {
        labels.forEach { (type, label) ->
            val e = event(type, title = title)
            assertEquals(label, EventLabel.of(e))
            assertEquals(label, EventLabel.of(e, "Calendar"))
            assertFalse(EventLabel.of(e).contains("SENTINEL"))
        }
    }

    @Test fun t9_otherKindsKeepRiyoWording() {
        assertEquals("Ride booked", EventLabel.of(event(EventType.RIDE, title = "Ride booked")))
        assertEquals("One-time code", EventLabel.of(event(EventType.OTP, title = "One-time code")))
        assertEquals("Electricity bill", EventLabel.of(event(EventType.BILL_DUE, title = "Electricity bill")))
    }

    @Test fun t13_oldRowsAreCoveredByTheDisplayAccessor_withNoMigration() {
        // A row written by the old extractor carries the clipped title; the accessor alone fixes what is shown.
        val old = withEvent(EventType.APPOINTMENT)
        assertEquals(title, old.event!!.title)                       // stored value untouched
        assertEquals("Upcoming event", EventLabel.of(old.event!!, old.appName))
        assertFalse(Explainer.title(old, now, zone).contains("SENTINEL"))
    }

    @Test fun t9_explainerTitleForClipKinds() {
        labels.forEach { (type, label) ->
            val t = Explainer.title(withEvent(type), now, zone)
            assertEquals(label, t)
        }
    }

    @Test fun t9_eventSummaryForClipKinds() {
        labels.forEach { (type, label) ->
            val s = eventSummary(event(type, title = title))
            assertTrue(s, s.startsWith(label))
            assertFalse(s, s.contains("SENTINEL"))
        }
    }

    @Test fun t9_eventPhraseForClipKinds() {
        val appt = EventPhrase.of(withEvent(EventType.APPOINTMENT), now, zone)!!
        assertTrue(appt, appt.startsWith("Upcoming event"))
        assertFalse(appt, appt.contains("SENTINEL"))
        assertEquals("Meeting changed", EventPhrase.of(withEvent(EventType.MEETING_CHANGE), now, zone))
        assertFalse(EventPhrase.of(withEvent(EventType.TRAVEL_CHANGE, counterparty = "Notes App"), now, zone)!!.contains("SENTINEL"))
        assertFalse(EventPhrase.of(withEvent(EventType.WORK_REQUEST, counterparty = title), now, zone)!!.contains("SENTINEL"))
    }

    // ------------------------------------------------------------------ T-8: Explainer fallback

    @Test fun t8_explainerNoEventNeverReturnsTheTitle() {
        val plain = note(space = Category.OTHER, title = title, text = body, app = "Notes App", pkg = "com.example.notes")
        assertEquals("Notes App notification", Explainer.title(plain, now, zone))
        val chat = note(space = Category.PERSONAL, title = "Asha", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Asha")
        assertEquals("Message from Asha", Explainer.title(chat, now, zone))
        listOf(plain, chat).forEach { assertFalse(Explainer.explain(it, now, zone).let { w -> (w.because + w.title).joinToString() }.contains("SENTINEL")) }
    }

    @Test fun t8_explainerNoEventAppliesHideNames() {
        PrivacyPresentationPolicy.hideNames = true
        val chat = note(space = Category.PERSONAL, title = "Asha", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Asha")
        assertEquals("WhatsApp notification", Explainer.title(chat, now, zone))
    }

    // ------------------------------------------------------------------ T-11: Security alert

    @Test fun t11_suspiciousPhraseNeverFallsBackToTheTitle() {
        val n = note(space = Category.FINANCE, title = title, text = body, app = "Messages", pkg = "com.google.android.apps.messaging",
            event = event(EventType.SUSPICIOUS, title = "Suspicious activity"))
        val p = EventPhrase.of(n, now, zone)!!
        assertFalse(p, p.contains("SENTINEL"))
        assertTrue(p, p.startsWith("Security alert"))
        val other = note(space = Category.FINANCE, title = title, text = body, app = "Some Bank",
            event = event(EventType.SUSPICIOUS, title = "Suspicious activity"))
        assertEquals("Security alert from Some Bank", EventPhrase.of(other, now, zone))
    }

    // ------------------------------------------------------------------ T-12: counterparty

    @Test fun t12_workRequestCounterpartyEqualToTheTitleIsNotShown() {
        val leaked = withEvent(EventType.WORK_REQUEST, counterparty = title)
        assertNull(EventLabel.counterparty(leaked))
        assertEquals("Work request", EventPhrase.of(leaked, now, zone))
    }

    @Test fun t12_workRequestCounterpartyThatIsTheSenderNameIsShown() {
        val ok = withEvent(EventType.WORK_REQUEST, counterparty = "Ravi Kumar", s = "Ravi Kumar")
        assertEquals("Ravi Kumar", EventLabel.counterparty(ok))
        assertEquals("Request from Ravi Kumar", EventPhrase.of(ok, now, zone))
    }

    @Test fun t12_counterpartyFollowsHideNames() {
        val ok = withEvent(EventType.WORK_REQUEST, counterparty = "Ravi Kumar", s = "Ravi Kumar")
        PrivacyPresentationPolicy.hideNames = true
        assertNull(EventLabel.counterparty(ok))
    }

    @Test fun t12_otpCounterpartyThatIsTheRawTitleIsNotShown() {
        val otp = note(space = Category.OTHER, title = title, text = body, app = "Notes App", event = event(EventType.OTP, counterparty = title))
        assertNull(EventLabel.counterparty(otp))
    }

    // ------------------------------------------------------------------ addendum C3: derived facts stay shown

    @Test fun c3_anExtractedMerchantOrPayeeIsADerivedFactAndMayBeShown() {
        val debit = note(space = Category.FINANCE, app = "Some Bank", event = event(EventType.DEBIT, amount = 450.0, counterparty = "Cafe Example"))
        assertEquals("Cafe Example", EventLabel.counterparty(debit))
        assertTrue(EventPhrase.of(debit, now, zone)!!.contains("Cafe Example"))
        PrivacyPresentationPolicy.hideNames = true
        assertNull("Hide names applies to the derived name too", EventLabel.counterparty(debit))
    }

    // ------------------------------------------------------------------ addendum C1: S9/S10 are guard-only

    @Test fun c1_liveEventTitleIsRiyoOwnWord() {
        val root = listOf(java.io.File("src/main/java"), java.io.File("app/src/main/java")).first { it.isDirectory }
        val src = java.io.File(root, "com/riyo/app/domain/engine/LiveLayer.kt").readText()
        assertTrue("LiveEvent.title must stay kind.label", src.contains("val title: String get() = kind.label"))
    }

    // ------------------------------------------------------------------ T-23: search keeps matching stored text

    private fun stored(text: String, title: String = "Plain title") = note(space = Category.PERSONAL, title = title, text = text, app = "Notes App")

    @Test fun t23_searchMatchesAWordThatExistsOnlyInTheStoredBody() {
        val a = stored("hello $body there")
        val b = stored("unrelated")
        val found = History.select(listOf(a, b), HistoryFilter.ALL, "SENTINEL_BODY", now)
        assertEquals(listOf(a), found)
    }

    // ------------------------------------------------------------------ T-30 / T-33: analysis and stored values unchanged

    @Test fun t30_extractorStillWritesTheSameStoredClip() {
        val extractor = RuleBasedEventExtractor(zone)
        val processor = NotificationProcessor(extractor = extractor)
        val raw = RawNotification("k1", "com.google.android.calendar", "Calendar", "Design review $title", "Today at 4 pm", postedAt = now - 5 * Fixtures.MIN)
        val p = processor.process(raw, ScoringContext(hourOfDay = 10))
        val e = p.event
        assertNotNull(e)
        assertEquals(EventType.APPOINTMENT, e!!.type)
        assertEquals("Design review $title", e.title)          // the stored value is exactly the old clip
    }

    @Test fun t30_longTitlesAreStillClippedAtSixtyForStorage() {
        val extractor = RuleBasedEventExtractor(zone)
        val processor = NotificationProcessor(extractor = extractor)
        val long = "A".repeat(80)
        val raw = RawNotification("k2", "com.google.android.calendar", "Calendar", long, "Today at 4 pm", postedAt = now - 5 * Fixtures.MIN)
        val e = processor.process(raw, ScoringContext(hourOfDay = 10)).event!!
        assertEquals(60, e.title.length)
    }

    // ------------------------------------------------------------------ heading (T-3), same rules the screen uses

    @Test fun t3_headingIsBuiltFromIdentityAndHideNames() {
        val chat = note(space = Category.PERSONAL, title = "Asha", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Asha")
        assertEquals("Message from Asha", PrivacyPresentationPolicy.heading(chat, hide = false))
        assertEquals("WhatsApp notification", PrivacyPresentationPolicy.heading(chat, hide = true))
        val number = note(space = Category.PERSONAL, title = "+91 90000 12345", text = body, app = "Messages",
            pkg = "com.google.android.apps.messaging", sender = "+91 90000 12345")
        assertEquals("Message from +91 ••••• ••345", PrivacyPresentationPolicy.heading(number, hide = false))
        assertEquals("Messages notification", PrivacyPresentationPolicy.heading(number, hide = true))
        assertFalse(PrivacyPresentationPolicy.heading(number, hide = false).contains("90000"))
    }

    @Test fun t3_headingForAPlainAppIsTheAppName_neverTheTitle() {
        val plain = note(space = Category.OTHER, title = title, text = body, app = "Notes App", pkg = "com.example.notes")
        assertEquals("Notes App notification", PrivacyPresentationPolicy.heading(plain, hide = false))
    }

    @Test fun t3_headingForAClipKindEventIsTheLabel() {
        labels.forEach { (type, label) -> assertEquals(label, PrivacyPresentationPolicy.heading(withEvent(type), hide = false)) }
    }

    @Test fun t5_senderNameIsShownOnlyWhenItIsAName_andFollowsHideNames() {
        val group = note(space = Category.PERSONAL, title = "Sales Team", text = body, app = "WhatsApp", pkg = "com.whatsapp", sender = "Ravi")
            .copy(isGroupConversation = true)
        assertEquals("Ravi", PrivacyPresentationPolicy.senderName(group, hide = false))
        assertNull(PrivacyPresentationPolicy.senderName(group, hide = true))
        val num = group.copy(sender = "+91 90000 12345")
        assertEquals("+91 ••••• ••345", PrivacyPresentationPolicy.senderName(num, hide = false))
        // Where the "sender" is really the title of a non-chat app, show nothing (the app name stands in): Senders.isNameFor.
        val notAName = note(space = Category.OTHER, title = "Peak scrolling hours", text = body, app = "cult.fit", pkg = "com.curefit.cultfit", sender = "Peak scrolling hours")
        assertNull(PrivacyPresentationPolicy.senderName(notAName, hide = false))
    }


    // ------------------------------------------------------------------ Phase 2C defect: names built into stored titles vs Hide names

    private fun upiRequest() = Msg.run(Msg.app("com.phonepe.app", "PhonePe", "PhonePe", "Rohit Sharma has requested Rs 2,500 from you. Approve in your UPI app."))

    @Test fun hideNames_upiRequestShowsNoRequesterAnywhere() {
        val n = upiRequest()
        assertEquals(EventType.UPI_REQUEST, n.event?.type)
        assertTrue("precondition: the pipeline extracted the name", n.event?.counterparty?.contains("Rohit") == true && n.event!!.title.contains("Rohit"))
        PrivacyPresentationPolicy.hideNames = true
        val shown = listOf(
            PrivacyPresentationPolicy.heading(n), Explainer.title(n, now, zone), eventSummary(n.event!!), EventLabel.of(n.event!!, n.appName),
            EventPhrase.of(n, now, zone).orEmpty(), Explainer.explain(n, now, zone).let { (it.because + it.title).joinToString("|") },
        )
        shown.forEach { assertFalse(it, it.contains("Rohit")) }
        assertEquals("Payment request", PrivacyPresentationPolicy.heading(n))
        assertEquals("Money requested", Explainer.title(n, now, zone))
    }

    @Test fun hideNamesOff_upiRequestMayShowTheRequesterAsADerivedFact() {
        val n = upiRequest()
        assertEquals("Payment request from Rohit Sharma", PrivacyPresentationPolicy.heading(n))
        assertEquals("Money requested by Rohit Sharma", Explainer.title(n, now, zone))
    }

    @Test fun hideNames_directMessageEventShowsNoSender() {
        val n = Msg.run(Msg.whatsapp("Asha Verma", "SENTINEL_BODY_xyz"))
        PrivacyPresentationPolicy.hideNames = true
        val shown = listOfNotNull(n.event?.let { EventLabel.of(it, n.appName) }, n.event?.let { eventSummary(it) }, Explainer.title(n, now, zone),
            PrivacyPresentationPolicy.heading(n), Explainer.explain(n, now, zone).because.joinToString("|"))
        shown.forEach { assertFalse(it, it.contains("Asha")) }
    }

    @Test fun hideNames_noNonClipKindTitleCarriesANameWhenHidden() {
        val named = listOf(EventType.UPI_REQUEST, EventType.MESSAGE)
        named.forEach { t ->
            PrivacyPresentationPolicy.hideNames = true
            val e = event(t, title = "x from Rohit Sharma", counterparty = "Rohit Sharma")
            assertFalse("$t", EventLabel.of(e).contains("Rohit"))
        }
    }

    @Test fun explicitHideIsPassedThrough_globalFlagOff() {
        PrivacyPresentationPolicy.hideNames = false
        val n = upiRequest()
        assertEquals("Payment request", PrivacyPresentationPolicy.heading(n, hide = true))
        assertFalse(EventLabel.of(n.event!!, n.appName, hide = true).contains("Rohit"))
        assertEquals("Payment request from Rohit Sharma", PrivacyPresentationPolicy.heading(n, hide = false))
    }

    // owner-approved wording 24 Oct ("ok approved" with Master's recommended revisions): display labels only, stored titles unchanged
    @Test fun approvedRevisedLabels_displayOnly() {
        fun l(t: EventType, title: String) = EventLabel.of(event(t, title = title))
        assertEquals("EMI due", l(EventType.EMI_DUE, "EMI payment"))
        assertEquals("Credit card payment due", l(EventType.CARD_DUE, "Credit card payment"))
        assertEquals("Bill due", l(EventType.BILL_DUE, "Bill payment"))
        assertEquals("Electricity bill", l(EventType.BILL_DUE, "Electricity bill"))
        assertEquals("Delivery update", l(EventType.DELIVERY, "Delivery on the way"))
        assertEquals("Delivered", l(EventType.DELIVERY, "Delivered"))
        assertEquals("Possible unusual activity", l(EventType.SUSPICIOUS, "Unusual activity"))
        assertEquals("Possible unusual activity on XX1234", l(EventType.SUSPICIOUS, "Unusual activity on XX1234"))
    }

    @Test fun approvedRevisedLabels_phraseDoesNotDoubleDue() {
        val bill = note(space = Category.FINANCE, app = "Some Bank", event = event(EventType.BILL_DUE, title = "Bill payment", dueAt = now + Fixtures.DAY))
        assertEquals("Bill due tomorrow", EventPhrase.of(bill, now, zone))
        val emi = note(space = Category.FINANCE, app = "Some Bank", event = event(EventType.EMI_DUE, title = "EMI payment", dueAt = now + Fixtures.DAY))
        assertEquals("EMI due tomorrow", EventPhrase.of(emi, now, zone))
    }

    @Test fun approvedDetailNote_neverImpliesTheMessageIsReadable() {
        val note = com.riyo.app.ui.screens.textNotShownNote("WhatsApp")
        assertEquals("Riyo keeps the message text on this phone to sort your notifications. It isn't shown here.", note)
        assertFalse(note.contains("Open"))
    }
}
