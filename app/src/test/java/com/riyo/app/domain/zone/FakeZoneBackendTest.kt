package com.riyo.app.domain.zone

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** The rules end to end against the in-memory fake: ZT8, ZT9, ZT10, ZT13, ZT14, plus moderation hooks and identity reset. */
class FakeZoneBackendTest {
    private val start = Instant.parse("2026-10-24T04:00:00Z")
    private val clock = MutableClock(start)
    private val server = FakeZoneServer(clock, ZoneId.of("UTC"), SeededZoneRandom(42), Samples.countPolicy)
    private val validator = ZonePublishValidator(ZoneId.of("UTC"))

    private fun approved(text: String = Samples.TEXT, ref: String = "m1"): ApprovedZoneMoment {
        val r = validator.prepare(Samples.memory(ref = ref), Samples.choices(text)) as PrepareResult.Ready
        return (validator.approve(r, UserShareAct.forPreview(r.preview, clock.instant())) as ApprovalResult.Approved).moment
    }

    /** An established identity (past the new-identity period) so its posts go live without a human hold. */
    private fun established(): FakeZoneBackend {
        val b = server.newBackend()
        server.identityCreatedAt[b.currentHash] = start.minus(Duration.ofDays(30))
        return b
    }

    private fun <T> ZoneResult<T>.ok(): T = (this as ZoneResult.Ok<T>).value
    private fun ZoneResult<*>.refusal() = (this as ZoneResult.Refused).reason

    /** Publish as [author], then move the clock past the go-live delay so others can see it. */
    private fun publishLive(author: FakeZoneBackend, text: String = Samples.TEXT): MomentId = runBlocking {
        val id = author.publishMoment(approved(text)).ok()
        clock.now = clock.now.plus(server.limits.goLiveDelay).plusSeconds(60)
        id
    }

    @Test fun publishThenReadDaily_goesLiveAfterTheDelay_andShowsAnAliasNotAnIdentity() = runBlocking {
        val a = established(); val b = established()
        val id = a.publishMoment(approved()).ok()
        assertEquals(ModerationState.VISIBLE, server.moments.getValue(id).state)
        assertTrue("not live inside the delay", b.fetchDaily().ok().moments.isEmpty())
        clock.now = clock.now.plus(server.limits.goLiveDelay).plusSeconds(60)
        val feed = b.fetchDaily().ok()
        assertEquals(listOf(id), feed.moments.map { it.id })
        assertEquals(a.currentAlias, feed.moments.single().alias)
        assertEquals(FeedEnd.ALL_FOR_TODAY, feed.end)
    }

    @Test fun anEstablishedIdentityIsLive_aNewOneIsHeldForAHuman() = runBlocking {
        val fresh = server.newBackend()
        val id = fresh.publishMoment(approved()).ok()
        assertEquals(ModerationState.HELD, server.moments.getValue(id).state)
        val rule = ModerationActor.SystemRule("x")
        assertTrue("a rule cannot release a hold", server.moderate(id, ModerationState.VISIBLE, rule, ModerationReason.PASSED_RULES) is TransitionResult.Illegal)
        assertTrue(server.moderate(id, ModerationState.VISIBLE, ModerationActor.Human(ModeratorId("mod-a")), ModerationReason.KEPT_AFTER_REVIEW) is TransitionResult.Applied)
        assertEquals(2, server.audit.size)
    }

    @Test fun zt13_onePostPerLocalDay() = runBlocking {
        val a = established()
        a.publishMoment(approved(ref = "m1")).ok()
        assertEquals(ZoneRefusal.RATE_LIMITED, a.publishMoment(approved(ref = "m2")).refusal())
        clock.now = Instant.parse("2026-10-25T00:30:00Z")
        a.publishMoment(approved(ref = "m3")).ok()
    }

    @Test fun zt8_reactions_onePerPerson_changeRemove_ownRefused_echoIsNotAReaction() = runBlocking {
        val a = established(); val b = established()
        val id = publishLive(a)
        assertEquals(ZoneRefusal.OWN_MOMENT, a.react(id, ResonanceKind.RESONANCE).refusal())
        b.react(id, ResonanceKind.RESONANCE).ok()
        b.react(id, ResonanceKind.IVE_BEEN_THERE).ok() // change, not a second reaction
        assertEquals(1, server.reactions.count { it.key.first == id })
        assertEquals(ResonanceKind.IVE_BEEN_THERE, server.reactions[id to b.currentHash])
        assertEquals(ZoneRefusal.NOT_ALLOWED, b.react(id, ResonanceKind.ECHO).refusal())
        b.removeReaction(id).ok()
        assertEquals(0, server.reactions.count { it.key.first == id })
        assertEquals(ZoneRefusal.NOT_FOUND, b.removeReaction(id).refusal())
        assertEquals("no reaction on an Echo: there is no such call", 0, ZoneBackend::class.java.declaredMethods.count { it.name == "reactToEcho" })
    }

    @Test fun zt9_countersArePerMoment_andSmallOnesAreHidden() = runBlocking {
        val author = established()
        val id = publishLive(author)
        val readers = (1..6).map { established() }
        readers.take(2).forEach { it.react(id, ResonanceKind.RESONANCE).ok() }
        readers.forEach { it.react(id, ResonanceKind.IVE_BEEN_THERE).ok() }
        // readers 1..2 changed from Resonance to Been There: 0 Resonance, 6 Been There.
        val view = established().fetchDaily().ok().moments.single { it.id == id }
        assertEquals(CountDisplay.None, view.counters.resonance)
        assertEquals(CountDisplay.Exact(6), view.counters.beenThere)
        readers.take(2).forEach { it.react(id, ResonanceKind.RESONANCE).ok() }
        assertEquals(CountDisplay.Few, established().fetchDaily().ok().moments.single { it.id == id }.counters.resonance)
        assertEquals("no echoes yet", CountDisplay.None, established().fetchDaily().ok().moments.single { it.id == id }.counters.echoes)
    }

