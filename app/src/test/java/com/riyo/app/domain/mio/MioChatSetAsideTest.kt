package com.riyo.app.domain.mio

import com.riyo.app.domain.Fixtures
import com.riyo.app.domain.Msg
import com.riyo.app.domain.engine.RuleBasedClassifier
import com.riyo.app.domain.mio.MioTestKit.SMS
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Mio MB-1, N-1 (signed M3 DM-3; M3 section 9 test 5): on Mio's own entry to the gate ([MioEvidenceGate.resolveRows]) a row from a
 * chat app, a group conversation or a personal (non-SMS, non-mail) app is set aside BEFORE any of its words is read. Dio's shared
 * [FinancialCandidates.from] and [MoneySources.classify] are unchanged. Synthetic content only.
 */
class MioChatSetAsideTest {
    private val chats = listOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thoughtcrime.securesms",
        "com.facebook.orca", "com.facebook.mlite", "com.instagram.android", "com.snapchat.android", "com.discord", "jp.naver.line.android",
        "com.viber.voip", "com.skype.raider", "im.vector.app", "com.google.android.apps.dynamite", "com.google.android.talk",
        "com.Slack", "com.slack", "com.microsoft.teams")
    private val packages: Set<String> = chats.toSet() + RuleBasedClassifier.PACKAGE_MAP.keys + RuleBasedClassifier.CONTEXTUAL_PACKAGES +
        RuleBasedClassifier.TEST_PACKAGES + setOf("com.example.unknown", "com.synthetic.bank", "com.example.game", "com.phonepe.app")

    @Test fun theSetAsideIsExactlyStepOneOfClassify_overEveryPackageList() {
        var setAside = 0
        packages.forEach { pkg ->
            listOf(false, true).forEach { group ->
                // Words chosen to make any non-conversation a money source: a bank-named sender and strong bank wording.
                val cls = MoneySources.classify(SourceEvidence(pkg, "HDFC Bank", "HDFC Bank", group, null, "Rs 500 debited from A/c XX1234"))
                val before = MoneySources.isConversationBeforeWords(pkg, group)
                if (before) setAside++
                assertEquals("$pkg group=$group: classify says $cls", before, cls == MoneySourceClass.CONVERSATIONAL)
            }
        }
        // Sanity and negative control: some are set aside, some are not, and a group flag alone sets a bank SMS aside.
        assertTrue(setAside in 1 until packages.size * 2)
        assertTrue(MoneySources.isConversationBeforeWords(SMS, true)); assertFalse(MoneySources.isConversationBeforeWords(SMS, false))
        assertTrue("a personal app that is not SMS or mail", MoneySources.isConversationBeforeWords("com.google.android.dialer", false))
        assertTrue(RuleBasedClassifier.PACKAGE_MAP["com.google.android.dialer"] == Category.PERSONAL)
    }

    private fun legacyChat(pkg: String = "com.whatsapp") = Fixtures.note(
        space = Category.PERSONAL, pkg = pkg, title = "Ravi", text = "Paid Rs 499 to Streamflix",
        event = Fixtures.event(EventType.DEBIT, amount = 499.0, counterparty = "Streamflix"),
    )
    private fun bankSms(): RiyoNotification = MioTestKit.sms("AX-HDFCBK", "Rs 499 debited from A/c XX1234 to Streamflix")

    @Test fun chatAndGroupRowsNeverReachTheCandidateStepOnMiosPath() {
        // Each of these WOULD give a candidate (Dio's path reads them and keeps them out as conversation).
        val chat = legacyChat()
        val group = bankSms().copy(isGroupConversation = true)
        val dialer = legacyChat("com.google.android.dialer")
        listOf(chat, group, dialer).forEach { row ->
            assertNotNull("${row.packageName}: Dio's shared function still reads it", FinancialCandidates.from(row))
            val r = MioEvidenceGate.resolveRows(listOf(row))
            assertTrue(r.events.isEmpty())
            assertEquals("${row.packageName}: set aside, not even counted", 0, r.decisions.size)
        }
        // Negative control: the same bank alert outside a group reaches the gate.
        assertTrue(MioEvidenceGate.resolveRows(listOf(bankSms())).decisions.isNotEmpty())
        assertTrue(MioEvidenceGate.resolveRows(listOf(chat, bankSms())).decisions.size == 1)
    }

    @Test fun resolveRowsSetsRowsAsideOnTheAppAndTheConversationFlagAlone_beforeTheCandidateStep() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }.absoluteFile
        val src = File(root, "com/riyo/app/domain/mio/MioEvidenceGate.kt").readLines().filter { val t = it.trimStart(); !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") }
            .joinToString("\n")
        val body = src.substringAfter("fun resolveRows(rows: List<RiyoNotification>): Resolution =").substringBefore("\n}")
        val aside = body.indexOf("MoneySources.isConversationBeforeWords(it.packageName, it.isGroupConversation)")
        val words = body.indexOf("FinancialCandidates.from(")
        assertTrue("the set-aside is in resolveRows: $body", aside >= 0)
        assertTrue("and it comes before the candidate step", words > aside)
        val lambda = body.substringAfter("filterNot {").substringBefore("}")
        listOf("title", "text", "sender", "event", "appName").forEach { assertFalse("the set-aside reads $it", lambda.contains(it)) }
        // The shared function Dio calls is untouched by the set-aside.
        val from = src.substringAfter("fun from(n: RiyoNotification, androidCategory: String? = null): FinancialCandidate? {").substringBefore("\n    }")
        assertFalse(from.contains("isConversationBeforeWords"))
    }

    @Test fun diosSharedFunctionsGiveTheSameOutputAsBefore() {
        // classify: the classes these fixtures had before MB-1.
        assertEquals(MoneySourceClass.CONVERSATIONAL, MoneySources.classify(SourceEvidence("com.whatsapp", "Ravi", "Ravi", false, "msg", "Paid Rs 499")))
        assertEquals(MoneySourceClass.CONVERSATIONAL, MoneySources.classify(SourceEvidence(SMS, "AX-HDFCBK", "AX-HDFCBK", true, null, "Rs 499 debited")))
        assertTrue(MoneySources.classify(SourceEvidence(SMS, "AX-HDFCBK", "AX-HDFCBK", false, null, "Rs 499 debited from A/c XX1234")).countsAsMoneyEvidence)
        assertEquals(MoneySourceClass.FINANCIAL_SYSTEM, MoneySources.classify(SourceEvidence("com.phonepe.app", "PhonePe", null, false, null, "Paid Rs 499")))
        assertEquals(MoneySourceClass.CONVERSATIONAL, MoneySources.classify(SourceEvidence(SMS, "Ravi", "Ravi", false, null, "See you at 5")))
        // from: a chat row is still a candidate on Dio's path, classed as a conversation and refused by the gate's own check.
        val c = FinancialCandidates.from(legacyChat())!!
        assertEquals(MoneySourceClass.CONVERSATIONAL, c.sourceClass)
        assertEquals(InsufficientReason.NOT_MONEY_EVIDENCE, MioEvidenceGate.validate(c))
        // A group chat from WhatsApp built by the real processor: no money event, as before.
        val g = Msg.run(Msg.group("Flat 4B", "Paid Rs 5,000 to the landlord for rent", from = "Ravi"))
        assertTrue(MioEvidenceGate.resolveRows(listOf(g)).decisions.isEmpty())
    }
}
