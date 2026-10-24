package com.riyo.app.domain.zone

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * TEST SOURCES ONLY. A pretend Zone service in memory so the rules can be exercised end to end. It is not shipped, not reachable from
 * the app, and does no I/O. One [FakeZoneServer] holds the shared state; each [FakeZoneBackend] is one phone's view of it.
 */
class FakeZoneServer(
    val clock: Clock,
    val zone: ZoneId,
    val random: ZoneRandom,
    val counts: SmallCountPolicy,
    val limits: ZoneLimits = ZoneLimits(),
) {
    class StoredMoment(val id: MomentId, val author: ZoneKeyHash, val alias: ZoneAlias, val draft: ZoneMomentDraft, val postedAt: Instant, var state: ModerationState, var appealsUsed: Int = 0)
    class StoredEcho(val echo: ZoneEcho, val author: ZoneKeyHash, var hiddenByMomentAuthor: Boolean = false)
    class StoredReport(val target: ReportTarget, val reason: ReportReason, val note: String?, val reporter: ZoneKeyHash)

    val moments = LinkedHashMap<MomentId, StoredMoment>()
    val echoes = LinkedHashMap<EchoId, StoredEcho>()
    val reactions = HashMap<Pair<MomentId, ZoneKeyHash>, ResonanceKind>()
    val reports = ArrayList<StoredReport>()
    val audit = ArrayList<ModerationAuditRecord>()
    val identityCreatedAt = HashMap<ZoneKeyHash, Instant>()
    val history = HashMap<Pair<ZoneKeyHash, ZoneAction>, MutableList<Instant>>()
    val seenEver = HashMap<ZoneKeyHash, MutableSet<MomentId>>()
    val shownToday = HashMap<Pair<ZoneKeyHash, java.time.LocalDate>, MutableList<MomentId>>()
    private var next = 0

    val rate = RateLimitPolicy(zone, limits)
    val feed = FeedPolicy(limits)

    fun newId(): String = "id${++next}"
    fun newBackend(): FakeZoneBackend {
        val key = ZoneKey.generate(random)
        val alias = AliasGenerator.generate(random)
        identityCreatedAt[key.hash()] = clock.instant()
        return FakeZoneBackend(this, key, alias)
    }

    fun moderate(id: MomentId, to: ModerationState, actor: ModerationActor, reason: ModerationReason?): TransitionResult {
        val m = moments.getValue(id)
        val r = ModerationMachine.apply(m.state, TransitionRequest(to, actor, reason, clock.instant()), ModerationContext(appealsUsed = m.appealsUsed))
        if (r is TransitionResult.Applied) { m.state = r.newState; audit += r.audit }
        return r
    }

    fun counters(id: MomentId) = MomentCounters(
        resonance = reactions.count { it.key.first == id && it.value == ResonanceKind.RESONANCE },
        beenThere = reactions.count { it.key.first == id && it.value == ResonanceKind.IVE_BEEN_THERE },
        echoes = echoes.values.count { it.echo.momentId == id && it.echo.state == ModerationState.VISIBLE },
    )

    /** Everything this identity has left on the server. */
    fun anythingFor(h: ZoneKeyHash) = moments.values.any { it.author == h } || echoes.values.any { it.author == h } ||
        reactions.keys.any { it.second == h } || reports.any { it.reporter == h } || history.keys.any { it.first == h } ||
        seenEver.containsKey(h) || shownToday.keys.any { it.first == h } || identityCreatedAt.containsKey(h)

    fun record(h: ZoneKeyHash, a: ZoneAction) { history.getOrPut(h to a) { ArrayList() } += clock.instant() }
    fun today() = clock.instant().atZone(zone).toLocalDate()
}

class FakeZoneBackend(private val server: FakeZoneServer, private var key: ZoneKey, private var alias: ZoneAlias) : ZoneBackend {
    val currentAlias: ZoneAlias get() = alias
    val currentHash: ZoneKeyHash get() = key.hash()
    private val h get() = key.hash()
    private val standing get() = IdentityStanding(server.identityCreatedAt.getValue(h))
    private fun limited(a: ZoneAction): ZoneResult<Nothing>? {
        val d = server.rate.decide(a, standing, server.history[h to a].orEmpty(), server.clock.instant())
        return if (d is RateDecision.Denied) ZoneResult.Refused(ZoneRefusal.RATE_LIMITED) else null
    }

