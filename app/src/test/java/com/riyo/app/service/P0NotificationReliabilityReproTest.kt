package com.riyo.app.service

import android.os.Looper
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.SourceDisposition
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.ShadeReaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * P0 notification reliability (ledger OWNER-P0-NOTIF-RELIABILITY-1012), reproduction phase. These tests assert TODAY'S
 * behaviour of the real listener + real repository with real StatusBarNotification objects (synthetic content only), so
 * the owner can see exactly which outcomes are by contract and which are candidate defects. No production change.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P0NotificationReliabilityReproTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var listener: RiyoNotificationListener
    private var nextId = 1

    @Before fun setUp() {
        runBlocking { c.settings.setCaptureLocked(false) }
        OwnRemovals.clearForTests()
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    @After fun tearDown() { OwnRemovals.clearForTests() }

    private fun sbn(pkg: String, title: String?, text: String?, id: Int = nextId++, postTime: Long = System.currentTimeMillis() - 60_000L): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true)
        title?.let { b.setContentTitle(it) }
        text?.let { b.setContentText(it) }
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, id, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), postTime)
    }

    private fun rows(): List<RiyoNotification> = runBlocking { c.repository.observeAll().first() }

    private fun awaitUntil(what: String, done: () -> Boolean) = runBlocking {
        withTimeout(15_000) {
            while (!done()) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) }
        }
        assertTrue(what, done())
    }

    /** Let queued listener work run, for "nothing happens" assertions. */
    private fun settle() = runBlocking { repeat(20) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }

    private fun post(s: StatusBarNotification): RiyoNotification {
        listener.onNotificationPosted(s)
        awaitUntil("stored") { rows().any { it.key == s.key && it.postedAt == s.postTime } }
        return rows().first { it.key == s.key && it.postedAt == s.postTime }
    }

    private fun remove(s: StatusBarNotification, reason: Int, expect: ShadeReaction?) {
        listener.onNotificationRemoved(s, null, reason)
        if (expect != null) awaitUntil("reaction $expect") { rows().first { it.key == s.key }.reaction == expect } else settle()
    }

    // Case 1: a normal notification reaches storage (History). Whether it reaches Home depends on its level (Case 4).
    @Test fun case01_eligibleNotification_isStored() {
        val r = post(sbn("com.synthetic.shop", "Order shipped", "Your order 1234 has shipped"))
        assertEquals(AttentionState.OPEN, r.state)
        assertEquals(ShadeReaction.NONE, r.reaction)
    }

    // Case 3: filter "title and text both empty" (toRaw returns null). Never stored, only counted as filtered at source.
    // Candidate explanation for com.evamall.evacustomer NOT SEEN in the 11 Oct shade check (HYPOTHESIS until the device
    // shows its notifications carry no title/text).
    @Test fun case03_emptyTitleAndText_isRejectedBeforeStorage() {
        val s = sbn("com.synthetic.empty", null, null)
        listener.onNotificationPosted(s)
        settle()
        assertTrue("empty title+text is never stored", rows().none { it.key == s.key })
    }

    // Case 4: stored but not on Home: Home's attention flow takes only CRITICAL/IMPORTANT (or pinned / reach); a NORMAL,
    // LOW or NOISE row lives in History only (Models.kt:112, Attention.kt:39). By design ("not a mirror").
    @Test fun case04_lowValueRow_isStoredButNotInAttention() {
        val r = post(sbn("com.synthetic.news", "Top stories", "Five things to read this evening"))
        assertFalse("a low-value row does not need attention (History only)", r.needsAttention)
        assertFalse(com.riyo.app.domain.engine.AttentionPlanner.isOpen(r, System.currentTimeMillis()))
    }

    // Case 5: the same key and same content within REPOST_WINDOW (6 h) is ONE row (NotificationRepository.kt:184).
    @Test fun case05_identicalRepost_isOneRow() {
        val first = sbn("com.synthetic.shop", "Sale", "Forty percent off", id = 7)
        post(first)
        listener.onNotificationPosted(sbn("com.synthetic.shop", "Sale", "Forty percent off", id = 7, postTime = first.postTime + 1_000))
        settle()
        assertEquals(1, rows().count { it.key == first.key })
    }

    // Case 6: update in place: same key, new content = a new row in the same instance (linkInstance).
    @Test fun case06_updateWithNewContent_isANewRow() {
        val first = sbn("com.synthetic.shop", "Order", "Packed", id = 8)
        post(first)
        post(sbn("com.synthetic.shop", "Order", "Shipped", id = 8, postTime = first.postTime + 1_000))
        assertEquals(2, rows().count { it.key == first.key })
    }

    // Case 7: tap with auto-cancel → REASON_CLICK → SOURCE_OPENED: stays OPEN, leaves the Home flow (no obligation).
    @Test fun case07_tapClick_recordsOpened_leavesHomeFlow_neverHandled() {
        val s = sbn("com.synthetic.chat", "Asha", "Lunch was great")
        post(s)
        remove(s, NotificationListenerService.REASON_CLICK, ShadeReaction.OPENED)
        val r = rows().first { it.key == s.key }
        assertEquals(AttentionState.OPEN, r.state)
        assertEquals(SourceDisposition.SOURCE_OPENED, AttentionLifecycle.disposition(r))
        assertTrue(AttentionLifecycle.leavesHomeFlow(r))
    }

    // Case 8: tapped but left in the shade: Android sends no callback, so nothing changes (platform limit).
    @Test fun case08_noRemovalCallback_nothingChanges() {
        val s = sbn("com.synthetic.chat", "Asha", "Are you coming")
        post(s)
        settle()
        assertEquals(ShadeReaction.NONE, rows().first { it.key == s.key }.reaction)
    }

    // Case 9: user swipe → REASON_CANCEL → SOURCE_SWIPED, leaves the Home flow, stays OPEN.
    @Test fun case09_swipe_recordsDismissed_leavesHomeFlow() {
        val s = sbn("com.synthetic.chat", "Ravi", "See you")
        post(s)
        remove(s, NotificationListenerService.REASON_CANCEL, ShadeReaction.DISMISSED)
        val r = rows().first { it.key == s.key }
        assertEquals(AttentionState.OPEN, r.state)
        assertTrue(AttentionLifecycle.leavesHomeFlow(r))
    }

    // F-B1(a) (OWNER-P0-ANSWERS-1012, amends V4 Decision 2): the source app cancels its notification (typical after you
    // open the chat in the app) → REASON_APP_CANCEL → SOURCE_CLEARED_BY_APP → leaves the Home flow like a tap. Stays OPEN,
    // never HANDLED, labelled "Removed by App", still in History. Learning unchanged: only a tap teaches.
    @Test fun failureB_appCancel_leavesHomeFlow_staysOpen_noLearning() {
        val s = sbn("com.synthetic.chat", "Asha", "Lunch was lovely")
        post(s)
        remove(s, NotificationListenerService.REASON_APP_CANCEL, ShadeReaction.CLEARED_BY_APP)
        val r = rows().first { it.key == s.key }
        assertEquals(AttentionState.OPEN, r.state)
        assertEquals("Removed by App", AttentionLifecycle.disposition(r).label)
        assertTrue("CLEARED_BY_APP leaves the Home flow (F-B1a)", AttentionLifecycle.leavesHomeFlow(r))
        assertEquals("an app clear teaches nothing", 0, opened())
        // The measurement works: a tap does teach.
        val t = sbn("com.synthetic.chat", "Asha", "See you soon")
        post(t)
        remove(t, NotificationListenerService.REASON_CLICK, ShadeReaction.OPENED)
        awaitUntil("a tap teaches") { opened() == 1 }
    }

    private fun opened(): Int = runBlocking { c.repository.observeLearned().first().sumOf { it.snapshot.opened } }

    // F-B1(c): a bill the parser understands stays after the app clears it, until its due date.
    @Test fun billAfterAppCancel_staysUntilItsDueDate() {
        val dueDay = java.time.LocalDate.now().plusDays(5)
        val label = dueDay.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))
        val s = sbn("com.synthetic.bank", "Credit card bill due", "Rs 4,560 due on $label for card XX4321")
        post(s)
        remove(s, NotificationListenerService.REASON_APP_CANCEL, ShadeReaction.CLEARED_BY_APP)
        val r = rows().first { it.key == s.key }
        val due = r.event?.dueAt
        assertTrue("fixture: the parser extracts the due date (${r.event?.type})", due != null)
        assertFalse("a dated obligation stays on Home", AttentionLifecycle.leavesHomeFlow(r))
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(r, due!! - 3_600_000L))
    }

    // F-B1(b): a one-time code leaves Home once its notification is removed by you or the app. Still OPEN (History).
    @Test fun otpRemoved_leavesHomeFlow() {
        listOf(NotificationListenerService.REASON_CLICK to ShadeReaction.OPENED, NotificationListenerService.REASON_CANCEL to ShadeReaction.DISMISSED,
            NotificationListenerService.REASON_APP_CANCEL to ShadeReaction.CLEARED_BY_APP).forEach { (reason, expect) ->
            val s = sbn("com.synthetic.bank", "OTP", "48${reason}913 is your OTP. Valid for 10 mins.", postTime = System.currentTimeMillis() - 30_000L)
            val stored = post(s)
            assertTrue("fixture is a code", AttentionLifecycle.isOtp(stored))
            assertFalse("in the shade: not out of the Home flow", AttentionLifecycle.leavesHomeFlow(stored))
            remove(s, reason, expect)
            val r = rows().first { it.key == s.key }
            assertTrue("$expect: a removed code leaves Home", AttentionLifecycle.leavesHomeFlow(r))
            assertEquals(AttentionState.OPEN, r.state)
        }
    }

    // FAILURE B: a child removed because its group summary was cancelled (REASON_GROUP_SUMMARY_CANCELED = 12; on stock
    // Android a tap or swipe on a collapsed group does this to the children) is mapped to CLEARED_IN_BULK, which stays.
    @Test fun failureB_groupSummaryCanceled_child_staysInHomeFlow() {
        val s = sbn("com.synthetic.chat", "Asha", "Second message")
        post(s)
        remove(s, NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED, ShadeReaction.CLEARED_IN_BULK)
        assertFalse(AttentionLifecycle.leavesHomeFlow(rows().first { it.key == s.key }))
    }

    // Removal reasons that say nothing (timeout, snooze...) are ignored.
    @Test fun timeout_isIgnored() {
        val s = sbn("com.synthetic.shop", "Deal", "Ends soon")
        post(s)
        remove(s, NotificationListenerService.REASON_TIMEOUT, null)
        assertEquals(ShadeReaction.NONE, rows().first { it.key == s.key }.reaction)
    }

    // Case 13 + 14: an obligation stays after a tap, and no removal ever makes anything HANDLED.
    @Test fun case13_14_obligationStaysAfterTap_noHandledFromAnyRemoval() {
        val label = java.time.LocalDate.now().plusDays(5).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))
        val bill = sbn("com.synthetic.bank", "Credit card bill due", "Rs 4,560 due on $label for card XX4321")
        post(bill)
        remove(bill, NotificationListenerService.REASON_CLICK, ShadeReaction.OPENED)
        val r = rows().first { it.key == bill.key }
        assertTrue("fixture: the parser extracts the due date", r.event?.dueAt != null)
        assertFalse("a dated obligation never leaves Home on a tap", AttentionLifecycle.leavesHomeFlow(r))
        listOf(NotificationListenerService.REASON_CANCEL to ShadeReaction.DISMISSED, NotificationListenerService.REASON_APP_CANCEL to ShadeReaction.CLEARED_BY_APP,
            NotificationListenerService.REASON_CANCEL_ALL to ShadeReaction.CLEARED_IN_BULK, NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED to ShadeReaction.CLEARED_IN_BULK,
            NotificationListenerService.REASON_LISTENER_CANCEL to ShadeReaction.CLEARED_BY_APP).forEach { (reason, expect) ->
            val s = sbn("com.synthetic.chat", "Ravi", "Message $reason")
            post(s)
            remove(s, reason, expect)
        }
        val otp = sbn("com.synthetic.bank", "OTP", "730114 is your OTP. Valid for 10 mins.", postTime = System.currentTimeMillis() - 30_000L)
        post(otp)
        remove(otp, NotificationListenerService.REASON_CLICK, ShadeReaction.OPENED)
        assertEquals("bill + 5 chats + code", 7, rows().size)
        assertTrue("no removal makes anything HANDLED", rows().all { it.state == AttentionState.OPEN })
        assertTrue("and no removal ends an instance", rows().all { it.instanceEnd == null })
    }

    // F-A1 (approved): a same-text post under the same key arriving AFTER the user tapped the earlier one is a new
    // arrival: its own row, not out of the Home flow. Before the fix it was merged into the tapped row.
    @Test fun repostWithSameContentAfterTap_isANewArrival() {
        val first = sbn("com.synthetic.chat", "Shop", "You have a new message", id = 9, postTime = System.currentTimeMillis() - 60 * 60_000L)
        post(first)
        remove(first, NotificationListenerService.REASON_CLICK, ShadeReaction.OPENED)
        val again = sbn("com.synthetic.chat", "Shop", "You have a new message", id = 9, postTime = System.currentTimeMillis() + 1_000L)
        val fresh = post(again)
        assertEquals(2, rows().count { it.key == first.key })
        assertEquals(ShadeReaction.NONE, fresh.reaction)
        assertFalse(AttentionLifecycle.leavesHomeFlow(fresh))
        assertEquals("the tapped row keeps its record", ShadeReaction.OPENED, rows().first { it.key == first.key && it.postedAt == first.postTime }.reaction)
    }

    @Test fun repostWithSameContentAfterSwipe_isANewArrival() {
        val first = sbn("com.synthetic.chat", "Shop", "You have a new message", id = 10, postTime = System.currentTimeMillis() - 60 * 60_000L)
        post(first)
        remove(first, NotificationListenerService.REASON_CANCEL, ShadeReaction.DISMISSED)
        post(sbn("com.synthetic.chat", "Shop", "You have a new message", id = 10, postTime = System.currentTimeMillis() + 1_000L))
        assertEquals(2, rows().count { it.key == first.key })
    }

    // F-A1 boundary: a re-post whose post time is not later than the user's reaction (a late delivery of the same post)
    // stays merged; so does a duplicate while the original is still in the shade (case05).
    @Test fun repostPostedBeforeTheReaction_staysMerged() {
        val first = sbn("com.synthetic.chat", "Shop", "You have a new message", id = 11)
        post(first)
        remove(first, NotificationListenerService.REASON_CLICK, ShadeReaction.OPENED)
        listener.onNotificationPosted(sbn("com.synthetic.chat", "Shop", "You have a new message", id = 11, postTime = first.postTime + 1_000L))
        settle()
        assertEquals(1, rows().count { it.key == first.key })
        assertEquals(ShadeReaction.OPENED, rows().single { it.key == first.key }.reaction)
    }

    // F-A1 scope choice: a bulk clear or the app's own clear is not the user's tap or swipe; a same-text re-post stays
    // merged (bulk stays on Home anyway; an app resync after you read it must not resurface).
    @Test fun repostAfterBulkClear_staysMerged() {
        val first = sbn("com.synthetic.chat", "Shop", "You have a new message", id = 12, postTime = System.currentTimeMillis() - 60 * 60_000L)
        post(first)
        remove(first, NotificationListenerService.REASON_CANCEL_ALL, ShadeReaction.CLEARED_IN_BULK)
        listener.onNotificationPosted(sbn("com.synthetic.chat", "Shop", "You have a new message", id = 12, postTime = System.currentTimeMillis() + 1_000L))
        settle()
        assertEquals(1, rows().count { it.key == first.key })
    }

    // Case 2: an app the user excluded is never stored.
    @Test fun case02_excludedApp_isNotStored() {
        runBlocking { c.repository.addRule(com.riyo.app.domain.model.RuleScope.APP, com.riyo.app.domain.model.RuleAction.EXCLUDE, "Excluded", packageName = "com.synthetic.excluded") }
        val s = sbn("com.synthetic.excluded", "Hello", "Anything at all")
        listener.onNotificationPosted(s)
        settle()
        assertTrue(rows().none { it.key == s.key })
    }

    // Case 11: (re)connect catches up on what Android still shows; a second connect adds nothing.
    @Test fun case11_reconnect_catchesUpTheShade_once() {
        val a = sbn("com.synthetic.shop", "Order shipped", "Order 77 shipped")
        val b = sbn("com.synthetic.bank", "Credited", "Rs 500 credited to your account")
        shadowOf(listener).addActiveNotification(a); shadowOf(listener).addActiveNotification(b)
        listener.onListenerConnected()
        awaitUntil("caught up") { rows().map { it.key }.containsAll(listOf(a.key, b.key)) }
        RiyoNotificationListener.runningCatchUpForTests()?.let { runBlocking { it.join() } }
        listener.onListenerConnected()
        RiyoNotificationListener.runningCatchUpForTests()?.let { runBlocking { it.join() } }
        settle()
        assertEquals(1, rows().count { it.key == a.key }); assertEquals(1, rows().count { it.key == b.key })
    }
}
