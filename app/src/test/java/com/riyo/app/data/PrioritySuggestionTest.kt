package com.riyo.app.data

import com.riyo.app.domain.engine.PriorityLearning
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.data.repository.toDomain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Treat Sales Team as important?" appears after repeated action, and only a Yes makes a rule. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrioritySuggestionTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private var k = 0
    private suspend fun groupMessage(text: String): Long = f.repo.ingest(
        RawNotification("g${k++}", "com.whatsapp", "WhatsApp", "Sales Team", text, sender = "Ravi", isGroupConversation = true,
            androidCategory = "msg", postedAt = System.currentTimeMillis() - k * 1000L)
    )!!.id

    // Contract v4 Decision 3: only explicit feedback teaches (✓ Handled teaches nothing), so "acting" is 👍 here.
    private suspend fun actOnThree() = repeat(3) { f.repo.setFeedback(groupMessage("Update number $it on the deck"), 1) }

    @Test fun eligibilityNeedsRepeatedActionAndFewRejections() {
        assertFalse("Handled teaches nothing", PriorityLearning.eligible(BehaviorSnapshot(handled = 30)))
        assertFalse(PriorityLearning.eligible(BehaviorSnapshot(useful = 2)))
        assertTrue(PriorityLearning.eligible(BehaviorSnapshot(useful = 2, pinned = 1)))
        assertFalse(PriorityLearning.eligible(BehaviorSnapshot(useful = 3, notUseful = 2)))
        assertTrue("swipes are not evidence", PriorityLearning.eligible(BehaviorSnapshot(useful = 3, dismissed = 50)))
    }

    @Test fun repeatedActionOnAConversationSuggestsIt() = runBlocking {
        actOnThree()
        val suggestions = f.repo.observePrioritySuggestions().first()
        val conv = suggestions.single { it.isConversation }
        assertEquals("Sales Team", conv.name)
        assertEquals("You marked messages in Sales Team useful or pinned them 3 times. Treat this conversation as important?", conv.question)
        // Nothing became a rule on its own.
        assertTrue(f.rules().isEmpty())
    }

    @Test fun yesCreatesALearnedConversationRule() = runBlocking {
        actOnThree()
        val conv = f.repo.observePrioritySuggestions().first().single { it.isConversation }
        f.repo.acceptPrioritySuggestion(conv)
        val rule = f.rules().map { it.toDomain() }.single()
        assertEquals(RuleScope.CONVERSATION, rule.scope)
        assertEquals("Sales Team", rule.conversation)
        assertEquals(RuleOrigin.LEARNED, rule.origin)
        assertTrue(f.repo.observePrioritySuggestions().first().none { it.isConversation })
        // New messages in that conversation are now surfaced; a greeting still isn't.
        assertTrue(f.get(groupMessage("Can you check the numbers before 5?")).needsAttention)
        assertFalse(f.get(groupMessage("Good morning team")).needsAttention)
    }

    @Test fun noIsRememberedAndCreatesNothing() = runBlocking {
        actOnThree()
        val conv = f.repo.observePrioritySuggestions().first().single { it.isConversation }
        f.repo.declinePrioritySuggestion(conv)
        repeat(3) { f.repo.markHandled(groupMessage("More work $it")) }
        assertTrue(f.repo.observePrioritySuggestions().first().none { it.isConversation })
        assertTrue(f.rules().isEmpty())
        assertEquals(PriorityLearning.ANSWER_DECLINED, f.repo.observeLearningRows().first().single { it.key == "conv:Sales Team" }.answer)
    }
}
