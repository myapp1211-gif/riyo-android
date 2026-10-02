package com.riyo.app.data

import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.model.AttentionState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Thread-level ✓ Handled / Not important / Undo on a real (in-memory) database. Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThreadRepositoryTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val wab = "com.whatsapp.w4b"
    private val person = "+91 90000 00001"

    private suspend fun thread(n: Int) = (1..n).map { f.ingest(wab, "WhatsApp Business", person, "Synthetic message $it", sender = person) }

    @Test fun storedIndividuallyButOneThread() = runBlocking {
        val ids = thread(4)
        val all = f.all()
        assertEquals(4, all.size)                                            // nothing merged
        assertEquals(1, all.map { ThreadResolver.threadId(it) }.toSet().size)
        assertEquals(4, ids.toSet().size)
    }

    /** Regression 9 (Contract v4 Decision 3): Handled closes every member and teaches nothing. */
    @Test fun handledClosesEveryMemberAndLearnsNothing() = runBlocking {
        val ids = thread(3)
        val before = f.db.behavior().get(wab, person)
        f.repo.markThreadHandled(ids)
        ids.forEach { assertEquals(AttentionState.HANDLED, f.get(it).state) }
        assertEquals("zero learning", before, f.db.behavior().get(wab, person))

        f.repo.reopenThread(ids)
        ids.forEach { assertEquals(AttentionState.OPEN, f.get(it).state) }
        assertEquals(before, f.db.behavior().get(wab, person))
    }

    @Test fun notImportantDismissesEveryMember() = runBlocking {
        val ids = thread(3)
        f.repo.markThreadNotImportant(ids.last(), ids)
        ids.forEach { assertEquals(AttentionState.DISMISSED, f.get(it).state) }
        assertTrue(ids.none { f.get(it).isPinned })
    }

    @Test fun aNewMessageReopensTheConversationAsANewMember() = runBlocking {
        val ids = thread(4)
        f.repo.markThreadHandled(ids)
        val next = f.ingest(wab, "WhatsApp Business", person, "Synthetic message 5", sender = person)
        assertEquals(AttentionState.OPEN, f.get(next).state)
        assertEquals(ThreadResolver.threadId(f.get(ids.first())), ThreadResolver.threadId(f.get(next)))
        ids.forEach { assertEquals(AttentionState.HANDLED, f.get(it).state) }   // history untouched
    }
}