    override suspend fun publishMoment(moment: ApprovedZoneMoment): ZoneResult<MomentId> {
        limited(ZoneAction.POST_MOMENT)?.let { return it }
        val id = MomentId(server.newId())
        val m = FakeZoneServer.StoredMoment(id, h, alias, moment.draft, server.clock.instant(), ModerationState.SUBMITTED)
        server.moments[id] = m
        server.record(h, ZoneAction.POST_MOMENT)
        val rule = ModerationActor.SystemRule("fake-filter")
        if (server.rate.holdsForReview(standing, server.clock.instant())) server.moderate(id, ModerationState.HELD, rule, ModerationReason.NEW_IDENTITY_HOLD)
        else server.moderate(id, ModerationState.VISIBLE, rule, ModerationReason.PASSED_RULES)
        return ZoneResult.Ok(id)
    }

    override suspend fun withdrawMoment(id: MomentId): ZoneResult<Unit> {
        val m = server.moments[id]?.takeIf { it.author == h } ?: return ZoneResult.Refused(ZoneRefusal.NOT_FOUND)
        val r = server.moderate(id, ModerationState.WITHDRAWN, ModerationActor.Author, null)
        if (r !is TransitionResult.Applied) return ZoneResult.Refused(ZoneRefusal.NOT_ALLOWED)
        // Withdrawing removes the Moment, its Echoes and its reactions from the service.
        server.moments.remove(m.id)
        server.echoes.values.removeAll { it.echo.momentId == id }
        server.reactions.keys.removeAll { it.first == id }
        return ZoneResult.Ok(Unit)
    }

    override suspend fun fetchDaily(): ZoneResult<DailyFeed> {
        val day = server.today()
        val shown = server.shownToday.getOrPut(h to day) { ArrayList() }
        val seen = server.seenEver.getOrPut(h) { HashSet() }
        val cands = server.moments.values.map { FeedCandidate(it.id, it.author, it.postedAt, it.state) }
        val ids = server.feed.select(cands, seen - shown.toSet(), shown, h, server.clock.instant(), server.random)
        shown.clear(); shown += ids; seen += ids
        val views = ids.mapNotNull { server.moments[it] }.map { m ->
            ZoneMomentView(
                id = m.id, alias = m.alias, draft = m.draft, counters = server.counts.view(server.counters(m.id)),
                echoes = server.echoes.values.filter { it.echo.momentId == m.id && it.echo.state == ModerationState.VISIBLE && !it.hiddenByMomentAuthor }
                    .map { ZoneEchoView(it.echo.id, it.echo.alias, it.echo.text) },
                myReaction = server.reactions[m.id to h], mine = false,
            )
        }
        return ZoneResult.Ok(DailyFeed(views, FeedEnd.ALL_FOR_TODAY))
    }

    override suspend fun react(momentId: MomentId, kind: ResonanceKind): ZoneResult<Unit> {
        val m = server.moments[momentId]?.takeIf { it.state == ModerationState.VISIBLE } ?: return ZoneResult.Refused(ZoneRefusal.NOT_FOUND)
        val existing = server.reactions[momentId to h]
        when (val d = ReactionRules.decide(m.author == h, kind, existing)) {
            is ReactionDecision.Refused -> return ZoneResult.Refused(if (d.reason == ReactionRefusal.OWN_MOMENT) ZoneRefusal.OWN_MOMENT else ZoneRefusal.NOT_ALLOWED)
            ReactionDecision.Unchanged -> return ZoneResult.Ok(Unit)
            is ReactionDecision.Set -> {
                if (existing == null) limited(ZoneAction.REACT)?.let { return it }
                server.reactions[momentId to h] = d.kind
                if (existing == null) server.record(h, ZoneAction.REACT)
            }
        }
        return ZoneResult.Ok(Unit)
    }

    override suspend fun removeReaction(momentId: MomentId): ZoneResult<Unit> =
        if (server.reactions.remove(momentId to h) != null) ZoneResult.Ok(Unit) else ZoneResult.Refused(ZoneRefusal.NOT_FOUND)

