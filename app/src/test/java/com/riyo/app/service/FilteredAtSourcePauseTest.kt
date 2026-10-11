package com.riyo.app.service

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/**
 * "Pause counts nothing" (OWNER-CAPTURE-RULINGS-2, V4 pause semantics): the listener's skip count follows the same
 * effective pause as ingest (`processingEnabled && !captureLocked`), so nothing is counted while capture is locked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FilteredAtSourcePauseTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val posted = System.currentTimeMillis()
    private val day = Instant.ofEpochMilli(posted).atZone(ZoneId.systemDefault()).toLocalDate()
    private var savedLocked = false
    private var savedProcessing = true

    @Before fun save() = runBlocking {
        val s = app.container.settings.current()
        savedLocked = s.captureLocked
        savedProcessing = s.processingEnabled
    }

    @After fun restore() {
        runBlocking {
            app.container.settings.setCaptureLocked(savedLocked)
            app.container.settings.setProcessingEnabled(savedProcessing)
        }
        runCatching { app.container.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
    }

    private fun skipped(): Int = runBlocking {
        app.container.repository.observeStatsSince(day).first().firstOrNull { it.day == day.toString() }?.filteredAtSource ?: 0
    }

    private fun countOnce(processing: Boolean, locked: Boolean): Int = runBlocking {
        app.container.settings.setProcessingEnabled(processing)
        app.container.settings.setCaptureLocked(locked)
        val before = skipped()
        app.container.repository.countFilteredAtSource(posted)
        skipped() - before
    }

    @Test fun capturingCountsOne() = assertEquals(1, countOnce(processing = true, locked = false))

    @Test fun processingOffCountsNothing() = assertEquals(0, countOnce(processing = false, locked = false))

    @Test fun captureLockedCountsNothing() = assertEquals("capture locked is a pause: nothing counted", 0, countOnce(processing = true, locked = true))

    @Test fun bothOffCountsNothing() = assertEquals(0, countOnce(processing = false, locked = true))
}
