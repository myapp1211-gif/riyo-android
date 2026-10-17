package com.riyo.app.service

import android.app.Notification
import android.os.Looper
import android.os.Process
import android.service.notification.NotificationListenerService.REASON_LISTENER_CANCEL
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.behaviour.UsageSession
import com.riyo.app.domain.engine.AttentionLifecycle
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
 * NOTE 2 (Phase 2): a removal Riyo itself caused (tidy, relay) whose callback arrives after the in-memory OwnRemovals mark is
 * gone (2-minute expiry, or a restart) must not be read as the app's clear ("Removed by App", which now leaves Home).
 *
 * FIX 3 (OWNER-P0-ANSWERS-1012 "it should leave once i open the source app"; amends Decision 2's APP_VISITED row): a visit of
 * at least 3 s to an app (Android's usage sessions) makes that app's items received before the visit leave the Home flow,
 * for every app, relay or not. Stays OPEN, never HANDLED, no learning; obligations stay; a one-time code leaves.
 * Real listener and repository; synthetic content only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LateOwnRemovalAndAppVisitTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var listener: RiyoNotificationListener
    private var nextId = 300

    @Before fun setUp() {
        runBlocking { c.settings.setCaptureLocked(false) }
        OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    // Settings (and the failed-save count) outlive a test: stop this listener's work so none of it runs on afterwards.
    @After fun tearDown() { runCatching { listener.onDestroy() }; OwnRemovals.clearForTests(); GroupRemovals.clearForTests(); RiyoNotificationListener.markObservedForTests(null, null) }

    private fun sbn(pkg: String, title: String, text: String, ago: Long = 10 * 60_000L, category: String? = null): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
        category?.let { b.setCategory(it) }
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, nextId++, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), System.currentTimeMillis() - ago)
    }

    private fun rows(): List<RiyoNotification> = runBlocking { c.repository.observeAll().first() }
    private fun row(s: StatusBarNotification) = rows().first { it.key == s.key }
    private fun opened(): Int = runBlocking { c.repository.observeLearned().first().sumOf { it.snapshot.opened } }

    private fun awaitUntil(what: String, done: () -> Boolean) = runBlocking {
        withTimeout(15_000) { while (!done()) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }
        assertTrue(what, done())
    }

    private fun settle() = runBlocking { repeat(20) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }

    private fun post(s: StatusBarNotification): RiyoNotification {
        listener.onNotificationPosted(s)
        awaitUntil("stored") { rows().any { it.key == s.key } }
        return row(s)
    }

    // ---------------------------------------------------------------- NOTE 2

    @Test fun riyosTidy_whoseCallbackComesAfterTheMarkExpired_staysRiyos() {
        listener.onListenerConnected()
        RiyoNotificationListener.runningCatchUpForTests()?.let { runBlocking { it.join() } }
        val s = sbn("com.synthetic.shop", "Sale", "Forty percent off today")
        shadowOf(listener).addActiveNotification(s)
        post(s)
        RiyoNotificationListener.tidy(listOf(s.key))
        settle()
        OwnRemovals.clearForTests()                                   // the 2-minute mark is gone (or Riyo restarted)
        listener.onNotificationRemoved(s, null, REASON_LISTENER_CANCEL)
        settle()
        assertEquals("Riyo's own tidy is never the app's clear", ShadeReaction.CLEARED_BY_RIYO, row(s).reaction)
        assertFalse("and it does not leave Home as if you dealt with it", AttentionLifecycle.leavesHomeFlow(row(s)))
    }

    @Test fun riyosRelay_whoseCallbackComesAfterTheMarkExpired_staysRelayed() {
        val s = sbn("com.synthetic.chat", "Asha", "Dinner at 8?")
        post(s)
        runBlocking { c.repository.markRelayed(s.key) }               // the relay's durable mark, made before it cancels
        OwnRemovals.clearForTests()
        listener.onNotificationRemoved(s, null, REASON_LISTENER_CANCEL)
        settle()
        assertEquals(ShadeReaction.RELAYED_BY_RIYO, row(s).reaction)
    }

    // ---------------------------------------------------------------- FIX 3

    private fun visit(pkg: String, startAgo: Long, endAgo: Long): Int {
        val now = System.currentTimeMillis()
        return runBlocking { c.repository.reconcileSeenInApp(listOf(UsageSession(pkg, now - startAgo, now - endAgo)), now) }
    }

    private fun shopRelayOff(block: () -> Unit) {
        runBlocking { c.settings.setRiyoOnly("com.synthetic.shop", false) }
        try { block() } finally { runBlocking { c.settings.setRiyoOnly("com.synthetic.shop", true) } }
    }

    @Test fun aVisitToTheApp_afterTheItem_leavesHome_withoutRelay() = shopRelayOff {
        // A14 (DRAFT): relay is on by default; this test is about an app whose relay is off, so it is turned off.
        assertFalse("relay is not involved", runBlocking { c.settings.current().relayCovers("com.synthetic.shop") })
        // Not an event in motion (a shipped order is, and would stay as an obligation).
        val s = sbn("com.synthetic.shop", "Weekend sale", "Forty percent off everything", ago = 10 * 60_000L)
        post(s)
        assertEquals(1, visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L))
        val r = row(s)
        assertEquals(ShadeReaction.SEEN_IN_APP, r.reaction)
        assertTrue("an app visit leaves the Home flow", AttentionLifecycle.leavesHomeFlow(r))
        assertEquals(AttentionState.OPEN, r.state)
        assertEquals("Opened the app", AttentionLifecycle.disposition(r).label)
        assertEquals("no learning from a visit", 0, opened())
    }

    @Test fun anItemPostedAfterTheVisit_stays() {
        val s = sbn("com.synthetic.shop", "Order shipped", "Your order 5678 has shipped", ago = 2 * 60_000L)
        post(s)
        assertEquals(0, visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L))
        assertEquals(ShadeReaction.NONE, row(s).reaction)
        assertFalse(AttentionLifecycle.leavesHomeFlow(row(s)))
    }

    @Test fun aFlickerOrAnotherApp_changesNothing() {
        val s = sbn("com.synthetic.shop", "Order shipped", "Your order 9012 has shipped")
        post(s)
        assertEquals("under 3 s", 0, visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 5 * 60_000L - 1_000L))
        assertEquals("another app", 0, visit("com.synthetic.other", startAgo = 5 * 60_000L, endAgo = 4 * 60_000L))
        assertEquals(ShadeReaction.NONE, row(s).reaction)
    }

    @Test fun aBillStays_aCodeLeaves_nothingIsHandled() {
        val label = java.time.LocalDate.now().plusDays(5).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))
        val bill = sbn("com.synthetic.bank", "Credit card bill due", "Rs 4,560 due on $label for card XX4321", ago = 9 * 60_000L)
        val code = sbn("com.synthetic.bank", "OTP", "730114 is your OTP. Valid for 10 mins.", ago = 6 * 60_000L)
        post(bill); post(code)
        assertTrue("fixture: dated", row(bill).event?.dueAt != null)
        assertTrue("fixture: a code", AttentionLifecycle.isOtp(row(code)))
        visit("com.synthetic.bank", startAgo = 5 * 60_000L, endAgo = 4 * 60_000L)
        assertFalse("a bill stays until its due date", AttentionLifecycle.leavesHomeFlow(row(bill)))
        assertTrue("a code leaves once you opened its app", AttentionLifecycle.leavesHomeFlow(row(code)))
        assertTrue(rows().all { it.state == AttentionState.OPEN })
    }

    @Test fun anAskInADirectChatStays() {
        val s = sbn("com.synthetic.chat", "Asha", "Can you send the file?", category = Notification.CATEGORY_MESSAGE)
        post(s)
        visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L)
        assertFalse("an open ask is an obligation", AttentionLifecycle.leavesHomeFlow(row(s)))
    }

    // Home and History stay consistent: an item that left the Home flow (app visit, app clear, group swipe) is still OPEN,
    // never in "Handled", and findable in History.
    @Test fun leftHome_staysOpenAndFindableInHistory() {
        val visited = sbn("com.synthetic.shop", "Weekend sale", "Forty percent off everything", ago = 10 * 60_000L)
        val cleared = sbn("com.synthetic.news", "Evening brief", "Five things to read", ago = 9 * 60_000L)
        post(visited); post(cleared)
        visit(visited.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L)
        listener.onNotificationRemoved(cleared, null, android.service.notification.NotificationListenerService.REASON_APP_CANCEL)
        awaitUntil("removed by app") { row(cleared).reaction == ShadeReaction.CLEARED_BY_APP }
        val now = System.currentTimeMillis()
        listOf(visited, cleared).forEach { s ->
            val r = row(s)
            assertTrue("${r.reaction}: out of the Home flow", AttentionLifecycle.leavesHomeFlow(r))
            assertFalse("${r.reaction}: not open in Attention", com.riyo.app.domain.engine.AttentionPlanner.isOpen(r, now))
            assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(r, now))
            assertTrue("${r.reaction}: in History", com.riyo.app.domain.engine.History.select(rows(), com.riyo.app.domain.engine.HistoryFilter.ALL, r.title, now).any { it.id == r.id })
            assertTrue("${r.reaction}: never listed as handled",
                com.riyo.app.domain.engine.History.select(rows(), com.riyo.app.domain.engine.HistoryFilter.HANDLED, "", now).none { it.id == r.id })
        }
    }

    // F1 (Phase 2 review of 7ff367d): after an app visit, a later Clear all or Riyo's tidy must not bring it back to Home.
    @Test fun visitThenClearAll_staysOffHome() {
        val s = sbn("com.synthetic.shop", "Weekend sale", "Forty percent off everything", ago = 10 * 60_000L)
        post(s)
        visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L)
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(s)))
        listener.onNotificationRemoved(s, null, android.service.notification.NotificationListenerService.REASON_CANCEL_ALL)
        settle()
        assertEquals(ShadeReaction.SEEN_IN_APP, row(s).reaction)
        assertTrue("still off Home", AttentionLifecycle.leavesHomeFlow(row(s)))
        assertTrue("and it did leave the shade", runBlocking { c.repository.leftShade(s.key) })
    }

    @Test fun visitThenRiyosTidy_staysOffHome() {
        val s = sbn("com.synthetic.shop", "Weekend sale", "Fifty percent off shoes", ago = 10 * 60_000L)
        post(s)
        visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L)
        runBlocking { c.repository.recordRiyoTidied(s.key, System.currentTimeMillis()) }
        assertEquals(ShadeReaction.SEEN_IN_APP, row(s).reaction)
        assertTrue("still off Home", AttentionLifecycle.leavesHomeFlow(row(s)))
    }

    @Test fun visitThenSwipe_isASwipe() {
        val s = sbn("com.synthetic.shop", "Weekend sale", "Sixty percent off bags", ago = 10 * 60_000L)
        post(s)
        visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L)
        listener.onNotificationRemoved(s, null, android.service.notification.NotificationListenerService.REASON_CANCEL)
        awaitUntil("swiped") { row(s).reaction == ShadeReaction.DISMISSED }
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(s)))
    }

    // F1, owner's extra sequences: a duplicate Clear all, a Clear all delayed behind a later tidy, and a restart.
    private fun visited(text: String): StatusBarNotification {
        val s = sbn("com.synthetic.shop", "Weekend sale", text, ago = 10 * 60_000L)
        post(s)
        visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L)
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(s)))
        return s
    }

    @Test fun visitThenClearAllReportedTwice_staysOffHome() {
        val s = visited("Twenty percent off hats")
        repeat(2) { listener.onNotificationRemoved(s, null, android.service.notification.NotificationListenerService.REASON_CANCEL_ALL) }
        settle()
        assertEquals(ShadeReaction.SEEN_IN_APP, row(s).reaction)
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(s)))
    }

    @Test fun visitThenTidyThenADelayedClearAll_staysOffHome() {
        val s = visited("Thirty percent off socks")
        runBlocking { c.repository.recordRiyoTidied(s.key, System.currentTimeMillis()) }
        listener.onNotificationRemoved(s, null, android.service.notification.NotificationListenerService.REASON_CANCEL_ALL)
        settle()
        assertEquals(ShadeReaction.SEEN_IN_APP, row(s).reaction)
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(s)))
    }

    @Test fun visitThenClearAll_thenARestart_staysOffHome() {
        val s = visited("Ten percent off belts")
        listener.onNotificationRemoved(s, null, android.service.notification.NotificationListenerService.REASON_CANCEL_ALL)
        settle()
        // Simulated restart: in-memory state gone, a new listener instance, the row read back from storage.
        OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
        listener.onDestroy()
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        listener.onNotificationRemoved(s, null, android.service.notification.NotificationListenerService.REASON_CANCEL_ALL)
        settle()
        val now = System.currentTimeMillis()
        assertEquals("reconciling again after the restart changes nothing", 0, visit(s.packageName, startAgo = 5 * 60_000L, endAgo = 4 * 60_000L))
        assertEquals(ShadeReaction.SEEN_IN_APP, row(s).reaction)
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(s)))
        assertFalse(com.riyo.app.domain.engine.AttentionPlanner.isOpen(row(s), now))
    }
}