    @Test fun echo_attachesToAMoment_noReplyToAnEcho_hideIsTheOnlyAuthorControl_oneEachPerPerson() = runBlocking {
        val a = established(); val b = established()
        val id = publishLive(a)
        assertEquals("the author's own Moment", ZoneRefusal.OWN_MOMENT, a.postEcho(id, "my own words").refusal())
        val e = b.postEcho(id, "This reminded me of a morning by the water.").ok()
        assertEquals(ZoneRefusal.ALREADY_ECHOED, b.postEcho(id, "and another").refusal())
        assertEquals(ZoneRefusal.TEXT_INVALID, established().postEcho(id, "write to me at x@y.com").refusal())
        assertEquals(id, server.echoes.getValue(e).echo.momentId)
        assertEquals(ZoneRefusal.NOT_ALLOWED, b.hideEchoOnMyMoment(e).refusal()) // only the Moment's author may hide
        a.hideEchoOnMyMoment(e).ok()
        assertTrue("hidden from view, still stored for moderators", server.echoes.containsKey(e))
        assertTrue(established().fetchDaily().ok().moments.single().echoes.isEmpty())
        assertEquals(ZoneRefusal.NOT_FOUND, b.postEcho(MomentId("missing"), "words").refusal())
    }

    @Test fun zt10_dailyFeedNeverGrowsPastTheLimit_andEndsFinite() = runBlocking {
        val authors = (1..30).map { established() }
        authors.forEach { publishLive(it) }
        val reader = established()
        val first = reader.fetchDaily().ok()
        assertEquals(server.limits.feedPerDay, first.moments.size)
        assertEquals(first.moments.map { it.id }, reader.fetchDaily().ok().moments.map { it.id })
        // Next local day: a fresh allowance, but never a Moment already shown.
        clock.now = clock.now.plus(Duration.ofDays(1))
        val second = reader.fetchDaily().ok()
        assertTrue(second.moments.map { it.id }.intersect(first.moments.map { it.id }.toSet()).isEmpty())
    }

    @Test fun reportMovesAMomentToReported_andItLeavesTheFeed() = runBlocking {
        val a = established(); val b = established()
        val id = publishLive(a)
        b.report(ReportTarget.OfMoment(id), ReportReason.SPAM, "looks like an advert").ok()
        assertEquals(ModerationState.REPORTED, server.moments.getValue(id).state)
        assertTrue(established().fetchDaily().ok().moments.isEmpty())
        assertEquals(ZoneRefusal.NOT_FOUND, b.report(ReportTarget.OfEcho(EchoId("nope")), ReportReason.OTHER, null).refusal())
    }

    @Test fun zt14_withdrawRemovesTheMomentItsEchoesAndItsReactions() = runBlocking {
        val a = established(); val b = established()
        val id = publishLive(a)
        b.react(id, ResonanceKind.RESONANCE).ok(); b.postEcho(id, "A quiet echo.").ok()
        a.withdrawMoment(id).ok()
        assertFalse(server.moments.containsKey(id))
        assertTrue(server.echoes.isEmpty() && server.reactions.isEmpty())
        assertEquals(ZoneRefusal.NOT_FOUND, a.withdrawMoment(id).refusal())
        val c = established()
        assertEquals("another person cannot withdraw it", ZoneRefusal.NOT_FOUND, b.withdrawMoment(publishLive(c)).refusal())
    }

    @Test fun zt14_leaveZoneRemovesEverythingForTheIdentity() = runBlocking {
        val a = established(); val b = established()
        val mine = publishLive(a)
        val theirs = publishLive(b)
        a.react(theirs, ResonanceKind.RESONANCE).ok(); a.postEcho(theirs, "Some words.").ok(); a.report(ReportTarget.OfMoment(theirs), ReportReason.OTHER, null).ok()
        b.react(mine, ResonanceKind.IVE_BEEN_THERE).ok()
        a.fetchDaily().ok()
        assertTrue(server.anythingFor(a.currentHash))
        a.deleteMyData().ok()
        assertFalse("nothing left for the identity", server.anythingFor(a.currentHash))
        assertTrue("other people's Moments remain", server.moments.containsKey(theirs))
        assertTrue("reactions left on its Moments went with it", server.reactions.keys.none { it.first == mine })
    }

    @Test fun resetIdentityGivesAnUnrelatedKeyAndAlias_oldPostsKeepTheOldAlias() = runBlocking {
        val a = established()
        val oldAlias = a.currentAlias; val oldHash = a.currentHash
        val id = publishLive(a)
        val newAlias = a.resetIdentity().ok()
        assertNotEquals(oldHash, a.currentHash)
        assertEquals(newAlias, a.currentAlias)
        assertEquals(oldAlias, server.moments.getValue(id).alias)
        assertEquals("the old key stays the author, so the new key cannot withdraw it", ZoneRefusal.NOT_FOUND, a.withdrawMoment(id).refusal())
    }

    @Test fun blockAndMuteHideAnAliasOnThePhone() {
        val a = established()
        val views = listOf(ZoneMomentView(MomentId("v1"), a.currentAlias, ZoneMomentDraft(Samples.TEXT, null, null, emptyList(), null, null, null), Samples.countPolicy.view(MomentCounters(0, 0, 0)), emptyList(), null, false))
        assertEquals(1, BlockList.empty().visible(views).size)
        assertEquals(0, BlockList.empty().with(BlockEntry(a.currentAlias, BlockKind.MUTE, clock.instant())).visible(views).size)
    }
}
