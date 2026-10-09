package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.Mentions
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO V1, E4 (DD-2): conservative mention detection. Synthetic names only. */
class MentionTest {
    private val me = "Riyaz Khan"

    @Test fun genericMentionsMatch() {
        assertTrue(Mentions.matches("Deepa mentioned you in Weekly sync", null))
        assertTrue(Mentions.matches("@you can you check this?", null))
    }

    @Test fun fullProfileNameAfterAtMatches_wholeWordOnly() {
        assertTrue(Mentions.matches("@Riyaz Khan are you coming tonight?", me))
        assertTrue(Mentions.matches("Reminder @riyaz khan: bring the cake", me))
        assertTrue(Mentions.matches("@\u2068Riyaz Khan\u2069 see this", me))        // WhatsApp wraps mentions in bidi isolates
        assertFalse("first name alone is not the full name", Mentions.matches("@Riyaz are you coming?", me))
        assertFalse("a longer name is another person", Mentions.matches("@Riyaz Khanna where are you", me))
        assertFalse("part of an address is not a mention", Mentions.matches("mail me at x@riyaz khan.com", me))
    }

    @Test fun shortOrMissingNamesNeverMatch() {
        assertFalse(Mentions.matches("@Ab come here", "Ab"))
        assertFalse(Mentions.matches("@Raj come here", "Rajat"))
        assertFalse(Mentions.matches("@Rajat come here", "Raj"))
        assertFalse(Mentions.matches("@Riyaz Khan hi", null))
        assertFalse(Mentions.matches("@Riyaz Khan hi", "   "))
    }

    @Test fun engineRecordsTheCodeForGroupsOnly_withNoPoints() {
        val p = NotificationProcessor()
        fun raw(group: Boolean, text: String) = RawNotification("k", Msg.WHATSAPP, "WhatsApp", if (group) "Family" else "Ravi", text,
            sender = "Ravi", isGroupConversation = group, androidCategory = "msg", postedAt = now)
        val mentioned = p.process(raw(true, "@Riyaz Khan dinner at 8?"), ScoringContext(profileName = me))
        val plain = p.process(raw(true, "Ravi Khan dinner at 8?"), ScoringContext(profileName = me))
        assertTrue(Reason.MENTIONED_YOU in mentioned.priority.codes)
        assertFalse(Reason.MENTIONED_YOU in plain.priority.codes)
        assertEquals("a mention is a signal, never points", plain.priority.score, mentioned.priority.score)
        assertEquals(plain.priority.level, mentioned.priority.level)
        // Direct chats never carry the mention code; without a profile name only the generic forms count.
        assertFalse(Reason.MENTIONED_YOU in p.process(raw(false, "@Riyaz Khan dinner?"), ScoringContext(profileName = me)).priority.codes)
        assertFalse(Reason.MENTIONED_YOU in p.process(raw(true, "@Riyaz Khan dinner?"), ScoringContext()).priority.codes)
    }
}
