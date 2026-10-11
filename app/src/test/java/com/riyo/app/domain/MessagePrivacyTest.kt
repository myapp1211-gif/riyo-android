package com.riyo.app.domain

import com.riyo.app.data.local.BehaviorEntity
import com.riyo.app.data.local.NotificationEntity
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.uber
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.ValidationMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2C V2 adds understanding, not storage: no new raw text is kept, and reports stay counts-only. */
class MessagePrivacyTest {
    private val secrets = listOf("Zebra-proposal-7731", "Quokka-meeting-4410", "Narwhal-trip-9921")
    private val items = listOf(
        run(group("Sales Team", "Please review the ${secrets[0]}.")),
        run(group("Sales Team", "Client ${secrets[1]} moved to 3 PM.")),
        run(whatsapp("Mom", "Call me about ${secrets[2]}")),
        run(uber("Your driver is 2 minutes away")),
    )

    @Test fun diagnosticsContainNoMessageText() {
        val report = ValidationMetrics.compute(items, emptyList(), now, zone, inputs = com.riyo.app.domain.engine.AttentionInputs.NONE).toString()
        secrets.forEach { assertFalse(it, report.contains(it)) }
    }

    @Test fun validationReportScriptNeverSelectsContent() {
        val script = listOf(File("../tools/validation_report.py"), File("tools/validation_report.py")).first { it.exists() }.readText()
        val selects = Regex("""(?is)select\s+(.+?)\s+from""").findAll(script).map { it.groupValues[1].lowercase() }.toList()
        assertTrue(selects.isNotEmpty())
        selects.forEach { cols ->
            listOf("title", "text", "sender", "subtext", "eventtitle", "eventcounterparty", "scorereasons").forEach { c ->
                assertFalse("validation_report.py selects $c", Regex("""\b$c\b""").containsMatchIn(cols))
            }
        }
    }

    @Test fun noNewColumnsForMessageContent() {
        // Conversations are derived from the stored title; nothing new holds message text.
        val notificationFields = NotificationEntity::class.java.declaredFields.map { it.name }.toSet()
        assertFalse("conversation" in notificationFields)
        // Learning rows hold a name and counts only.
        val behaviorFields = BehaviorEntity::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet()
        assertEquals(
            setOf("packageName", "sender", "appName", "posted", "opened", "dismissed", "useful", "notUseful", "updatedAt", "handled", "suggestion", "pinned"),
            behaviorFields,
        )
    }
}
