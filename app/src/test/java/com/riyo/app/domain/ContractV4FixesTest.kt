package com.riyo.app.domain

import com.riyo.app.domain.Fixtures.event
import com.riyo.app.domain.Fixtures.note
import com.riyo.app.domain.Fixtures.now
import com.riyo.app.domain.engine.Instances
import com.riyo.app.domain.engine.Ledger
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.SourceDay
import com.riyo.app.domain.engine.Transition
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.people.LifeMoment
import com.riyo.app.domain.people.LifeMoments
import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.Person
import com.riyo.app.domain.people.Relationship
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Regressions for the four Contract v4 fixes after 0.32.0. Synthetic values only. */
class ContractV4FixesTest {
    private val today = LocalDate.of(2026, 10, 1)
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(h: Int) = today.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    // ------------------------------------------------------------ 1. Hide names on Home covers Life Moment cards

    @Test fun hideNamesOnHome_lifeMomentCardsShowNoName() {
        val mom = Person(id = 1, name = "Mom Lakshmi", relationship = Relationship.FAMILY, contactKey = "lk1")
        val ann = LifeMoment(id = 10, personId = 1, kind = MomentKind.ANNIVERSARY, month = 10, day = 1, year = 2014)
        val shown = LifeMoments.forHome(listOf(mom), listOf(ann), today, at(10))!!
        assertTrue("off: the name may show", (shown.title + shown.what + shown.prompt).contains("Lakshmi"))
        val hidden = LifeMoments.forHome(listOf(mom), listOf(ann), today, at(10), hideNames = true)!!
        val all = listOfNotNull(hidden.title, hidden.what, hidden.prompt, hidden.kicker, hidden.years).joinToString(" | ")
        assertFalse(all, all.contains("Lakshmi") || all.contains("Mom"))
        assertEquals("Anniversary", hidden.title)
        assertTrue("treated as discreet everywhere it is used", hidden.discreet)
        // A moment you titled yourself ("Asha's farewell") hides its title too.
        val custom = LifeMoment(id = 11, personId = 1, kind = MomentKind.CUSTOM, title = "Asha's farewell", month = 10, day = 1, year = 2026, recurring = false)
        val c = LifeMoments.forHome(listOf(mom), listOf(custom), today, at(10), hideNames = true)!!
        assertFalse((c.title + c.what + c.prompt).contains("Asha"))
        // People and the Profile (not Home) still name them.
        assertEquals("Mom Lakshmi", LifeMoments.view(ann, mom, today, discreet = false, hideNames = true)!!.title)
    }

    // ------------------------------------------------------------ 2. Withdrawn feedback stops counting

    private fun day(received: Int, pos: Int, neg: Int = 0) = SourceDay("2026-10-01", "a:p", "p", "App", "App", false, received, pos, neg)

    @Test fun worthItCounts_followTheCurrentFeedback_notTheHighestEver() {
        assertEquals("👍 withdrawn, every item still held: 0", 0, Ledger.keep(day(3, 1), day(3, 0)).mattered)
        assertEquals("Not important withdrawn", 0, Ledger.keep(day(3, 0, 2), day(3, 0, 0)).notImportant)
        assertEquals("a new 👍 counts", 2, Ledger.keep(day(3, 1), day(3, 2)).mattered)
        // Retention removed 1 of 5: at most that one item can still be carrying an old 👍.
        assertEquals(1, Ledger.keep(day(5, 3), day(4, 0)).mattered)
        assertEquals("received never shrinks", 5, Ledger.keep(day(5, 3), day(4, 0)).received)
        // End to end through the real per-day builder: 👍 then withdrawn.
        val n = note(space = Category.PERSONAL, title = "Asha", sender = "Asha", minutesAgo = 30)
        val liked = Ledger.sourceDays(listOf(n.copy(feedback = 1)), now, zone).single()
        val withdrawn = Ledger.sourceDays(listOf(n), now, zone).single()
        assertEquals(1, liked.mattered)
        assertEquals(0, Ledger.keep(liked, withdrawn).mattered)
    }

    // ------------------------------------------------------------ 3. Backfill applies the promotion exclusion

    /**
     * The processor's rule, not the extractor's: an extractor that would read an event into anything (an older or
     * future extractor version during backfill) still yields none for a promotion.
     */
    @Test fun backfill_aPromotionNeverGainsAnEvent() {
        val eager = object : com.riyo.app.domain.engine.EventExtractor {
            override fun extract(notification: RawNotification, space: Category, signals: com.riyo.app.domain.engine.TextSignals) =
                com.riyo.app.domain.model.ExtractedEvent(EventType.DELIVERY, "Delivery", null, null, null, com.riyo.app.domain.model.SuggestedAction.NONE)
        }
        val processor = NotificationProcessor(extractor = eager)
        val promo = RawNotification("p1", "com.shop", "Shop", "Flat 60% off — sale ends tonight", "Shop now, offer valid till 11:59 PM today", postedAt = now)
        val ordinary = RawNotification("p2", "com.shop", "Shop", "Your order has shipped", "Arriving Friday", postedAt = now)
        assertNull("backfill: a promotion gets no event, as at arrival", processor.extractEvent(promo, Category.SHOPPING))
        assertNull("and arrival agrees", processor.process(promo, com.riyo.app.domain.engine.ScoringContext()).event)
        assertNotNull("everything else keeps its event", processor.extractEvent(ordinary, Category.SHOPPING))
    }

    // ------------------------------------------------------------ 4. No invented "material" threshold

    @Test fun amountOrDeadlineChange_isNotTreatedAsMeaningfulUntilProductDecides() {
        val bill = note(event = event(EventType.BILL_DUE, amount = 1000.0, dueAt = now + 86_400_000L), minutesAgo = 60)
        val changed = bill.copy(id = 2, postedAt = now, event = event(EventType.BILL_DUE, amount = 1500.0, dueAt = now + 3 * 86_400_000L))
        assertEquals("OD-1 is open: (e) is not applied", Transition.IN_PLACE, Instances.decide(bill, changed, now))
    }
}
