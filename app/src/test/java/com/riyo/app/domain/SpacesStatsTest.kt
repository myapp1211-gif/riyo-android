package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.Fixtures.zone
import com.riyo.app.domain.Msg.UBER
import com.riyo.app.domain.Msg.group
import com.riyo.app.domain.Msg.run
import com.riyo.app.domain.Msg.whatsapp
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.SpaceStats
import com.riyo.app.domain.engine.SpaceThreads
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spaces show ACTIVITY as counts: no message text, names, numbers or amounts on a Space card. */
class SpacesStatsTest {
    private val sms = "com.google.android.apps.messaging"
    private val hdfc = "com.snapwork.hdfc"

    private val money = listOf(
        run(Msg.app(sms, "Messages", "AX-HDFCBK", "Rs.600 debited from A/c XX1234 to Swiggy", 30)),
        run(Msg.app(hdfc, "HDFC Bank", "HDFC Bank", "₹600 spent on your card XX1234 at Swiggy", 28)),       // same payment, 2nd app
        run(Msg.app(sms, "Messages", "AX-HDFCBK", "Rs.600 credited to A/c XX1234 from Ravi", 20)),
        run(Msg.app(sms, "Messages", "AX-HDFCBK", "Your payment of Rs 1,200 has failed.", 10)),
        run(Msg.app(sms, "Messages", "AX-HDFCBK", "123456 is your OTP for login. Do not share.", 5)),
    )
    private val chats = listOf(
        run(whatsapp("+91 73864 12345", "Call me when you're free")),
        run(whatsapp("Priya", "See you at 6")),
        run(group("College Buddies", "Anyone coming?", from = "Ravi")),
        run(group("College Buddies", "Me!", from = "Asha")),
    )

    @Test fun moneyCardCountsTransactionsNotMessages() {
        val finance = Dashboard.summarizeSpaces(money, now, zone).single { it.space == Category.FINANCE }
        assertEquals(5, finance.total)
        assertEquals("5 notifications", finance.notificationsLine)
        // Debit (reported twice) + credit + failed payment = 3 real transactions.
        assertEquals("3 transactions", finance.stats.first().text)
        assertTrue(finance.stats.any { it.text == "1 alert" })
        // The debit (one item, though two apps reported it) and the failed payment.
        assertEquals("2 need attention", finance.attentionLine)
    }

    @Test fun personalCardCountsConversationsAndPeople() {
        val personal = Dashboard.summarizeSpaces(chats, now, zone).single { it.space == Category.PERSONAL }
        assertEquals(listOf("3 conversations", "4 people"), personal.stats.map { it.text })
    }

    @Test fun cardsCarryNoPrivateContent() {
        val all = money + chats
        val text = Dashboard.summarizeSpaces(all, now, zone).flatMap { s -> listOf(s.attentionLine, s.notificationsLine) + s.stats.map { it.text } }
            .joinToString("|")
        listOf("600", "1,200", "XX1234", "123456", "Swiggy", "Ravi", "Priya", "+91", "73864", "Call me", "College").forEach {
            assertFalse("Space card shows \"$it\"", text.contains(it))
        }
    }

    @Test fun attentionLineUsesTheLifecycle() {
        assertEquals("Quiet", SpaceStats.attentionLine(0, 0))
        assertEquals("Nothing needs attention", SpaceStats.attentionLine(0, 7))
        assertEquals("1 needs attention", SpaceStats.attentionLine(1, 7))
        assertEquals("6 need attention", SpaceStats.attentionLine(6, 18))
        val failed = money[3]
        val handled = failed.copy(state = AttentionState.HANDLED)
        val open = Dashboard.summarizeSpaces(listOf(failed), now, zone).single { it.space == Category.FINANCE }.needsAttention
        val done = Dashboard.summarizeSpaces(listOf(handled), now, zone).single { it.space == Category.FINANCE }.needsAttention
        assertEquals(1, open)
        assertEquals(0, done)
    }

    @Test fun noMetricWithoutReliableData() {
        val netflix = run(Msg.app("com.netflix.mediaclient", "Netflix", "New episode", "A new episode is now streaming."))
        val ent = Dashboard.summarizeSpaces(listOf(netflix), now, zone).single { it.space == Category.ENTERTAINMENT }
        assertTrue(ent.stats.isEmpty())                          // no "subscriptions" or "releases" guessed
        assertEquals("1 notification", ent.notificationsLine)
        val calendar = Dashboard.summarizeSpaces(emptyList(), now, zone).single { it.space == Category.CALENDAR }
        assertEquals("Quiet", calendar.attentionLine)
    }

    @Test fun spaceDetailGroupsIntoThreads() {
        val all = money + chats
        val openIds = AttentionPlanner.openIds(all, now)
        val threads = EventThreads.link(all)
        val moneyThreads = SpaceThreads.group(money, openIds, threads)
        // The failed payment needs attention: its thread comes first.
        assertTrue(moneyThreads.first().open > 0)
        assertTrue(moneyThreads.any { it.description.endsWith("transaction notifications") || it.description.startsWith("Money debited") })
        val chatThreads = SpaceThreads.group(chats, openIds, threads)
        assertEquals(setOf("+91 ••••• ••345", "Priya", "College Buddies"), chatThreads.map { it.title }.toSet())
        assertEquals("2 messages", chatThreads.single { it.title == "College Buddies" }.description)
        // A thread row carries counts and a level, never the message text.
        val rows = (moneyThreads + chatThreads).joinToString("|") { "${it.title} ${it.description} ${it.level.label}" }
        listOf("Call me", "Anyone coming", "debited from", "OTP").forEach { assertFalse(rows.contains(it)) }
    }

    @Test fun rideThreadCountsOnce() {
        val ride = listOf("Your Uber is booked" to 40L, "Your driver has been assigned" to 30L, "Your driver is 2 minutes away" to 3L)
            .map { (t, m) -> run(Msg.app(UBER, "Uber", t, "", m)) }
        val travel = Dashboard.summarizeSpaces(ride, now, zone).single { it.space == Category.TRAVEL_DELIVERY }
        assertEquals("3 notifications", travel.notificationsLine)
        assertEquals("1 ride", travel.stats.single().text)
        assertEquals(1, travel.needsAttention)
    }
}
