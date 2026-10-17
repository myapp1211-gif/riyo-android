package com.riyo.app.domain

import com.riyo.app.data.prefs.RiyoSettings
import com.riyo.app.domain.engine.RedactionSignal
import com.riyo.app.domain.engine.RelayAction
import com.riyo.app.domain.engine.RelayContext
import com.riyo.app.domain.engine.RelayKind
import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V4 Amendment A14 rev 4 §2 (DRAFT, MC-5): Riyo reduces notification noise. Every collected notification moves after the
 * switch-on, except what §2.2 keeps on the phone; alerts per §2.4; everything else is one quiet summary. Synthetic content.
 */
class RelayScopeA14Test {
    private val now = 1_800_000_000_000L
    private val bank = "com.synthetic.bank"
    private val hdfcApp = "com.snapwork.hdfc"
    private val sms = "com.google.android.apps.messaging"

    private fun n(
        title: String = "Bank", text: String = "Your statement is ready", sender: String? = null, pkg: String = bank,
        level: PriorityLevel = PriorityLevel.NORMAL, event: ExtractedEvent? = null, pinned: Boolean = false,
        codes: Set<Reason> = emptySet(), at: Long = now - 30_000L,
    ) = RiyoNotification(1, "k1", pkg, "Bank", title, text, sender, at, Category.FINANCE, 50, level, emptyList(),
        isRead = false, isPinned = pinned, feedback = 0, isDemo = false, event = event, reaction = ShadeReaction.NONE, reasonCodes = codes)

    private fun ctx(
        cat: String? = null, ongoing: Boolean = false, noClear: Boolean = false, fgs: Boolean = false,
        now0: Boolean = false, shares: Boolean = false, before: Boolean = false, actions: List<RelayAction> = emptyList(),
        mode: AttentionMode = AttentionMode.NORMAL, alerts: Int = 0, lastForChat: Long? = null, hidden: Boolean = false,
        callStyle: Boolean = false, fullScreen: Boolean = false, switchedOn: Boolean = true, media: Boolean = false, progress: Boolean = false,
    ) = RelayContext(emptySet(), true, true, mode, emptyList(), cat, ongoing, sharesWithProtected = shares, surfacedNow = now0, now = now,
        alertsThisHour = alerts, lastAlertForChatAt = lastForChat, nonClearable = noClear, foregroundService = fgs,
        postedBeforeRelayOn = before, actions = actions, contentHidden = hidden, callStyle = callStyle, fullScreenIntent = fullScreen,
        chosenOnly = if (switchedOn) null else emptySet(), media = media, progress = progress)

    private fun kind(n: RiyoNotification, c: RelayContext = ctx()) = RelayPolicy.decide(n, c).kind
    private fun reason(n: RiyoNotification, c: RelayContext = ctx()) = RelayPolicy.decide(n, c).reason

    @After fun resetFlags() { RelayPolicy.Flags.billsMove = false }

    // ---- §2.1 everything collected moves (after the switch-on)

    @Test fun s1_moneyInvestmentRemindersEventsPinnedMissedCallsQuietPromotions_move() {
        assertEquals("debit", RelayKind.BUNDLE, kind(n(title = "Debited", text = "Rs.4,500.00 debited from A/c XX12 for UPI payment",
            event = ExtractedEvent(EventType.DEBIT, "Rs 4,500 debited", 4500.0))))
        assertEquals("investment", RelayKind.BUNDLE, kind(n(pkg = "com.nextbillion.groww", title = "Order executed",
            text = "Your buy order for 10 shares was executed")))
        assertEquals("reminder", RelayKind.BUNDLE, kind(n(title = "Reminder", text = "Call the plumber"), ctx(cat = "reminder")))
        assertEquals("calendar", RelayKind.BUNDLE, kind(n(title = "Team sync", text = "In 10 minutes"), ctx(cat = "event")))
        assertEquals("pinned", RelayKind.BUNDLE, kind(n(pinned = true)))
        assertEquals("missed call", RelayKind.BUNDLE, kind(n(title = "Missed voice call", text = "Asha"), ctx(cat = "missed_call")))
        assertEquals("kept quiet", RelayKind.BUNDLE, kind(n(level = PriorityLevel.NOISE)))
        assertEquals("promotion", RelayKind.BUNDLE, kind(n(codes = setOf(Reason.PROMOTIONAL))))
    }

