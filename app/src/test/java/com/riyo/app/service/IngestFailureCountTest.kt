package com.riyo.app.service

import android.content.Context
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.prefs.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Notification completeness (F2): a failed attempt to save a notification is counted, outside the encrypted database,
 * with no content. The count is attempts per day; Erase Everything clears it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IngestFailureCountTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val day = LocalDate.of(2026, 10, 10)

    private fun settings() = SettingsRepository(context, PreferenceDataStoreFactory.create { tmp.newFile("f2.preferences_pb") })

    @Test fun eachFailureAddsOneAndANewDayStartsAgain() = runBlocking {
        val s = settings()
        assertEquals(0, s.observeFailedSaveAttempts { day }.first())
        s.recordIngestFailure(day)
        s.recordIngestFailure(day)
        assertEquals(2, s.observeFailedSaveAttempts { day }.first())
        assertEquals("another day reads 0", 0, s.observeFailedSaveAttempts { day.plusDays(1) }.first())
        s.recordIngestFailure(day.plusDays(1))
        assertEquals("a new day starts again", 1, s.observeFailedSaveAttempts { day.plusDays(1) }.first())
    }

    @Test fun eraseEverythingClearsTheCount() = runBlocking {
        val s = settings()
        s.recordIngestFailure(day)
        s.eraseAll()
        assertEquals(0, s.observeFailedSaveAttempts { day }.first())
    }

    @Test fun aDatabaseFailureIsCountedWithTheErrorTypeOnly() {
        val app = ApplicationProvider.getApplicationContext<RiyoApplication>()
        val c = app.container
        runBlocking { c.settings.setCaptureLocked(false) }
        val listener = Robolectric.buildService(RiyoNotificationListener::class.java).create().get()
        // Every save now fails (Room would quietly reopen a closed in-memory database, so remove the table instead).
        c.database.openHelper.writableDatabase.execSQL("DROP TABLE notifications")

        listener.onNotificationPosted(sbn("com.example.shop", "Weekend sale", "Forty percent off today"))
        awaitCount(c.settings, 1)
        listener.onNotificationPosted(sbn("com.example.shop", "Weekend sale", "Last hours"))
        awaitCount(c.settings, 2)
        // The listener counts the failure before it logs it (RiyoNotificationListener.onFailure), on its own thread:
        // the count can reach 2 a moment before the second line is written. Wait, bounded, for the log as well.
        awaitLogged(2)

        val events = PilotLog.read().filter { it.kind == "ingest_failed" }
        assertEquals(2, events.size)
        events.forEach { e ->
            assertTrue("the error's type only: ${e.detail}", e.detail.isNotBlank() && e.detail.none { it.isWhitespace() })
            listOf("Weekend", "sale", "Forty", "Last hours", "com.example").forEach { leak ->
                assertTrue("no content or app in the log", !e.detail.contains(leak, ignoreCase = true))
            }
        }
    }

    private var nextId = 1
    private fun sbn(pkg: String, title: String, text: String): StatusBarNotification {
        val n = NotificationCompat.Builder(context, "c").setContentTitle(title).setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info).build()
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, nextId++, null, Process.myUid(), 0, 0, n, Process.myUserHandle(), System.currentTimeMillis())
    }

    private fun awaitLogged(expected: Int) = runBlocking {
        withTimeout(10_000) {
            while (PilotLog.read().count { it.kind == "ingest_failed" } < expected) {
                shadowOf(Looper.getMainLooper()).idle()
                kotlinx.coroutines.delay(25)
            }
        }
    }

    private fun awaitCount(settings: SettingsRepository, expected: Int) = runBlocking {
        withTimeout(10_000) {
            while (settings.observeFailedSaveAttempts().first() != expected) {
                shadowOf(Looper.getMainLooper()).idle()
                kotlinx.coroutines.delay(25)
            }
        }
        assertEquals(expected, settings.observeFailedSaveAttempts().first())
    }
}
