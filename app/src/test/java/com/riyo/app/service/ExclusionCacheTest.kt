package com.riyo.app.service

import androidx.test.core.app.ApplicationProvider
import com.riyo.app.RiyoApplication
import com.riyo.app.data.repository.NotificationRepository
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.CaptureIgnoreReason
import com.riyo.app.domain.engine.CaptureInput
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N1: "Don't collect" for skipped posts is read from an in-memory set of excluded packages, fed by the rules Flow, not
 * from the rules table on every post. Until the Flow has delivered, and right after Riyo changes a rule, the table is
 * read directly, so no post is ever misclassified. Synthetic packages only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExclusionCacheTest {
    private val app get() = ApplicationProvider.getApplicationContext<RiyoApplication>()
    private val c get() = app.container
    private val own = "com.riyo.app"
    private var savedLocked = false
    private var savedProcessing = true
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before fun setUp() = runBlocking {
        val s = c.settings.current()
        savedLocked = s.captureLocked
        savedProcessing = s.processingEnabled
        c.settings.setCaptureLocked(false)
        c.settings.setProcessingEnabled(true)
        Unit
    }

    @After fun tearDown() {
        scope.cancel()
        runBlocking {
            c.settings.setCaptureLocked(savedLocked)
            c.settings.setProcessingEnabled(savedProcessing)
        }
        runCatching { c.appScope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
    }

    private fun input(pkg: String) = CaptureInput(pkg, true, CaptureInput.FLAG_ONGOING_EVENT, null, "Caller ID", "Caller ID is active")
    private var n = 0
    private suspend fun skip(repo: NotificationRepository, pkg: String) =
        repo.recordSkippedPost(pkg, "k${n++}", System.currentTimeMillis(), own) { input(pkg) }.ignoreReason

    private suspend fun awaitReady(repo: NotificationRepository) = withTimeout(10_000) { while (!repo.exclusionsReadyForTests) delay(20) }

    @Test fun beforeTheFlowDeliversTheTableIsReadSoAStartUpPostIsStillExcluded() = runBlocking {
        c.repository.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Hidden", packageName = "com.example.hidden")
        val fresh = NotificationRepository(c.database, c.settings)            // a just-started repository, nothing watched yet
        assertTrue(!fresh.exclusionsReadyForTests)
        val reads = fresh.exclusionReadsForTests
        assertEquals(CaptureIgnoreReason.EXCLUDED, skip(fresh, "com.example.hidden"))
        assertEquals("not excluded: classified", null, skip(fresh, "com.example.other"))
        assertEquals("one direct read per post until the Flow delivers", reads + 2, fresh.exclusionReadsForTests)
        fresh.watchExclusions(scope)
        awaitReady(fresh)
        assertEquals(CaptureIgnoreReason.EXCLUDED, skip(fresh, "com.example.hidden"))
    }

    @Test fun onceTheFlowHasDeliveredNoPostReadsTheTable() = runBlocking {
        val repo = NotificationRepository(c.database, c.settings)
        repo.watchExclusions(scope)
        repo.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Hidden", packageName = "com.example.hidden")
        awaitReady(repo)
        val reads = repo.exclusionReadsForTests
        repeat(25) {
            assertEquals(CaptureIgnoreReason.EXCLUDED, skip(repo, "com.example.hidden"))
            assertEquals(null, skip(repo, "com.example.other$it"))
        }
        assertEquals("no rules read per post", reads, repo.exclusionReadsForTests)
    }

    @Test fun addingOrRemovingDontCollectTakesEffectForTheNextSkippedPost() = runBlocking {
        val repo = NotificationRepository(c.database, c.settings)
        repo.watchExclusions(scope)
        awaitReady(repo)
        assertEquals(null, skip(repo, "com.example.app"))
        repo.applyAppRule("com.example.app", "Example", null, AppAttention.NORMAL, collect = false)
        assertEquals("the very next post is excluded", CaptureIgnoreReason.EXCLUDED, skip(repo, "com.example.app"))
        repo.applyAppRule("com.example.app", "Example", null, AppAttention.NORMAL, collect = true)
        assertNotEquals("the very next post is collected again", CaptureIgnoreReason.EXCLUDED, skip(repo, "com.example.app"))
        awaitReady(repo)
        assertNotEquals(CaptureIgnoreReason.EXCLUDED, skip(repo, "com.example.app"))
        repo.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Example", packageName = "com.example.app")
        assertEquals(CaptureIgnoreReason.EXCLUDED, skip(repo, "com.example.app"))
        repo.resetEverything()
        assertNotEquals("all rules erased: collected", CaptureIgnoreReason.EXCLUDED, skip(repo, "com.example.app"))
    }

    @Test fun theAppRepositoryWatchesFromStartUp() = runBlocking {
        awaitReady(c.repository)
        c.repository.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Hidden", packageName = "com.example.hidden")
        assertEquals(CaptureIgnoreReason.EXCLUDED, skip(c.repository, "com.example.hidden"))
        awaitReady(c.repository)
        val reads = c.repository.exclusionReadsForTests
        assertEquals(CaptureIgnoreReason.EXCLUDED, skip(c.repository, "com.example.hidden"))
        assertEquals(reads, c.repository.exclusionReadsForTests)
    }
}
