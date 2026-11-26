package com.riyo.app.service

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.AwaitTestDbIdle
import com.riyo.app.ReadFailingTestApplication
import com.riyo.app.domain.engine.ShadeTone
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.recordingUncaught
import com.riyo.app.ui.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * S3 and S6 (owner's answers, 26 Nov 2026), through the real paths: Home's own read fails once after the open (a damaged page, a
 * full disk), then the database reads again. From then on, for the rest of the process: capture is paused (S3), and the widget,
 * the shade summary and the Contacts only tile say storage can't be read (S6), never a count or a calm claim read from it.
 * (Only test code is used to make the read fail; written against APIs that existed before this build, so it runs there too.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ReadFailingTestApplication::class)
class StorageReadSurfacesTest {
    @get:Rule val idle = AwaitTestDbIdle()
    private val app get() = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
    private val c get() = app.container
    private val w1 = "Riyo couldn't read its saved data"

    @Before fun reset() { ShadeRefresher.resetForTests() }

    /** Home's state read fails (as on a phone), then reads work again. What the app does with that failure is what is tested. */
    private fun failHomesReadOnce() {
        val uncaught = mutableListOf<Throwable>()
        app.failDbReads.set(true)
        recordingUncaught(uncaught) {
            val job = CoroutineScope(Dispatchers.Main.immediate).launch { runCatching { HomeViewModel(c).state.collect { } } }
            // Until the app holds a read failure (looked up by name, so this also runs on a build without it: then the full wait).
            val end = System.currentTimeMillis() + 3_000
            while (!readFailureHeld() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            repeat(5) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
            job.cancel()
        }
        app.failDbReads.set(false)
        assertTrue("sanity: Home's read did fail", app.dbFailures.get() > 0)
        assertEquals("Home's failed read is not a crash", emptyList<String>(), uncaught.map { it.javaClass.name })
    }

    private fun readFailureHeld(): Boolean = runCatching {
        val reads = c.javaClass.getMethod("getReads").invoke(c)
        val problem = reads.javaClass.getMethod("getProblem").invoke(reads) as kotlinx.coroutines.flow.StateFlow<*>
        problem.value != null
    }.getOrDefault(false)

    private fun raw(key: String) = RawNotification(key, "com.example.chat", "Chat", "Sam", "See you at 6", sender = "Sam", androidCategory = "msg",
        postedAt = System.currentTimeMillis() - 60_000L, messageAt = System.currentTimeMillis() - 60_000L)

    @Test fun s3_beforeAnyFailure_captureWorks_soTheTestReallyChecksThePause() = runBlocking {
        assertTrue("captured", c.repository.ingest(raw("k0")) != null)
    }

    @Test fun s3_afterAFailedScreenRead_notificationCaptureIsPaused_andNothingIsStored() = runBlocking {
        failHomesReadOnce()
        assertNull("capture is paused while storage can't be read", c.repository.ingest(raw("k1")))
        assertTrue("nothing stored", c.repository.observeAll().first().isEmpty())
    }

    @Test fun s6_theWidgetSaysStorageCantBeRead_neverACountOrAllClear() = runBlocking {
        failHomesReadOnce()
        app.failDbReads.set(true)                          // whatever the widget would read now fails too: it must not need to (it would throw)
        val s = summary(app)
        app.failDbReads.set(false)
        assertEquals(w1, s.title)
        assertEquals("Riyo isn't reading notifications right now.", s.line)
        assertFalse("never quiet or calm", s.quiet)
    }

    @Test fun s6_theShadeSummarySaysStorageCantBeRead() = runBlocking {
        failHomesReadOnce()
        app.failDbReads.set(true)                          // any read the summary made now would throw
        val v = ShadeRefresher.compute(app)
        app.failDbReads.set(false)
        assertEquals(ShadeTone.STORAGE, v.tone)
        assertEquals(w1, v.headline)
        assertEquals("no item and no count", 0, v.itemCount)
        assertFalse("never calm", ShadeRefresher.fullyObservedNow(app))
    }

    @Test fun s6_theContactsOnlyTileSeesStorageIsNotOk() = runBlocking {
        assertTrue("sanity: storage is ok before", ContactsOnlyController(c).health().storageOk)
        failHomesReadOnce()
        assertFalse("the tile's health says storage is not ok (shown as Not working while the mode is on)", ContactsOnlyController(c).health().storageOk)
    }
}
