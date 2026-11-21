package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.ConsentEntity
import com.riyo.app.data.local.CoverageIntervalEntity
import com.riyo.app.data.local.CoverageTransitionEntity
import com.riyo.app.data.local.EvidenceItemEntity
import com.riyo.app.data.local.EvidenceLinkEntity
import com.riyo.app.data.local.EvidenceOutboxEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.engine.EventKind
import com.riyo.app.domain.engine.EventStage
import com.riyo.app.domain.lio.SignalType
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.evidence.Consent
import com.riyo.app.evidence.CoverageInterval
import com.riyo.app.evidence.CoverageRules
import com.riyo.app.evidence.Domain
import com.riyo.app.evidence.EvidenceProducers
import com.riyo.app.evidence.EvidenceProducers.DAY
import com.riyo.app.evidence.EvidenceRecord
import com.riyo.app.evidence.EvidenceSchema
import com.riyo.app.evidence.EvidenceType
import com.riyo.app.evidence.LinkState
import com.riyo.app.evidence.LinkType
import com.riyo.app.evidence.Lifecycle
import com.riyo.app.evidence.RetentionClass
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId

/**
 * PHASE 2A — the Shared Life Event Layer's only writer (docs/PHASE2A_PLAN.md; Freeze §8, §10–13, §28).
 *
 * - Domain stores are authoritative; this is a rebuildable index of content-free evidence, coverage and links.
 * - Work arrives through the durable outbox (written by triggers in the same transaction as the source fact) and is
 *   handled at-least-once by idempotent handlers; finished work is deleted at once, failures are bounded (owner D3).
 * - Every record inherits its source's retention ceiling and is removed no later than it (owner D2, D5).
 * - Every read passes the consent check at read time; location is never granted (owner D1).
 *
 * Phase 1 keeps working if anything here fails: callers run it with `runCatching`.
 */
