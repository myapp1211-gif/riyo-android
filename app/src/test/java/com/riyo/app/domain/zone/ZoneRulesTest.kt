package com.riyo.app.domain.zone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Pure rules: ZT8 (reaction rules), ZT9 (small counts), ZT7/Echo limits, ZT10 (feed), ZT12 (moderation), ZT13 (rate limits), blocks. */
class ZoneRulesTest {
    // ---------------------------------------------------------------- ZT9 small-count hiding (threshold INJECTED)
    @Test fun smallCounts_belowTheInjectedThresholdAreNeverNumeric() {
        val p = SmallCountPolicy(Samples.TEST_THRESHOLD)
        assertEquals(CountDisplay.None, p.display(0))
        (1 until Samples.TEST_THRESHOLD).forEach { assertEquals("n=$it", CountDisplay.Few, p.display(it)) }
        assertEquals(CountDisplay.Exact(Samples.TEST_THRESHOLD), p.display(Samples.TEST_THRESHOLD))
        assertEquals(CountDisplay.Exact(284), p.display(284))
    }

    @Test fun smallCounts_thresholdIsAParameter_notAConstant() {
        assertEquals(CountDisplay.Exact(7), SmallCountPolicy(7).display(7))
        assertEquals(CountDisplay.Few, SmallCountPolicy(12).display(11))
        runCatching { SmallCountPolicy(4) }.let { assertTrue("K is never lowered below 5", it.isFailure) }
    }

    @Test fun zr4_productionKIsTenPerCounter_oneNamedConstant() {
        assertEquals(10, SmallCountPolicy.DEFAULT_THRESHOLD)
        val p = SmallCountPolicy()
        assertEquals(CountDisplay.Few, p.display(9))
        assertEquals(CountDisplay.Exact(10), p.display(10))
        val v = p.view(MomentCounters(resonance = 9, beenThere = 284, echoes = 10))
        assertEquals(CountDisplay.Few, v.resonance)
        assertEquals(CountDisplay.Exact(284), v.beenThere)
        assertEquals(CountDisplay.Exact(10), v.echoes)
        // The number 10 is written once as a constant in the policy and nowhere else in the zone package.
        val dir = java.io.File(listOf("src/main/java", "app/src/main/java").first { java.io.File(it).isDirectory }, "com/riyo/app/domain/zone")
        val hits = dir.walkTopDown().filter { it.extension == "kt" }.filter { f -> f.readLines().any { l -> !l.trim().startsWith("*") && !l.trim().startsWith("/") && l.contains("THRESHOLD", ignoreCase = true) && Regex("[^0-9]10[^0-9]|[^0-9]10$").containsMatchIn(l) } }.map { it.name }.toList()
        assertEquals(listOf("ZoneCounters.kt"), hits)
    }

    @Test fun zr4_aShownCountRefreshesAtMostOncePerDay() {
        val p = SmallCountPolicy()
        val t0 = Instant.parse("2026-10-24T10:00:00Z")
        assertTrue(p.mayRefresh(null, t0))
        assertFalse(p.mayRefresh(t0, t0.plusSeconds(3600)))
        assertTrue(p.mayRefresh(t0, t0.plus(Duration.ofDays(1))))
    }

    @Test fun fewIsNonNumeric_noToStringLeaksTheCount() {
        assertFalse(CountDisplay.Few.toString().any { it.isDigit() })
        val view = Samples.countPolicy.view(MomentCounters(resonance = 2, beenThere = 91, echoes = 18))
        assertEquals(CountDisplay.Few, view.resonance)
        assertEquals(CountDisplay.Exact(91), view.beenThere)
        assertEquals(CountDisplay.Exact(18), view.echoes)
    }

