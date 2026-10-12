package com.riyo.app.service

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.CaptureClassifier
import com.riyo.app.domain.engine.CaptureDisposition
import com.riyo.app.domain.engine.CaptureInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * S1 must not change what is captured: over a matrix of the audited flag patterns, everything today's listener turns
 * into a notification for Riyo (shouldCapture + toRaw) is KEEP, and everything it skips is not KEEP. Only the class
 * label is new. Synthetic texts only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureEquivalenceTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()

    @After fun stop() { runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    @Test fun theConstantsAreAndroids() {
        assertEquals(Notification.FLAG_ONGOING_EVENT, CaptureInput.FLAG_ONGOING_EVENT)
        assertEquals(Notification.FLAG_NO_CLEAR, CaptureInput.FLAG_NO_CLEAR)
        assertEquals(Notification.FLAG_GROUP_SUMMARY, CaptureInput.FLAG_GROUP_SUMMARY)
        assertEquals(Notification.FLAG_FOREGROUND_SERVICE, CaptureInput.FLAG_FOREGROUND_SERVICE)
        assertEquals(Notification.CATEGORY_TRANSPORT, CaptureInput.CATEGORY_TRANSPORT)
        assertEquals(Notification.CATEGORY_PROGRESS, CaptureInput.CATEGORY_PROGRESS)
        assertEquals(Notification.CATEGORY_SERVICE, CaptureInput.CATEGORY_SERVICE)
        assertEquals(Notification.CATEGORY_SYSTEM, CaptureInput.CATEGORY_SYSTEM)
    }

    @Test fun keepIsExactlyWhatTodaysListenerCaptures() {
        val listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        val own = listener.packageName
        val classifier = CaptureClassifier()
        val flagBits = listOf(Notification.FLAG_ONGOING_EVENT, Notification.FLAG_GROUP_SUMMARY, Notification.FLAG_FOREGROUND_SERVICE, Notification.FLAG_NO_CLEAR)
        val flagSets = (0 until (1 shl flagBits.size)).map { m -> flagBits.withIndex().filter { (m shr it.index) and 1 == 1 }.fold(0) { a, b -> a or b.value } }
        val cats = listOf(null, Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_SYSTEM, Notification.CATEGORY_MESSAGE, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_CALL)
        val texts = listOf(
            "A friend" to "See you at six",
            "Your order is out for delivery" to "Package with order ID OD1234567890 arrives today",
            "Trip started" to "Your driver is heading to the drop point",
            "Big sale is live" to "Flat 50% off, shop now",
            "Flipkart" to "Sensitive notification content hidden",
            "" to "",
            "Title only" to "",
        )
        val pkgs = listOf("com.flipkart.android", "com.ubercab", "com.example.app", own)
        var id = 1
        var kept = 0; var skipped = 0
        val mismatches = mutableListOf<String>()
        for (p in pkgs) for (f in flagSets) for (cat in cats) for ((t, x) in texts) {
            val sbn = sbn(p, id++, f, cat, t, x)
            val today = listener.capturedTodayForTests(sbn)
            val input = CaptureInput(p, sbn.isOngoing, sbn.notification.flags, sbn.notification.category, t, x, postedAt = sbn.postTime)
            val v = classifier.classify(input, ownPackage = own, paused = false)
            if (today) kept++ else skipped++
            if (today != (v.disposition == CaptureDisposition.KEEP)) mismatches += "pkg=$p flags=$f cat=$cat title='$t' today=$today new=$v"
        }
        assertEquals("no capture decision differs:\n" + mismatches.joinToString("\n"), emptyList<String>(), mismatches)
        assertTrue("the matrix exercises both outcomes: kept=$kept skipped=$skipped", kept > 0 && skipped > 0)
    }

    private fun sbn(pkg: String, id: Int, flags: Int, category: String?, title: String, text: String): StatusBarNotification {
        val b = NotificationCompat.Builder(app, "c").setSmallIcon(android.R.drawable.ic_dialog_info)
        if (title.isNotEmpty()) b.setContentTitle(title)
        if (text.isNotEmpty()) b.setContentText(text)
        if (category != null) b.setCategory(category)
        val n = b.build()
        n.flags = n.flags or flags
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, id, null, Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis())
    }
}
