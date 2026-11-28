package com.riyo.app.ui.mio

import com.riyo.app.ui.mio.recurring.FormRefusals
import com.riyo.app.ui.mio.recurring.typedDay
import com.riyo.app.domain.mio.recurring.RouteBWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/**
 * The fix-and-screens re-check's H-3 (V-13: Add a payment's Day is a text field) and M-13 (each refusal at its field): how a typed
 * day is read, and where a write's own words go. Pure: no Compose.
 */
class RouteBTypedDayTest {
    private val today = LocalDate.of(2026, 11, 29)

    @Test fun aDayAsTheDetailWritesIt_inEitherOrder_withAFullMonthNameOrAYear() {
        assertEquals(LocalDate.of(2026, 11, 20), typedDay("20 Nov", today))
        assertEquals(LocalDate.of(2026, 11, 20), typedDay("Nov 20", today))
        assertEquals(LocalDate.of(2026, 11, 20), typedDay("  20   november ", today))
        assertEquals(LocalDate.of(2026, 3, 9), typedDay("9 Mar", today))
        assertEquals(LocalDate.of(2025, 12, 15), typedDay("15 Dec 2025", today))
        assertEquals(LocalDate.of(2025, 12, 15), typedDay("Dec 15, 2025", today))
        assertEquals("today itself", today, typedDay("29 Nov", today))
    }

    @Test fun notADay_orAfterToday_isNull_andNothingIsGuessed() {
        listOf("", "20", "Nov", "hello", "31 Nov", "30 Feb", "20 No", "20 11", "2 0 Nov", "20 Nov 26", "20 Nov 2026 x", "100 Nov").forEach { assertNull(it, typedDay(it, today)) }
        assertNull("tomorrow is after today", typedDay("30 Nov", today))
        assertNull("a later day this year is never moved to last year", typedDay("15 Dec", today))
        assertNull(typedDay("1 Jan 2027", today))
        // "Ma" could be March or May: refused; "Mar" and "May" are each one month.
        assertNull(typedDay("1 Ma", today))
        assertEquals(LocalDate.of(2026, 5, 1), typedDay("1 May", today))
    }

    @Test fun aWritesOwnWordsGoToTheirField() {
        listOf("W-73", "W-74", "W-75").forEach { assertEquals(FormRefusals(name = RouteBWords.t(it)), FormRefusals.of(RouteBWords.t(it))) }
        assertEquals(FormRefusals(amount = RouteBWords.t("W-76")), FormRefusals.of(RouteBWords.t("W-76")))
        listOf("W-84", "W-67").forEach { assertEquals(FormRefusals(form = RouteBWords.t(it)), FormRefusals.of(RouteBWords.t(it))) }
        assertEquals(FormRefusals(form = RouteBWords.fill("W-46", "n" to "50")), FormRefusals.of(RouteBWords.fill("W-46", "n" to "50")))
    }
}