    // ---------------------------------------------------------------- ZT8 reactions
    @Test fun zt8_oneKindPerPerson_changeAllowed_ownMomentRefused_echoIsNotAReaction() {
        assertEquals(ReactionDecision.Set(ResonanceKind.RESONANCE, previous = null), ReactionRules.decide(false, ResonanceKind.RESONANCE, null))
        assertEquals(ReactionDecision.Set(ResonanceKind.IVE_BEEN_THERE, previous = ResonanceKind.RESONANCE), ReactionRules.decide(false, ResonanceKind.IVE_BEEN_THERE, ResonanceKind.RESONANCE))
        assertEquals(ReactionDecision.Unchanged, ReactionRules.decide(false, ResonanceKind.RESONANCE, ResonanceKind.RESONANCE))
        assertEquals(ReactionDecision.Refused(ReactionRefusal.OWN_MOMENT), ReactionRules.decide(true, ResonanceKind.RESONANCE, null))
        assertEquals(ReactionDecision.Refused(ReactionRefusal.ECHO_IS_NOT_A_REACTION), ReactionRules.decide(false, ResonanceKind.ECHO, null))
    }

    // ---------------------------------------------------------------- Echo rules
    @Test fun echoRules_lengthLinksContactsOwnMomentOnePerPerson() {
        val max = ZoneLimits().echoMaxChars
        assertEquals(280, max)
        assertTrue(EchoRules.check("a".repeat(max), ZoneLimits(), viewerIsAuthor = false, alreadyEchoed = false) is EchoCheck.Ok)
        fun problems(t: String, author: Boolean = false, again: Boolean = false) =
            (EchoRules.check(t, ZoneLimits(), author, again) as EchoCheck.Refused).problems
        assertEquals(listOf(EchoProblem.TOO_LONG), problems("a".repeat(max + 1)))
        assertEquals(listOf(EchoProblem.EMPTY), problems("  "))
        assertEquals(listOf(EchoProblem.CONTAINS_LINK), problems("see www.example.org"))
        assertEquals(listOf(EchoProblem.CONTAINS_CONTACT), problems("mail me a@b.co"))
        assertEquals(listOf(EchoProblem.CONTAINS_CONTACT), problems("call 98765 43210"))
        assertEquals(listOf(EchoProblem.OWN_MOMENT), problems("fine words", author = true))
        assertEquals(listOf(EchoProblem.ALREADY_ECHOED), problems("fine words", again = true))
        assertEquals(listOf(EchoProblem.MENTION), problems("hello @someone"))
    }

    // ---------------------------------------------------------------- ZT12 moderation state machine
    private val t = Instant.parse("2026-10-24T10:00:00Z")
    private val rule = ModerationActor.SystemRule("filter-1")
    private val mod = ModerationActor.Human(ModeratorId("mod-a"))
    private fun req(to: ModerationState, who: ModerationActor, why: ModerationReason? = ModerationReason.PASSED_RULES) = TransitionRequest(to, who, why, t)

    @Test fun zt12_legalTransitionsOnly() {
        assertEquals(ModerationState.VISIBLE, (ModerationMachine.apply(ModerationState.SUBMITTED, req(ModerationState.VISIBLE, rule)) as TransitionResult.Applied).newState)
        assertEquals(ModerationState.HELD, (ModerationMachine.apply(ModerationState.SUBMITTED, req(ModerationState.HELD, rule, ModerationReason.NEW_IDENTITY_HOLD)) as TransitionResult.Applied).newState)
        // SUBMITTED cannot jump to REMOVED or REPORTED; REMOVED cannot go back to SUBMITTED.
        assertTrue(ModerationMachine.apply(ModerationState.SUBMITTED, req(ModerationState.REMOVED, mod, ModerationReason.POLICY_VIOLATION)) is TransitionResult.Illegal)
        assertTrue(ModerationMachine.apply(ModerationState.REMOVED, req(ModerationState.SUBMITTED, rule)) is TransitionResult.Illegal)
        // Terminal states have no way out.
        listOf(ModerationState.WITHDRAWN, ModerationState.EXPIRED).forEach { s ->
            ModerationState.values().forEach { to ->
                assertTrue("$s -> $to", ModerationMachine.apply(s, req(to, mod, ModerationReason.KEPT_AFTER_REVIEW)) is TransitionResult.Illegal)
            }
        }
    }

