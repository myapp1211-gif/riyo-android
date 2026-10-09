package com.riyo.app.domain

import com.riyo.app.domain.engine.RelayPolicy
import com.riyo.app.domain.engine.RuleBasedClassifier
import com.riyo.app.domain.engine.TextSignals
import com.riyo.app.domain.engine.ThreadResolver
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** DIO V1 corrections: the adb test package leaves production; missed calls join the person's thread by title. */
class ClassifierSeamTest {
    private fun raw(pkg: String, title: String, text: String) = RawNotification("k", pkg, pkg, title, text, postedAt = 0)

    @Test fun adbShellIsNotAProductionContextualPackage() {
        assertFalse("com.android.shell" in RuleBasedClassifier.CONTEXTUAL_PACKAGES)
        assertTrue("com.android.shell" in RuleBasedClassifier.TEST_PACKAGES)
        val r = raw("com.android.shell", "Amma", "Call me when you reach")
        val signals = TextSignals.extract(r.title, r.text)
        // Production: an unknown package with no category falls through to the last-resort content read.
        assertEquals(Category.OTHER, RuleBasedClassifier().classify(r, signals).category)
        // Tests and device sessions opt in explicitly and keep the content-first reading.
        assertEquals(Category.PERSONAL, RuleBasedClassifier(RuleBasedClassifier.TEST_PACKAGES).classify(r, signals).category)
    }

    @Test fun callWordingIsNeverAPersonsName() {
        assertTrue(RelayPolicy.isCallWording("Missed voice call"))
        assertTrue(RelayPolicy.isCallWording("Incoming video call"))
        assertTrue(RelayPolicy.isCallWording("Call ended"))
        assertFalse(RelayPolicy.isCallWording("Dad"))
        assertFalse(RelayPolicy.isCallWording("Asha Kapoor"))
    }

    @Test fun aMissedCallWithThePersonAsTitle_joinsTheirThreadInTheSameApp() {
        val message = Fixtures.note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = "Dad", text = "Call me", pkg = Msg.WHATSAPP, sender = "Dad")
        val missed = Fixtures.note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = "Dad", text = "Missed voice call", pkg = Msg.WHATSAPP, sender = "Dad")
        assertEquals(ThreadResolver.threadId(message), ThreadResolver.threadId(missed))
        val dialer = Fixtures.note(level = PriorityLevel.NORMAL, space = Category.PERSONAL, title = "Dad", text = "Missed call", pkg = "com.google.android.dialer", sender = "Dad")
        assertNotEquals("another app is another thread until an identity contract exists", ThreadResolver.threadId(message), ThreadResolver.threadId(dialer))
    }
}
