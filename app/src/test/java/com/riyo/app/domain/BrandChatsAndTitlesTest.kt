package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.AttentionModel
import com.riyo.app.domain.engine.AttentionThread
import com.riyo.app.domain.engine.Explainer
import com.riyo.app.domain.engine.HomeMoments
import com.riyo.app.domain.engine.PrivacyPresentationPolicy
import com.riyo.app.domain.engine.Senders
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.SuggestedAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Product decisions 2026-10-04 (session 24 on the OnePlus): brand chats are not people waiting; a title is not a name. */
class BrandChatsAndTitlesTest {
    private fun chat(name: String, text: String, minutesAgo: Long = 30, app: String = "WhatsApp Business", pkg: String = "com.whatsapp.w4b") =
        note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = name, text = text, sender = name, app = app, pkg = pkg, minutesAgo = minutesAgo,
            event = ExtractedEvent(EventType.MESSAGE, "Message from $name", counterparty = name, action = SuggestedAction.REPLY))
    private fun t(n: RiyoNotification) = AttentionThread(ThreadResolver.threadId(n), n, listOf(n))

    // The three brand chats seen on the OnePlus, and two people.
    private val dominos = chat("Domino’s Pizza India", "Wallet Update\nDear Customer,\nYour wallet has been credited successfully.\nExpires Today\nThanks for choosing Domino's!")
    private val prime = chat("Prime Video India", "New this week on Prime Video. Watch now")
    private val et = chat("The Economic Times", "Markets close higher; read more")
    private val shaik = chat("R Shaik", "Are you coming tomorrow?")
    private val mom = chat("Mom ❤️", "call me when free")

    @Test fun brandChats_areNotPeopleWaiting() {
        val people = HomeMoments.peopleWaiting(listOf(dominos, prime, et, shaik, mom).map(::t), AttentionModel.learn(emptyList(), now), now)
        assertEquals(setOf("R Shaik", "Mom ❤️"), people.map { it.name }.toSet())
        listOf(dominos, prime, et).forEach { assertTrue(it.conversation!!.name, Senders.isBusiness(it)) }
        listOf(shaik, mom).forEach { assertFalse(it.conversation!!.name, Senders.isBusiness(it)) }
    }

    @Test fun aBrandIsNotWaitingForYourReply_aPersonIs() {
        assertFalse(Explainer.explain(dominos, now).because.contains("Waiting for your reply"))
        assertTrue(Explainer.explain(shaik, now).because.contains("Waiting for your reply"))
    }

    // "fix count": Home's number is everyone waiting, not the first five.
    @Test fun homeCountsEveryoneWaiting() {
        val seven = listOf("Asha", "Ravi", "Meena", "Kiran", "Arjun", "Divya", "Sunil").mapIndexed { i, name -> chat(name, "free later?", minutesAgo = 10L + i) }
        assertEquals(7, HomeMoments.peopleWaiting(seven.map(::t), AttentionModel.learn(emptyList(), now), now).size)
    }

    @Test fun groupsStillCount() {
        val group = note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = "Alumni Group", text = "Dinner on Friday?", sender = "Asha", app = "WhatsApp", pkg = "com.whatsapp")
            .copy(isGroupConversation = true)
        assertTrue(Senders.isPersonOrGroup(group))
    }

    @Test fun aTitleThatReadsAsContent_isNotShownAsWho() {
        fun msg(title: String, app: String, pkg: String) = note(level = PriorityLevel.NORMAL, space = Category.SOCIAL, title = title, text = "x", sender = title, app = app, pkg = pkg)
        assertEquals("Snapchat", PrivacyPresentationPolicy.identity(msg("Remo, see what's on Spotlight", "Snapchat", "com.snapchat.android"), hide = false))
        assertEquals("Weather", PrivacyPresentationPolicy.identity(msg("Temperature change today", "Weather", "com.oplus.weather"), hide = false))
        // Reads like a short name, but it is cult.fit's own title (session 24, 0.37.2 History).
        assertEquals("cult.fit", PrivacyPresentationPolicy.identity(msg("Peak scrolling hours 🌙", "cult.fit", "com.curefit.cultfit"), hide = false))
        assertEquals("R Shaik", PrivacyPresentationPolicy.identity(msg("R Shaik", "WhatsApp", "com.whatsapp"), hide = false))
        assertEquals("+91 ••••• ••223", PrivacyPresentationPolicy.identity(msg("+91 73311 32223", "Messages", "com.google.android.apps.messaging"), hide = false))
        assertFalse("content titles never count as a person waiting", Senders.isPersonOrGroup(msg("Remo, see what's on Spotlight", "Snapchat", "com.snapchat.android")))
    }

    // Session 24 on 0.37.2: "TOI Money" was still counted.
    @Test fun moneyAccountsAreBusinesses() {
        assertTrue(Senders.isBusiness(chat("TOI Money", "Markets today")))
        assertTrue(Senders.isBusiness(chat("PowerUp Money", "Your SIP is due")))
    }
}
