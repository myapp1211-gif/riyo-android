package com.riyo.app.service

import android.os.Looper
import android.os.Process
import android.service.notification.NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED
import android.service.notification.NotificationListenerService.REASON_LISTENER_CANCEL
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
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
 * RISK 3 (Phase 2 re-review of a7b3df6; separate from N1). Riyo marks an empty summary as its own tidy, then cancels it. If
 * the app re-posts that summary in between (a later postTime), OwnRemovals.repostedAt used to erase Riyo's mark, so Riyo's
 * own cancel read as the app's clear (reason 10 → CLEARED_BY_APP) and the summary's items left Home with their relay
 * blocked. Real listener and repository; synthetic content only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SummaryRepostRisk3Test {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private lateinit var listener: RiyoNotificationListener
    private var nextId = 700

    @Before fun setUp() {
        runBlocking { c.settings.setCaptureLocked(false) }
        OwnRemovals.clearForTests(); GroupRemovals.clearForTests()
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    // Settings (and the failed-save count) outlive a test: stop this listener's work so none of it runs on afterwards.
    @After fun tearDown() { runCatching { listener.onDestroy() }; OwnRemovals.clearForTests(); GroupRemovals.clearForTests() }

    private fun sbn(title: String, text: String, group: String, summary: Boolean, id: Int = nextId++, postTime: Long = System.currentTimeMillis() - 60_000L): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true)
            .setContentTitle(title).setContentText(text).setGroup(group).setGroupSummary(summary)
        @Suppress("DEPRECATION")
        return StatusBarNotification("com.synthetic.chat", "com.synthetic.chat", id, null, Process.myUid(), 0, 0, b.build(), Process.myUserHandle(), postTime)
    }

    private fun rows(): List<RiyoNotification> = runBlocking { c.repository.observeAll().first() }

    private fun awaitUntil(what: String, done: () -> Boolean) = runBlocking {
        withTimeout(15_000) { while (!done()) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }
        assertTrue(what, done())
    }

    private fun settle() = runBlocking { repeat(20) { shadowOf(Looper.getMainLooper()).idle(); kotlinx.coroutines.delay(25) } }

    @Test fun aSummaryRepostedWhileRiyoCancelsIt_isStillRiyos() {
        val summary = sbn("Chat", "2 new messages", "g1", summary = true)
        val child = sbn("Asha", "Lunch was lovely", "g1", summary = false)
        listener.onNotificationPosted(summary); listener.onNotificationPosted(child)
        awaitUntil("child stored") { rows().any { it.key == child.key } }
        OwnRemovals.mark(summary.key, OwnRemovals.By.TIDY)                  // Riyo is about to cancel the summary
        val again = sbn("Chat", "3 new messages", "g1", summary = true, id = summary.id, postTime = System.currentTimeMillis() + 1_000L)
        listener.onNotificationPosted(again)                                 // the app re-posts it in between
        listener.onNotificationRemoved(again, null, REASON_LISTENER_CANCEL)  // Riyo's cancel
        listener.onNotificationRemoved(child, null, REASON_GROUP_SUMMARY_CANCELED)
        settle()
        val row = rows().first { it.key == child.key }
        assertEquals("Riyo's own cancel is never the app's clear", ShadeReaction.NONE, row.reaction)
        assertFalse("and never blocks the item's relay", runBlocking { c.repository.leftShade(child.key) })
    }
}
