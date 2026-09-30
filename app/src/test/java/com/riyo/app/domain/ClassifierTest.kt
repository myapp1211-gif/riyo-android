package com.riyo.app.domain

import com.riyo.app.domain.engine.RuleBasedClassifier
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.RiyoNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassifierTest {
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
}
