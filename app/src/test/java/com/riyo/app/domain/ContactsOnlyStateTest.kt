package com.riyo.app.domain

import com.riyo.app.domain.engine.AllowedListCodec
import com.riyo.app.domain.engine.AllowedPerson
import com.riyo.app.domain.engine.ContactsOnly
import com.riyo.app.domain.engine.ContactsOnlyConfig
import com.riyo.app.domain.engine.ContactsOnlyCopy
import com.riyo.app.domain.engine.ContactsOnlyState
import com.riyo.app.domain.engine.ContactsOnlyStored
import com.riyo.app.domain.engine.TimerChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** A19-2, A19-7, A19-9, A19-11, A19-15: the mode's pure state, timer, copy and sealed-list encoding. Injected clock. */
class ContactsOnlyStateTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val t0 = ZonedDateTime.of(2026, 10, 24, 22, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val healthy = ContactsOnly.Health(relayOn = true, notificationAccess = true, watching = true, canNotify = true, storageOk = true)

    // ---- C-34 / C-38: wall-clock rule ----
    @Test fun c34_endTime_isExclusive_andZeroMeansUntilTurnedOff() {
        val end = t0 + 3_600_000L
        val c = ContactsOnlyConfig(enabled = true, untilAt = end)
        assertTrue(c.isOn(end - 1))
        assertFalse(c.isOn(end))
        assertTrue(ContactsOnlyConfig(enabled = true, untilAt = 0L).isOn(t0 + 365L * 86_400_000L))
        assertFalse(ContactsOnlyConfig(enabled = false, untilAt = 0L).isOn(t0))
    }

    @Test fun c34_timerChoices() {
        assertEquals(t0 + 3_600_000L, ContactsOnly.untilFor(TimerChoice.ONE_HOUR, t0, zone))
        assertEquals(0L, ContactsOnly.untilFor(TimerChoice.UNTIL_OFF, t0, zone))
        val eight = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(ContactsOnly.untilFor(TimerChoice.UNTIL_EIGHT, t0, zone)), zone)
        assertEquals("the NEXT 08:00 (it is 22:30 now)", ZonedDateTime.of(2026, 10, 25, 8, 0, 0, 0, zone), eight)
        val early = ZonedDateTime.of(2026, 10, 24, 6, 15, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(ZonedDateTime.of(2026, 10, 24, 8, 0, 0, 0, zone).toInstant().toEpochMilli(), ContactsOnly.untilFor(TimerChoice.UNTIL_EIGHT, early, zone))
        val exactly = ZonedDateTime.of(2026, 10, 24, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("at exactly 08:00 the next one is tomorrow", exactly + 86_400_000L, ContactsOnly.untilFor(TimerChoice.UNTIL_EIGHT, exactly, zone))
    }

    @Test fun c39_defaultChoiceIsUntilIturnItOff() {
        assertEquals(TimerChoice.UNTIL_OFF, TimerChoice.DEFAULT)
        assertEquals(TimerChoice.UNTIL_OFF, TimerChoice.fromName(null))
        assertEquals(TimerChoice.UNTIL_OFF, TimerChoice.fromName("garbage"))
        assertEquals(TimerChoice.ONE_HOUR, TimerChoice.fromName("ONE_HOUR"))
    }

    @Test fun c38_clockSetBack_isAWallClockComparison() {
        val c = ContactsOnlyConfig(enabled = true, untilAt = t0 + 1000)
        assertFalse(c.isOn(t0 + 2000))
        assertTrue("a clock set back makes it on again: accepted, documented", c.isOn(t0 - 3_600_000L))
    }

    // ---- C-27 / C-40: refusal and not-working ----
    @Test fun c27_switchOnRefuses_andSaysWhy() {
        assertNull(ContactsOnly.refusal(healthy))
        assertEquals(ContactsOnly.Block.RELAY_OFF, ContactsOnly.refusal(healthy.copy(relayOn = false)))
        assertEquals(ContactsOnly.Block.NO_ACCESS, ContactsOnly.refusal(healthy.copy(notificationAccess = false)))
        assertEquals(ContactsOnly.Block.CANNOT_NOTIFY, ContactsOnly.refusal(healthy.copy(canNotify = false)))
        ContactsOnly.Block.entries.forEach { b ->
            val words = ContactsOnlyCopy.refusal(b)
            assertTrue(words, words.startsWith("Contacts only needs"))
            assertFalse(ContactsOnlyCopy.violations(words).isNotEmpty())
        }
    }

    @Test fun c27_losingRelayWhileOn_isNotWorking_notQuiet() {
        val on = ContactsOnlyConfig(enabled = true, untilAt = 0L)
        assertEquals(ContactsOnlyState.On(0L), ContactsOnly.state(on, t0, healthy))
        assertEquals(ContactsOnlyState.NotWorking(ContactsOnly.Why.RELAY_OFF), ContactsOnly.state(on, t0, healthy.copy(relayOn = false)))
        assertEquals(ContactsOnlyState.NotWorking(ContactsOnly.Why.NO_ACCESS), ContactsOnly.state(on, t0, healthy.copy(notificationAccess = false)))
        assertEquals(ContactsOnlyState.NotWorking(ContactsOnly.Why.NOT_WATCHING), ContactsOnly.state(on, t0, healthy.copy(watching = false)))
        assertEquals(ContactsOnlyState.NotWorking(ContactsOnly.Why.CANNOT_NOTIFY), ContactsOnly.state(on, t0, healthy.copy(canNotify = false)))
        assertEquals(ContactsOnlyState.NotWorking(ContactsOnly.Why.STORAGE), ContactsOnly.state(on, t0, healthy.copy(storageOk = false)))
    }

    @Test fun c34_offAndExpired_areOff() {
        assertEquals(ContactsOnlyState.Off, ContactsOnly.state(ContactsOnlyConfig(), t0, healthy))
        assertEquals(ContactsOnlyState.Off, ContactsOnly.state(ContactsOnlyConfig(enabled = true, untilAt = t0), t0, healthy))
        assertEquals("an expired mode is off even when the relay is broken: no 'not working' for something that ended",
            ContactsOnlyState.Off, ContactsOnly.state(ContactsOnlyConfig(enabled = true, untilAt = t0), t0, healthy.copy(relayOn = false)))
    }

    @Test fun c40_stateUnreadable_makesNoClaimOfWorking() {
        assertEquals(ContactsOnlyState.NotWorking(ContactsOnly.Why.UNREADABLE), ContactsOnly.state(null, t0, healthy))
        assertTrue(ContactsOnlyCopy.modeLine(ContactsOnlyState.NotWorking(ContactsOnly.Why.UNREADABLE), zone)!!.endsWith("can't work right now"))
    }

    // ---- copy ----
    @Test fun modeLine_wording() {
        assertEquals("Contacts only is on", ContactsOnlyCopy.modeLine(ContactsOnlyState.On(0L), zone))
        assertEquals("Contacts only is on until 8:00", ContactsOnlyCopy.modeLine(ContactsOnlyState.On(
            ZonedDateTime.of(2026, 10, 25, 8, 0, 0, 0, zone).toInstant().toEpochMilli()), zone))
        assertEquals("Contacts only is on until 20:30", ContactsOnlyCopy.modeLine(ContactsOnlyState.On(
            ZonedDateTime.of(2026, 10, 25, 20, 30, 0, 0, zone).toInstant().toEpochMilli()), zone))
        assertEquals("Contacts only is on but can't work right now", ContactsOnlyCopy.modeLine(ContactsOnlyState.NotWorking(ContactsOnly.Why.NO_ACCESS), zone))
        assertNull(ContactsOnlyCopy.modeLine(ContactsOnlyState.Off, zone))
    }

    @Test fun tileSubtitle_wording() {
        assertEquals("Off", ContactsOnlyCopy.tileSubtitle(ContactsOnlyState.Off, zone))
        assertEquals("On", ContactsOnlyCopy.tileSubtitle(ContactsOnlyState.On(0L), zone))
        assertEquals("On until 8:00", ContactsOnlyCopy.tileSubtitle(ContactsOnlyState.On(ZonedDateTime.of(2026, 10, 25, 8, 0, 0, 0, zone).toInstant().toEpochMilli()), zone))
        assertEquals("Not working", ContactsOnlyCopy.tileSubtitle(ContactsOnlyState.NotWorking(ContactsOnly.Why.RELAY_OFF), zone))
    }

    @Test fun c43_c60_noA19WordsBreakTheBannedList() {
        val all = ContactsOnlyCopy.allStrings()
        assertTrue("sanity: the copy is enumerated", all.size >= 20)
        all.forEach { assertEquals("banned wording in: $it", emptyList<String>(), ContactsOnlyCopy.violations(it)) }
        assertTrue(ContactsOnlyCopy.violations("Everything is quiet").isNotEmpty())
        assertTrue(ContactsOnlyCopy.violations("All clear").isNotEmpty())
        assertTrue(ContactsOnlyCopy.violations("Only your contacts' calls will ring").isNotEmpty())
        assertTrue(ContactsOnlyCopy.violations("You are protected").isNotEmpty())
    }

    @Test fun d4_d9_approvedTexts_areExactly_andTheOverstatingPhrasesDoNotShip() {
        assertEquals("People you choose and people on your priority list still alert you, and so do safety alerts such as bank fraud and emergency alerts. Everything else waits in Riyo.", ContactsOnlyCopy.SUBTITLE)
        assertTrue(ContactsOnlyCopy.STAYS_ON_PHONE.startsWith("Stays on your phone as usual: calls, missed calls,"))
        assertTrue(ContactsOnlyCopy.STAYS_ON_PHONE.endsWith("including Do Not Disturb."))
        assertEquals("Riyo doesn't delete messages it holds because of this mode. They stay in Riyo when this ends, and are removed after your retention setting (1, 3, 7 or 30 days) like any other alert, or when you delete them.", ContactsOnlyCopy.LIMITS.last())
        assertEquals("For each person you pick, Riyo keeps their name and Android's contact key, encrypted on this phone. It does not keep their phone numbers.", ContactsOnlyCopy.PICKER_PRIVACY)
        assertTrue(ContactsOnlyCopy.ACCESS_PURPOSE.contains("their name and Android's contact key") && ContactsOnlyCopy.ACCESS_PURPOSE.contains("does not keep their phone numbers"))
        ContactsOnlyCopy.allStrings().forEach {
            assertFalse(it, it.contains("never deleted", true)); assertFalse(it, it.contains("Always reaches you", true))
            assertFalse(it, it.contains("never your contacts' numbers", true))
        }
        assertTrue(ContactsOnlyCopy.violations("Messages Riyo holds are never deleted.").isNotEmpty())
        assertTrue(ContactsOnlyCopy.violations("Always reaches you: calls").isNotEmpty())
    }

    @Test fun s09_s10_ownerApprovedTexts() {
        assertEquals("no longer in your contacts: while Contacts only is on, their messages are held in Riyo, unless they are on your priority list", ContactsOnlyCopy.NO_LONGER)
        assertEquals("You have a rule for this person: while Contacts only is on, their messages are held in Riyo.", ContactsOnlyCopy.MUTED)
        listOf(ContactsOnlyCopy.NO_LONGER, ContactsOnlyCopy.MUTED).forEach {
            assertEquals(it, emptyList<String>(), ContactsOnlyCopy.violations(it))
            assertFalse(it, it.contains("quiet", true) || it.contains("always", true) || it.contains("[PROPOSED"))
        }
    }

    @Test fun c60_theGuideNeverClaimsOnlyContactsRing() {
        assertTrue(ContactsOnlyCopy.GUIDE_BODY.contains("Riyo never changes Do Not Disturb"))
        assertTrue(ContactsOnlyCopy.GUIDE_FALLBACK.endsWith("and choose Contacts."))
        assertTrue(ContactsOnlyCopy.violations(ContactsOnlyCopy.GUIDE_BODY).isEmpty())
    }

    @Test fun c49_initials_rule() {
        assertEquals("TA", ContactsOnlyCopy.initials("Test Person A"))
        assertEquals("TP", ContactsOnlyCopy.initials("Test Person"))
        assertEquals("T", ContactsOnlyCopy.initials("Test"))
        assertEquals("#", ContactsOnlyCopy.initials("+000 123 4567"))
        assertEquals("#", ContactsOnlyCopy.initials(""))
        assertEquals("AB", ContactsOnlyCopy.initials("  asha   bose  "))
    }

    // ---- C-64: the sealed encoding (the existing values() helper splits at '@': not used) ----
    @Test fun c64_namesWithAtTabQuoteNewlineAndEmoji_roundTrip() {
        val people = listOf(
            AllowedPerson("lookup-1", "Test@Person A"), AllowedPerson("key\twith\ttabs", "Tab\tName"), AllowedPerson("k3", "Quote \"Q\" 'q'"),
            AllowedPerson("k4", "Line\nBreak\r\nName"), AllowedPerson("k5", "Emoji 😀 Name"), AllowedPerson("k6@x@1", "Back\\slash \\n"),
            AllowedPerson("k7", ""),
        )
        val stored = ContactsOnlyStored(people, guideSeen = true, last = TimerChoice.ONE_HOUR)
        val back = AllowedListCodec.decode(AllowedListCodec.encode(stored))
        assertEquals(stored, back)
    }

    @Test fun c64_emptyAndGarbageDecodeToNothing() {
        assertEquals(ContactsOnlyStored(), AllowedListCodec.decode(null))
        assertEquals(ContactsOnlyStored(), AllowedListCodec.decode(""))
        assertEquals(ContactsOnlyStored(), AllowedListCodec.decode("garbage without markers\n\n???"))
    }

    @Test fun c63_duplicatesByKeyAreMerged_andTheCapIs50() {
        assertEquals(50, ContactsOnly.MAX_ALLOWED)
        val merged = ContactsOnlyStored().with(AllowedPerson("k", "Old")).with(AllowedPerson("k", "New"))
        assertEquals(listOf(AllowedPerson("k", "New")), merged.people)
        var s = ContactsOnlyStored()
        repeat(50) { s = s.with(AllowedPerson("k$it", "P$it")) }
        assertEquals(50, s.people.size)
        assertFalse(s.canAdd("k99"))
        assertTrue("an existing key can always be refreshed", s.canAdd("k3"))
    }
}
