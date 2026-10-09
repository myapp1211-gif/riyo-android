package com.riyo.app.data

import com.riyo.app.data.local.RuleEntity
import com.riyo.app.data.repository.toDomainOrNull
import com.riyo.app.data.repository.toDomainRules
import com.riyo.app.domain.Msg
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DIO V1 P2, rollback safety (owner OWNER-P2-P5-AUTH, 2026-10-09; M-a hazard H1). A stored rule whose action this build
 * does not know (a value written by a newer build, read after a rollback) has no effect: the row is skipped on read and
 * stays in storage untouched. It is never read as MUTE. Synthetic data only.
 */
class RuleActionFallbackTest {
    private fun row(action: String, sender: String? = "Dad", scope: String = "SENDER", pkg: String = Msg.WHATSAPP) =
        RuleEntity(id = 1, scope = scope, action = action, packageName = pkg, sender = sender, category = null, label = "x", createdAt = 1)

    @Test fun unknownAction_readsAsNoAction_notMute() {
        assertNull("an action this build does not know is no rule at all", row("FUTURE_ACTION").toDomainOrNull())
        val rules = listOf(row("FUTURE_ACTION"), row("PRIORITIZE", sender = "Mom")).toDomainRules()
        assertEquals(1, rules.size)
        assertEquals(RuleAction.PRIORITIZE, rules.single().action)
        assertTrue(rules.none { it.action == RuleAction.MUTE })
    }

    @Test fun notAPersonRule_staysReadable() {
        val r = row("NOT_A_PERSON", sender = "Swiggy").toDomainOrNull()
        assertEquals(RuleAction.NOT_A_PERSON, r?.action)
        assertEquals(RuleScope.SENDER, r?.scope)
        assertEquals("Swiggy", r?.sender)
    }

    @Test fun rollbackPath_unknownStoredAction_neverMutesTheSender() {
        val msg = { Msg.whatsapp("Dad", "Are you coming home for dinner?") }
        val muted = Msg.run(msg(), rules = listOf(row("MUTE")).toDomainRules())
        assertEquals("control: a real MUTE row does mute", PriorityLevel.NOISE, muted.level)
        val unknown = Msg.run(msg(), rules = listOf(row("FUTURE_ACTION")).toDomainRules())
        assertNotEquals("an unknown stored action must not mute", PriorityLevel.NOISE, unknown.level)
        assertEquals("same as having no rule", Msg.run(msg()).level, unknown.level)
        val nap = Msg.run(msg(), rules = listOf(row("NOT_A_PERSON")).toDomainRules())
        assertNotEquals("Not a person never mutes", PriorityLevel.NOISE, nap.level)
    }
}
