package com.riyo.app.domain

import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.rule
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.EntityKind
import com.riyo.app.domain.engine.RuleGroup
import com.riyo.app.domain.engine.RuleText
import com.riyo.app.domain.engine.Senders
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.model.SpaceCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO V1: the user's "Not a person" correction. Changes the entity kind, never the score. */
class NotAPersonRuleTest {
    private val notAPerson = rule(RuleScope.SENDER, RuleAction.NOT_A_PERSON, who = "Shree Stores")

    @Test fun ruleTurnsAHumanLookingChatIntoABusiness() {
        val before = run(whatsapp("Shree Stores", "Your order is ready for pickup"))
        val after = run(whatsapp("Shree Stores", "Your order is ready for pickup"), rules = listOf(notAPerson))
        assertEquals(EntityKind.HUMAN, Senders.kind(before))
        assertEquals(EntityKind.BUSINESS, Senders.kind(after))
        assertTrue(Reason.NOT_A_PERSON in after.reasonCodes)
        assertEquals("never a score change", before.score, after.score)
        assertEquals(before.level, after.level)
    }

    @Test fun ruleIsSenderScopedAndOrthogonalToAttention() {
        assertFalse(RuleAction.NOT_A_PERSON.affectsPriority)
        val other = run(whatsapp("Dad", "Call me"), rules = listOf(notAPerson))
        assertFalse(Reason.NOT_A_PERSON in other.reasonCodes)
        assertEquals(EntityKind.HUMAN, Senders.kind(other))
    }

    @Test fun shownInRulesAsAPlainSentence() {
        val line = RuleText.describe(notAPerson, SpaceCatalog.EMPTY)
        assertEquals(RuleGroup.ATTENTION, line.group)
        assertTrue(line.text.endsWith("not a person"))
    }
}