    @Test fun s1_noPerAppSwitch_beforeTheSwitchOn_nothingMoves() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(switchedOn = false)))
        assertFalse("not switched on: nothing covered", RiyoSettings().relayCovers(bank))
        assertFalse(RiyoSettings().relayActive)
        assertFalse("an app chosen before A14 is not special", RiyoSettings(riyoOnlyApps = setOf(bank)).relayCovers(bank))
        val on = RiyoSettings(relayOnSince = 1L)
        assertTrue(on.relayCovers(bank)); assertTrue(on.relayCovers("org.installed.today")); assertTrue(on.relayActive)
        assertTrue("Pull exceptions are not a control any more", RiyoSettings(relayOnSince = 1L, pullMode = true, pullExceptions = setOf(bank)).relayCovers(bank))
    }

    // ---- §2.2(a) codes

    @Test fun s2a_codesStay() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "OTP", text = "482913 is your OTP. Valid for 10 mins.", event = ExtractedEvent(EventType.OTP, "One-time code"))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "WhatsApp", text = "Your WhatsApp code is 482-913. Don't share it.")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Missed call", text = "Your verification code is 482913"), ctx(cat = "missed_call")))
    }

    // ---- §2.2(b) hidden content, locale-independent, fail-safe

    /** Signed §2.2(b), OWNER-A14-APPHIDDEN-1015: only content ANDROID hides stays; an app's own hiding may move. */
    @Test fun s2b_androidHidden_stays_appHidden_moves() {
        assertEquals("hasSensitiveContent = true", RelayKind.KEEP_ON_PHONE, kind(n(title = "Messages", text = "482913"), ctx(hidden = true)))
        assertEquals("Android hid its content", reason(n(), ctx(hidden = true)))
        assertEquals("an app's own 'Contents hidden' moves", RelayKind.BUNDLE,
            kind(n(pkg = "com.whatsapp", title = "WhatsApp", text = "Contents hidden"), ctx(hidden = false)))
        assertEquals("an app's own '1 new message' moves", RelayKind.BUNDLE,
            kind(n(pkg = "com.whatsapp", title = "WhatsApp", text = "1 new message"), ctx(hidden = false)))
        assertFalse("relay no longer reads the English placeholder itself", RelayPolicy.staysOnPhone(n(text = "Contents hidden"), null))
        // The signal: API 35+ flag first; Android's own localised string otherwise (whole text only); fail-safe on 35+ when
        // neither is readable. AOSP English values (android-35 and android-37 framework resources, aapt2 dump):
        // redacted_notification_message = "Sensitive notification content hidden"; redacted_notification_action_title = "".
        val en = setOf("Sensitive notification content hidden"); val enAction = setOf("")
        assertTrue("flag set", RedactionSignal.hidden(36, true, en, enAction, listOf("Asha", "Dinner"), emptyList()))
        assertFalse("flag clear, app wrote 'Contents hidden'", RedactionSignal.hidden(36, false, en, enAction, listOf("WhatsApp", "Contents hidden"), emptyList()))
        assertTrue("Android's English placeholder as the whole text", RedactionSignal.hidden(34, null, en, enAction, listOf("Messages", "Sensitive notification content hidden"), emptyList()))
        assertTrue("trimmed, any case", RedactionSignal.hidden(34, null, en, enAction, listOf("  sensitive notification content HIDDEN "), emptyList()))
        assertFalse("the words inside an ordinary sentence still move", RedactionSignal.hidden(34, null, en, enAction,
            listOf("Riyo", "Settings: Sensitive notification content hidden on your lock screen is on"), emptyList()))
        assertFalse("an empty Android action placeholder never matches (it is ignored)", RedactionSignal.hidden(34, null, en, enAction, listOf("Bank"), listOf("")))
        val fr = setOf("Contenu de notification sensible masqué"); val frAction = setOf("Masqué")
        assertTrue("below API 35: Android's own placeholder in French", RedactionSignal.hidden(34, null, fr, frAction, listOf("Messages", "Contenu de notification sensible masqué"), emptyList()))
        assertTrue("a redacted button label, whole label only", RedactionSignal.hidden(34, null, fr, frAction, listOf("Bank", "Statement"), listOf("Masqué")))
        assertFalse("a label merely containing it moves", RedactionSignal.hidden(34, null, fr, frAction, listOf("Bank"), listOf("Non masqué")))
        assertFalse("below API 35, real words", RedactionSignal.hidden(34, null, fr, frAction, listOf("Asha", "Dinner at 8?"), emptyList()))
        assertTrue("API 35+, neither flag nor strings: can't tell, stays", RedactionSignal.hidden(36, null, null, null, listOf("Asha", "Dinner at 8?"), emptyList()))
        assertFalse("below API 35 without Android's strings: nothing redacted for listeners", RedactionSignal.hidden(34, null, null, null, listOf("Asha"), emptyList()))
    }

    // ---- §2.2(c) safety actions, by type; convenience actions don't keep an item

    private fun a(title: String, semantic: Int = 0, reply: Boolean = false) = RelayAction(title, semantic, reply)

    @Test fun s2c_safetyActions_stay() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Approve login from Chrome?"), ctx(actions = listOf(a("Approve"), a("Decline")))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Is it you trying to sign in?"), ctx(actions = listOf(a("Yes, it’s me"), a("No, secure account")))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "UPI mandate request from Netflix"), ctx(actions = listOf(a("Pay")))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Card XX1234 used"), ctx(actions = listOf(a("Block card")))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Confirm your identity"), ctx(actions = listOf(a("Verify")))))
        assertEquals("has a safety button Riyo can't keep", reason(n(), ctx(actions = listOf(a("Approve")))))
        assertEquals("any action on a UPI request", RelayKind.KEEP_ON_PHONE,
            kind(n(text = "Ravi is requesting Rs 500", event = ExtractedEvent(EventType.UPI_REQUEST, "Payment request", 500.0)), ctx(actions = listOf(a("View request")))))
        assertEquals("any action on a failed payment", RelayKind.KEEP_ON_PHONE,
            kind(n(text = "Payment failed", event = ExtractedEvent(EventType.PAYMENT_FAILED, "Payment failed")), ctx(actions = listOf(a("View details")))))
        val debit = n(text = "Rs.450.00 debited from A/c XX12", event = ExtractedEvent(EventType.DEBIT, "Debited", 450.0))
        assertEquals("a label Riyo can't read, on a money item", RelayKind.KEEP_ON_PHONE, kind(debit, ctx(actions = listOf(a("विवरण देखें")))))
    }

    /** rev 5: convenience actions never keep an item, even a suspicious or failed-payment one; other actions on those do. */
    @Test fun s2c_bankSmsFraud_replyAndMarkRead_movesAndAlerts_blockCard_stays() {
        val fraud = n(pkg = sms, title = "AX-HDFCBK", text = "Unauthorised transaction detected on your card. Call 1800 if not you",
            event = ExtractedEvent(EventType.SUSPICIOUS, "Security alert"), codes = setOf(Reason.SAFETY_FLOOR))
        assertEquals(RelayKind.ALERT, kind(fraud, ctx(actions = listOf(a("Reply", semantic = 1, reply = true), a("Mark as read", semantic = 2)))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(fraud, ctx(actions = listOf(a("Reply", semantic = 1, reply = true), a("Block card")))))
        assertEquals("track on a UPI request is convenience", RelayKind.BUNDLE,
            kind(n(text = "Ravi is requesting Rs 500", event = ExtractedEvent(EventType.UPI_REQUEST, "Payment request", 500.0)), ctx(actions = listOf(a("Track")))))
    }

    /** rev 5: reminder and calendar items with native actions (Snooze, Done, Dismiss) stay; without actions they move. */
    @Test fun s2c_remindersWithNativeActions_stay_withoutMove() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Reminder", text = "Call the plumber"), ctx(cat = "reminder", actions = listOf(a("Snooze"), a("Done")))))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Team sync", text = "In 10 minutes"), ctx(cat = "event", actions = listOf(a("Dismiss")))))
        assertEquals(RelayKind.BUNDLE, kind(n(title = "Reminder", text = "Call the plumber"), ctx(cat = "reminder")))
        assertEquals(RelayKind.BUNDLE, kind(n(title = "Team sync", text = "In 10 minutes"), ctx(cat = "event")))
    }

    @Test fun s2c_convenienceActions_move() {
        val chat = n(title = "Asha", text = "Dinner at 8?", sender = "Asha", pkg = "com.whatsapp")
        assertEquals(RelayKind.BUNDLE, kind(chat, ctx(actions = listOf(a("Reply", semantic = 1, reply = true), a("Mark as read", semantic = 2)))))
        assertEquals(RelayKind.BUNDLE, kind(n(title = "Ravi", text = "Missed voice call"), ctx(cat = "missed_call", actions = listOf(a("Call back"), a("Message")))))
        assertEquals(RelayKind.BUNDLE, kind(n(title = "Order", text = "Your order has shipped"), ctx(actions = listOf(a("Track")))))
        val debit = n(text = "Rs.450.00 debited from A/c XX12", event = ExtractedEvent(EventType.DEBIT, "Debited", 450.0))
        assertEquals(RelayKind.BUNDLE, kind(debit, ctx(actions = listOf(a("Archive"), a("Mute"), a("Track"), a("View details")))))
    }

    // ---- §2.2(d) keep-list, §2.2(e) protected sources, §2.2(f) shared

    @Test fun s2d_keepList_stays() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(ongoing = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(noClear = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(fgs = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Asha", text = "Incoming voice call"), ctx(cat = "call")))
        assertEquals("call style", RelayKind.KEEP_ON_PHONE, kind(n(title = "Asha", text = "Calling…"), ctx(callStyle = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Alarm", text = "7:00"), ctx(cat = "alarm")))
        assertEquals("full-screen intent", RelayKind.KEEP_ON_PHONE, kind(n(), ctx(fullScreen = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(cat = "navigation")))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(cat = "progress")))
    }

    /** §2.2(d) gaps (Phase 2 C3): media and progress/download stay even without their category and when not ongoing. */
    @Test fun s2d_mediaAndProgress_withoutCategoryOrOngoing_stay() {
        assertEquals("paused media (media session or MediaStyle)", RelayKind.KEEP_ON_PHONE, kind(n(title = "Song", text = "Artist"), ctx(media = true)))
        assertEquals("a download with a progress bar", RelayKind.KEEP_ON_PHONE, kind(n(title = "Downloading", text = "40%"), ctx(progress = true)))
        assertEquals("without either: moves", RelayKind.BUNDLE, kind(n(title = "Song", text = "Artist")))
    }

    @Test fun s2e_protectedSources_stay() {
        for (p in listOf("com.android.cellbroadcastreceiver", "com.google.android.cellbroadcastreceiver", "android",
                "com.google.android.apps.adm", "com.google.android.gms"))
            assertEquals(p, RelayKind.KEEP_ON_PHONE, kind(n(pkg = p, title = "Alert", text = "Something")))
    }

    @Test fun s2f_sharingWithSomethingThatStays_stays() = assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(shares = true)))

    // ---- §2.3 only new notifications

    @Test fun s3_postedBeforeTheSwitchOn_stays() {
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(), ctx(before = true)))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(title = "Payment failed", text = "Your payment failed",
            event = ExtractedEvent(EventType.PAYMENT_FAILED, "Payment failed")), ctx(before = true)))
        val s = RiyoSettings(relayOnSince = 10_000L)
        assertTrue(s.postedBeforeRelayOn(9_999L)); assertFalse(s.postedBeforeRelayOn(10_000L))
    }

    // ---- §2.4 alerts

    private val bankAppFraud = { n(pkg = hdfcApp, title = "HDFC Bank", text = "Suspicious transaction on your account. Not you? Call 1800",
        event = ExtractedEvent(EventType.SUSPICIOUS, "Security alert"), codes = setOf(Reason.SAFETY_FLOOR)) }
    private val bankSmsFraud = { n(pkg = sms, title = "AX-HDFCBK", text = "Unauthorised transaction detected on your card. Call 1800 if not you",
        codes = setOf(Reason.SAFETY_FLOOR)) }
    private val failed = { n(pkg = "com.phonepe.app", title = "Payment failed", text = "Your payment of Rs 999 failed", event = ExtractedEvent(EventType.PAYMENT_FAILED, "Payment failed")) }
    private val unusualSpend = { n(pkg = hdfcApp, title = "HDFC Bank", text = "International transaction of USD 40 on your HDFC Bank Credit Card XX1234",
        event = ExtractedEvent(EventType.DEBIT, "USD 40 spent", 3400.0)) }

    @Test fun s4iii_bankFraud_failedPayments_alwaysAlert_eachSounding() {
        for ((what, item) in listOf("bank app fraud" to bankAppFraud(), "bank SMS fraud" to bankSmsFraud(), "failed payment" to failed(),
                "unusual card spend" to unusualSpend())) {
            assertTrue(what, RelayPolicy.financialSecurityAlert(item))
            assertEquals("$what: not in Now", RelayKind.ALERT, kind(item, ctx(now0 = false)))
            assertEquals("$what: Sleep", RelayKind.ALERT, kind(item, ctx(mode = AttentionMode.SLEEP)))
            assertEquals("$what: past the hourly limit", RelayKind.ALERT, kind(item, ctx(alerts = RelayPolicy.ALERTS_PER_HOUR + 5)))
            assertEquals("$what: no burst suppression", RelayKind.ALERT, kind(item, ctx(lastForChat = now - 60_000L)))
            assertEquals("$what: arrived a while ago", RelayKind.ALERT, kind(item.copy(postedAt = now - 3_600_000L), ctx()))
        }
    }

    @Test fun s4iii_fraudFromAnUnknownSender_movesQuietly_neverAmplified() {
        val phishing = n(pkg = sms, title = "VK-REWRDS", text = "Your card is blocked due to suspicious activity. Click http://x.test to unblock",
            codes = setOf(Reason.SAFETY_FLOOR))
        assertFalse(RelayPolicy.financialSecurityAlert(phishing))
        assertEquals(RelayKind.BUNDLE, kind(phishing, ctx(now0 = false)))
        assertEquals("even if Riyo has it in Now", RelayKind.BUNDLE, kind(phishing, ctx(now0 = true)))
    }

    /** Reading R1: a failed payment from an unrecognised sender moves quietly. */
    @Test fun s4iii_failedPaymentFromAnUnrecognisedSender_movesQuietly() {
        val f = n(pkg = sms, title = "VK-OFFERS", text = "Your payment of Rs 999 failed", event = ExtractedEvent(EventType.PAYMENT_FAILED, "Payment failed"))
        assertFalse(RelayPolicy.financialSecurityAlert(f))
        assertEquals(RelayKind.BUNDLE, kind(f, ctx(now0 = true)))
    }

    /** Signed §2.4(iii) (R2 confirmed): bank-flagged card spends and fraud are not held by any of Riyo's quiet modes. */
    @Test fun s4iii_notHeldByAnyMode() {
        for (m in AttentionMode.entries) {
            assertEquals("fraud, $m", RelayKind.ALERT, kind(bankAppFraud(), ctx(mode = m)))
            assertEquals("card spend, $m", RelayKind.ALERT, kind(unusualSpend(), ctx(mode = m, alerts = 50)))
            assertEquals("failed payment, $m", RelayKind.ALERT, kind(failed(), ctx(mode = m, lastForChat = now - 1_000L)))
        }
    }

    @Test fun s4iii_cardSpends_ordinary_moveQuietly() {
        // No learned pattern and no amount threshold: a card spend the bank doesn't mark unusual moves quietly.
        val spend = n(pkg = hdfcApp, title = "HDFC Bank", text = "Rs 500 spent on HDFC Bank Credit Card XX1234 at AMAZON",
            event = ExtractedEvent(EventType.DEBIT, "Rs 500 spent", 500.0))
        assertFalse(RelayPolicy.financialSecurityAlert(spend))
        assertEquals(RelayKind.BUNDLE, kind(spend, ctx(now0 = false)))
    }

    @Test fun s4i_ii_nowAlerts_elseQuiet() {
        assertEquals(RelayKind.ALERT, kind(n(level = PriorityLevel.IMPORTANT), ctx(now0 = true)))
        assertEquals(RelayKind.BUNDLE, kind(n(level = PriorityLevel.IMPORTANT), ctx(now0 = false)))
        assertEquals("kept quiet never alerts", RelayKind.BUNDLE, kind(n(level = PriorityLevel.NOISE), ctx(now0 = true)))
    }

    // ---- §2.8 bills wait for OD-1

    @Test fun s8_bills_stayUntilOd1_thenMove() {
        val bill = n(title = "Electricity bill", text = "Your bill of Rs 1,240 is due on 20 Oct", event = ExtractedEvent(EventType.BILL_DUE, "Electricity bill", 1240.0))
        val card = n(title = "HDFC Bank", text = "Credit card payment of Rs 12,480 due tomorrow", event = ExtractedEvent(EventType.CARD_DUE, "Card due", 12480.0))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(bill)); assertEquals("a bill (waits for OD-1)", reason(bill))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(card))
        assertEquals(RelayKind.KEEP_ON_PHONE, kind(n(text = "Renew by 11 Oct", codes = setOf(Reason.BILL_DUE))))
        RelayPolicy.Flags.billsMove = true
        assertEquals(RelayKind.BUNDLE, kind(bill))
        assertEquals(RelayKind.BUNDLE, kind(card))
    }
}
