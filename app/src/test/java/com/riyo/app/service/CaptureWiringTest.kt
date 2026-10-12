package com.riyo.app.service

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.local.CaptureClassDayEntity
import com.riyo.app.domain.engine.CaptureIgnoreReason
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/**
 * S1 hookup (OWNER-S1-APPROVAL-1012, OWNER-S1-DISTINCT-POSTS-1012): every live callback the listener skips counts in
 * "Skipped by the listener" (as today); each distinct post lands in exactly one per-class column, so per day the class sum
 * is at most "Skipped by the listener" (equal when no post was re-delivered); "Don't collect" apps only in "Ignored by policy"; own posts, pause and the reconnect
 * backfill count nothing; nothing new is stored. Synthetic texts only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureWiringTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val posted = System.currentTimeMillis()
    private val day = Instant.ofEpochMilli(posted).atZone(ZoneId.systemDefault()).toLocalDate()
    private lateinit var listener: RiyoNotificationListener
    private var savedLocked = false
    private var savedProcessing = true
    private var nextId = 1

    @Before fun setUp() = runBlocking {
        val s = c.settings.current()
        savedLocked = s.captureLocked
        savedProcessing = s.processingEnabled
        c.settings.setCaptureLocked(false)
        c.settings.setProcessingEnabled(true)
        listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
    }

    @After fun tearDown() {
        runBlocking {
            c.settings.setCaptureLocked(savedLocked)
            c.settings.setProcessingEnabled(savedProcessing)
        }
        runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
    }

    private data class Counts(val classes: CaptureClassDayEntity, val filtered: Int, val ignored: Int, val stored: Int) {
        val classSum get() = classes.keepLive + classes.ongoingUnclassified + classes.groupSummary + classes.media + classes.progress + classes.serviceSystem + classes.empty
    }

    private fun counts(): Counts = runBlocking {
        val stats = c.repository.observeStatsSince(day).first().firstOrNull { it.day == day.toString() }
        Counts(c.database.captureClasses().forDay(day.toString()) ?: CaptureClassDayEntity(day.toString()),
            stats?.filteredAtSource ?: 0, stats?.ignoredByPolicy ?: 0, c.repository.observeAll().first().size)
    }

    private fun post(sbn: StatusBarNotification, live: Boolean = true) = runBlocking { listener.handleForTests(sbn, live) }

    private fun sbn(pkg: String, title: String?, text: String?, flags: Int = 0, category: String? = null,
                    style: NotificationCompat.Style? = null, id: Int = nextId++): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info)
        title?.let { b.setContentTitle(it) }
        text?.let { b.setContentText(it) }
        category?.let { b.setCategory(it) }
        style?.let { b.setStyle(it) }
        val n = b.build()
        n.flags = n.flags or flags
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, id, "t$id", Process.myUid(), 0, 0, n, Process.myUserHandle(), posted)
    }

    private val ongoing = Notification.FLAG_ONGOING_EVENT
    private val fgs = Notification.FLAG_FOREGROUND_SERVICE

    @Test fun eachSkippedClassLandsInItsColumnAndNothingIsStored() {
        val before = counts()
        post(sbn("com.flipkart.android", "Your order is out for delivery", "Package with order ID OD1234567890 arrives today", ongoing))
        post(sbn("com.ubercab", "Trip started", "Your driver is heading to the drop point", ongoing or fgs))
        post(sbn("com.flipkart.android", "Your order is out for delivery", "Package with order ID OD1234567890 arrives today", category = Notification.CATEGORY_PROGRESS))
        post(sbn("com.truecaller", "Caller ID", "Caller ID is active", ongoing))
        post(sbn("com.example.chat", "3 new messages", null, Notification.FLAG_GROUP_SUMMARY))
        post(sbn("com.twitter.android", "Now playing", "Space audio", ongoing or fgs, Notification.CATEGORY_TRANSPORT))
        post(sbn("com.example.files", "Downloading", "40%", ongoing, Notification.CATEGORY_PROGRESS))
        post(sbn("com.example.sync", "Running", "Syncing", ongoing or fgs))
        post(sbn("com.example.app", null, null))
        val a = counts()
        assertEquals("ride (service), delivery (ongoing), delivery (progress)", 3, a.classes.keepLive - before.classes.keepLive)
        assertEquals(1, a.classes.ongoingUnclassified - before.classes.ongoingUnclassified)
        assertEquals(1, a.classes.groupSummary - before.classes.groupSummary)
        assertEquals(1, a.classes.media - before.classes.media)
        assertEquals(1, a.classes.progress - before.classes.progress)
        assertEquals(1, a.classes.serviceSystem - before.classes.serviceSystem)
        assertEquals(1, a.classes.empty - before.classes.empty)
        assertEquals("every skipped post is a listener skip", 9, a.filtered - before.filtered)
        assertEquals("distinct posts only: class sum == Skipped by the listener", a.filtered - before.filtered, a.classSum - before.classSum)
        assertEquals("not policy", before.ignored, a.ignored)
        assertEquals("COUNT ONLY and KEEP-LIVE store nothing", before.stored, a.stored)
    }

    @Test fun aKeptPostIsStoredAndNotCounted() {
        val before = counts()
        post(sbn("com.whatsapp", "A friend", "See you at six", category = Notification.CATEGORY_MESSAGE))
        post(sbn("com.ubercab", "Trip started", "Your driver is heading to the drop point"))
        val a = counts()
        assertEquals("stored as today", before.stored + 2, a.stored)
        assertEquals(before.filtered, a.filtered)
        assertEquals(before.classSum, a.classSum)
    }

    @Test fun backfillOwnAndPauseCountNothing() {
        val before = counts()
        post(sbn("com.truecaller", "Caller ID", "Caller ID is active", ongoing), live = false)
        post(sbn(listener.packageName, "Riyo", "Something needs you", ongoing))
        post(sbn(listener.packageName, null, null))
        runBlocking { c.settings.setCaptureLocked(true) }
        post(sbn("com.truecaller", "Caller ID", "Caller ID is active", ongoing))
        runBlocking { c.settings.setCaptureLocked(false); c.settings.setProcessingEnabled(false) }
        post(sbn("com.example.chat", "3 new messages", null, Notification.FLAG_GROUP_SUMMARY))
        assertEquals("nothing counted anywhere", before, counts())
    }

    @Test fun dontCollectSkippedPostsCountOnlyAsIgnoredByPolicy() {
        runBlocking { c.repository.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Example", packageName = "com.example.hidden") }
        val before = counts()
        post(sbn("com.example.hidden", "Trip started", "Your driver is heading to the drop point", ongoing))
        post(sbn("com.example.hidden", "3 new", null, Notification.FLAG_GROUP_SUMMARY))
        post(sbn("com.example.hidden", null, null))
        val a = counts()
        assertEquals("ongoing, summary and empty: policy", 3, a.ignored - before.ignored)
        assertEquals("never a listener skip", before.filtered, a.filtered)
        assertEquals("never in the class table", before.classes, a.classes)
        // A post the listener captures goes to ingest, which counts it once (as today); the listener adds nothing.
        post(sbn("com.example.hidden", "Hello", "A plain update"))
        val b = counts()
        assertEquals("captured: counted once, by ingest", 1, b.ignored - a.ignored)
        assertEquals(a.filtered, b.filtered)
        assertEquals("nothing stored", before.stored, b.stored)
        // Paused: nothing.
        runBlocking { c.settings.setCaptureLocked(true) }
        post(sbn("com.example.hidden", "Caller ID", "Caller ID is active", ongoing))
        post(sbn("com.example.hidden", "Hello", "Another plain update"))
        assertEquals(b, counts())
    }

    @Test fun dontCollectIsDecidedBeforeAnyContentIsRead() = runBlocking {
        c.repository.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Example", packageName = "com.example.hidden")
        val v = c.repository.recordSkippedPost("com.example.hidden", "k-hidden", posted, listener.packageName) { throw AssertionError("content read for a Don't-collect app") }
        assertEquals(CaptureIgnoreReason.EXCLUDED, v.ignoreReason)
        c.settings.setCaptureLocked(true)
        val p = c.repository.recordSkippedPost("com.example.other", "k-other", posted, listener.packageName) { throw AssertionError("content read while paused") }
        assertEquals(CaptureIgnoreReason.PAUSED, p.ignoreReason)
        val o = c.repository.recordSkippedPost(listener.packageName, "k-own", posted, listener.packageName) { throw AssertionError("content read for own") }
        assertEquals(CaptureIgnoreReason.OWN, o.ignoreReason)
    }

    @Test fun aSkippedChatIsReadLikeACapturedOneNeverEmpty() {
        val me = Person.Builder().setName("Me").build()
        val friend = Person.Builder().setName("Courier desk").build()
        fun chat(msg: String) = NotificationCompat.MessagingStyle(me).addMessage(msg, posted, friend)
        val before = counts()
        // Ongoing chat with no content title or text: only MessagingStyle carries the words, and they are a delivery.
        post(sbn("com.example.chat", null, null, ongoing, Notification.CATEGORY_MESSAGE,
            chat("Your order is out for delivery, package with order ID OD1234567890 arrives today")))
        post(sbn("com.example.chat", null, null, ongoing, Notification.CATEGORY_MESSAGE, chat("Are we still on for tonight?")))
        val a = counts()
        assertEquals("the MessagingStyle text was read: a live card", 1, a.classes.keepLive - before.classes.keepLive)
        assertEquals(1, a.classes.ongoingUnclassified - before.classes.ongoingUnclassified)
        assertEquals("a chat is never empty", before.classes.empty, a.classes.empty)
        // Not ongoing: captured from the MessagingStyle text, as today.
        post(sbn("com.example.chat", null, null, category = Notification.CATEGORY_MESSAGE, style = chat("See you at six")))
        val b = counts()
        assertEquals(a.stored + 1, b.stored)
        assertEquals(a.classes, b.classes)
    }

    @Test fun noContentInTheTableOrThePilotLog() {
        post(sbn("com.example.secretapp", "Trip started Zyxwv", "Driver Qwertz is heading to the drop point", ongoing or fgs))
        post(sbn("com.example.secretapp", "Caller Zyxwv", "Qwertz is active", ongoing))
        val row = runBlocking { c.database.captureClasses().forDay(day.toString()) }
        assertNotNull(row)
        val cols = c.database.openHelper.readableDatabase.query("SELECT * FROM capture_class_days").use { cur ->
            (0 until cur.columnCount).map { cur.getColumnName(it) to (if (cur.moveToFirst()) cur.getType(it) else -1) }
        }
        cols.filter { it.first != "day" }.forEach { (name, type) -> assertEquals("$name is an integer", android.database.Cursor.FIELD_TYPE_INTEGER, type) }
        val log = PilotLog.read().joinToString("\n") { it.kind + " " + it.detail }
        listOf("secretapp", "Zyxwv", "Qwertz", "drop point").forEach { assertFalse("no content in the pilot log: $it", log.contains(it, ignoreCase = true)) }
        assertTrue(row!!.keepLive + row.ongoingUnclassified >= 2)
    }

    // ---- Distinct posts through the listener.

    @Test fun duplicatesAndTimerUpdatesCountOnceAsAClassButEveryTimeAsASkip() {
        val before = counts()
        post(sbn("com.ubercab", "Driver arriving", "Your driver is 4 mins away", ongoing or fgs, id = 9001))
        post(sbn("com.ubercab", "Driver arriving", "Your driver is 4 mins away", ongoing or fgs, id = 9001))
        post(sbn("com.ubercab", "Driver arriving", "Your driver is 3 mins away", ongoing or fgs, id = 9001))
        val a = counts()
        assertEquals("one distinct post", 1, a.classes.keepLive - before.classes.keepLive)
        assertEquals("Skipped by the listener keeps counting every callback", 3, a.filtered - before.filtered)
        assertTrue("invariant: class sum <= Skipped by the listener", a.classSum - before.classSum <= a.filtered - before.filtered)
        post(sbn("com.ubercab", "Trip started", "Your driver is heading to the drop point", ongoing or fgs, id = 9001))
        assertEquals("a new ride stage is a meaningful update", 2, counts().classes.keepLive - before.classes.keepLive)
        assertEquals("still nothing stored", before.stored, counts().stored)
    }

    @Test fun aClassChangeMovesTheCountAndRemovalMakesTheNextPostNew() {
        val before = counts()
        val first = sbn("com.truecaller", "Caller ID", "Caller ID is active", ongoing, id = 9002)
        post(first)
        post(sbn("com.truecaller", "Caller ID", "Caller ID is active", ongoing or fgs, id = 9002))
        val a = counts()
        assertEquals("moved out of ongoing", before.classes.ongoingUnclassified, a.classes.ongoingUnclassified)
        assertEquals("into service/system", 1, a.classes.serviceSystem - before.classes.serviceSystem)
        assertEquals("one post, not two", 1, a.classSum - before.classSum)
        listener.onNotificationRemoved(first, null, android.service.notification.NotificationListenerService.REASON_APP_CANCEL)
        post(sbn("com.truecaller", "Caller ID", "Caller ID is active", ongoing or fgs, id = 9002))
        assertEquals("removed, then posted again: a new post", 2, counts().classes.serviceSystem - before.classes.serviceSystem)
    }
}
