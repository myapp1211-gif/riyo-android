package com.riyo.app.service

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.ListenableFuture
import com.riyo.app.R
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.GlanceHealth
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBroadcastPendingResult
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

/**
 * OWNER-WIDGET-FIX-1015: the APPWIDGET_UPDATE broadcast must finish promptly even when the database is not ready (on the
 * phone, the first open after the 0.54.0 upgrade: Keystore unwrap, SQLCipher key derivation, MIGRATION_28_29, start-up
 * work). Here the database is held busy by an open transaction on another thread (the in-memory test database has one
 * connection, so every query waits, as on a first open). While it waits, the widget shows Riyo's existing "nothing
 * confirmed" words, never a count; when the data arrives, the widget shows the real summary.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetNoBlockTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val widgetId = 7
    /** Well under Android's 10 s foreground-broadcast timeout, with room for the app's own start-up before onUpdate. */
    private val finishWithinMs = 5_000L

    @After fun stop() { runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    private fun placeWidget() = shadowOf(AppWidgetManager.getInstance(app)).bindAppWidgetId(widgetId, ComponentName(app, RiyoWidget::class.java))

    /**
     * The first widget render in a fresh JVM costs seconds under Robolectric (resource tables, layout inflation, class loading;
     * measured 3.1 s on a cold JVM against about 0.1 s warm, and worse with little free memory). The bound under test is the
     * production wait for the database (BROADCAST_BOUND_MS) plus a normal render; it must not also include the test
     * environment's one-time cold start. So render once, on a widget id the test never reads, before the timed section. The
     * assertions on [widgetId] are untouched: only the production code under test ever draws on it.
     */
    private fun warmUpRendering() {
        val warmId = widgetId + 1
        val manager = AppWidgetManager.getInstance(app)
        shadowOf(manager).bindAppWidgetId(warmId, ComponentName(app, RiyoWidget::class.java))
        RiyoWidget.renderInterim(app, manager, intArrayOf(warmId))
    }

    private fun text(id: Int): String? = shadowOf(AppWidgetManager.getInstance(app)).getViewFor(widgetId)?.findViewById<TextView>(id)?.text?.toString()

    /** A broadcast's pending result as Robolectric makes it, and the future that completes when the receiver calls finish(). */
    private fun pendingResult(): Pair<BroadcastReceiver.PendingResult, ListenableFuture<BroadcastReceiver.PendingResult>> {
        val create = ShadowBroadcastPendingResult::class.java.getDeclaredMethod("create", Int::class.javaPrimitiveType, String::class.java,
            Bundle::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val pr = create.invoke(null, 0, null, null, false) as BroadcastReceiver.PendingResult
        return pr to Shadow.extract<ShadowBroadcastPendingResult>(pr).future
    }

    /** Deliver APPWIDGET_UPDATE to a fresh RiyoWidget as the system does (onReceive with a pending result goAsync can take). */
    private fun deliverUpdate(): ListenableFuture<BroadcastReceiver.PendingResult> {
        val (pr, future) = pendingResult()
        val receiver = RiyoWidget()
        BroadcastReceiver::class.java.getMethod("setPendingResult", BroadcastReceiver.PendingResult::class.java).invoke(receiver, pr)
        receiver.onReceive(app, Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId)))
        return future
    }

    /** Holds the database's only connection in a transaction until [release]; returns once it is held. */
    private class Busy(app: RiyoApplication) {
        private val held = CountDownLatch(1)
        private val hold = CountDownLatch(1)
        private val t = thread(name = "db-busy") {
            @Suppress("DEPRECATION") app.container.database.beginTransaction()
            try { held.countDown(); hold.await() } finally { @Suppress("DEPRECATION") app.container.database.endTransaction() }
        }
        init { assertTrue("the database is held", held.await(10, TimeUnit.SECONDS)) }
        fun release() { hold.countDown(); t.join(10_000) }
    }

    @Suppress("DEPRECATION")
    private fun riyoAlarms() = shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms
        .filter { it.operation?.let { op -> shadowOf(op).savedIntent.component?.className } == WidgetClockReceiver::class.java.name }

    /** Deliver a widget-clock alarm to a fresh WidgetClockReceiver with a pending result. */
    private fun deliverClock(): ListenableFuture<BroadcastReceiver.PendingResult> {
        val (pr, future) = pendingResult()
        val receiver = WidgetClockReceiver()
        BroadcastReceiver::class.java.getMethod("setPendingResult", BroadcastReceiver.PendingResult::class.java).invoke(receiver, pr)
        receiver.onReceive(app, Intent(app, WidgetClockReceiver::class.java))
        return future
    }

    private fun waitFor(what: String, timeoutMs: Long = 15_000, ok: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!ok()) {
            if (System.currentTimeMillis() > deadline) fail("timed out waiting for: $what")
            shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25)
        }
    }

    @Test fun aBlockedDatabaseDoesNotHoldTheBroadcast_andTheWidgetSaysNothingItCannotVouchFor() {
        placeWidget()
        runBlocking {
            assertNotNull(app.container.repository.ingest(RawNotification("nb-1", "com.example.app", "Example", "Server down",
                "Production is down, please look now", postedAt = System.currentTimeMillis() - 60_000)))
        }
        HomeSnapshot.resetForTests()      // the widget reuses a snapshot up to 5 minutes old; the fixture must be seen
        warmUpRendering()
        val busy = Busy(app)
        try {
            val started = System.currentTimeMillis()
            val future = deliverUpdate()
            try { future.get(finishWithinMs, TimeUnit.MILLISECONDS) } catch (e: TimeoutException) {
                fail("the APPWIDGET_UPDATE broadcast was still unfinished after ${finishWithinMs} ms while the database was busy (ANR on the phone)")
            }
            assertTrue("finished within the bound", System.currentTimeMillis() - started < finishWithinMs)
            waitFor("the interim state is shown", 3_000) { text(R.id.widget_title) != null }
            assertEquals("Riyo's existing no-claim words, not a count or an all-clear", GlanceHealth.UNKNOWN.title, text(R.id.widget_title))
            assertEquals(GlanceHealth.UNKNOWN.line, text(R.id.widget_line))
            assertFalse("no number while the real value is unknown", (text(R.id.widget_title) + text(R.id.widget_line)).any { it.isDigit() })
            val retry = riyoAlarms()
            assertEquals("one follow-up update through the widget's own clock", 1, retry.size)
            assertTrue("about a minute later", retry.single().triggerAtMs - System.currentTimeMillis() in 1..60_000L)
        } finally { busy.release() }

        // The database is ready: the widget catches up with the real summary, without another broadcast.
        val expected = runBlocking { summary(app) }
        assertTrue("the fixture gives a real count to show: ${expected.title} / ${expected.line}", (expected.title + expected.line).any { it.isDigit() })
        // The no-claim title ("Riyo") is both the interim and a real title when Home has nothing for you, so wait on the line too.
        waitFor("the real summary replaces the interim state") { text(R.id.widget_title) == expected.title && text(R.id.widget_line) == expected.line }
        assertEquals(expected.line, text(R.id.widget_line))
    }

    @Test fun aReadyDatabaseShowsTheRealSummaryAndFinishes() {
        placeWidget()
        runBlocking {
            assertNotNull(app.container.repository.ingest(RawNotification("nb-2", "com.example.app", "Example", "Server down",
                "Production is down, please look now", postedAt = System.currentTimeMillis() - 60_000)))
        }
        HomeSnapshot.resetForTests()      // the widget reuses a snapshot up to 5 minutes old; the fixture must be seen
        val expected = runBlocking { summary(app) }
        val future = deliverUpdate()
        future.get(finishWithinMs, TimeUnit.MILLISECONDS)
        waitFor("the real summary is shown") { text(R.id.widget_title) == expected.title }
        assertEquals(expected.line, text(R.id.widget_line))
    }

    @Test fun theWidgetClockIsBoundedToo() {
        placeWidget()
        warmUpRendering()
        val busy = Busy(app)
        try {
            try { deliverClock().get(finishWithinMs, TimeUnit.MILLISECONDS) } catch (e: TimeoutException) {
                fail("the widget-clock broadcast was still unfinished after ${finishWithinMs} ms while the database was busy")
            }
            waitFor("the interim state is shown", 3_000) { text(R.id.widget_title) != null }
            assertEquals(GlanceHealth.UNKNOWN.title, text(R.id.widget_title))
        } finally { busy.release() }
        val expected = runBlocking { summary(app) }
        waitFor("the real summary replaces the interim state") { text(R.id.widget_title) == expected.title }
    }
}
