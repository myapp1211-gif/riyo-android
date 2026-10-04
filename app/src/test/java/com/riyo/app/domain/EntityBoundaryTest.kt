package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.OpenAsks
import com.riyo.app.domain.engine.EntityKind
import com.riyo.app.domain.engine.Ledger
import com.riyo.app.domain.engine.Senders
import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.people.LifeMoments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Entity boundary (product decision 2026-10-04): only HUMAN and HUMAN_GROUP are people. Communication is not a person. */
class EntityBoundaryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun msg(who: String, text: String, app: String, pkg: String, group: Boolean = false) =
        note(level = PriorityLevel.IMPORTANT, space = Category.PERSONAL, title = who, text = text, sender = who, app = app, pkg = pkg)
            .copy(isGroupConversation = group)

    @Test fun eachEntityKind_fromSignalsRiyoHas() {
        assertEquals(EntityKind.HUMAN, Senders.kind(msg("R Shaik", "are you free?", "WhatsApp", "com.whatsapp")))
        assertEquals(EntityKind.HUMAN, Senders.kind(msg("+91 73311 32223", "call me", "Messages", "com.google.android.apps.messaging")))
        assertEquals(EntityKind.HUMAN_GROUP, Senders.kind(msg("Alumni Group", "Asha: dinner?", "WhatsApp", "com.whatsapp", group = true)))
        assertEquals(EntityKind.BUSINESS, Senders.kind(msg("Domino’s Pizza India", "Dear Customer, your wallet…", "WhatsApp Business", "com.whatsapp.w4b")))
        assertEquals(EntityKind.BUSINESS, Senders.kind(msg("TOI Money", "Markets today", "WhatsApp Business", "com.whatsapp.w4b")))
        // A registered business SMS header (session 24 on 0.37.4: People suggested "CP-PTRENG-P").
        assertEquals(EntityKind.BUSINESS, Senders.kind(msg("CP-PTRENG-P", "New arrivals in store", "Messages", "com.google.android.apps.messaging")))
        assertFalse(Senders.labelCanBePerson("CP-PTRENG-P", "Messages", "com.google.android.apps.messaging"))
        assertEquals(EntityKind.APP, Senders.kind(msg("Remo, see what's on Spotlight", "x", "Snapchat", "com.snapchat.android")))
        assertEquals(EntityKind.APP, Senders.kind(msg("Peak scrolling hours 🌙", "x", "cult.fit", "com.curefit.cultfit")))
        assertEquals(EntityKind.APP, Senders.kind(note(title = "Sale", text = "50% off", app = "Myntra", pkg = "com.myntra.android")))
        assertEquals(EntityKind.UNKNOWN, Senders.kind(msg("Messages", "Sensitive notification content hidden", "Messages", "com.google.android.apps.messaging")))
        assertEquals(EntityKind.SYSTEM, Senders.kind(note(title = "USB debugging connected", text = "x", app = "Android System", pkg = "android")))
        assertTrue(EntityKind.HUMAN.isPeople && EntityKind.HUMAN_GROUP.isPeople)
        assertTrue(EntityKind.values().filterNot { it == EntityKind.HUMAN || it == EntityKind.HUMAN_GROUP }.none { it.isPeople })
    }

    @Test fun onlyPeopleBecomePerPersonRows() {
        val rows = Ledger.sourceDays(listOf(
            msg("R Shaik", "are you free?", "WhatsApp", "com.whatsapp"),
            msg("Domino’s Pizza India", "Thanks for choosing Domino's", "WhatsApp Business", "com.whatsapp.w4b"),
            msg("Remo, see what's on Spotlight", "x", "Snapchat", "com.snapchat.android"),
        ), now, zone)
        assertEquals(listOf("R Shaik"), rows.filter { it.isPerson }.map { it.label })
        assertEquals(setOf("WhatsApp Business", "Snapchat"), rows.filterNot { it.isPerson }.map { it.label }.toSet())
    }

    // Session 24: People suggested "You hear from Snapchat often" and "You hear from Truecaller often".
    @Test fun peopleNeverSuggestsAppsOrBrands_evenFromOldRows() {
        val today = LocalDate.of(2026, 10, 4)
        fun rows(label: String, app: String, pkg: String) = (1..5).map { d -> SourceDay(today.minusDays(d.toLong()).toString(), "h:" + label.hashCode(), pkg, app, label, true, 3, 0) }
        val old = rows("Snapchat", "Snapchat", "com.snapchat.android") + rows("Truecaller", "Truecaller", "com.truecaller") +
            rows("Domino’s Pizza India", "WhatsApp Business", "com.whatsapp.w4b") + rows("Peak scrolling hours", "cult.fit", "com.curefit.cultfit") +
            rows("R Shaik", "WhatsApp", "com.whatsapp")
        assertEquals(listOf("R Shaik"), LifeMoments.seen(old, emptyList(), emptySet(), "salt", today).map { it.name })
    }

    @Test fun onlyHumansAskYouForThings() {
        val brand = msg("Prime Video India", "Can you rate your experience? Watch now", "WhatsApp Business", "com.whatsapp.w4b")
        val person = msg("R Shaik", "can you send the file?", "WhatsApp", "com.whatsapp")
        assertEquals(1, OpenAsks.of(listOf(brand, person), now).size)
        assertFalse(Senders.isPersonOrGroup(brand))
    }
}