class EvidenceRepository(
    private val db: RiyoDatabase,
    private val retentionDays: suspend () -> Int,
    /** Dio may collect: notification access granted, processing on, capture not locked. */
    private val dioPermitted: suspend () -> Boolean,
    /** Fio may collect: Usage access granted. */
    private val fioPermitted: suspend () -> Boolean,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Content-free reconciliation log line (Phase 1 pilot log: 30-day rolling; owner D3). */
    private val log: (String, String) -> Unit = { _, _ -> },
) {
    private val dao = db.evidence()
    private val lock = Mutex()

    data class Reconciliation(val added: Int, val changed: Int, val tombstoned: Int)

    // ================================================================== consent

    /** Seeds missing scopes only. A recorded choice (a revocation above all) is never overwritten here. */
    suspend fun ensureConsent(now: Long) {
        val have = dao.consents().associateBy { it.scope }
        Consent.defaults(now).forEach { d ->
            if (d.scope !in have) dao.upsertConsent(ConsentEntity(d.scope, d.granted, d.grantable, now, null))
        }
    }

    /** Records a grant; location (and any non-grantable scope) is refused. */
    suspend fun grant(scope: String, now: Long): Boolean = lock.withLock {
        if (!Consent.mayGrant(scope)) return@withLock false
        val row = dao.consents().firstOrNull { it.scope == scope }
        dao.upsertConsent(ConsentEntity(scope, granted = true, grantable = true, updatedAt = now, revokedAt = null).let { if (row != null) it.copy(grantable = row.grantable) else it })
        true
    }

    /**
     * Revocation (Freeze §11): takes effect now, stops future processing for the scope, purges what the layer holds
     * under it, makes dependent links unavailable, and survives replay (handlers check consent before publishing).
     */
    suspend fun revoke(scope: String, now: Long) = lock.withLock {
        val row = dao.consents().firstOrNull { it.scope == scope }
        dao.upsertConsent(ConsentEntity(scope, granted = false, grantable = row?.grantable ?: Consent.mayGrant(scope), updatedAt = now, revokedAt = now))
        db.withTransaction {
            dao.deleteScope(scope)
            invalidateLinksToMissing(now)
        }
    }

    private suspend fun registry(): Map<String, Consent.Entry> =
        dao.consents().associate { it.scope to Consent.Entry(it.scope, it.granted, it.grantable, it.updatedAt) }

    // ================================================================== reads (consent checked at read time)

    suspend fun readActive(type: EvidenceType, from: Long, to: Long): List<EvidenceItemEntity> {
        val reg = registry()
        return dao.activeOfTypeBetween(type.name, from, to).filter { Consent.readable(it.consentScope, reg) }
    }

    suspend fun coverage(domain: Domain): List<CoverageIntervalEntity> =
        if (Consent.readable(scopeOf(domain), registry())) dao.coverage(domain.name) else emptyList()

    private fun scopeOf(d: Domain) = when (d) {
        Domain.DIO -> Consent.COLLECT_DIO; Domain.FIO -> Consent.COLLECT_FIO; Domain.LIO -> Consent.COLLECT_LIO; Domain.MIO -> "COLLECT:MIO"
    }

    // ================================================================== writes

    /** Versioned, idempotent: the same record again changes nothing; a changed record supersedes the old version. */
    private suspend fun publish(records: List<EvidenceRecord>, now: Long): Pair<Int, Int> {
        val reg = registry()
        var added = 0; var changed = 0
        for (r in records) {
            EvidenceSchema.violation(r)?.let { error("evidence rejected: $it") }
            if (!Consent.readable(r.consentScope, reg)) continue                      // revoked or never granted: no processing
            val fp = EvidenceSchema.fingerprint(r)
            val latest = dao.latest(r.id)
            when {
                latest == null -> { dao.insertItem(r.toEntity(1, fp, now)); added++ }
                latest.lifecycle == Lifecycle.TOMBSTONED.name -> Unit                   // tombstones survive replay
                latest.fingerprint == fp -> Unit                                        // replay: no-op
                else -> { dao.supersede(latest.id, latest.version); dao.insertItem(r.toEntity(latest.version + 1, fp, now)); changed++ }
            }
        }
        return added to changed
    }

    /** Replaces what one unit of work covers: records no longer produced from the source are tombstoned. */
    private suspend fun replaceUnit(type: EvidenceType, from: Long, to: Long, records: List<EvidenceRecord>, now: Long): Reconciliation {
        val keep = records.map { it.id }.toSet()
        var tomb = 0
        dao.activeOfTypeBetween(type.name, from, to).filter { it.start >= from && it.id !in keep }.forEach { tombstone(it, "source_removed", now); tomb++ }
        val (a, c) = publish(records, now)
        return Reconciliation(a, c, tomb)
    }

    /** Tombstone, then invalidate every link that needs it (before any new linking, Freeze §28.5). User content goes at once. */
    private suspend fun tombstone(item: EvidenceItemEntity, reason: String, now: Long) {
        dao.tombstone(item.id, reason, now)
        invalidateLinksTo(item.id, now)
        // A Moment the user deleted leaves nothing behind, not even a dated tombstone (no permanent history).
        if (item.retention == RetentionClass.USER_CONTENT.name) dao.deleteItem(item.id)
    }


    private suspend fun invalidateLinksTo(id: String, now: Long) =
        dao.liveLinks().filter { id in it.toIds.split(';') }.forEach { dao.markLinkUnavailable(it.id, now) }

    private suspend fun invalidateLinksToMissing(now: Long) {
        val active = dao.activeIds().toSet()
        dao.liveLinks().filter { l -> l.toIds.split(';').any { it !in active } }.forEach { dao.markLinkUnavailable(it.id, now) }
    }

    /**
     * A `DERIVED_FROM` link from a statement to the evidence it cites (Freeze §8). 2A has no statements; this exists so
     * the invariant (a statement never outlives its evidence) is enforced by the layer and tested now.
     */
    suspend fun linkDerivedFrom(fromId: String, evidenceIds: List<String>, now: Long): String? = lock.withLock {
        val active = dao.activeIds().toSet()
        if (evidenceIds.isEmpty() || evidenceIds.any { it !in active }) return@withLock null
        val id = EvidenceSchema.linkId(LinkType.DERIVED_FROM, fromId, evidenceIds)
        if (dao.link(id) == null) dao.upsertLink(EvidenceLinkEntity(id, LinkType.DERIVED_FROM.name, EvidenceSchema.RULE_VERSION, fromId,
            evidenceIds.sorted().joinToString(";"), LinkState.LIVE.name, now, now))
        id
    }

    /** Whether a statement's link still stands: every cited record is ACTIVE and the link was never invalidated (2C-1, R2). */
    suspend fun linkLive(id: String): Boolean {
        val link = dao.link(id) ?: return false
        if (link.state != LinkState.LIVE.name) return false
        val active = dao.activeIds().toSet()
        return link.toIds.split(';').all { it in active }
    }

    /** When Riyo first observed notifications in Phase 2 (`phase2_start`), or null: the Mirror's first complete week follows it (N4). */
    suspend fun firstObservedAt(): Long? = dao.transitions(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS).firstOrNull()?.at

    // ================================================================== coverage

    /** Riyo Core's record of permission changes (Phase 1 keeps none). Detected at each run; the first run starts Dio's record. */
    private suspend fun recordTransitions(now: Long): Boolean {
        var changed = false
        for ((domain, source, permitted, retention) in listOf(
            Quad(Domain.DIO, CoverageRules.SOURCE_NOTIFICATIONS, dioPermitted(), RetentionClass.NOTIFICATION_CONTENT),
            Quad(Domain.FIO, CoverageRules.SOURCE_USAGE, fioPermitted(), RetentionClass.USAGE_SESSIONS),
        )) {
            val last = dao.lastTransition(domain.name, source)
            if (last == null || last.permitted != permitted) {
                dao.insertTransition(CoverageTransitionEntity(domain = domain.name, source = source, at = now,
                    permitted = permitted, reason = if (last == null) "phase2_start" else if (permitted) "permitted" else "not_permitted", retention = retention.name,
                    expiresAt = null))
                changed = true
            }
        }
        return changed
    }

    /**
     * Samples Android's permission state now (called when Android reports a Usage access change, and on every listener
     * heartbeat). A change is recorded at once and coverage and Fio evidence follow it, so a period without permission
     * is NOT_PERMITTED (and never quiet) instead of waiting for the next unrelated refresh.
     */
    suspend fun checkPermissions(now: Long = System.currentTimeMillis()) = lock.withLock {
        ensureConsent(now)
        if (dao.lastTransition(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS) == null) return@withLock   // 2A not started yet
        db.withTransaction { if (recordTransitions(now)) rebuildFio(refreshCoverage(now), now) }
    }

    private data class Quad(val d: Domain, val s: String, val p: Boolean, val r: RetentionClass)

    private suspend fun refreshCoverage(now: Long): List<CoverageInterval> {
        recordTransitions(now)
        val days = retentionDays()
        val dioT = dao.transitions(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS)
        val dio = CoverageRules.dio(
            firstAliveAt = dioT.firstOrNull()?.at,
            blind = dao.blindFacts().map { CoverageRules.Gap(it.start, it.end, it.reason) },
            transitions = dioT.map { CoverageRules.Transition(it.at, it.permitted, it.reason) },
            now = now,
        )
        val fioT = dao.transitions(Domain.FIO.name, CoverageRules.SOURCE_USAGE)
        val fio = CoverageRules.fio(measuredRanges(now), failures = emptyList(),
            transitions = fioT.map { CoverageRules.Transition(it.at, it.permitted, it.reason) }, now = now)
        db.withTransaction {
            dao.clearCoverage(Domain.DIO.name, CoverageRules.SOURCE_NOTIFICATIONS)
            dao.insertCoverage(dio.map { it.toEntity(it.end + days * DAY, now) })
            dao.clearCoverage(Domain.FIO.name, CoverageRules.SOURCE_USAGE)
            dao.insertCoverage(fio.map { it.toEntity(it.end + EvidenceProducers.USAGE_SESSION_DAYS * DAY, now) })
        }
        return dio + fio
    }

    /**
     * Where Usage data was actually measured: each day from Phase 1's `measuredFrom` to its end or to how far it was measured
     * (`updatedAt`), whichever comes first. U1-Q1 (R2-F1): a complete row too is read only up to its `updatedAt`. Cut in the
     * same zone that changes nothing (a complete row was measured past its own midnight); read in another zone, where this
     * day ends later, it claims less, never more.
     */
    private suspend fun measuredRanges(now: Long): List<LongRange> {
        val z = zone()
        return dao.usageDayFacts().mapNotNull { d ->
            val day = java.time.LocalDate.parse(d.day)
            val dayStart = day.atStartOfDay(z).toInstant().toEpochMilli()
            val dayEnd = day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
            val from = maxOf(dayStart, d.measuredFrom)
            val to = minOf(dayEnd, d.updatedAt, now)
            if (to > from) from..to else null
        }
    }

    // ================================================================== work handlers

    /** Drains due outbox work. Finished work is deleted in the same transaction as its result (owner D3). */
    suspend fun processDue(now: Long = System.currentTimeMillis(), limit: Int = 200): Int = lock.withLock {
        ensureConsent(now)
        var done = 0
        for (w in dao.due(now, limit)) {
            try {
                db.withTransaction {
                    // A unit that still covers an unfinished window stays queued until that window ends (never dropped early).
                    val rerunAt = handle(w, now)
                    if (rerunAt != null) dao.deferUntil(w.workKey, rerunAt) else dao.done(w.workKey)
                }
                done++
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t               // the transaction rolled back; not a failure
                val next = now + (60_000L shl w.attempts.coerceAtMost(6))
                dao.retryLater(w.workKey, next, t.javaClass.simpleName)                  // class name only, never data
            }
        }
        val dropped = dao.dropStale(MAX_ATTEMPTS, now - MAX_PENDING_MS)
        if (dropped > 0) log("evidence_work_dropped", dropped.toString())
        done
    }

    /** Handles one unit. Returns when to run it again (a window it covers has not finished yet), or null when it is done. */
    private suspend fun handle(w: EvidenceOutboxEntity, now: Long): Long? {
        val z = zone()
        val days = retentionDays()
        val cutoff = now - days * DAY
        when (w.kind) {
            "DIO_NOTIF" -> {
                val utcHour = w.workKey.substringAfterLast(':').toLong()
                val windows = EvidenceProducers.windowsBetween(utcHour * HOUR_MS, (utcHour + 1) * HOUR_MS, z).filter { it.start >= cutoff }
                windows.filter { it.end <= now }.forEach { win ->
                    val facts = dao.notificationFacts(win.start, win.end).map { it.toFact() }
                    replaceUnit(EvidenceType.NOTIFICATION_SUMMARY, win.start, win.end, EvidenceProducers.notificationSummaries(facts, z, days, now), now)
                }
                return windows.filter { it.end > now }.minOfOrNull { it.end }          // the earliest: IST windows straddle UTC hours
            }
            "DIO_LEDGER" -> rebuildLedger(now)
            "FIO_USAGE", "COVERAGE" -> { val cov = refreshCoverage(now); rebuildFio(cov, now) }
            "LIO_MOMENT" -> {
                val id = w.workKey.substringAfterLast(':').toLong()
                val subject = "lio_memory:$id"
                val records = listOfNotNull(dao.momentFact(id)?.toFact()).let { EvidenceProducers.lifeMoments(it, z, now) }
                dao.activeIn(Domain.LIO.name).filter { it.subjectRef == subject && it.id !in records.map { r -> r.id } }.forEach { tombstone(it, "source_removed", now) }
                publish(records, now)
            }
            else -> Unit                                                                   // unknown work from a newer version: dropped
        }
        return null
    }

    private suspend fun rebuildLedger(now: Long): Reconciliation =
        replaceUnit(EvidenceType.DIGITAL_EVENT_SUMMARY, Long.MIN_VALUE, Long.MAX_VALUE,
            EvidenceProducers.digitalEvents(dao.ledgerFacts().mapNotNull { it.toFact() }, zone(), now), now)

    private suspend fun rebuildFio(coverage: List<CoverageInterval>, now: Long): Reconciliation {
        val from = now - EvidenceProducers.USAGE_SESSION_DAYS * DAY
        val usage = dao.usageFacts(from, now)
        val facts = EvidenceProducers.UsageFacts(
            appSessions = usage.filter { it.kind == "APP" }.map { it.start..it.end },
            screenOn = usage.filter { it.kind == "SCREEN" }.map { it.start..it.end },
            unlocks = usage.filter { it.kind == "UNLOCK" }.map { it.start },
        )
        val z = zone()
        val a = replaceUnit(EvidenceType.ATTENTION_WINDOW, from, now, EvidenceProducers.attentionWindows(facts, coverage, z, now).filter { it.start >= from }, now)
        val q = replaceUnit(EvidenceType.QUIET_PERIOD, from, now, EvidenceProducers.quietPeriods(facts, coverage, z, now).filter { it.start >= from }, now)
        return Reconciliation(a.added + q.added, a.changed + q.changed, a.tombstoned + q.tombstoned)
    }

    // ================================================================== reconciliation, rebuild, retention

    /**
     * Freeze §28.6: on start and after upgrade, recompute everything still retained from the domain stores and repair
     * drift (missing, changed or orphaned records). Idempotent; the result equals a rebuild from scratch.
     */
    suspend fun reconcile(now: Long = System.currentTimeMillis()): Reconciliation = lock.withLock {
        ensureConsent(now)
        val z = zone()
        val days = retentionDays()
        val cutoff = maxOf(now - days * DAY, 0)
        var total = Reconciliation(0, 0, 0)
        fun add(r: Reconciliation) { total = Reconciliation(total.added + r.added, total.changed + r.changed, total.tombstoned + r.tombstoned) }
        db.withTransaction {
            val firstWindow = EvidenceProducers.windowOf(cutoff, z)
            val start = if (firstWindow.start < cutoff) firstWindow.end else firstWindow.start
            val endWindow = EvidenceProducers.windowOf(now, z).start                  // only finished windows
            val notifs = EvidenceProducers.notificationSummaries(dao.notificationFacts(start, endWindow).map { it.toFact() }, z, days, now)
            add(replaceUnit(EvidenceType.NOTIFICATION_SUMMARY, start, endWindow, notifs, now))
            add(rebuildLedger(now))
            add(rebuildFio(refreshCoverage(now), now))
            val moments = EvidenceProducers.lifeMoments(dao.momentFacts().map { it.toFact() }, z, now)
            add(replaceUnit(EvidenceType.LIFE_MOMENT, Long.MIN_VALUE, Long.MAX_VALUE, moments, now))
        }
        if (total.added + total.changed + total.tombstoned > 0) log("evidence_reconcile", "added=${total.added} changed=${total.changed} tombstoned=${total.tombstoned}")
        total
    }

    /** Drops the layer (not Riyo Core's consent and transition records) and rebuilds it from the domain stores. */
    suspend fun rebuild(now: Long = System.currentTimeMillis()): Reconciliation {
        lock.withLock { db.withTransaction { dao.deleteAllItems(); dao.deleteAllCoverage() } }
        return reconcile(now)
    }

    /**
     * Source-derived evidence retention (owner D2, D5): every record, coverage interval and transition is removed no later
     * than the Contract V4 ceiling of its source. The newest transition per source is kept (it is current state, and
     * dropping an old "not permitted" would turn that time into COVERED).
     */
    suspend fun runRetention(now: Long = System.currentTimeMillis()) = lock.withLock {
        val notifCutoff = now - retentionDays().coerceIn(1, 30) * DAY
        val usageCutoff = now - EvidenceProducers.USAGE_SESSION_DAYS * DAY
        db.withTransaction {
            dao.deleteExpired(now)
            dao.deleteRetainedBefore(RetentionClass.NOTIFICATION_CONTENT.name, notifCutoff)
            dao.deleteRetainedBefore(RetentionClass.USAGE_SESSIONS.name, usageCutoff)
            dao.deleteExpiredCoverage(now)
            dao.deleteCoverageBefore(RetentionClass.NOTIFICATION_CONTENT.name, notifCutoff)
            dao.deleteCoverageBefore(RetentionClass.USAGE_SESSIONS.name, usageCutoff)
            pruneTransitions(Domain.DIO, CoverageRules.SOURCE_NOTIFICATIONS, notifCutoff)
            pruneTransitions(Domain.FIO, CoverageRules.SOURCE_USAGE, usageCutoff)
            invalidateLinksToMissing(now)
        }
    }

    private suspend fun pruneTransitions(domain: Domain, source: String, cutoff: Long) {
        val all = dao.transitions(domain.name, source)
        val newest = all.lastOrNull() ?: return
        val old = all.filter { it.at < cutoff && it.id != newest.id }
        if (old.isEmpty()) return
        old.forEach { dao.deleteTransition(it.id) }
    }

    // ================================================================== diagnostics (debug builds only)

    /** Counts and durations only. [coverageByDay]: domain → local day → state → milliseconds (newest day first). */
    data class Diagnostics(
        val counts: Map<EvidenceType, Int>,
        val pending: Int,
        val coverageByDay: Map<Domain, List<Pair<java.time.LocalDate, Map<String, Long>>>>,
        val links: Map<String, Int>,
        val queue: List<com.riyo.app.data.local.QueueRow> = emptyList(),
        /** Today's stored intervals ("STATE HH:mm:ss–HH:mm:ss reason"; a gap between lines is UNKNOWN) and permission changes. */
        val today: Map<Domain, List<String>> = emptyMap(),
        val transitions: Map<Domain, List<String>> = emptyMap(),
    )

    suspend fun diagnostics(now: Long = System.currentTimeMillis(), days: Int = 7): Diagnostics {
        val z = zone()
        val today = java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        return Diagnostics(
            counts = EvidenceType.entries.associateWith { dao.countActive(it.name) },
            pending = dao.pending(),
            coverageByDay = listOf(Domain.DIO, Domain.FIO).associateWith { d ->
                val rows = dao.coverage(d.name)
                (0 until days).map { today.minusDays(it.toLong()) }.map { day ->
                    val from = day.atStartOfDay(z).toInstant().toEpochMilli()
                    val to = day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
                    day to rows.mapNotNull { r -> (minOf(r.end, to) - maxOf(r.start, from)).takeIf { it > 0 }?.let { r.state to it } }
                        .groupBy({ it.first }, { it.second }).mapValues { (_, l) -> l.sum() }
                }.filter { it.second.isNotEmpty() }
            },
            links = dao.linkStates().associate { it.state to it.n },
            queue = dao.queueByKind(),
            today = listOf(Domain.DIO, Domain.FIO).associateWith { d ->
                val from = today.atStartOfDay(z).toInstant().toEpochMilli()
                dao.coverage(d.name).filter { it.end > from }.map { "${it.state} ${clock(maxOf(it.start, from), z)}–${clock(it.end, z)} ${it.reason}" }
            },
            transitions = listOf(Domain.DIO to CoverageRules.SOURCE_NOTIFICATIONS, Domain.FIO to CoverageRules.SOURCE_USAGE).associate { (d, s) ->
                d to dao.transitions(d.name, s).map { "${java.time.Instant.ofEpochMilli(it.at).atZone(z).toLocalDate()} ${clock(it.at, z)} ${it.reason}" }
            },
        )
    }

    private fun clock(at: Long, z: ZoneId) = java.time.Instant.ofEpochMilli(at).atZone(z).toLocalTime().withNano(0).toString()

    // ================================================================== mapping

    private fun com.riyo.app.data.local.NotificationFactRow.toFact() =
        EvidenceProducers.NotificationFact(packageName, postedAt, PriorityLevel.fromName(priorityLevel).isFiltered)

    private fun com.riyo.app.data.local.LedgerFactRow.toFact(): EvidenceProducers.LedgerFact? {
        val k = runCatching { EventKind.valueOf(kind) }.getOrNull() ?: return null
        val s = runCatching { EventStage.valueOf(stage) }.getOrNull() ?: return null
        return EvidenceProducers.LedgerFact(id, packageName, k.ordinal, s.ordinal, done, updates, startedAt, updatedAt)
    }

    private fun com.riyo.app.data.local.MomentFactRow.toFact() = EvidenceProducers.MomentFact(
        id, start, end, manual = confirmationSource == "MANUAL",
        fromLocationSignal = evidenceSummary.contains(SignalType.LOCATION_DWELL.label),
    )

    private fun EvidenceRecord.toEntity(version: Int, fp: String, now: Long) = EvidenceItemEntity(
        id = id, version = version, schemaVersion = schemaVersion, ruleVersion = EvidenceSchema.RULE_VERSION, domain = domain.name, type = type.name,
        subjectRef = subjectRef, start = start, end = end, offsetMinutes = offsetMinutes, observedAt = observedAt, confidence = confidence.name,
        provenance = provenance.name, sourceKind = sourceKind?.name, basisRefs = basisRefs.joinToString(";"), consentScope = consentScope,
        sensitivity = sensitivity.name, retention = retention.name, expiresAt = expiresAt,
        summary = summary.toSortedMap().entries.joinToString(";") { "${it.key}=${it.value}" }, fingerprint = fp,
        lifecycle = Lifecycle.ACTIVE.name, tombstoneReason = null, tombstonedAt = null, createdAt = now,
    )

    private fun CoverageInterval.toEntity(expiresAt: Long, now: Long) = CoverageIntervalEntity(
        domain = domain.name, source = source, start = start, end = end, state = state.name, reason = reason,
        retention = retention.name, expiresAt = expiresAt, ruleVersion = EvidenceSchema.RULE_VERSION, computedAt = now,
    )

    companion object {
        private const val HOUR_MS = 3_600_000L
        /** Bounded retries (owner D3): after this many attempts, or this long pending, work is dropped (reconciliation repairs). */
        const val MAX_ATTEMPTS = 8
        const val MAX_PENDING_MS = 2 * DAY
    }
}
