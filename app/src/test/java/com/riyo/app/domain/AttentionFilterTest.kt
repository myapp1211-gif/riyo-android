package com.riyo.app.domain

import com.riyo.app.domain.Msg.conversationRule
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.prioritizePerson
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.AttentionFilter
import com.riyo.app.domain.engine.LearningCounts
import com.riyo.app.domain.engine.LearningRow
import com.riyo.app.domain.engine.PriorityLearning
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.RuleAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's light filters, and the Diagnostics counts for people and conversations. */
class AttentionFilterTest {
    private val mom = run(whatsapp("Mom", "Call me"))
    private val workGroup = run(group("Sales Team", "Please review the proposal."))
    private val college = run(group("College Buddies", "Exam moved to Monday"))

    @Test fun filtersNarrowTheViewOnly() {
        assertTrue(AttentionFilter.PEOPLE.matches(mom))
        assertFalse(AttentionFilter.PEOPLE.matches(workGroup))
        assertTrue(AttentionFilter.WORK.matches(workGroup))
        assertFalse(AttentionFilter.WORK.matches(college))
        assertTrue(AttentionFilter.GROUPS.matches(workGroup) && AttentionFilter.GROUPS.matches(college))
        listOf(mom, workGroup, college).forEach { assertTrue(AttentionFilter.ALL.matches(it)) }
    }

    @Test fun learningCountsAreNumbersOnly() {
        val rows = listOf(
            LearningRow("com.whatsapp", "WhatsApp", "conv:Sales Team", BehaviorSnapshot(handled = 3), answer = PriorityLearning.ANSWER_NONE),
            LearningRow("com.whatsapp", "WhatsApp", "Ravi", BehaviorSnapshot(handled = 4), answer = PriorityLearning.ANSWER_DECLINED),
            LearningRow("com.whatsapp", "WhatsApp", "Mom", BehaviorSnapshot(handled = 4), answer = PriorityLearning.ANSWER_ACCEPTED),
        )
        val rules = listOf(prioritizePerson("Mom"), conversationRule("Family", RuleAction.PRIORITIZE))
        assertEquals(LearningCounts(senderRules = 1, conversationRules = 1, suggestionsPending = 1, suggestionsAccepted = 1, suggestionsDeclined = 1),
            LearningCounts.of(rules, rows))
    }
}
