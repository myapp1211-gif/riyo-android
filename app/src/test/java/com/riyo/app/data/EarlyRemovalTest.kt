package com.riyo.app.data

import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.ShadeReaction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Session 24 on the OnePlus (0.37.6): an SMS arrived 16:39:36.416, the user swiped it 16:39:37.772, and Riyo's relay
 * carried it at 16:39:37.813. The swipe reached Riyo before the message was stored, so it was lost. Messages reuses one
 * key per conversation, so older messages of the chat were already stored under the same key.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EarlyRemovalTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()
    private val key = "0|com.google.android.apps.messaging|2|incoming_message:522|10287"
    private fun sms(text: String, at: Long) = RawNotification(key, "com.google.android.apps.messaging", "Messages", "R Shaik", text,
        sender = "R Shaik", androidCategory = "msg", postedAt = at)

    @Test fun aSwipeBeforeTheMessageIsStored_isRecordedWhenItIs_andItIsNotRelayed() = runBlocking {
        val now = System.currentTimeMillis()
        val older = f.repo.ingest(sms("are you free?", now - 60_000))!!.id
        f.repo.recordSourceRemoved(key, ShadeReaction.OPENED, postTime = now - 60_000)        // the older one, tapped earlier
        // The new SMS: the swipe arrives first, then Riyo stores it.
        f.repo.recordSourceRemoved(key, ShadeReaction.DISMISSED, postTime = now)
        val newer = f.repo.ingest(sms("call me back", now))!!.id
        assertEquals(ShadeReaction.DISMISSED, f.get(newer).reaction)
        assertEquals("the older message keeps its own disposition", ShadeReaction.OPENED, f.get(older).reaction)
        assertTrue("the relay must not deliver it again", f.repo.leftShade(key))
    }

    @Test fun aRemovalOfAnOlderPost_neverMarksANewerMessage() = runBlocking {
        val now = System.currentTimeMillis()
        val newer = f.repo.ingest(sms("call me back", now))!!.id
        f.repo.recordSourceRemoved(key, ShadeReaction.DISMISSED, postTime = now - 5 * 60_000)  // a stale callback
        assertEquals(ShadeReaction.NONE, f.get(newer).reaction)
        assertFalse(f.repo.leftShade(key))
    }
}
