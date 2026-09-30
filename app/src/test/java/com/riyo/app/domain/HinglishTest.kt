package com.riyo.app.domain

import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.TextSignals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Roman-script Hindi as it appears in Indian chats: the words that change attention. */
class HinglishTest {
    private fun s(text: String, title: String = "Sales Team") = TextSignals.extract(title, text)

    @Test fun meetingTomorrowAtThree() {
        val sig = s("Bhai kal client meeting 3 baje hai")
        assertTrue(sig.deadlineSoon)
        assertTrue(sig.workAction)
        assertTrue(sig.occasion)
        assertFalse(sig.smallTalk)
        assertTrue(run(group("Sales Team", "Bhai kal client meeting 3 baje hai")).needsAttention)
        assertTrue(run(whatsapp("Boss", "Bhai kal client meeting 3 baje hai")).needsAttention)
    }

    @Test fun planChangesAndUrgency() {
        assertTrue(s("Meeting 4 baje shift ho gayi").scheduleChange)
        assertTrue(s("Kal ki class cancel ho gayi").scheduleChange)
        assertTrue(s("Jaldi call karo, zaroori hai").let { it.urgent && it.workAction })
        assertTrue(s("Report aaj shaam tak bhej do").let { it.deadlineSoon && it.workAction })
    }

    @Test fun everydayHinglishStaysCalm() {
        assertFalse(run(group("College Buddies", "Koi cricket khelne aa raha hai?")).needsAttention)
    }

    @Test fun commonNamesAreNotReadAsTime() {
        // "Abhi" and "AJ" are names here, not "now".
        assertFalse(s("see you", "Abhi").deadlineSoon)
        assertFalse(s("ok", "AJ").deadlineSoon)
    }
}
