package com.riyo.app.domain.mio.recurring

import com.riyo.app.domain.mio.recurring.RecurringTestKit.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mio MB-2 T-11 (plan R5; E-9, IN-1): "about a month apart", never "about a monthly apart", in W-52, W-78 and W-83. */
class IntervalNounTest {
    private val nouns = mapOf(
        RecurringInterval.WEEKLY to "week", RecurringInterval.FORTNIGHTLY to "fortnight", RecurringInterval.MONTHLY to "month",
        RecurringInterval.QUARTERLY to "quarter", RecurringInterval.ANNUAL to "year",
    )

    @Test fun eachIntervalReadsAboutANounApart_inW52W78AndW83() {
        nouns.forEach { (i, noun) ->
            assertEquals(noun, intervalNoun(i))
            assertEquals("Riyo saw payments to Streamflix about a $noun apart. Keep it in your Subscriptions?", RecurringStrings.suggestion("Streamflix", intervalNoun(i)))
            assertEquals("Riyo saw payments to this shop about a $noun apart. Keep it in your Subscriptions?", RecurringStrings.suggestionHidden(intervalNoun(i)))
            assertEquals("Riyo saw payments to this shop on 23 Aug, 23 Sep, about a $noun apart.", RecurringStrings.whyPayments(listOf(d(2026, 8, 23), d(2026, 9, 23)), intervalNoun(i)))
        }
        // W-53 and W-56 keep the adjective.
        assertEquals("monthly", intervalWord(RecurringInterval.MONTHLY))
        assertEquals("You said monthly", RecurringStrings.youSaid(intervalWord(RecurringInterval.MONTHLY)))
    }

    @Test fun noRouteBStringReadsAboutAnAdjectiveApart() {
        val bad = Regex("""about a (weekly|fortnightly|monthly|quarterly|yearly) apart""")
        assertTrue(RouteBWords.ALL.none { bad.containsMatchIn(it.text) })
        nouns.keys.forEach { i -> assertTrue(!bad.containsMatchIn(RecurringStrings.suggestion("X", intervalNoun(i)))) }
        // Negative control: the pre-MB-2 composition (the adjective passed in) is what the rule catches.
        assertTrue(bad.containsMatchIn(RecurringStrings.suggestion("X", intervalWord(RecurringInterval.MONTHLY))))
    }
}
