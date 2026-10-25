package com.riyo.app.domain

import com.riyo.app.domain.model.Reason
import org.junit.Assert.assertEquals
import org.junit.Test

/** Reason.parse reads a stored list: known names, trimmed; anything unknown or empty is ignored; store and parse round-trip. */
class ReasonParseTest {
    @Test fun knownNames_trimmed_unknownIgnored() {
        val a = Reason.entries[0]; val b = Reason.entries[1]
        assertEquals(setOf(a, b), Reason.parse(" ${a.name} ,${b.name},NOT_A_REASON,,"))
        assertEquals(emptySet<Reason>(), Reason.parse(null)); assertEquals(emptySet<Reason>(), Reason.parse(""))
    }
    @Test fun storeThenParse_roundTripsEveryReason() {
        assertEquals(Reason.entries.toSet(), Reason.parse(Reason.store(Reason.entries.toSet())))
    }
}