    @Test fun zt12_everyTableEntryNamesWhoMayTriggerIt_andNobodyElseCan() {
        ModerationMachine.table.forEach { (from, row) ->
            row.forEach { (to, actors) ->
                assertTrue("$from->$to has no actor", actors.isNotEmpty())
                ActorKind.values().filter { it !in actors }.forEach { k ->
                    val who = when (k) { ActorKind.SYSTEM_RULE -> rule; ActorKind.HUMAN_MODERATOR -> mod; ActorKind.AUTHOR -> ModerationActor.Author }
                    assertTrue("$from->$to must refuse $k", ModerationMachine.apply(from, req(to, who, ModerationReason.KEPT_AFTER_REVIEW)) is TransitionResult.Illegal)
                }
            }
        }
        // Removing visible content is a human act; a rule alone cannot do it, an author cannot do it.
        assertTrue(ModerationMachine.apply(ModerationState.VISIBLE, req(ModerationState.REMOVED, rule, ModerationReason.POLICY_VIOLATION)) is TransitionResult.Illegal)
        assertTrue(ModerationMachine.apply(ModerationState.VISIBLE, req(ModerationState.REMOVED, ModerationActor.Author, ModerationReason.POLICY_VIOLATION)) is TransitionResult.Illegal)
        // The author may withdraw their own.
        assertTrue(ModerationMachine.apply(ModerationState.VISIBLE, req(ModerationState.WITHDRAWN, ModerationActor.Author, null)) is TransitionResult.Applied)
    }

    @Test fun zt12_humanTransitionsNeedActorAndReason() {
        assertTrue(ModerationMachine.apply(ModerationState.HELD, req(ModerationState.VISIBLE, mod, null)) is TransitionResult.Illegal)
        val ok = ModerationMachine.apply(ModerationState.HELD, req(ModerationState.VISIBLE, mod, ModerationReason.KEPT_AFTER_REVIEW)) as TransitionResult.Applied
        assertEquals("mod-a", ok.audit.actorRef)
        assertEquals(ActorKind.HUMAN_MODERATOR, ok.audit.actorKind)
        assertEquals(ModerationReason.KEPT_AFTER_REVIEW, ok.audit.reason)
        assertTrue(ModerationActor.Human::class.java.let { true })
        runCatching { ModeratorId("  ") }.let { assertTrue("a moderator id cannot be blank", it.isFailure) }
        runCatching { ModerationActor.SystemRule("") }.let { assertTrue("a rule id cannot be blank", it.isFailure) }
    }

    @Test fun zt12_auditRecordHasNoIdentityFields() {
        val fields = ModerationAuditRecord::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
        assertEquals(setOf("from", "to", "actorKind", "actorRef", "reason", "at"), fields)
        val ok = ModerationMachine.apply(ModerationState.SUBMITTED, req(ModerationState.VISIBLE, rule)) as TransitionResult.Applied
        assertEquals("filter-1", ok.audit.actorRef)
    }

    @Test fun appeal_onceOnly_byADifferentReviewer() {
        val removed = req(ModerationState.VISIBLE, ModerationActor.Human(ModeratorId("mod-b")), ModerationReason.APPEAL_UPHELD)
        val ctx = ModerationContext(priorDeciders = setOf(ModeratorId("mod-a")), appealsUsed = 0)
        assertTrue(ModerationMachine.apply(ModerationState.REMOVED, removed, ctx) is TransitionResult.Applied)
        // The original decider may not review the appeal.
        assertTrue(ModerationMachine.apply(ModerationState.REMOVED, req(ModerationState.VISIBLE, mod, ModerationReason.APPEAL_UPHELD), ctx) is TransitionResult.Illegal)
        // Only once.
        assertTrue(ModerationMachine.apply(ModerationState.REMOVED, removed, ctx.copy(appealsUsed = 1)) is TransitionResult.Illegal)
        // Restoring removed content is only ever through an appeal.
        assertTrue(ModerationMachine.apply(ModerationState.REMOVED, req(ModerationState.VISIBLE, ModerationActor.Human(ModeratorId("mod-b")), ModerationReason.KEPT_AFTER_REVIEW), ctx) is TransitionResult.Illegal)
    }

