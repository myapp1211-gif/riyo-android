package com.riyo.app.domain.lio

import com.riyo.app.domain.life.HealthLanguagePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Lio's engines with synthetic places and times only (no real merchants, places or amounts). */
class LioEngineTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val sat = LocalDate.of(2026, 10, 3)      // a Saturday
    private val tue = LocalDate.of(2026, 10, 6)      // a Tuesday
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val min = 60_000L
    private val on = LioPrefs(enabled = true, calendar = true)
    private val none = LioHistory(emptyList(), emptyList())

    /**
     * Use until 18:40, a glance, the payment at 19:40, then use again from 21:05 (at V: about 2h 25m mostly idle).
     * XF-02: Lio reads none of this; the tests that pass it check that it changes nothing.
     */
    private fun evening(d: LocalDate, pay: Long = at(d, 19, 40)) = listOf(
        ScreenSpan(at(d, 18, 20), at(d, 18, 40)), ScreenSpan(at(d, 18, 40), at(d, 18, 40), unlock = true),
        ScreenSpan(at(d, 19, 5), at(d, 19, 6)),                               // a glance
        ScreenSpan(pay - 2 * min, pay + 1 * min),                             // paying
        ScreenSpan(at(d, 21, 5), at(d, 21, 30)),
    )

    private fun detect(pays: List<PaymentSignal>, spans: List<ScreenSpan>, cal: List<CalendarSignal> = emptyList(), history: LioHistory = none,
                       prefs: LioPrefs = on, now: Long) = CandidateEngine.detect(pays, spans, cal, history, prefs, now, zone, "salt")

    // ---------------------------------------------------------------- places

    @Test fun merchantsAreSortedHonestly() {
        assertEquals(PlaceCategory.CAFE, Places.category("LANTERN COFFEE HOUSE"))
        assertEquals(PlaceCategory.RESTAURANT, Places.category("Fern Kitchen"))
        assertEquals(PlaceCategory.MEDICAL, Places.category("City Pharmacy"))
        assertEquals(PlaceCategory.ONLINE, Places.category("Swiggy"))
        assertEquals(PlaceCategory.GROCERY, Places.category("Daily Fresh Supermarket"))
        assertNull("a payment to a person is not a place", Places.category("Asha Rao"))
        assertEquals(PlaceCategory.OTHER, Places.category("Orbit Traders Pvt Ltd"))
        assertEquals("Lantern Coffee House", Places.label("LANTERN COFFEE HOUSE"))
        assertEquals(Places.key("LANTERN COFFEE HOUSE"), Places.key("Lantern Coffee House"))
    }

    // ---------------------------------------------------------------- filtering and meaning

    @Test fun aShortErrandNeverPrompts() {
        val pay = at(tue, 11, 0)
        val spans = listOf(ScreenSpan(at(tue, 10, 30), at(tue, 10, 50)), ScreenSpan(pay - min, pay + min), ScreenSpan(at(tue, 11, 7), at(tue, 11, 30)))
        val out = detect(listOf(PaymentSignal(pay, "Daily Fresh Supermarket", "Bank")), spans, now = pay + 3 * 3_600_000L)
        assertEquals(1, out.size); assertEquals(CandidateState.SILENT, out[0].state); assertTrue(out[0].evidence.isEmpty())
    }

    @Test fun anUnknownShopWithNothingElseDoesNotPrompt() {
        val pay = at(tue, 11, 0)
        val out = detect(listOf(PaymentSignal(pay, "Orbit Traders Pvt Ltd", "Bank")), emptyList(), now = pay + 3 * 3_600_000L)
        assertEquals(CandidateState.SILENT, out.single().state)
    }

    @Test fun aSaturdayEveningCafePaymentIsAStrongCandidateTimedAtThePayment() {
        val pay = at(sat, 19, 40)
        val c = detect(listOf(PaymentSignal(pay, "LANTERN COFFEE HOUSE", "Bank")), evening(sat), now = at(sat, 23, 0)).single()
        assertEquals(Strength.STRONG, c.strength); assertEquals(ExperienceType.COFFEE, c.guess); assertTrue(c.open)
        // XF-02: no quiet stretch widens the window; it is the payment's own time.
        assertEquals(pay, c.start); assertEquals(pay, c.end)
        val p = LioPrompts.of(c, zone)
        assertEquals("Was this a coffee break?", p.question); assertTrue(p.yesNo)
        assertTrue(p.lines.first().startsWith("Paid here around 7:40 PM"))
        assertEquals("only the payment line: nothing about the phone", 1, p.lines.size)
    }

    @Test fun durationIsOneSignalNotTheDefinition() {
        // 15 minutes, but a calendar dinner and a weekend evening: still worth asking.
        val pay = at(sat, 20, 0)
        val spans = listOf(ScreenSpan(at(sat, 19, 40), at(sat, 19, 45)), ScreenSpan(pay - min, pay + min), ScreenSpan(at(sat, 20, 2), at(sat, 20, 20)))
        val cal = listOf(CalendarSignal(at(sat, 19, 30), at(sat, 21, 0), ExperienceType.FOOD))
        val c = detect(listOf(PaymentSignal(pay, "Fern Kitchen", "Bank")), spans, cal, now = at(sat, 23, 0)).single()
        assertTrue(c.open); assertEquals(ExperienceType.FOOD, c.guess)
        assertTrue(c.reasons.any { it.code == "calendar_match" })
    }

    @Test fun restaurantWithAndWithoutPayment() {
        val pay = at(sat, 20, 30)
        val with = detect(listOf(PaymentSignal(pay, "Fern Kitchen", "Bank")), evening(sat, pay), now = at(sat, 23, 30)).single()
        assertEquals(ExperienceType.FOOD, with.guess)
        assertTrue(with.evidence.any { it.type == SignalType.PAYMENT })
        // No payment: Lio 1.0 has no place signal, so nothing is invented from a quiet evening alone.
        assertTrue(detect(emptyList(), evening(sat), listOf(CalendarSignal(at(sat, 19, 0), at(sat, 21, 0), ExperienceType.FOOD)), now = at(sat, 23, 0)).isEmpty())
    }

    @Test fun conflictingSignalsAskInsteadOfGuessing() {
        val pay = at(sat, 19, 40)
        val cal = listOf(CalendarSignal(at(sat, 19, 0), at(sat, 20, 30), ExperienceType.WORKOUT))
        val c = detect(listOf(PaymentSignal(pay, "Fern Kitchen", "Bank")), evening(sat), cal, now = at(sat, 23, 0)).single()
        assertEquals(Strength.MODERATE, c.strength); assertNull(c.guess)
        val p = LioPrompts.of(c, zone)
        assertEquals("What were you doing?", p.question); assertFalse(p.yesNo)
        assertTrue(c.reasons.any { it.code == "calendar_conflict" })
    }

    @Test fun neverSensitiveOnlineOrPeople() {
        val pay = at(sat, 19, 40)
        listOf("City Pharmacy", "Swiggy", "Asha Rao", "Apollo Clinic").forEach { m ->
            assertTrue(m, detect(listOf(PaymentSignal(pay, m, "Bank")), evening(sat), now = at(sat, 23, 0)).isEmpty())
        }
    }

    @Test fun offOrSignalOffMeansNothing() {
        val pay = listOf(PaymentSignal(at(sat, 19, 40), "Fern Kitchen", "Bank"))
        assertTrue(detect(pay, evening(sat), prefs = LioPrefs(enabled = false), now = at(sat, 23, 0)).isEmpty())
        assertTrue(detect(pay, evening(sat), prefs = on.copy(payments = false), now = at(sat, 23, 0)).isEmpty())
        // XF-02: the stored quiet-stretch switch no longer changes anything; on or off, the same candidate, no quiet-stretch evidence.
        val idleOn = detect(pay, evening(sat), prefs = on.copy(phoneIdle = true), now = at(sat, 23, 0)).single()
        val idleOff = detect(pay, evening(sat), prefs = on.copy(phoneIdle = false), now = at(sat, 23, 0)).single()
        assertEquals(idleOn, idleOff)
        assertTrue(idleOn.evidence.none { it.type == SignalType.PHONE_IDLE })
    }

    @Test fun screenPeriodsChangeNothing() {
        // XF-02: measured or not, with use around it or not, the payment alone sets the candidate.
        val pay = listOf(PaymentSignal(at(sat, 19, 40), "Fern Kitchen", "Bank"))
        val bare = detect(pay, emptyList(), now = at(sat, 23, 0)).single()
        assertEquals(bare, detect(pay, evening(sat), now = at(sat, 23, 0)).single())
        assertEquals("records before the moment only", bare, detect(pay, listOf(ScreenSpan(at(sat, 18, 0), at(sat, 18, 20))), now = at(sat, 23, 0)).single())
        assertEquals("the signature without screen periods gives the same", bare,
            CandidateEngine.detect(pay, emptyList(), none, on, at(sat, 23, 0), zone, "salt").single())
        assertEquals(at(sat, 19, 40), bare.start); assertEquals(at(sat, 19, 40), bare.end)
    }

    @Test fun onlyOnceItIsOverAndWhileFresh() {
        // XF-02: "over" is one hour after the payment itself (no quiet stretch extends it); "fresh" is 48 hours after it.
        val paid = at(sat, 19, 40)
        val pay = listOf(PaymentSignal(paid, "Fern Kitchen", "Bank"))
        assertTrue("still going on", detect(pay, evening(sat), now = paid + CandidateEngine.SETTLE_MS - 1).isEmpty())
        assertEquals("over: asked", 1, detect(pay, evening(sat), now = paid + CandidateEngine.SETTLE_MS).size)
        assertEquals("still fresh at 48 hours", 1, detect(pay, evening(sat), now = paid + CandidateEngine.LOOKBACK_MS).size)
        assertTrue("too old", detect(pay, evening(sat), now = paid + CandidateEngine.LOOKBACK_MS + 1).isEmpty())
    }

    // ---------------------------------------------------------------- lifecycle

    @Test fun duplicatesBecomeOneCandidate() {
        val p1 = PaymentSignal(at(sat, 19, 40), "Fern Kitchen", "Bank"); val p2 = PaymentSignal(at(sat, 19, 55), "FERN KITCHEN", "Card")
        val out = detect(listOf(p1, p2), evening(sat), now = at(sat, 23, 0))
        assertEquals(1, out.size)
        assertTrue("already known", detect(listOf(p1), evening(sat), history = LioHistory(emptyList(), out), now = at(sat, 23, 30)).isEmpty())
    }

    @Test fun unansweredCandidatesExpireAndDropEvidence() {
        val c = detect(listOf(PaymentSignal(at(sat, 19, 40), "Fern Kitchen", "Bank")), evening(sat), now = at(sat, 23, 0)).single()
        assertEquals(c, CandidateEngine.expire(c, c.expiresAt - 1))
        val e = CandidateEngine.expire(c, c.expiresAt)
        assertEquals(CandidateState.EXPIRED, e.state); assertTrue(e.evidence.isEmpty())
    }

    @Test fun confirmingCreatesAMemoryWithProvenanceAndNoPhoneNumbers() {
        val c = detect(listOf(PaymentSignal(at(sat, 19, 40), "LANTERN COFFEE HOUSE", "Bank")), evening(sat), now = at(sat, 23, 0)).single()
        val m = CandidateEngine.confirm(c, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES, at(sat, 23, 1))
        assertEquals("Lantern Coffee House", m.placeLabel); assertEquals(ExperienceType.COFFEE, m.experienceType)
        assertEquals("a payment notification", m.evidenceSummary)
        // XF-02 / XF-Q1: no phone numbers on a new Moment; missing is null, never 0.
        assertNull(m.phoneActiveMin)
        assertNull(m.unlocks)
        assertEquals(at(sat, 19, 40), m.start); assertEquals(at(sat, 19, 40), m.end)
        assertEquals("You remembered a coffee break at Lantern Coffee House", Words.memoryLine(m))
    }

    @Test fun rejectedOrIgnoredPlacesCountDownAndTwoIgnoresMute() {
        val first = detect(listOf(PaymentSignal(at(sat, 19, 40), "Fern Kitchen", "Bank")), evening(sat), now = at(sat, 23, 0)).single()
        val nextSat = sat.plusWeeks(1)
        val history = LioHistory(emptyList(), listOf(first.copy(state = CandidateState.REJECTED)))
        val second = detect(listOf(PaymentSignal(at(nextSat, 19, 40), "Fern Kitchen", "Bank")), evening(nextSat), history = history, now = at(nextSat, 23, 0)).single()
        assertTrue(second.reasons.any { it.code == "declined_before" })
        assertTrue(second.reasons.sumOf { it.points } < first.reasons.sumOf { it.points })
        val ignored = listOf(first.copy(state = CandidateState.IGNORED), second.copy(state = CandidateState.IGNORED))
        assertTrue(CandidateEngine.shouldMute(first.placeKey, ignored))
        assertFalse(CandidateEngine.shouldMute(first.placeKey, ignored.take(1)))
        val muted = on.copy(mutedPlaces = setOf(CandidateEngine.placeHash("salt", first.placeKey)))
        val later = sat.plusWeeks(2)
        assertTrue(detect(listOf(PaymentSignal(at(later, 19, 40), "Fern Kitchen", "Bank")), evening(later), prefs = muted, now = at(later, 23, 0)).isEmpty())
        assertFalse("the hash names no place", CandidateEngine.placeHash("salt", first.placeKey).contains("fern"))
    }

    @Test fun aWeeklyRoutineIsNotNovel() {
        val past = (1..4).map { w ->
            val d = tue.minusWeeks(w.toLong())
            MomentCandidate(key = "k$w", start = at(d, 13, 0), end = at(d, 13, 40), placeKey = Places.key("Fern Kitchen"), placeLabel = "Fern Kitchen",
                category = PlaceCategory.RESTAURANT, guess = ExperienceType.FOOD, strength = Strength.MODERATE, reasons = emptyList(), evidence = emptyList(), state = CandidateState.SILENT)
        }
        val pay = at(tue, 13, 20)
        val spans = listOf(ScreenSpan(at(tue, 12, 30), at(tue, 12, 55)), ScreenSpan(pay - min, pay + min), ScreenSpan(at(tue, 13, 45), at(tue, 14, 0)))
        val c = detect(listOf(PaymentSignal(pay, "Fern Kitchen", "Bank")), spans, history = LioHistory(emptyList(), past), now = at(tue, 17, 0)).single()
        assertTrue(c.reasons.any { it.code == "routine" }); assertTrue(c.reasons.none { it.code == "new_place" })
    }

    // ---------------------------------------------------------------- unseen return

    @Test fun unseenReturnOnlyForValuedPlacesLongAgo() {
        val key = Places.key("Fern Kitchen")
        fun mem(daysAgo: Long, rating: Rating?, tags: Set<ValueTag> = emptySet()) = LioMemory(start = at(sat.minusDays(daysAgo), 19, 0), end = at(sat.minusDays(daysAgo), 20, 0),
            placeKey = key, placeLabel = "Fern Kitchen", experienceType = ExperienceType.FOOD, category = PlaceCategory.RESTAURANT, valueTags = tags, rating = rating,
            evidenceSummary = "", confirmationSource = ConfirmationSource.PROMPT_YES)
        val now = at(sat, 19, 40)
        assertEquals("You haven't been here in 4 months. Last time you marked it restorative.", UnseenReturn.check(key, listOf(mem(125, Rating.GOOD, setOf(ValueTag.PEACE))), now)?.second)
        assertEquals("You haven't been here in 2 months. Last time you marked it loved.", UnseenReturn.check(key, listOf(mem(70, Rating.LOVED)), now)?.second)
        assertNull("too recent", UnseenReturn.check(key, listOf(mem(20, Rating.LOVED)), now))
        assertNull("not valued", UnseenReturn.check(key, listOf(mem(120, Rating.OKAY)), now))
        val c = detect(listOf(PaymentSignal(now, "Fern Kitchen", "Bank")), evening(sat), history = LioHistory(listOf(mem(125, Rating.LOVED)), emptyList()), now = at(sat, 23, 0)).single()
        assertNotNull(c.returnNote); assertEquals("A RETURN", LioPrompts.of(c, zone).kicker)
    }

    // ---------------------------------------------------------------- trust and words

    @Test fun observedInferredAndConfirmedStayApart() {
        val c = detect(listOf(PaymentSignal(at(sat, 19, 40), "LANTERN COFFEE HOUSE", "Bank")), evening(sat), now = at(sat, 23, 0)).single()
        c.evidence.forEach { e -> assertTrue(e.source.isNotBlank()); assertFalse("evidence is observation, not inference", e.observed.contains("coffee break")) }
        assertEquals("XF-02: the payment only, no quiet stretch", listOf(SignalType.PAYMENT), c.evidence.map { it.type })
        assertEquals("notification:Bank", c.evidence.first { it.type == SignalType.PAYMENT }.source)
        assertTrue(LioPrompts.of(c, zone).question.startsWith("Was this"))
    }

    @Test fun lioNeverJudgesOrDiagnoses() {
        val c = detect(listOf(PaymentSignal(at(sat, 19, 40), "LANTERN COFFEE HOUSE", "Bank")), evening(sat), now = at(sat, 23, 0)).single()
        val p = LioPrompts.of(c, zone)
        val m = CandidateEngine.confirm(c, ExperienceType.COFFEE, ConfirmationSource.PROMPT_YES, at(sat, 23, 1))
        (listOf(p.kicker, p.title, p.question) + p.lines + c.reasons.map { it.text } + listOf(Words.memoryLine(m)))
            .forEach { assertTrue(it, HealthLanguagePolicy.allowed(it)) }
        assertFalse("no amounts anywhere", (p.lines + p.title).any { Regex("""₹|\bRs\b|\d+\.\d\d""").containsMatchIn(it) })
    }
}
