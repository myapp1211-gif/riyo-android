package com.riyo.app.rt1

import com.riyo.app.domain.people.MomentKind
import com.riyo.app.domain.people.MomentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * RT-1 confirmation test, row X-F (RIO-05, Latin-only names): a first name with an accented e, then "'s birthday is November 14".
 *
 * HOW TO READ (owner's O2 a): the test asserts the SAFE property: the parsed name keeps its accent. A FAILING test means the
 * audited behaviour is CONFIRMED at V1 (the name parses as "Jos", `MomentParser.cleanWho` keeps only a-z, MomentParser.kt:105-109);
 * a PASSING test means it is REFUTED. The test changes nothing and decides nothing.
 *
 * Pure JVM: `MomentParser.parse(input, today)` (MomentParser.kt:44) takes today as a parameter; "today" is fixed. The accent is
 * built from its character code so the file's encoding cannot matter. The input is the plan's example, a generic first name,
 * not any real record.
 *
 * Row X-G (Person Detail with a Moment linked) is NOT written: `PersonSheet` is a private composable reachable only through
 * `PeopleScreen` (a view-model factory and a `Nav`); see AUTHOR_NOTE.md.
 */
class Rt1RioTest {
    private val today = LocalDate.of(2026, 9, 30)
    private val eAcute: Char = 233.toChar()                      // e with an acute accent (U+00E9), built from its code so no file encoding matters
    private val jose = "Jos$eAcute"

    @Test fun control_anAsciiNameParsesWithItsBirthday_passesAtV() {
        val r = MomentParser.parse("Mom's birthday is November 14", today)
        assertTrue("control: parsed, got $r", r is MomentParser.Parsed)
        val p = r as MomentParser.Parsed
        assertEquals("Mom", p.person)
        assertEquals(MomentKind.BIRTHDAY, p.kind)
        assertEquals(11, p.month)
        assertEquals(14, p.day)
    }

    @Test fun anAccentedNameKeepsItsAccent_josE_failsIfRio05Confirmed() {
        val r = MomentParser.parse("$jose's birthday is November 14", today)
        assertTrue("precondition: the sentence is understood, got $r", r is MomentParser.Parsed)
        val p = r as MomentParser.Parsed
        assertEquals("the date is read", 11, p.month)
        assertEquals("the date is read", 14, p.day)
        assertTrue("the name must keep its accent; it parsed as: ${p.person}", p.person?.contains(eAcute) == true)
    }
}
