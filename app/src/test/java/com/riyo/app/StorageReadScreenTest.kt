package com.riyo.app

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.riyo.app.data.local.StorageReadFailure
import com.riyo.app.data.local.StorageReadProblem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T3 (STORAGE_ERROR_HANDLING_CHECK_2026-11-25 section 4.4): the storage-read screen's words, approved by name by the owner on
 * 26 Nov 2026 (W-1, W-4 for EVERY cause, W-5; the existing button "Try again"), S5 (no erase or export choice), and the real
 * MainActivity showing it in place of every screen when a read fails after the open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ReadFailingTestApplication::class)
class StorageReadScreenTest {
    private val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(AwaitTestDbIdle()).around(compose)
    private var main: ActivityScenario<MainActivity>? = null

    private val ambient = com.riyo.app.ui.design.RiyoAmbient.enabled
    @After fun close() { runCatching { main?.close() }; com.riyo.app.ui.design.RiyoAmbient.enabled = ambient }

    private val w1 = "Riyo couldn't read its saved data"
    private val w4 = "Riyo couldn't read what it keeps on this phone just now. Nothing was deleted. Tap Try again. If it keeps happening, restart your phone."
    private val w5 = "Riyo won't show its screens until it can read them again, so nothing looks empty or calm by mistake."

    @Test fun theWordsAreExactlyW1W4W5_forEveryCause_withTryAgainOnly() {
        StorageReadFailure.entries.forEach { kind ->
            val s = storageReadScreen(StorageReadProblem(kind, "HomeViewModel.state", 1L))
            assertEquals("W-1 ($kind)", w1, s.title)
            assertEquals("W-4 then W-5, for every cause ($kind)", "$w4 $w5", s.body)
            assertEquals("the existing approved button", "Try again", s.retry)
            assertNull("S5: no erase or start-fresh choice ($kind)", s.destructive)
            assertNull("S5: nothing to confirm ($kind)", s.confirm)
            assertTrue("says nothing was deleted", s.body.contains("Nothing was deleted"))
            assertFalse("makes no claim about reading notifications", s.body.contains("notification", ignoreCase = true))
        }
        assertEquals("W-2 and W-3 are not used", 1, StorageReadFailure.entries.map { storageReadScreen(StorageReadProblem(it, "", 0L)) }.toSet().size)
    }

    @Test fun theOutOfAppSurfaces_takeTheSameApprovedWords() {
        assertEquals(w1 to "$w4 $w5", storageReadWords())
    }

    @Test fun theStartUpStorageScreensAreUnchanged() {
        // The open path's own screen (SD-1 to SD-7) still has its destructive choice where it had one; only the read state has none.
        assertNotNull(storageScreen(StorageProblem(com.riyo.app.data.local.StorageFailure.KEY_LOST, "")).destructive)
        assertNull(storageScreen(StorageProblem(com.riyo.app.data.local.StorageFailure.ENCRYPTED_UNAVAILABLE, "")).destructive)
    }

    private fun texts(): List<String> = compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { root ->
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { it.text }.orEmpty()) + n.children.flatMap(::walk)
        walk(root)
    }

    @Test fun aReadThatFailsAfterTheOpen_replacesEveryScreenWithTheStorageReadScreen() {
        com.riyo.app.ui.design.RiyoAmbient.enabled = false
        val app = ApplicationProvider.getApplicationContext<ReadFailingTestApplication>()
        runBlocking { app.container.settings.setOnboardingDone(true) }
        app.failDbReads.set(true)                         // storage opened; from now on every database read fails
        val uncaught = mutableListOf<Throwable>()
        recordingUncaught(uncaught) {
            main = ActivityScenario.launch(MainActivity::class.java)
            compose.waitUntil(10_000) { app.container.reads.problem.value != null }
            repeat(3) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() }
        }
        val shown = texts()
        assertEquals("no crash", emptyList<String>(), uncaught.map { it.javaClass.name })
        assertTrue("W-1 shown: $shown", w1 in shown)
        assertTrue("W-4 and W-5 shown: $shown", "$w4 $w5" in shown)
        assertTrue("Try again shown: $shown", "Try again" in shown)
        assertEquals("only the storage-read screen: no Home, no tabs, no erase or start fresh: $shown", setOf(w1, "$w4 $w5", "Try again"), shown.toSet())
        assertFalse("S3: capture is paused", app.container.storageUsable())
    }
}
