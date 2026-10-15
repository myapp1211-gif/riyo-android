package com.riyo.app.service

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.domain.engine.AttentionClock
import com.riyo.app.domain.model.RawNotification
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZoneId

/** The widget's clock: one inexact, non-waking alarm, replaced not duplicated, none without a widget. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetClockTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private fun riyoAlarms() = alarms.scheduledAlarms.filter { it.operation?.let { op -> shadowOf(op).savedIntent.component?.className } == WidgetClockReceiver::class.java.name }
    private fun placeWidget() = shadowOf(AppWidgetManager.getInstance(app)).bindAppWidgetId(7, ComponentName(app, RiyoWidget::class.java))

    @After fun stop() { runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() } }

    @Test fun oneAlarmReplacedNotDuplicated_andNotAWakeUp() {
        placeWidget()
        val t = System.currentTimeMillis() + 3_600_000
        WidgetClock.schedule(app, t)
        WidgetClock.schedule(app, t + 60_000)
        val list = riyoAlarms()
        assertEquals("one alarm, not two", 1, list.size)
        assertEquals("the newer time replaced the older", t + 60_000, list.single().triggerAtMs)
        assertEquals("RTC: never wakes the phone", AlarmManager.RTC, list.single().type)
    }

    @Test fun noWidgetOrNoBoundaryMeansNoAlarm() {
        WidgetClock.schedule(app, System.currentTimeMillis() + 3_600_000)
        assertEquals("no widget: nothing scheduled", 0, riyoAlarms().size)
        placeWidget()
        WidgetClock.schedule(app, System.currentTimeMillis() + 3_600_000)
        assertEquals(1, riyoAlarms().size)
        WidgetClock.schedule(app, null)
        assertEquals("nothing can change by time: the alarm is cancelled", 0, riyoAlarms().size)
    }

    @Test fun refreshWithoutAWidgetCancelsTheAlarm() = runBlocking {
        // An alarm left from when a widget existed (the same request the clock uses); the widget has since been removed.
        val left = android.app.PendingIntent.getBroadcast(app, 4408, Intent(app, WidgetClockReceiver::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        app.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, System.currentTimeMillis() + 3_600_000, 300_000, left)
        assertEquals(1, riyoAlarms().size)
        RiyoWidget.refresh(app)
        assertEquals("the widget is gone: so is its clock", 0, riyoAlarms().size)
    }

    @Test fun theReceiverRefreshesAndSchedulesTheNextBoundary() = runBlocking {
        placeWidget()
        val posted = System.currentTimeMillis() - 60_000
        assertNotNull(app.container.repository.ingest(RawNotification("clock-1", "com.example.app", "Example", "Server down",
            "Production is down, please look now", postedAt = posted)))
        val all = app.container.repository.observeAll().first()
        val expected = AttentionClock.nextChange(all, emptyList(), System.currentTimeMillis(), ZoneId.systemDefault())
        assertNotNull("the stored item can change by time", expected)
        app.sendBroadcast(Intent(app, WidgetClockReceiver::class.java))
        // Wait for the boundary itself: if the data is slower than the broadcast bound, the receiver first schedules its
        // one-minute follow-up (OWNER-WIDGET-FIX-1015), which the real schedule then replaces.
        val deadline = System.currentTimeMillis() + 10_000
        while (riyoAlarms().singleOrNull()?.triggerAtMs?.let { it in (expected!! - 120_000)..expected } != true && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25)
        }
        assertEquals("the receiver scheduled one alarm", 1, riyoAlarms().size)
        assertTrue("at the next boundary", riyoAlarms().single().triggerAtMs in (expected!! - 120_000)..expected)
    }
}
