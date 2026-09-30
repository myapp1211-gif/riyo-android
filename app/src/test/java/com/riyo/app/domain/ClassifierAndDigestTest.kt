package com.riyo.app.domain

import com.riyo.app.domain.engine.DigestGenerator
import com.riyo.app.domain.engine.RuleBasedClassifier
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassifierAndDigestTest {
    private val classifier = RuleBasedClassifier()

    private fun cls(pkg: String, title: String, text: String, cat: String? = null, hint: Int = -1): Category {
        val raw = RawNotification("k", pkg, pkg, title, text, androidCategory = cat, appCategoryHint = hint, postedAt = 0)
        return classifier.classify(raw, TextSignals.extract(title, text)).category
    }

    @Test fun knownAppsMapToCategories() {
        assertEquals(Category.PERSONAL, cls("com.whatsapp", "Amma", "hi"))
        assertEquals(Category.SOCIAL, cls("com.instagram.android", "x", "y"))
        assertEquals(Category.SHOPPING, cls("com.flipkart.android", "x", "y"))
        assertEquals(Category.ENTERTAINMENT, cls("com.netflix.mediaclient", "x", "y"))
        assertEquals(Category.WORK, cls("com.Slack", "x", "y"))
        assertEquals(Category.TRAVEL_DELIVERY, cls("com.ubercab", "x", "y"))
        assertEquals(Category.TRAVEL_DELIVERY, cls("in.swiggy.android", "x", "y"))
    }

    @Test fun marketAppsAreMoneyEvenWithProductivityHint() {
        // Seen on a real device: Investing.com declares the productivity category and was filed under Work.
        assertEquals(Category.FINANCE, cls("com.fusionmedia.investing", "Nifty 50", "Nifty 50 is up 1.2% at 25,310", hint = 7))
        assertEquals(Category.FINANCE, cls("com.divum.MoneyControl", "Markets", "Sensex closes 400 pts higher", hint = 7))
    }

    @Test fun gmailDependsOnContext() {
        assertEquals(Category.WORK, cls("com.google.android.gm", "Client", "Re: proposal for the project"))
        assertEquals(Category.SHOPPING, cls("com.google.android.gm", "Store", "50% off sale this weekend"))
        assertEquals(Category.PERSONAL, cls("com.google.android.gm", "Mom", "Photos from the trip"))
    }

    @Test fun smsBankAlertIsFinance() {
        assertEquals(Category.FINANCE, cls("com.google.android.apps.messaging", "AX-SBIINB", "Rs 500 debited from A/c XX12"))
    }

    @Test fun unknownAppUsesHints() {
        assertEquals(Category.FINANCE, cls("com.unknown.x", "HDFC Bank", "Your statement is ready"))
        assertEquals(Category.PERSONAL, cls("com.unknown.x", "Bob", "yo", cat = "msg"))
        assertEquals(Category.NEWS, cls("com.unknown.x", "Headline", "Something", hint = 5))
    }

    @Test fun digestSummarizesAndCounts() {
        fun rn(id: Long, level: PriorityLevel, cat: Category, title: String, text: String, sender: String? = null) =
            RiyoNotification(id, "k$id", "p$id", "App$id", title, text, sender, 100L + id, cat, 50, level,
                emptyList(), isRead = false, isPinned = false, feedback = 0, isDemo = false)
        val d = DigestGenerator().build(listOf(
            rn(1, PriorityLevel.CRITICAL, Category.FINANCE, "SBI", "Rs.45,000 debited from your account"),
            rn(2, PriorityLevel.IMPORTANT, Category.PERSONAL, "Amma", "Call me", sender = "Amma"),
            rn(3, PriorityLevel.NORMAL, Category.TRAVEL_DELIVERY, "Amazon", "Out for delivery"),
            rn(4, PriorityLevel.NOISE, Category.SOCIAL, "Instagram", "x liked your photo"),
            rn(5, PriorityLevel.LOW, Category.SHOPPING, "Sale", "10% off"),
        ), windowStart = 0)
        assertEquals(5, d.total)
        assertEquals(2, d.important)
        assertEquals(1, d.useful)
        assertEquals(2, d.filtered)
        assertEquals("2 things need your attention.", d.headline)
        assertTrue(d.headlines.first().sentence.contains("45,000"))
    }
}
