package com.riyo.app.domain

import com.riyo.app.domain.engine.AttentionBucket
import com.riyo.app.domain.engine.AttentionPlanner
import com.riyo.app.domain.engine.Dashboard
import com.riyo.app.domain.engine.DigestGenerator
import com.riyo.app.domain.engine.IngestPolicy
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.RetentionPolicy
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.engine.RuleBasedPriorityEngine
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.engine.TemplateSummarizer
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Spaces, Attention (NOW/TODAY/LATER), dashboard, digest, learning and privacy policies. */
class SpacesAttentionPrivacyTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 9, 30, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L
    private val processor = NotificationProcessor(extractor = RuleBasedEventExtractor(zone))

    private var nextId = 1L
    private fun item(
        pkg: String, app: String, title: String, text: String, minutesAgo: Long = 10,
        sender: String? = null, group: Boolean = false, ctx: ScoringContext = ScoringContext(hourOfDay = 10),
    ): RiyoNotification {
        val raw = RawNotification("k$nextId", pkg, app, title, text, sender = sender, isGroupConversation = group,
            postedAt = now - minutesAgo * 60_000)
        val p = processor.process(raw, ctx)
        return RiyoNotification(
            id = nextId++, key = raw.key, packageName = pkg, appName = app, title = title, text = text, sender = sender,
            postedAt = raw.postedAt, category = p.classification.category, score = p.priority.score, level = p.priority.level,
            reasons = p.priority.reasons, isRead = false, isPinned = false, feedback = 0, isDemo = false,
            event = p.event,
        )
    }

    // A realistic, fully synthetic day across the apps named in the brief.
    private fun day(): List<RiyoNotification> = listOf(
        item("com.google.android.apps.messaging", "Messages", "AX-SBIINB", "Rs.45,000 debited from A/c XX4521. Not you? Call 1800", 20),
        item("com.snapwork.hdfc", "HDFC Bank", "HDFC Bank", "Your credit card payment of ₹12,480 is due tomorrow.", 60),
        item("com.whatsapp", "WhatsApp", "Amma", "Call me when free", 30, sender = "Amma"),
        item("com.whatsapp", "WhatsApp", "Gang", "lol", 25, sender = "Rahul", group = true),
        item("com.instagram.android", "Instagram", "Instagram", "priya and 12 others liked your photo.", 5),
        item("in.amazon.mShop.android.shopping", "Amazon", "Arriving today", "Your package is out for delivery.", 45),
        item("in.amazon.mShop.android.shopping", "Amazon", "Sale", "Up to 70% off. Shop now!", 15),
        item("com.google.android.gm", "Gmail", "Client", "Re: proposal — the client replied with questions", 35),
        item("com.microsoft.teams", "Teams", "Weekly sync", "Deepa mentioned you: review the Q3 report by EOD", 50),
        item("com.Slack", "Slack", "#team", "Karan: Meeting moved to 4:30 PM today", 40),
        item("com.ubercab", "Uber", "Your driver is arriving", "Ravi is 3 mins away", 2),
        item("in.swiggy.android", "Swiggy", "Order update", "Your order is on the way! Rider will reach in 12 mins.", 12),
        item("com.netflix.mediaclient", "Netflix", "New episode", "A new episode is now streaming.", 70),
        item("com.google.android.calendar", "Calendar", "Dentist", "Tomorrow at 10:00 AM", 8),
    )

    @Test fun everyAppLandsInTheRightSpace() {
        val spaces = day().associate { it.appName + "|" + it.title to it.space }
        assertEquals(Category.FINANCE, spaces["Messages|AX-SBIINB"])
        assertEquals(Category.FINANCE, spaces["HDFC Bank|HDFC Bank"])
        assertEquals(Category.PERSONAL, spaces["WhatsApp|Amma"])
        assertEquals(Category.SOCIAL, spaces["Instagram|Instagram"])
        assertEquals(Category.SHOPPING, spaces["Amazon|Arriving today"])
        assertEquals(Category.WORK, spaces["Gmail|Client"])
        assertEquals(Category.WORK, spaces["Teams|Weekly sync"])
        assertEquals(Category.WORK, spaces["Slack|#team"])
        assertEquals(Category.TRAVEL_DELIVERY, spaces["Uber|Your driver is arriving"])
        assertEquals(Category.TRAVEL_DELIVERY, spaces["Swiggy|Order update"])
        assertEquals(Category.ENTERTAINMENT, spaces["Netflix|New episode"])
        assertEquals(Category.CALENDAR, spaces["Calendar|Dentist"])
    }

    @Test fun dashboardShowsAllNineSpacesAndAgreesWithAttention() {
        val items = day()
        val d = Dashboard.build(items, now, zone)
        assertEquals(9, d.spaces.size)
        assertEquals(Category.DEFAULT_SPACES, d.spaces.map { it.space })
        val money = d.spaces.first { it.space == Category.FINANCE }
        assertEquals(2, money.total)
        assertEquals(2, money.needsAttention)
        assertEquals(AttentionPlanner.plan(items, now, zone).values.sumOf { it.size }, d.openAttention.size)
        assertEquals(d.receivedToday, d.importantToday + d.usefulToday + d.filteredToday)
        assertTrue(d.headline, d.headline.endsWith("need your attention."))
    }

    @Test fun attentionIsGroupedNowTodayLater() {
        val items = day()
        val plan = AttentionPlanner.plan(items, now, zone)
        val sbi = items.first { it.title == "AX-SBIINB" }
        val hdfc = items.first { it.appName == "HDFC Bank" }
        val slack = items.first { it.appName == "Slack" }
        assertEquals(AttentionBucket.NOW, AttentionPlanner.bucket(sbi, now, zone))        // critical, minutes old
        assertEquals(AttentionBucket.NOW, AttentionPlanner.bucket(slack, now, zone))      // meeting changed
        assertEquals(AttentionBucket.TODAY, AttentionPlanner.bucket(hdfc, now, zone))     // due tomorrow → handle today
        // Filtered things never reach Attention.
        assertTrue(plan.values.flatten().none { it.level.isFiltered && !it.isPinned })
        assertEquals(listOf(AttentionBucket.NOW, AttentionBucket.TODAY), plan.keys.toList().take(2))
    }

    @Test fun billDueNextWeekIsLaterAndHandledItemsDisappear() {
        val bill = item("com.google.android.apps.messaging", "Messages", "AD-PWR", "Electricity bill ₹4,820 due on 09-Oct.", 30)
            .copy(level = PriorityLevel.IMPORTANT)
        assertEquals(AttentionBucket.LATER, AttentionPlanner.bucket(bill, now, zone))
        assertTrue(AttentionPlanner.isOpen(bill, now))
        assertTrue(!AttentionPlanner.isOpen(bill.copy(state = AttentionState.HANDLED), now))
        // A day-old important item without a deadline drops out after 48 h.
        assertTrue(!AttentionPlanner.isOpen(bill.copy(event = null, postedAt = now - 50 * hour), now))
    }

    @Test fun digestSpeaksInEvents() {
        val summarizer = TemplateSummarizer(now = { now }, zone = zone)
        val d = DigestGenerator(summarizer).build(day(), windowStart = now - 24 * hour)
        val all = (d.headlines + d.usefulLines).joinToString("\n") { it.sentence }
        assertTrue(all, all.contains("HDFC credit card payment of ₹12,480 is due tomorrow"))
        assertTrue(all, all.contains("₹45,000 was debited"))
        assertEquals(d.total, 14)
        assertTrue(d.filtered >= 3)
    }

    @Test fun repeatedInstagramDismissalsLowerIt_repeatedOpensRaiseASender() {
        val ig = "com.instagram.android"
        val base = item(ig, "Instagram", "Instagram", "rhea sent you a message", 5)
        val learned = item(ig, "Instagram", "Instagram", "rhea sent you a message", 5,
            ctx = ScoringContext(appBehavior = BehaviorSnapshot(dismissed = 18, opened = 1), hourOfDay = 10))
        assertTrue(learned.score < base.score)
        assertTrue(learned.reasons.any { it.contains("You usually dismiss Instagram") })

        val plain = item("com.whatsapp", "WhatsApp", "Dev", "are you coming?", 5, sender = "Dev")
        val loved = item("com.whatsapp", "WhatsApp", "Dev", "are you coming?", 5, sender = "Dev",
            ctx = ScoringContext(senderBehavior = BehaviorSnapshot(opened = 12, useful = 2), hourOfDay = 10))
        assertTrue(loved.score > plain.score)
        assertTrue(loved.level.needsAttention)
    }

    @Test fun ignoreThisTypeMutesOnlyThatAppAndSpace() {
        val rule = Rule(scope = RuleScope.APP_CATEGORY, action = RuleAction.MUTE, packageName = "in.amazon.mShop.android.shopping",
            category = Category.SHOPPING, label = "Shopping from Amazon")
        val muted = item("in.amazon.mShop.android.shopping", "Amazon", "Arriving today", "Your package is out for delivery.",
            ctx = ScoringContext(rules = listOf(rule), hourOfDay = 10))
        assertEquals(PriorityLevel.NOISE, muted.level)
        val other = item("com.flipkart.android", "Flipkart", "Arriving today", "Your package is out for delivery.",
            ctx = ScoringContext(rules = listOf(rule), hourOfDay = 10))
        assertTrue(other.level != PriorityLevel.NOISE)
    }

    @Test fun privacyGateRespectsPauseAndExclusion() {
        val exclude = Rule(scope = RuleScope.APP, action = RuleAction.EXCLUDE, packageName = "com.whatsapp", label = "WhatsApp")
        assertEquals(IngestPolicy.Decision.STORE, IngestPolicy.decide("com.whatsapp", true, emptyList()))
        assertEquals(IngestPolicy.Decision.SKIP_PAUSED, IngestPolicy.decide("com.whatsapp", false, emptyList()))
        assertEquals(IngestPolicy.Decision.SKIP_EXCLUDED_APP, IngestPolicy.decide("com.whatsapp", true, listOf(exclude)))
        assertEquals(IngestPolicy.Decision.STORE, IngestPolicy.decide("com.Slack", true, listOf(exclude)))
        assertEquals(IngestPolicy.Decision.SKIP_OWN_APP, IngestPolicy.decide("com.riyo.app", true, emptyList()))
        // A mute rule is not an exclusion: muted apps are still stored (filtered), excluded apps are not.
        val mute = exclude.copy(action = RuleAction.MUTE)
        assertEquals(IngestPolicy.Decision.STORE, IngestPolicy.decide("com.whatsapp", true, listOf(mute)))
    }

    @Test fun retentionCutoffIsClampedAndExact() {
        val day = 24 * hour
        assertEquals(now - 7 * day, RetentionPolicy.cutoff(now, 7))
        assertEquals(now - 1 * day, RetentionPolicy.cutoff(now, 0))      // never "keep 0 days" by accident
        assertEquals(now - 30 * day, RetentionPolicy.cutoff(now, 365))   // never beyond 30
        assertTrue(RetentionPolicy.isExpired(now - 8 * day, now, 7))
        assertTrue(!RetentionPolicy.isExpired(now - 6 * day, now, 7))
    }

    @Test fun factorsAreIndependentlyReplaceable() {
        // Dropping the Noise factor alone makes a promo score higher: factors are modular.
        val engine = RuleBasedPriorityEngine(RuleBasedPriorityEngine.DEFAULT_FACTORS - RuleBasedPriorityEngine.Noise)
        val custom = NotificationProcessor(extractor = RuleBasedEventExtractor(zone), engine = engine)
        val raw = RawNotification("p", "in.amazon.mShop.android.shopping", "Amazon", "Sale", "Up to 70% off. Shop now!", postedAt = now)
        assertTrue(custom.process(raw, ScoringContext()).priority.score > processor.process(raw, ScoringContext()).priority.score)
    }

    @Test fun eventTypesExposeDueness() {
        assertTrue(EventType.CARD_DUE.isDue && EventType.BILL_DUE.isDue && !EventType.DEBIT.isDue)
        val e = ExtractedEvent(EventType.BILL_DUE, "Water bill")
        assertEquals(null, e.amount)
    }
}