    // ---------------------------------------------------------------- ZT13 rate limits with a fake clock
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val policy = RateLimitPolicy(kolkata, ZoneLimits())
    private val old = IdentityStanding(createdAt = Instant.parse("2026-09-01T00:00:00Z"))

    @Test fun zt13_perDayCaps_resetAtLocalMidnight() {
        val now = Instant.parse("2026-10-24T10:00:00Z") // 15:30 in Kolkata
        assertEquals(RateDecision.Allowed, policy.decide(ZoneAction.POST_MOMENT, old, emptyList(), now))
        val denied = policy.decide(ZoneAction.POST_MOMENT, old, listOf(now.minusSeconds(3600)), now) as RateDecision.Denied
        assertEquals("next local midnight in Kolkata (18:30Z)", Instant.parse("2026-10-24T18:30:00Z"), denied.nextAllowedAt)
        // After local midnight the same history no longer counts.
        assertEquals(RateDecision.Allowed, policy.decide(ZoneAction.POST_MOMENT, old, listOf(now.minusSeconds(3600)), Instant.parse("2026-10-24T18:31:00Z")))
        val five = (1..5).map { now.minusSeconds(it * 60L) }
        assertEquals(RateDecision.Allowed, policy.decide(ZoneAction.POST_ECHO, old, five.take(4), now))
        assertTrue(policy.decide(ZoneAction.POST_ECHO, old, five, now) is RateDecision.Denied)
    }

    @Test fun zt13_newIdentitiesHaveTighterLimits_thatRelaxAfterCleanTime() {
        val now = Instant.parse("2026-10-24T10:00:00Z")
        val fresh = IdentityStanding(createdAt = now.minus(Duration.ofHours(2)))
        val twoEchoes = listOf(now.minusSeconds(60), now.minusSeconds(120))
        assertTrue(policy.decide(ZoneAction.POST_ECHO, fresh, twoEchoes, now) is RateDecision.Denied)
        assertEquals(RateDecision.Allowed, policy.decide(ZoneAction.POST_ECHO, old, twoEchoes, now))
        assertTrue(policy.holdsForReview(fresh, now))
        assertFalse(policy.holdsForReview(old, now))
        val later = fresh.createdAt.plus(ZoneLimits().newIdentityPeriod).plusSeconds(1)
        assertFalse(policy.holdsForReview(fresh, later))
    }

    @Test fun zt13_dayBoundaryIsDstCorrect() {
        // New York, spring forward 8 Mar 2026: the local day is 23 hours long. Midnight to midnight, not 24 h windows.
        val ny = RateLimitPolicy(ZoneId.of("America/New_York"), ZoneLimits())
        val postedLate = Instant.parse("2026-03-08T04:30:00Z") // 23:30 on 7 Mar local (EST)
        val justAfterMidnight = Instant.parse("2026-03-08T05:10:00Z") // 00:10 on 8 Mar local (EST)
        assertEquals(RateDecision.Allowed, ny.decide(ZoneAction.POST_MOMENT, old, listOf(postedLate), justAfterMidnight))
        val sameLocalDay = Instant.parse("2026-03-08T06:30:00Z")
        val denied = ny.decide(ZoneAction.POST_MOMENT, old, listOf(justAfterMidnight), sameLocalDay) as RateDecision.Denied
        // Next local midnight is 9 Mar 00:00 EDT = 04:00Z (only 23 h after 8 Mar 00:00 EST = 05:00Z).
        assertEquals(Instant.parse("2026-03-09T04:00:00Z"), denied.nextAllowedAt)
        assertEquals(LocalDate.of(2026, 3, 9), denied.nextAllowedAt.atZone(ZoneId.of("America/New_York")).toLocalDate())
    }

