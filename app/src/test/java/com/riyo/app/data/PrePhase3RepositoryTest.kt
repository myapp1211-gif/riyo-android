package com.riyo.app.data

import com.riyo.app.data.repository.SetupBackup
import com.riyo.app.data.repository.toDomainOrNull
import com.riyo.app.data.repository.toDomainRules
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.model.AttentionLabel
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.model.RuleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Reminders, labels, rule history with undo, setup backup and pin learning, on a real (in-memory) database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrePhase3RepositoryTest {
    private val f = RepoFixture()
    @After fun tearDown() = f.close()

    private val instagram = "com.instagram.android"
    private val hour = 3_600_000L

    // ---------------------------------------------------------------- Reminders

    @Test fun reminderIsStoredAndEndsWhenHandled() = runBlocking {
        val id = f.ingest("com.google.android.gm", "Gmail", "Expense report", "Please submit the expense report by 5 PM")
        assertTrue(f.repo.setReminder(id, System.currentTimeMillis() + hour, ReminderKind.REMIND))
        assertEquals(ReminderKind.REMIND, f.repo.observeReminders().first().getValue(id).kind)
        // Replacing: one active reminder per item.
        assertTrue(f.repo.setReminder(id, System.currentTimeMillis() + 2 * hour, ReminderKind.SNOOZE))
        assertEquals(ReminderKind.SNOOZE, f.repo.observeReminders().first().getValue(id).kind)
        f.repo.markHandled(id)
        assertTrue(f.repo.observeReminders().first().isEmpty())
    }

    @Test fun reminderInThePastIsRefused() = runBlocking {
        val id = f.ingest("com.google.android.gm", "Gmail", "Report", "Due soon")
        assertFalse(f.repo.setReminder(id, System.currentTimeMillis() - hour, ReminderKind.REMIND))
        assertTrue(f.repo.observeReminders().first().isEmpty())
    }

    // ---------------------------------------------------------------- Labels

    @Test fun labelsAreStoredAndCleared() = runBlocking {
        val id = f.ingest(instagram, "Instagram", "Instagram", "priya liked your photo")
        f.repo.setExpectedLabel(id, AttentionLabel.QUIET)
        assertEquals(AttentionLabel.QUIET, f.get(id).expectedLabel)
        f.repo.setExpectedLabel(id, null)
        assertNull(f.get(id).expectedLabel)
    }

    // ---------------------------------------------------------------- Rule history & undo

    @Test fun ruleChangesAreLoggedAndCanBeUndone() = runBlocking {
        f.repo.addRule(RuleScope.SENDER, RuleAction.PRIORITIZE, "Mom (WhatsApp)", packageName = "com.whatsapp", sender = "Mom")
        val added = f.repo.observeRuleChanges().first().single()
        assertTrue(added.added)
        assertEquals("Mom", added.rule.sender)

        assertTrue(f.repo.undoRuleChange(added.id))
        assertTrue(f.rules().isEmpty())
        assertTrue(f.repo.observeRuleChanges().first().single().undone)
        assertFalse(f.repo.undoRuleChange(added.id))                                    // only once
    }

    @Test fun removingARuleCanBeUndone() = runBlocking {
        f.repo.applyAppRule(instagram, "Instagram", null, AppAttention.QUIET, collect = true)
        f.repo.removeAppRules(instagram)
        val removed = f.repo.observeRuleChanges().first().first { !it.added }
        assertEquals(RuleAction.QUIET, removed.rule.action)
        f.repo.undoRuleChange(removed.id)
        assertEquals(RuleAction.QUIET, f.rules().single().toDomainOrNull()!!.action)
    }

    @Test fun replacingARuleLogsBothSidesOnce() = runBlocking {
        f.repo.applyAppRule(instagram, "Instagram", null, AppAttention.QUIET, collect = true)
        f.repo.applyAppRule(instagram, "Instagram", null, AppAttention.IGNORE, collect = true)
        val log = f.repo.observeRuleChanges().first()
        assertEquals(3, log.size)                                  // added Quiet, then removed Quiet + added Ignore
        assertEquals(2, log.count { it.added })
    }

    // ---------------------------------------------------------------- Setup backup

    @Test fun setupBackupRoundTripWithoutContent() = runBlocking {
        val deals = f.repo.createSpace("Deals").second!!
        f.repo.addRule(RuleScope.CONVERSATION, RuleAction.PRIORITIZE, "Sales Team (WhatsApp)", packageName = "com.whatsapp", sender = "Sales Team")
        f.repo.setSpaceRule("in.amazon.mShop.android.shopping", "Amazon", null, deals.id)
        f.ingest("com.whatsapp", "WhatsApp", "Sales Team", "Secret-Quokka-proposal", sender = "Ravi")
        val json = f.repo.exportSetup(setOf("FOCUS|SOCIAL|LET_THROUGH")).toJson()
        assertFalse(json.contains("Secret-Quokka"))
        // App fixes Q-7 7b: the conversation rule (it has a sender) is not written to the file.
        assertFalse(json.contains("Sales Team"))

        val fresh = RepoFixture()
        try {
            val backup = SetupBackup.fromJson(json)!!
            assertEquals(setOf("FOCUS|SOCIAL|LET_THROUGH"), backup.modeSettings)
            assertEquals(1, fresh.repo.importSetup(backup))
            assertEquals(0, fresh.repo.importSetup(backup))                       // nothing twice
            assertEquals(listOf("Deals"), fresh.repo.observeCustomSpaces().first().map { it.name })
            assertEquals(setOf(RuleScope.APP), fresh.rules().toDomainRules().map { it.scope }.toSet())
        } finally {
            fresh.close()
        }
        assertNull(SetupBackup.fromJson("{\"format\":\"something-else\"}"))
    }

    // App fixes Q-7 7b: no rule with a sender (person or conversation) is written to the plain setup file.
    @Test fun setupFileHasNoSenderField() = runBlocking {
        f.repo.addRule(RuleScope.SENDER, RuleAction.PRIORITIZE, "Ravi", packageName = "com.whatsapp", sender = "Ravi")
        f.repo.addRule(RuleScope.CONVERSATION, RuleAction.PRIORITIZE, "Family (WhatsApp)", packageName = "com.whatsapp", sender = "Family")
        f.repo.addRule(RuleScope.APP, RuleAction.PRIORITIZE, "Bank", packageName = "com.bank")
        val json = f.repo.exportSetup(emptySet()).toJson()
        assertFalse(json.contains("\"sender\""))
        listOf("Ravi", "Family").forEach { assertFalse(it, json.contains(it)) }
        assertEquals(listOf("APP"), SetupBackup.fromJson(json)!!.rules.map { it.scope })
    }

    // App fixes Q-7b-i a: Restore still reads senders from an older file that has them.
    @Test fun restoreStillReadsSendersFromAnOlderFile() = runBlocking {
        val older = """{"format":"riyo-setup","version":1,"rules":[{"scope":"CONVERSATION","action":"PRIORITIZE","packageName":"com.whatsapp","sender":"Old Group","label":"Old Group (WhatsApp)","createdAt":1,"origin":"USER"}],"spaces":[],"modeSettings":[]}"""
        val backup = SetupBackup.fromJson(older)!!
        assertEquals("Old Group", backup.rules.single().sender)
        assertEquals(1, f.repo.importSetup(backup))
        assertEquals(listOf("Old Group"), f.rules().map { it.sender })
    }

    @Test fun dontCollectIsNeverImportedSilently() = runBlocking {
        f.repo.addRule(RuleScope.APP, RuleAction.EXCLUDE, "Games", packageName = "com.game")
        val backup = SetupBackup.fromJson(f.repo.exportSetup(emptySet()).toJson())!!
        val fresh = RepoFixture()
        try {
            assertEquals(0, fresh.repo.importSetup(backup))
        } finally {
            fresh.close()
        }
    }

    // ---------------------------------------------------------------- Pinning as a learning signal

    /** Contract v4 Decision 3: Pin = +2, counted apart from 👍. */
    @Test fun pinningTeachesAndUnpinningTakesItBack() = runBlocking {
        val id = f.ingest("com.whatsapp", "WhatsApp", "Priya", "See you at 6", sender = "Priya")
        f.repo.setPinned(id, true)
        assertEquals(1, f.db.behavior().get("com.whatsapp", "Priya")?.pinned)
        assertEquals("not a 👍", 0, f.db.behavior().get("com.whatsapp", "Priya")?.useful)
        f.repo.setPinned(id, false)
        assertEquals(0, f.db.behavior().get("com.whatsapp", "Priya")?.pinned)
    }

    @Test fun learnedRuleOriginSurvivesInTheLog() = runBlocking {
        f.repo.addRule(RuleScope.SENDER, RuleAction.PRIORITIZE, "Boss", packageName = "com.whatsapp", sender = "Boss", origin = RuleOrigin.LEARNED)
        assertEquals(RuleOrigin.LEARNED, f.repo.observeRuleChanges().first().single().rule.origin)
    }
}
