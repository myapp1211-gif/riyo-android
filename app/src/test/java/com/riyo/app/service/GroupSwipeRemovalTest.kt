package com.riyo.app.service

import android.os.Looper
import android.os.Process
import android.service.notification.NotificationListenerService.REASON_APP_CANCEL
import android.service.notification.NotificationListenerService.REASON_CANCEL
import android.service.notification.NotificationListenerService.REASON_CANCEL_ALL
import android.service.notification.NotificationListenerService.REASON_CLICK
import android.service.notification.NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED
import android.service.notification.NotificationListenerService.REASON_LISTENER_CANCEL
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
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
 * P0 fix 1 (OWNER-P0-ANSWERS-2-1012 (1)). Phone fact (OnePlus, Android 16): a user swipe of a group, and of a single
 * auto-grouped notification, arrives as the summary with REASON_CANCEL and then the item with
 * REASON_GROUP_SUMMARY_CANCELED, in the same millisecond. The item inherits the summary's reason: a swipe is a swipe, the
 * app's clear is "Removed by App", a tap on the group is opened. Only a real tap on the item itself teaches.
 * Real listener and repository; synthetic content only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GroupSwipeRemovalTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var listener: RiyoNotificationListener
    private var nextId = 100

    @Before fun setUp() {
        runBlocking { c.settings.setCaptureLocked(false) }
        OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    // Settings (and the failed-save count) outlive a test: stop this listener's work so none of it runs on afterwards.
    @After fun tearDown() { runCatching { listener.onDestroy() }; OwnRemovals.clearForTests(); GroupRemovals.clearForTests() }

    private fun sbn(pkg: String, title: String, text: String, group: String, summary: Boolean = false): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true)
            .setContentTitle(title).setContentText(text).setGroup(group).setGroupSummary(summary)
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, nextId++, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), System.currentTimeMillis() - 60_000L)
    }

    private fun rows(): List<RiyoNotification> = runBlocking { c.repository.observeAll().first() }
    private fun row(s: StatusBarNotification) = rows().first { it.key == s.key }
    private fun opened(): Int = runBlocking { c.repository.observeLearned().first().sumOf { it.snapshot.opened } }

    private fun awaitUntil(what: String, done: () -> Boolean) = runBlocking {
        withTimeout(15_000) { while (!done()) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }
        assertTrue(what, done())
    }

    private fun settle() = runBlocking { repeat(20) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }

    /** A stored child plus its (never stored) summary, as Android shows a group. */
    private fun group(pkg: String = "com.synthetic.chat", text: String = "Lunch was lovely"): Pair<StatusBarNotification, StatusBarNotification> {
        val g = "g${nextId}"
        val child = sbn(pkg, "Asha", text, g)
        val summary = sbn(pkg, "Chat", "2 new messages", g, summary = true)
        listener.onNotificationPosted(summary)
        listener.onNotificationPosted(child)
        awaitUntil("child stored") { rows().any { it.key == child.key } }
        assertTrue("a summary is never stored", rows().none { it.key == summary.key })
        return summary to child
    }

    /** The phone's order: summary first, then the item with reason 12, in the same moment. */
    private fun removeGroup(summary: StatusBarNotification, summaryReason: Int, child: StatusBarNotification) {
        listener.onNotificationRemoved(summary, null, summaryReason)
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
    }

    @Test fun swipeOfAGroup_isRecordedAsASwipe_andLeavesHome_withoutLearning() {
        val (summary, child) = group()
        removeGroup(summary, REASON_CANCEL, child)
        awaitUntil("swiped") { row(child).reaction == ShadeReaction.DISMISSED }
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(child)))
        assertEquals(AttentionState.OPEN, row(child).state)
        settle()
        assertEquals("a swipe teaches nothing", 0, opened())
    }

    @Test fun appClearOfAGroup_isRemovedByApp_andLeavesHome() {
        val (summary, child) = group()
        removeGroup(summary, REASON_APP_CANCEL, child)
        awaitUntil("removed by app") { row(child).reaction == ShadeReaction.CLEARED_BY_APP }
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(child)))
    }

    @Test fun tapOnACollapsedGroup_isOpened_andLeavesHome_butTeachesNothing() {
        val (summary, child) = group()
        removeGroup(summary, REASON_CLICK, child)
        awaitUntil("opened") { row(child).reaction == ShadeReaction.OPENED }
        assertTrue(AttentionLifecycle.leavesHomeFlow(row(child)))
        settle()
        assertEquals("only a real tap on the item teaches", 0, opened())
    }

    @Test fun clearAllOfAGroup_staysBulk() {
        val (summary, child) = group()
        removeGroup(summary, REASON_CANCEL_ALL, child)
        awaitUntil("bulk") { row(child).reaction == ShadeReaction.CLEARED_IN_BULK }
        assertFalse(AttentionLifecycle.leavesHomeFlow(row(child)))
    }

    @Test fun reason12WithNoRememberedSummary_staysBulk() {
        val (_, child) = group()
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
        awaitUntil("bulk") { row(child).reaction == ShadeReaction.CLEARED_IN_BULK }
        assertFalse(AttentionLifecycle.leavesHomeFlow(row(child)))
    }

    @Test fun aSummaryOfAnotherGroupOrApp_isNotInherited() {
        val (summaryA, _) = group(pkg = "com.synthetic.chat")
        val (_, childB) = group(pkg = "com.synthetic.other")
        listener.onNotificationRemoved(summaryA, null, REASON_CANCEL)
        listener.onNotificationRemoved(childB, null, REASON_GROUP_SUMMARY_CANCELED)
        awaitUntil("bulk") { row(childB).reaction == ShadeReaction.CLEARED_IN_BULK }
    }

    @Test fun aSwipedObligation_staysOnHome() {
        val label = java.time.LocalDate.now().plusDays(5).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))
        val (summary, child) = group(pkg = "com.synthetic.bank", text = "Rs 4,560 due on $label for card XX4321")
        removeGroup(summary, REASON_CANCEL, child)
        awaitUntil("swiped") { row(child).reaction == ShadeReaction.DISMISSED }
        assertTrue("fixture: dated", row(child).event?.dueAt != null)
        assertFalse("an obligation stays on Home", AttentionLifecycle.leavesHomeFlow(row(child)))
    }

    // F2 (Phase 2 review of 7ff367d): Riyo's own cancel of a summary it thought was empty can take a fresh item with it
    // (phone E7: post .694, summary reason 10 at .725, item reason 12 at .729). That is not you clearing anything: nothing is
    // recorded, so the item is not "left the shade" and the relay may still deliver it.
    @Test fun riyosOwnTidyOfASummary_neverTurnsItsChildrenIntoYourSwipe() {
        val (summary, child) = group()
        OwnRemovals.mark(summary.key, OwnRemovals.By.TIDY)
        listener.onNotificationRemoved(summary, null, REASON_LISTENER_CANCEL)
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
        settle()
        assertEquals("never your bulk clear or swipe", ShadeReaction.NONE, row(child).reaction)
        assertFalse("still relay-eligible", runBlocking { c.repository.leftShade(child.key) })
    }

    @Test fun aFreshItemTakenWithRiyosOwnSummaryCancel_beforeItIsStored_staysRelayEligible() {
        val g = "g${nextId}"
        val summary = sbn("com.synthetic.chat", "Chat", "2 new messages", g, summary = true)
        val child = sbn("com.synthetic.chat", "Asha", "Are you there", g)
        OwnRemovals.mark(summary.key, OwnRemovals.By.TIDY)
        listener.onNotificationRemoved(summary, null, REASON_LISTENER_CANCEL)
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)   // before Riyo stored it
        listener.onNotificationPosted(child)
        awaitUntil("stored") { rows().any { it.key == child.key } }
        settle()
        assertEquals(ShadeReaction.NONE, row(child).reaction)
        assertFalse(runBlocking { c.repository.leftShade(child.key) })
    }

    @Test fun aRealTapOnTheItemStillTeaches() {
        val (_, child) = group()
        listener.onNotificationRemoved(child, null, REASON_CLICK)
        awaitUntil("a tap teaches") { opened() == 1 }
    }

    // F-A1 x fix 1: after a group (or auto-group) swipe the item is DISMISSED, so the same words posted again later are a
    // new arrival. (A real Clear all, reason 3, stays merged: repostAfterBulkClear_staysMerged.)
    @Test fun repostAfterAGroupSwipe_isANewArrival() {
        val (summary, child) = group(text = "You have a new message")
        removeGroup(summary, REASON_CANCEL, child)
        awaitUntil("swiped") { row(child).reaction == ShadeReaction.DISMISSED }
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true)
            .setContentTitle("Asha").setContentText("You have a new message").setGroup(child.notification.group)
        @Suppress("DEPRECATION")
        val again = StatusBarNotification(child.packageName, child.packageName, child.id, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), System.currentTimeMillis() + 1_000L)
        listener.onNotificationPosted(again)
        awaitUntil("a second row") { rows().count { it.key == child.key } == 2 }
        val fresh = rows().first { it.key == child.key && it.postedAt == again.postTime }
        assertEquals(ShadeReaction.NONE, fresh.reaction)
        assertFalse(AttentionLifecycle.leavesHomeFlow(fresh))
    }

    // F2, owner's extra sequences.
    /** Overlap: the item is stored and its relay not yet decided when Riyo's own summary cancel takes it. */
    @Test fun overlappingCleanupAndRelay_theRelayDecisionIsUnchanged() {
        runBlocking { c.settings.setRiyoOnly("com.synthetic.chat", true) }
        try { overlapping() } finally { runBlocking { c.settings.setRiyoOnly("com.synthetic.chat", false) } }   // settings outlive a test
    }

    private fun overlapping() {
        val (summary, child) = group()
        val id = row(child).id
        val before = runBlocking { c.repository.relayDecision(id, null, false, canNotify = true)?.second?.kind }
        OwnRemovals.mark(summary.key, OwnRemovals.By.TIDY)
        listener.onNotificationRemoved(summary, null, REASON_LISTENER_CANCEL)
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
        settle()
        assertFalse("the relay is not blocked", runBlocking { c.repository.leftShade(child.key) })
        assertEquals("Riyo's own cancel changes nothing the relay decides on", before,
            runBlocking { c.repository.relayDecision(id, null, false, canNotify = true)?.second?.kind })
    }

    /**
     * Recovery: Riyo stopped between its summary cancel and the item's callback (the in-memory marker is gone). The item's
     * reason 12 then reads as a bulk clear, which keeps it in Attention and in History: visible, never silently lost.
     */
    @Test fun interruptedBetweenCancelAndCallback_theItemStaysVisible() {
        val (summary, child) = group()
        OwnRemovals.mark(summary.key, OwnRemovals.By.TIDY)
        listener.onNotificationRemoved(summary, null, REASON_LISTENER_CANCEL)
        OwnRemovals.clearForTests(); GroupRemovals.clearForTests()          // process death
        listener.onDestroy()
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
        awaitUntil("bulk") { row(child).reaction == ShadeReaction.CLEARED_IN_BULK }
        val now = System.currentTimeMillis()
        assertFalse("a bulk clear keeps it in the Home flow", AttentionLifecycle.leavesHomeFlow(row(child)))
        assertEquals(AttentionState.OPEN, AttentionLifecycle.effectiveState(row(child), now))
        assertTrue("findable in History", com.riyo.app.domain.engine.History.select(rows(), com.riyo.app.domain.engine.HistoryFilter.ALL, "", now).any { it.key == child.key })
    }
}