    // ---------------------------------------------------------------- ZT10 feed
    private val author = ZoneKey.generate(SeededZoneRandom(100)).hash()
    private val viewer = ZoneKey.generate(SeededZoneRandom(101)).hash()
    private val now = Instant.parse("2026-10-24T10:00:00Z")
    private fun cands(n: Int, state: ModerationState = ModerationState.VISIBLE, age: Duration = Duration.ofDays(2), by: ZoneKeyHash = author) =
        (1..n).map { FeedCandidate(MomentId("c$it"), by, now.minus(age), state) }

    @Test fun zt10_atMostNPerDay_thenAFiniteEnd_noNextPage() {
        val p = FeedPolicy(ZoneLimits())
        val first = p.select(cands(40), emptySet(), emptyList(), viewer, now, SeededZoneRandom(1))
        assertEquals(ZoneLimits().feedPerDay, first.size)
        assertEquals(first.size, first.toSet().size)
        // Asking again the same day returns the same ones; it never grows past N.
        val again = p.select(cands(40), first.toSet(), first, viewer, now, SeededZoneRandom(2))
        assertEquals(first, again)
        assertEquals(ZoneLimits().feedPerDay, again.size)
    }

    @Test fun zt10_onlyVisibleOldEnoughNotExpiredNotOwn_andNeverTwice() {
        val p = FeedPolicy(ZoneLimits())
        val l = ZoneLimits()
        val pool = cands(3) + cands(3, ModerationState.HELD).map { it.copy(id = MomentId("h" + it.id.value)) } +
            cands(3, age = l.goLiveDelay.minusMinutes(1)).map { it.copy(id = MomentId("young" + it.id.value)) } +
            cands(3, age = l.expiry.plusMinutes(1)).map { it.copy(id = MomentId("old" + it.id.value)) } +
            cands(3, by = viewer).map { it.copy(id = MomentId("own" + it.id.value)) }
        val chosen = p.select(pool, emptySet(), emptyList(), viewer, now, SeededZoneRandom(3))
        assertEquals(setOf("c1", "c2", "c3"), chosen.map { it.value }.toSet())
        // Already seen on an earlier day: never shown again.
        val next = p.select(pool, setOf(MomentId("c1")), emptyList(), viewer, now, SeededZoneRandom(3))
        assertEquals(setOf("c2", "c3"), next.map { it.value }.toSet())
    }

    @Test fun zt10_selectionIsARandomDraw_notOrderedByAnythingAboutPeople() {
        val p = FeedPolicy(ZoneLimits())
        val a = p.select(cands(40), emptySet(), emptyList(), viewer, now, SeededZoneRandom(1))
        val b = p.select(cands(40), emptySet(), emptyList(), viewer, now, SeededZoneRandom(2))
        assertTrue("different random source, different draw", a != b)
        assertEquals("same random source, same draw", a, p.select(cands(40), emptySet(), emptyList(), viewer, now, SeededZoneRandom(1)))
    }

    // ---------------------------------------------------------------- blocks
    @Test fun blocksAndMutesActOnTheAliasAtThatTime() {
        val a = AliasGenerator.generate(SeededZoneRandom(21)); val b = AliasGenerator.generate(SeededZoneRandom(22))
        val list = BlockList.empty().with(BlockEntry(a, BlockKind.BLOCK, t)).with(BlockEntry(b, BlockKind.MUTE, t))
        assertTrue(list.hides(a) && list.hides(b))
        assertFalse(list.without(a).hides(a))
        assertTrue(list.without(a).hides(b))
        assertNull(list.entry(AliasGenerator.generate(SeededZoneRandom(23))))
        assertEquals(2, list.entries.size)
    }
}
