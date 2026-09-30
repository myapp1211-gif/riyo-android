package com.riyo.app.domain

import com.riyo.app.domain.engine.RideStage
import com.riyo.app.domain.engine.TextSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a message means, read only from the text Android exposed. */
class MessageUnderstandingTest {
    private fun s(text: String, title: String = "Sales Team") = TextSignals.extract(title, text)

    @Test fun normalMessage() {
        val sig = s("I'll bring the snacks on Saturday")
        assertFalse(sig.urgent || sig.scheduleChange || sig.workAction || sig.isPromotional || sig.smallTalk)
    }

    @Test fun urgentRequest() = assertTrue(s("Urgent: need your approval on the invoice ASAP").let { it.urgent && it.workAction })

    @Test fun meetingChange() = assertTrue(s("Client meeting moved to 3 PM.").let { it.scheduleChange && it.occasion })

    @Test fun deadline() = assertTrue(s("Please submit the report by EOD today").deadlineSoon)

    @Test fun deliveryUpdate() = assertTrue(s("Your package is out for delivery", "Amazon").deliveryUpdate)

    @Test fun promotion() = assertTrue(s("Flat 50% off on all orders. Shop now!", "Myntra").isPromotional)

    @Test fun socialMessage() = assertTrue(s("priya and 12 others liked your photo", "Instagram").socialLowValue)

    @Test fun smallTalk() {
        listOf("Good morning team", "gm", "Thanks!", "ok 👍", "🙏🙏", "Happy birthday bro", "📷 Photo", "Sticker").forEach {
            assertTrue(it, s(it).smallTalk)
        }
    }

    @Test fun notSmallTalkWhenItAsksSomething() {
        listOf("Good morning team, meeting moved to 11", "Thanks, please review the proposal", "hi, can you call me urgently?",
            "ok, pay Rs 500 by today").forEach { assertFalse(it, s(it).smallTalk) }
    }

    @Test fun routineInfo() {
        assertTrue(s("Your account statement is ready", "HDFC Bank").routineInfo)
        assertFalse(s("Rs 5,000 debited from A/c XX12. Avl Bal Rs 20,000", "HDFC Bank").routineInfo)
    }

    @Test fun rideStages() {
        assertEquals(RideStage.BOOKED, s("", "Your Uber is booked").rideStage)
        assertEquals(RideStage.ASSIGNED, s("Suresh, white hatchback", "Your driver has been assigned").rideStage)
        assertEquals(RideStage.ARRIVING, s("", "Your driver is 2 minutes away").rideStage)
        assertEquals(RideStage.COMPLETED, s("", "Trip completed. ₹428.").rideStage)
        assertEquals(RideStage.NONE, s("Your order is on the way", "Swiggy").rideStage)
    }
}