    override suspend fun postEcho(momentId: MomentId, text: String): ZoneResult<EchoId> {
        val m = server.moments[momentId]?.takeIf { it.state == ModerationState.VISIBLE } ?: return ZoneResult.Refused(ZoneRefusal.NOT_FOUND)
        val again = server.echoes.values.any { it.echo.momentId == momentId && it.author == h }
        val check = EchoRules.check(text, server.limits, viewerIsAuthor = m.author == h, alreadyEchoed = again)
        if (check is EchoCheck.Refused) return ZoneResult.Refused(when {
            EchoProblem.OWN_MOMENT in check.problems -> ZoneRefusal.OWN_MOMENT
            EchoProblem.ALREADY_ECHOED in check.problems -> ZoneRefusal.ALREADY_ECHOED
            else -> ZoneRefusal.TEXT_INVALID
        })
        limited(ZoneAction.POST_ECHO)?.let { return it }
        val id = EchoId(server.newId())
        val state = if (server.rate.holdsForReview(standing, server.clock.instant())) ModerationState.HELD else ModerationState.VISIBLE
        server.echoes[id] = FakeZoneServer.StoredEcho(ZoneEcho(id, momentId, alias, (check as EchoCheck.Ok).text, server.clock.instant(), state), h)
        server.record(h, ZoneAction.POST_ECHO)
        return ZoneResult.Ok(id)
    }

    override suspend fun withdrawEcho(id: EchoId): ZoneResult<Unit> {
        if (server.echoes[id]?.author != h) return ZoneResult.Refused(ZoneRefusal.NOT_FOUND)
        server.echoes.remove(id); return ZoneResult.Ok(Unit)
    }

    override suspend fun hideEchoOnMyMoment(id: EchoId): ZoneResult<Unit> {
        val e = server.echoes[id] ?: return ZoneResult.Refused(ZoneRefusal.NOT_FOUND)
        if (server.moments[e.echo.momentId]?.author != h) return ZoneResult.Refused(ZoneRefusal.NOT_ALLOWED)
        e.hiddenByMomentAuthor = true // still exists for moderators
        return ZoneResult.Ok(Unit)
    }

    override suspend fun report(target: ReportTarget, reason: ReportReason, note: String?): ZoneResult<Unit> {
        limited(ZoneAction.REPORT)?.let { return it }
        val exists = when (target) { is ReportTarget.OfMoment -> server.moments.containsKey(target.id); is ReportTarget.OfEcho -> server.echoes.containsKey(target.id) }
        if (!exists) return ZoneResult.Refused(ZoneRefusal.NOT_FOUND)
        server.reports += FakeZoneServer.StoredReport(target, reason, note, h)
        server.record(h, ZoneAction.REPORT)
        if (target is ReportTarget.OfMoment && server.moments.getValue(target.id).state == ModerationState.VISIBLE)
            server.moderate(target.id, ModerationState.REPORTED, ModerationActor.SystemRule("report-received"), ModerationReason.REPORT_RECEIVED)
        return ZoneResult.Ok(Unit)
    }

    override suspend fun block(alias: ZoneAlias): ZoneResult<Unit> = ZoneResult.Ok(Unit) // phone-side list; the server only learns of repeated abuse
    override suspend fun mute(alias: ZoneAlias): ZoneResult<Unit> = ZoneResult.Ok(Unit)

    override suspend fun resetIdentity(): ZoneResult<ZoneAlias> {
        key = ZoneKey.generate(server.random)
        alias = AliasGenerator.generate(server.random)
        server.identityCreatedAt[h] = server.clock.instant()
        return ZoneResult.Ok(alias)
    }

    override suspend fun deleteMyData(): ZoneResult<Unit> {
        val mine = server.moments.values.filter { it.author == h }.map { it.id }.toSet()
        server.moments.keys.removeAll(mine)
        server.echoes.values.removeAll { it.author == h || it.echo.momentId in mine }
        server.reactions.keys.removeAll { it.second == h || it.first in mine }
        server.reports.removeAll { it.reporter == h }
        server.history.keys.removeAll { it.first == h }
        server.seenEver.remove(h)
        server.shownToday.keys.removeAll { it.first == h }
        server.identityCreatedAt.remove(h)
        return ZoneResult.Ok(Unit)
    }
}
